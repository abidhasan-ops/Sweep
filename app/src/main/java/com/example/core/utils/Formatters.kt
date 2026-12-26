package com.example.core.utils

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object Formatters {
    private val units = arrayOf("B", "KB", "MB", "GB", "TB")

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt()
            .coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            "$bytes B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[digitGroups])
        }
    }

    fun formatDate(epochMs: Long): String {
        if (epochMs <= 0L) return "Unknown"
        return SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(epochMs))
    }

    fun formatDateTime(epochMs: Long): String {
        if (epochMs <= 0L) return "Never"
        return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(epochMs))
    }

    /**
     * Fast 64KB head + 64KB tail SHA-256 partial hash for pass-2 duplicate screening.
     */
    fun partialSha256(file: File, chunkSize: Int = 65_536): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val len = file.length()
            RandomAccessFile(file, "r").use { raf ->
                val buffer = ByteArray(chunkSize)
                val headRead = raf.read(buffer, 0, minOf(chunkSize.toLong(), len).toInt())
                if (headRead > 0) digest.update(buffer, 0, headRead)
                if (len > chunkSize * 2L) {
                    raf.seek(len - chunkSize)
                    val tailRead = raf.read(buffer, 0, chunkSize)
                    if (tailRead > 0) digest.update(buffer, 0, tailRead)
                }
            }
            digest.digest().toHex()
        } catch (_: Exception) {
            null
        }
    }

    fun fullSha256(file: File): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(65_536)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().toHex()
        } catch (_: Exception) {
            null
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
