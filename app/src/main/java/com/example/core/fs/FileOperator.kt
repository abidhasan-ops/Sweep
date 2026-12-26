package com.example.core.fs

import com.example.core.privilege.AccessMode
import com.example.core.privilege.PrivilegeManager
import com.example.core.privilege.RootShellSession
import com.example.core.privilege.ShizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory

interface FileOperator {
    val source: FileSource
    suspend fun exists(path: String): Boolean
    suspend fun listChildren(dirPath: String): List<FileEntry>
    suspend fun computeDirectorySize(dirPath: String, maxDepth: Int = 6): Long
    suspend fun delete(path: String): Boolean
    suspend fun deleteBatch(paths: List<String>): Int
    suspend fun listFilesRecursive(dirPath: String, maxFiles: Int = 2500): List<FileEntry>
    suspend fun openInputStream(path: String): InputStream?
}

class StandardFileOperator : FileOperator {
    override val source: FileSource = FileSource.STANDARD

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        try {
            File(path).exists()
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun listChildren(dirPath: String): List<FileEntry> = withContext(Dispatchers.IO) {
        try {
            val dir = File(dirPath)
            val children = dir.listFiles() ?: return@withContext emptyList()
            children.mapNotNull { file ->
                try {
                    FileEntry(
                        path = file.absolutePath,
                        name = file.name,
                        isDirectory = file.isDirectory,
                        sizeBytes = if (file.isFile) file.length() else 0L,
                        lastModifiedMs = file.lastModified(),
                        childCount = if (file.isDirectory) file.list()?.size ?: 0 else 0,
                        source = FileSource.STANDARD,
                    )
                } catch (_: Exception) {
                    null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun computeDirectorySize(dirPath: String, maxDepth: Int): Long =
        withContext(Dispatchers.IO) {
            val root = File(dirPath)
            if (!root.exists()) return@withContext 0L
            if (root.isFile) return@withContext root.length()
            var total = 0L
            fun walk(dir: File, depth: Int) {
                if (depth > maxDepth) return
                val list = try {
                    dir.listFiles()
                } catch (_: Exception) {
                    null
                } ?: return
                for (f in list) {
                    if (f.isDirectory) {
                        walk(f, depth + 1)
                    } else {
                        total += try {
                            f.length()
                        } catch (_: Exception) {
                            0L
                        }
                    }
                }
            }
            walk(root, 0)
            total
        }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val target = File(path)
            if (!target.exists()) return@withContext true
            if (target.isDirectory) target.deleteRecursively() else target.delete()
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun deleteBatch(paths: List<String>): Int = withContext(Dispatchers.IO) {
        var deleted = 0
        for (p in paths) {
            if (delete(p)) deleted++
        }
        deleted
    }

    override suspend fun listFilesRecursive(dirPath: String, maxFiles: Int): List<FileEntry> =
        withContext(Dispatchers.IO) {
            val result = mutableListOf<FileEntry>()
            val root = File(dirPath)
            if (!root.exists() || !root.isDirectory) return@withContext emptyList()
            val stack = ArrayDeque<File>()
            stack.add(root)
            while (stack.isNotEmpty() && result.size < maxFiles) {
                val current = stack.removeLast()
                val children = try {
                    current.listFiles()
                } catch (_: Exception) {
                    null
                } ?: continue
                for (child in children) {
                    if (result.size >= maxFiles) break
                    if (child.isDirectory) {
                        result.add(
                            FileEntry(
                                path = child.absolutePath,
                                name = child.name,
                                isDirectory = true,
                                sizeBytes = 0L,
                                lastModifiedMs = child.lastModified(),
                                source = FileSource.STANDARD,
                            ),
                        )
                        stack.add(child)
                    } else {
                        result.add(
                            FileEntry(
                                path = child.absolutePath,
                                name = child.name,
                                isDirectory = false,
                                sizeBytes = child.length(),
                                lastModifiedMs = child.lastModified(),
                                source = FileSource.STANDARD,
                            ),
                        )
                    }
                }
            }
            result
        }

    override suspend fun openInputStream(path: String): InputStream? = withContext(Dispatchers.IO) {
        try {
            val f = File(path)
            if (f.exists() && f.canRead()) FileInputStream(f) else null
        } catch (_: Exception) {
            null
        }
    }
}

class RootFileOperator(
    private val shell: RootShellSession,
    private val fallback: StandardFileOperator,
) : FileOperator {
    override val source: FileSource = FileSource.ROOT

    override suspend fun exists(path: String): Boolean {
        val q = RootShellSession.quote(path)
        return shell.exec("[ -e $q ] && echo 1 || echo 0").stdout.firstOrNull()?.trim() == "1"
    }

    override suspend fun listChildren(dirPath: String): List<FileEntry> {
        val q = RootShellSession.quote(dirPath)
        val cmd = "find $q -mindepth 1 -maxdepth 1 -exec stat -c '%F|%s|%Y|%n' {} + 2>/dev/null"
        val res = shell.exec(cmd, timeoutMs = 15_000L)
        if (!res.isSuccess && res.stdout.isEmpty()) {
            return fallback.listChildren(dirPath)
        }
        return parseStatOutput(res.stdout, FileSource.ROOT)
    }

    override suspend fun computeDirectorySize(dirPath: String, maxDepth: Int): Long {
        val q = RootShellSession.quote(dirPath)
        val res = shell.exec("du -sb $q 2>/dev/null | cut -f1", timeoutMs = 12_000L)
        val bytes = res.stdout.firstOrNull()?.trim()?.toLongOrNull()
        if (bytes != null && bytes >= 0L) return bytes
        val kb = shell.exec("du -sk $q 2>/dev/null | cut -f1", timeoutMs = 12_000L)
            .stdout.firstOrNull()?.trim()?.toLongOrNull()
        return if (kb != null) kb * 1024L else fallback.computeDirectorySize(dirPath, maxDepth)
    }

    override suspend fun delete(path: String): Boolean {
        if (isProtectedRootPath(path)) return false
        val q = RootShellSession.quote(path)
        return shell.exec("rm -rf $q", timeoutMs = 15_000L).isSuccess
    }

    override suspend fun deleteBatch(paths: List<String>): Int {
        val safe = paths.filterNot { isProtectedRootPath(it) }
        if (safe.isEmpty()) return 0
        var count = 0
        for (chunk in safe.chunked(25)) {
            val joined = chunk.joinToString(" ") { RootShellSession.quote(it) }
            val res = shell.exec("rm -rf $joined", timeoutMs = 20_000L)
            if (res.isSuccess) count += chunk.size
            else count += chunk.count { delete(it) }
        }
        return count
    }

    override suspend fun listFilesRecursive(dirPath: String, maxFiles: Int): List<FileEntry> {
        val q = RootShellSession.quote(dirPath)
        val cmd = "find $q -maxdepth 6 -exec stat -c '%F|%s|%Y|%n' {} + 2>/dev/null | head -n $maxFiles"
        val res = shell.exec(cmd, timeoutMs = 20_000L)
        if (!res.isSuccess && res.stdout.isEmpty()) {
            return fallback.listFilesRecursive(dirPath, maxFiles)
        }
        return parseStatOutput(res.stdout, FileSource.ROOT)
    }

    override suspend fun openInputStream(path: String): InputStream? {
        return fallback.openInputStream(path)
    }

    companion object {
        fun isProtectedRootPath(path: String): Boolean {
            val clean = path.trimEnd('/')
            return clean.isEmpty() || clean in setOf(
                "/", "/system", "/vendor", "/product", "/boot", "/data", "/data/data",
                "/data/user", "/data/user/0", "/data/app", "/storage", "/storage/emulated",
                "/storage/emulated/0", "/sdcard",
            )
        }

        internal fun parseStatOutput(lines: List<String>, source: FileSource): List<FileEntry> {
            return lines.mapNotNull { raw ->
                val parts = raw.split('|', limit = 4)
                if (parts.size < 4) return@mapNotNull null
                val typeStr = parts[0]
                val size = parts[1].toLongOrNull() ?: 0L
                val mtimeSec = parts[2].toLongOrNull() ?: 0L
                val path = parts[3]
                val name = path.substringAfterLast('/')
                val isDir = typeStr.contains("directory", ignoreCase = true)
                FileEntry(
                    path = path,
                    name = name,
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else size,
                    lastModifiedMs = mtimeSec * 1000L,
                    source = source,
                )
            }
        }
    }
}

class ShizukuFileOperator(
    private val shizuku: ShizukuBridge,
    private val fallback: StandardFileOperator,
) : FileOperator {
    override val source: FileSource = FileSource.SHIZUKU

    override suspend fun exists(path: String): Boolean {
        if (fallback.exists(path)) return true
        val q = RootShellSession.quote(path)
        return shizuku.exec("[ -e $q ] && echo 1 || echo 0").stdout.firstOrNull()?.trim() == "1"
    }

    override suspend fun listChildren(dirPath: String): List<FileEntry> {
        val q = RootShellSession.quote(dirPath)
        val cmd = "find $q -mindepth 1 -maxdepth 1 -exec stat -c '%F|%s|%Y|%n' {} + 2>/dev/null"
        val res = shizuku.exec(cmd)
        return if (res.stdout.isNotEmpty()) {
            RootFileOperator.parseStatOutput(res.stdout, FileSource.SHIZUKU)
        } else {
            fallback.listChildren(dirPath)
        }
    }

    override suspend fun computeDirectorySize(dirPath: String, maxDepth: Int): Long {
        val q = RootShellSession.quote(dirPath)
        val res = shizuku.exec("du -sb $q 2>/dev/null | cut -f1")
        val bytes = res.stdout.firstOrNull()?.trim()?.toLongOrNull()
        if (bytes != null && bytes >= 0L) return bytes
        val kb = shizuku.exec("du -sk $q 2>/dev/null | cut -f1").stdout.firstOrNull()?.trim()?.toLongOrNull()
        return if (kb != null) kb * 1024L else fallback.computeDirectorySize(dirPath, maxDepth)
    }

    override suspend fun delete(path: String): Boolean {
        if (RootFileOperator.isProtectedRootPath(path)) return false
        if (fallback.delete(path)) return true
        val q = RootShellSession.quote(path)
        return shizuku.exec("rm -rf $q").isSuccess
    }

    override suspend fun deleteBatch(paths: List<String>): Int {
        var count = 0
        for (p in paths) {
            if (delete(p)) count++
        }
        return count
    }

    override suspend fun listFilesRecursive(dirPath: String, maxFiles: Int): List<FileEntry> {
        val q = RootShellSession.quote(dirPath)
        val cmd = "find $q -maxdepth 6 -exec stat -c '%F|%s|%Y|%n' {} + 2>/dev/null | head -n $maxFiles"
        val res = shizuku.exec(cmd)
        return if (res.stdout.isNotEmpty()) {
            RootFileOperator.parseStatOutput(res.stdout, FileSource.SHIZUKU)
        } else {
            fallback.listFilesRecursive(dirPath, maxFiles)
        }
    }

    override suspend fun openInputStream(path: String): InputStream? = fallback.openInputStream(path)
}

/**
 * Dynamically routes every file operation to Root, Shizuku, or Standard based on PrivilegeManager.
 */
class RoutingFileOperator(
    private val privilegeManager: PrivilegeManager,
) : FileOperator {
    val standard = StandardFileOperator()
    val shizuku = ShizukuFileOperator(privilegeManager.shizukuBridge, standard)
    val root = RootFileOperator(privilegeManager.rootShell, standard)

    private fun delegate(): FileOperator = when (privilegeManager.activeMode.value) {
        is AccessMode.Root -> root
        is AccessMode.Shizuku -> shizuku
        is AccessMode.Standard -> standard
    }

    override val source: FileSource get() = delegate().source

    override suspend fun exists(path: String) = delegate().exists(path)
    override suspend fun listChildren(dirPath: String) = delegate().listChildren(dirPath)
    override suspend fun computeDirectorySize(dirPath: String, maxDepth: Int) =
        delegate().computeDirectorySize(dirPath, maxDepth)
    override suspend fun delete(path: String) = delegate().delete(path)
    override suspend fun deleteBatch(paths: List<String>) = delegate().deleteBatch(paths)
    override suspend fun listFilesRecursive(dirPath: String, maxFiles: Int) =
        delegate().listFilesRecursive(dirPath, maxFiles)
    override suspend fun openInputStream(path: String) = delegate().openInputStream(path)
}
