package com.example.core.privilege

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ShellResult(
    val exitCode: Int,
    val stdout: List<String>,
    val stderr: List<String>,
) {
    val isSuccess: Boolean get() = exitCode == 0
    val outputText: String get() = stdout.joinToString("\n")
}

/**
 * Persistent interactive `su` shell session using sentinel markers so batch commands
 * (`find`, `du -sb`, `stat`, `rm -rf`) avoid spawning a fresh su process every call.
 */
class RootShellSession {
    private val mutex = Mutex()
    private var process: Process? = null
    private var stdin: BufferedWriter? = null
    private var stdout: BufferedReader? = null
    private var stderr: BufferedReader? = null

    private val candidatePaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/system/sd/xbin/su",
        "/system/bin/failsafe/su",
        "/data/local/xbin/su",
        "/data/local/bin/su",
        "/data/local/su",
        "/su/bin/su",
    )

    fun findSuBinary(): String? {
        for (path in candidatePaths) {
            val f = File(path)
            if (f.exists() && f.canExecute()) return path
        }
        val pathEnv = System.getenv("PATH") ?: return null
        for (dir in pathEnv.split(":")) {
            val candidate = File(dir, "su")
            if (candidate.exists() && candidate.canExecute()) return candidate.absolutePath
        }
        return null
    }

    suspend fun testRootAccess(): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
        val suPath = findSuBinary() ?: return@withContext Pair(false, null)
        try {
            val p = ProcessBuilder(suPath, "-c", "id")
                .redirectErrorStream(true)
                .start()
            val output = p.inputStream.bufferedReader().readText()
            val finished = p.waitFor(4, TimeUnit.SECONDS)
            if (!finished) {
                p.destroyForcibly()
                return@withContext Pair(false, suPath)
            }
            val granted = p.exitValue() == 0 && output.contains("uid=0")
            Pair(granted, suPath)
        } catch (_: Exception) {
            Pair(false, suPath)
        }
    }

    suspend fun isSessionAlive(): Boolean = mutex.withLock {
        val p = process ?: return@withLock false
        return@withLock try {
            p.exitValue()
            false
        } catch (_: IllegalThreadStateException) {
            true
        }
    }

    private fun ensureOpenLocked(suPath: String): Boolean {
        val existing = process
        if (existing != null) {
            val alive = try {
                existing.exitValue()
                false
            } catch (_: IllegalThreadStateException) {
                true
            }
            if (alive) return true
        }
        closeLocked()
        return try {
            val p = ProcessBuilder(suPath)
                .redirectErrorStream(false)
                .start()
            process = p
            stdin = BufferedWriter(OutputStreamWriter(p.outputStream))
            stdout = BufferedReader(InputStreamReader(p.inputStream))
            stderr = BufferedReader(InputStreamReader(p.errorStream))
            true
        } catch (_: Exception) {
            closeLocked()
            false
        }
    }

    suspend fun exec(command: String, timeoutMs: Long = 15_000L): ShellResult =
        withContext(Dispatchers.IO) {
            val suPath = findSuBinary() ?: return@withContext ShellResult(-1, emptyList(), listOf("su binary not found"))
            mutex.withLock {
                if (!ensureOpenLocked(suPath)) {
                    return@withLock ShellResult(-1, emptyList(), listOf("Failed to start persistent su shell"))
                }
                val writer = stdin ?: return@withLock ShellResult(-1, emptyList(), listOf("No stdin"))
                val outReader = stdout ?: return@withLock ShellResult(-1, emptyList(), listOf("No stdout"))
                val errReader = stderr

                val token = "__SWEEP_END_${UUID.randomUUID().toString().replace("-", "")}__"
                try {
                    writer.write(command)
                    writer.newLine()
                    writer.write("echo ${token}:\$?")
                    writer.newLine()
                    writer.flush()

                    val outLines = mutableListOf<String>()
                    val errLines = mutableListOf<String>()
                    val deadline = System.currentTimeMillis() + timeoutMs
                    var exitCode = -1

                    while (System.currentTimeMillis() < deadline) {
                        if (errReader != null && errReader.ready()) {
                            val errLine = errReader.readLine()
                            if (errLine != null) errLines.add(errLine)
                        }
                        val line = outReader.readLine() ?: break
                        if (line.startsWith("$token:")) {
                            exitCode = line.substringAfter("$token:").trim().toIntOrNull() ?: 0
                            break
                        } else {
                            outLines.add(line)
                        }
                    }

                    // Drain any remaining stderr currently buffered
                    while (errReader != null && errReader.ready()) {
                        val errLine = errReader.readLine() ?: break
                        errLines.add(errLine)
                    }

                    ShellResult(exitCode, outLines, errLines)
                } catch (e: Exception) {
                    closeLocked()
                    ShellResult(-1, emptyList(), listOf(e.message ?: "Shell execution error"))
                }
            }
        }

    suspend fun getSelinuxContext(): String {
        val result = exec("id -Z", timeoutMs = 3_000L)
        return if (result.isSuccess && result.stdout.isNotEmpty()) {
            result.stdout.first().trim()
        } else {
            "unknown"
        }
    }

    suspend fun close() = mutex.withLock { closeLocked() }

    private fun closeLocked() {
        try {
            stdin?.write("exit\n")
            stdin?.flush()
        } catch (_: Exception) {
        }
        try {
            stdin?.close()
        } catch (_: Exception) {
        }
        try {
            stdout?.close()
        } catch (_: Exception) {
        }
        try {
            stderr?.close()
        } catch (_: Exception) {
        }
        try {
            process?.destroy()
        } catch (_: Exception) {
        }
        process = null
        stdin = null
        stdout = null
        stderr = null
    }

    companion object {
        fun quote(path: String): String = "'" + path.replace("'", "'\"'\"'") + "'"
    }
}
