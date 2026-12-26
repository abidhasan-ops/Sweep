package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AccessibilityQueueState(
    val isActive: Boolean = false,
    val totalCount: Int = 0,
    val processedCount: Int = 0,
    val currentPackage: String = "",
    val currentLabel: String = "",
    val statusMessage: String = "",
)

/**
 * Automates navigating Android's System Settings App Info screen ("Storage & cache" -> "Clear cache")
 * for selected packages when running in Non-Root mode.
 */
class CacheCleanerAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var stage: Stage = Stage.IDLE
    private var pendingPackages: ArrayDeque<Pair<String, String>> = ArrayDeque()
    private var currentPkg: Pair<String, String>? = null
    private var lastActionTimeMs: Long = 0L

    private enum class Stage {
        IDLE,
        OPENING_APP_INFO,
        WAITING_STORAGE_PAGE,
        WAITING_CLEAR_CACHE,
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || stage == Stage.IDLE) return
        if (event.packageName?.toString() != "com.android.settings") return
        val now = System.currentTimeMillis()
        if (now - lastActionTimeMs < 350L) return

        val root = rootInActiveWindow ?: return
        when (stage) {
            Stage.OPENING_APP_INFO -> {
                val storageNode = findStorageEntryNode(root)
                if (storageNode != null) {
                    lastActionTimeMs = now
                    stage = Stage.WAITING_STORAGE_PAGE
                    clickNodeOrParent(storageNode)
                    updateProgress("Opening Storage & cache...")
                }
            }
            Stage.WAITING_STORAGE_PAGE -> {
                val clearCacheNode = findClearCacheNode(root)
                if (clearCacheNode != null) {
                    lastActionTimeMs = now
                    if (clearCacheNode.isEnabled) {
                        clickNodeOrParent(clearCacheNode)
                        updateProgress("Cleared cache")
                    } else {
                        updateProgress("Already clean")
                    }
                    stage = Stage.WAITING_CLEAR_CACHE
                    handler.postDelayed({ advanceQueue() }, 550L)
                }
            }
            Stage.WAITING_CLEAR_CACHE, Stage.IDLE -> Unit
        }
    }

    override fun onInterrupt() {
        stopQueue("Interrupted by system")
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        if (instance === this) instance = null
    }

    private fun startQueueInternal(targets: List<Pair<String, String>>) {
        pendingPackages = ArrayDeque(targets)
        _queueState.value = AccessibilityQueueState(
            isActive = true,
            totalCount = targets.size,
            processedCount = 0,
            statusMessage = "Starting automated cache cleanup...",
        )
        advanceQueue()
    }

    private fun advanceQueue() {
        val next = pendingPackages.removeFirstOrNull()
        if (next == null) {
            stopQueue("Finished clearing caches")
            return
        }
        currentPkg = next
        stage = Stage.OPENING_APP_INFO
        val processed = (_queueState.value.totalCount - pendingPackages.size - 1).coerceAtLeast(0)
        _queueState.value = _queueState.value.copy(
            isActive = true,
            processedCount = processed,
            currentPackage = next.first,
            currentLabel = next.second,
            statusMessage = "Opening ${next.second}...",
        )
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", next.first, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(intent)
        } catch (_: Exception) {
            handler.postDelayed({ advanceQueue() }, 300L)
        }
        // Timeout safety so queue never hangs on non-standard OEM Settings layouts
        val guardPkg = next.first
        handler.postDelayed({
            if (currentPkg?.first == guardPkg && stage != Stage.IDLE) {
                advanceQueue()
            }
        }, 4_500L)
    }

    private fun stopQueue(message: String) {
        stage = Stage.IDLE
        currentPkg = null
        pendingPackages.clear()
        val total = _queueState.value.totalCount
        _queueState.value = AccessibilityQueueState(
            isActive = false,
            totalCount = total,
            processedCount = total,
            statusMessage = message,
        )
    }

    private fun updateProgress(message: String) {
        _queueState.value = _queueState.value.copy(statusMessage = message)
    }

    private fun findStorageEntryNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // 1. Exact/substring case-insensitive matching across common locales
        findNodeByLabels(root, STORAGE_LABELS, excludedTerms = STORAGE_EXCLUDED)?.let { return it }
        // 2. Fallback by well-known Settings resource IDs or id substrings
        return findNodeByViewIds(
            root = root,
            exactIds = STORAGE_VIEW_IDS,
            idKeywords = listOf("storage_settings", "storage_pref", "app_storage"),
            excludedTerms = STORAGE_EXCLUDED,
        )
    }

    private fun findClearCacheNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // 1. Exact/substring case-insensitive matching across common locales
        findNodeByLabels(root, CLEAR_CACHE_LABELS, excludedTerms = CLEAR_CACHE_EXCLUDED)?.let { return it }
        // 2. Fallback by well-known Settings resource IDs (button2 is Clear Cache in AOSP Storage Settings)
        return findNodeByViewIds(
            root = root,
            exactIds = CLEAR_CACHE_VIEW_IDS,
            idKeywords = listOf("clear_cache", "cache_button"),
            excludedTerms = CLEAR_CACHE_EXCLUDED,
        )
    }

    private fun findNodeByLabels(
        root: AccessibilityNodeInfo,
        labels: List<String>,
        excludedTerms: List<String>,
    ): AccessibilityNodeInfo? {
        // First pass: exact case-insensitive match via framework lookup
        for (label in labels) {
            val matches = root.findAccessibilityNodeInfosByText(label)
            val exact = matches?.firstOrNull { node ->
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val isMatch = text.equals(label, ignoreCase = true) || desc.equals(label, ignoreCase = true)
                isMatch && !containsAny(text, excludedTerms) && !containsAny(desc, excludedTerms)
            }
            if (exact != null) return exact
        }
        // Second pass: recursive case-insensitive substring match (handles non-ASCII/OEM formatting)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 250) {
            val node = queue.removeFirst()
            visited++
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            if (text.isNotEmpty() || desc.isNotEmpty()) {
                val combined = "$text $desc".lowercase()
                if (!containsAny(combined, excludedTerms) && labels.any { combined.contains(it.lowercase()) }) {
                    return node
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let(queue::add)
            }
        }
        return null
    }

    private fun findNodeByViewIds(
        root: AccessibilityNodeInfo,
        exactIds: List<String>,
        idKeywords: List<String>,
        excludedTerms: List<String>,
    ): AccessibilityNodeInfo? {
        for (id in exactIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            val candidate = nodes?.firstOrNull { node ->
                val combined = "${node.text?.toString().orEmpty()} ${node.contentDescription?.toString().orEmpty()}".lowercase()
                !containsAny(combined, excludedTerms)
            }
            if (candidate != null) return candidate
        }
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 250) {
            val node = queue.removeFirst()
            visited++
            val resId = node.viewIdResourceName?.lowercase().orEmpty()
            if (resId.isNotEmpty() && idKeywords.any { resId.contains(it) }) {
                val combined = "${node.text?.toString().orEmpty()} ${node.contentDescription?.toString().orEmpty()}".lowercase()
                if (!containsAny(combined, excludedTerms)) {
                    return node
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let(queue::add)
            }
        }
        return null
    }

    private fun containsAny(text: String, terms: List<String>): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()
        return terms.any { lower.contains(it.lowercase()) }
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 4) {
            if (current.isClickable && current.isEnabled) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return false
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        private var instance: CacheCleanerAccessibilityService? = null

        private val STORAGE_LABELS = listOf(
            "Storage & cache",
            "Storage and cache",
            "Storage",
            "Speicher & Cache",
            "Speicher",
            "Almacenamiento y caché",
            "Almacenamiento",
            "Stockage et cache",
            "Stockage",
            "Spazio di archiviazione e cache",
            "Archiviazione",
            "Armazenamento e cache",
            "Armazenamento",
            "Depolama ve önbellek",
            "Depolama",
            "Хранилище и кэш",
            "Хранилище",
            "Pamięć i pamięć podręczna",
            "Opslag en cache",
            "Penyimpanan & cache",
            "التخزين وذاكرة التخزين المؤقت",
            "存储空间和缓存",
            "存储",
            "ストレージとキャッシュ",
            "ストレージ",
            "저장용량 및 캐시",
        )
        private val STORAGE_EXCLUDED = listOf(
            "clear storage",
            "delete data",
            "clear data",
            "manage space",
        )
        private val CLEAR_CACHE_LABELS = listOf(
            "Clear cache",
            "Delete cache",
            "Empty cache",
            "Wipe cache",
            "Cache leeren",
            "Borrar caché",
            "Eliminar caché",
            "Vider le cache",
            "Svuota cache",
            "Limpar cache",
            "Önbelleği temizle",
            "Очистить кэш",
            "Wyczyść pamięć podręczną",
            "Cache wissen",
            "Hapus cache",
            "مسح ذاكرة التخزين المؤقت",
            "清除缓存",
            "キャッシュを削除",
            "캐시 삭제",
        )
        private val CLEAR_CACHE_EXCLUDED = listOf(
            "clear storage",
            "clear data",
            "clear all data",
            "delete data",
            "uninstall",
            "force stop",
            "speicher löschen",
            "daten löschen",
            "borrar almacenamiento",
            "borrar datos",
            "effacer les données",
        )
        private val STORAGE_VIEW_IDS = listOf(
            "com.android.settings:id/storage_settings",
        )
        private val CLEAR_CACHE_VIEW_IDS = listOf(
            "com.android.settings:id/button2",
            "com.android.settings:id/clear_cache_button",
            "com.android.settings:id/button_clear_cache",
            "com.android.settings:id/clear_button",
        )

        private val _queueState = MutableStateFlow(AccessibilityQueueState())
        val queueState: StateFlow<AccessibilityQueueState> = _queueState.asStateFlow()

        fun startBatch(context: Context, targets: List<Pair<String, String>>): Boolean {
            if (targets.isEmpty()) return false
            val service = instance
            return if (service != null) {
                service.startQueueInternal(targets)
                true
            } else {
                // Prompt user to enable Accessibility Service
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                } catch (_: Exception) {
                }
                false
            }
        }

        fun cancelBatch() {
            instance?.stopQueue("Cancelled by user")
        }
    }
}
