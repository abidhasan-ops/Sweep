package com.example.core.privilege

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Integrates Shizuku API (dev.rikka.shizuku:api & provider) to detect service health,
 * request permission, and execute privileged shell commands (`sh -c ...`) via Shizuku
 * for accessing `/Android/data`, `/Android/obb`, and `pm` commands without root.
 *
 * Also models the UserService binding lifecycle contract (`IFileService` IPC slot).
 */
class ShizukuBridge(private val context: Context) {

    interface IFileServiceContract {
        fun listDir(path: String): List<String>
        fun deleteRecursive(path: String): Boolean
        fun duBytes(path: String): Long
    }

    private var onStateChanged: (() -> Unit)? = null

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        onStateChanged?.invoke()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        onStateChanged?.invoke()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                onStateChanged?.invoke()
            }
        }

    fun registerListeners(listener: () -> Unit) {
        onStateChanged = listener
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        } catch (_: Throwable) {
            // Safe guard if provider not initialized in tests
        }
    }

    fun unregisterListeners() {
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        } catch (_: Throwable) {
        }
        onStateChanged = null
    }

    fun isInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (_: Exception) {
        false
    }

    fun isRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun isPermissionGranted(): Boolean = try {
        if (!isRunning()) false
        else if (Shizuku.isPreV11()) false
        else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun getVersion(): Int = try {
        if (isRunning()) Shizuku.getVersion() else 0
    } catch (_: Throwable) {
        0
    }

    fun getUid(): Int = try {
        if (isRunning()) Shizuku.getUid() else -1
    } catch (_: Throwable) {
        -1
    }

    fun requestPermission(): Boolean = try {
        if (!isRunning()) {
            false
        } else if (isPermissionGranted()) {
            true
        } else if (Shizuku.shouldShowRequestPermissionRationale()) {
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            true
        } else {
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            true
        }
    } catch (_: Throwable) {
        false
    }

    /**
     * Executes a shell command via Shizuku's privileged remote process API.
     * Note: `Shizuku.newProcess` is marked private in newer Shizuku stubs, so we invoke it
     * defensively via reflection while maintaining clean error reporting.
     */
    suspend fun exec(command: String): ShellResult = withContext(Dispatchers.IO) {
        if (!isRunning() || !isPermissionGranted()) {
            return@withContext ShellResult(-1, emptyList(), listOf("Shizuku is not ready or permission denied"))
        }
        try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            )
            method.isAccessible = true
            val proc = method.invoke(
                null,
                arrayOf("sh", "-c", command),
                null,
                null,
            ) as? Process ?: return@withContext ShellResult(-1, emptyList(), listOf("Shizuku returned null process"))

            val out = proc.inputStream.bufferedReader().readLines()
            val err = proc.errorStream.bufferedReader().readLines()
            val code = proc.waitFor()
            ShellResult(code, out, err)
        } catch (t: Throwable) {
            ShellResult(-1, emptyList(), listOf(t.message ?: "Shizuku exec failed"))
        }
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val REQUEST_CODE_SHIZUKU = 4102
    }
}
