package com.example.scanner

import android.content.Context
import android.provider.MediaStore
import com.example.core.fs.FileOperator
import com.example.data.repo.ExclusionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class SwiperFolder(val id: String, val label: String) {
    ALL("all", "All Media"),
    CAMERA("camera", "Camera"),
    SCREENSHOTS("screenshots", "Screenshots"),
    MESSAGING("messaging", "WhatsApp / Telegram"),
}

/**
 * SwiperScanner: Feeds real photos/videos from Camera, Screenshots, and Messaging folders
 * into the Tinder-style swipe triage deck.
 */
class SwiperScanner(
    private val context: Context,
    private val fileOperator: FileOperator,
    private val exclusionRepository: ExclusionRepository,
) {
    suspend fun loadDeck(folder: SwiperFolder, limit: Int = 80): List<SwiperMediaItem> =
        withContext(Dispatchers.IO) {
            val matcher = exclusionRepository.getMatcher()
            val items = mutableListOf<SwiperMediaItem>()

            val projection = arrayOf(
                MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
                MediaStore.Files.FileColumns.MEDIA_TYPE,
            )

            val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
            val args = arrayOf(
                MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
            )

            try {
                context.contentResolver.query(
                    MediaStore.Files.getContentUri("external"),
                    projection,
                    selection,
                    args,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
                )?.use { cursor ->
                    val pathIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    val dateIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                    val bucketIdx = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                    val typeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)

                    while (cursor.moveToNext() && items.size < limit) {
                        val path = if (pathIdx >= 0) cursor.getString(pathIdx) else continue
                        if (path.isNullOrBlank() || matcher.isPathExcluded(path)) continue
                        if (!matchesFolder(path, folder)) continue
                        val bucket = if (bucketIdx >= 0) cursor.getString(bucketIdx) ?: "Media" else "Media"
                        val isVideo = if (typeIdx >= 0) {
                            cursor.getInt(typeIdx) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                        } else false
                        items.add(
                            SwiperMediaItem(
                                path = path,
                                name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: File(path).name else File(path).name,
                                bucketName = bucket,
                                sizeBytes = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L,
                                isVideo = isVideo,
                                lastModifiedMs = if (dateIdx >= 0) cursor.getLong(dateIdx) * 1000L else 0L,
                            ),
                        )
                    }
                }
            } catch (_: Exception) {
            }
            items
        }

    private fun matchesFolder(path: String, folder: SwiperFolder): Boolean {
        val lower = path.lowercase()
        return when (folder) {
            SwiperFolder.ALL -> true
            SwiperFolder.CAMERA -> lower.contains("/dcim/camera")
            SwiperFolder.SCREENSHOTS -> lower.contains("/screenshots")
            SwiperFolder.MESSAGING -> lower.contains("whatsapp") || lower.contains("telegram")
        }
    }

    suspend fun deleteMarked(items: List<SwiperMediaItem>): Pair<Int, Long> {
        val deleted = fileOperator.deleteBatch(items.map { it.path })
        val bytes = items.take(deleted).sumOf { it.sizeBytes }
        return deleted to bytes
    }
}
