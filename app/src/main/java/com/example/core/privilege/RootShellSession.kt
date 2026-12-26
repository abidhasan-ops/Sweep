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
        var p: Process? = null
        try {
            p = ProcessBuilder(suPath, "-c", "id")
                .redirectErrorStream(true)
                .start()
            val proc = p
            val outputBuilder = StringBuilder()
            val readerThread = Thread {
                try {
                    proc.inputStream.bufferedReader().use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            outputBuilder.append(line).append('\n')
                            line = reader.readLine()
                        }
                    }
                } catch (_: Exception) {
                }
            }.apply { isDaemon = true; start() }

            val finished = proc.waitFor(4, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                readerThread.join(250L)
                return@withContext Pair(false, suPath)
            }
            readerThread.join(500L)
            val granted = proc.exitValue() == 0 && outputBuilder.toString().contains("uid=0")
            Pair(granted, suPath)
        } catch (_: Exception) {
            try {
                p?.destroyForcibly()
            } catch (_: Exception) {
            }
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
                val activeProcess = process ?: return@withLock ShellResult(-1, emptyList(), listOf("Shell process missing"))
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
                    val effectiveTimeout = timeoutMs.coerceAtLeast(100L)
                    val deadline = System.currentTimeMillis() + effectiveTimeout
                    var exitCode = -1
                    var finished = false
                    var processExited = false

                    while (System.currentTimeMillis() < deadline) {
                        var didRead = false
                        while (errReader != null && errReader.ready()) {
                            val errLine = errReader.readLine() ?: break
                            errLines.add(errLine)
                            didRead = true
                        }
                        while (outReader.ready()) {
                            val line = outReader.readLine()
                            if (line == null) {
                                processExited = true
                                break
                            }
                            didRead = true
                            if (line.startsWith("$token:")) {
                                exitCode = line.substringAfter("$token:").trim().toIntOrNull() ?: 0
                                finished = true
                                break
                            } else {
                                outLines.add(line)
                            }
                        }
                        if (finished || processExited) break

                        val alive = try {
                            activeProcess.exitValue()
                            false
                        } catch (_: IllegalThreadStateException) {
                            true
                        }
                        if (!alive) {
                            // Give buffers one final non-blocking drain after process exit
                            while (outReader.ready()) {
                                val line = outReader.readLine() ?: break
                                if (line.startsWith("$token:")) {
                                    exitCode = line.substringAfter("$token:").trim().toIntOrNull() ?: 0
                                    finished = true
                                    break
                                } else {
                                    outLines.add(line)
                                }
                            }
                            processExited = !finished
                            break
                        }

                        if (!didRead) {
                            val remaining = deadline - System.currentTimeMillis()
                            if (remaining <= 0L) break
                            Thread.sleep(minOf(10L, remaining))
                        }
                    }

                    // Drain any remaining stderr currently buffered
                    while (errReader != null && errReader.ready()) {
                        val errLine = errReader.readLine() ?: break
                        errLines.add(errLine)
                    }

                    if (!finished) {
                        // Kill hung/broken shell so subsequent commands never see stale sentinel/output
                        closeLocked()
                        val reason = if (processExited) {
                            "Root shell exited unexpectedly before command completed"
                        } else {
                            "Root command timed out after ${effectiveTimeout}ms"
                        }
                        errLines.add(reason)
                        return@withLock ShellResult(-1, outLines, errLines)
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
