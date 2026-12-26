package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.example.data.repo.ExclusionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * MediaSqueezer: Scans large JPEG/PNG/WebP photos via MediaStore and performs real
 * lossy compression with resolution scaling and optional EXIF preservation.
 */
class MediaSqueezerScanner(
    private val context: Context,
    private val exclusionRepository: ExclusionRepository,
) {
    private val supportedMimes = setOf("image/jpeg", "image/png", "image/webp")

    private val exifTagsToCopy = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
    )

    suspend fun scan(minSizeMb: Int = 2): List<MediaImageItem> = withContext(Dispatchers.IO) {
        val matcher = exclusionRepository.getMatcher()
        val minBytes = minSizeMb.coerceAtLeast(1) * 1024L * 1024L
        val results = mutableListOf<MediaImageItem>()

        val projection = arrayOf(
            MediaStore.Images.Media.DATA,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.DATE_MODIFIED,
        )
        val selection = "${MediaStore.Images.Media.SIZE} >= ?"
        val args = arrayOf(minBytes.toString())

        try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                "${MediaStore.Images.Media.SIZE} DESC",
            )?.use { cursor ->
                val pathIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                val nameIdx = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                val wIdx = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val hIdx = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)
                val dateIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)

                while (cursor.moveToNext()) {
                    val path = if (pathIdx >= 0) cursor.getString(pathIdx) else continue
                    if (path.isNullOrBlank() || matcher.isPathExcluded(path)) continue
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else "")?.lowercase() ?: ""
                    if (mime !in supportedMimes) continue
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    if (size < minBytes) continue

                    results.add(
                        MediaImageItem(
                            path = path,
                            name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: File(path).name else File(path).name,
                            mimeType = mime,
                            sizeBytes = size,
                            width = if (wIdx >= 0) cursor.getInt(wIdx) else 0,
                            height = if (hIdx >= 0) cursor.getInt(hIdx) else 0,
                            lastModifiedMs = if (dateIdx >= 0) cursor.getLong(dateIdx) * 1000L else 0L,
                        ),
                    )
                }
            }
        } catch (_: Exception) {
        }
        results
    }

    suspend fun estimateCompressedSize(
        item: MediaImageItem,
        quality: Int,
        maxDimension: Int,
    ): Long = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeScaledBitmap(item.path, maxDimension) ?: return@withContext item.sizeBytes
            val format = compressFormatFor(item.mimeType)
            val baos = ByteArrayOutputStream()
            bitmap.compress(format, quality.coerceIn(50, 95), baos)
            bitmap.recycle()
            baos.size().toLong()
        } catch (_: Exception) {
            item.sizeBytes
        }
    }

    suspend fun compress(
        item: MediaImageItem,
        quality: Int,
        maxDimension: Int,
        preserveExif: Boolean,
        replaceOriginal: Boolean,
    ): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val src = File(item.path)
            if (!src.exists() || !src.canRead()) {
                return@withContext Result.failure(IllegalStateException("File unavailable"))
            }

            val savedExif = if (preserveExif && item.mimeType == "image/jpeg") {
                try {
                    val srcExif = ExifInterface(src.absolutePath)
                    exifTagsToCopy.mapNotNull { tag ->
                        srcExif.getAttribute(tag)?.let { tag to it }
                    }.toMap()
                } catch (_: Exception) {
                    emptyMap()
                }
            } else {
                emptyMap()
            }

            val bitmap = decodeScaledBitmap(src.absolutePath, maxDimension)
                ?: return@withContext Result.failure(IllegalStateException("Decode failed"))
            val target = if (replaceOriginal) {
                File(src.parentFile, ".sweep_tmp_${src.name}")
            } else {
                val base = src.nameWithoutExtension
                val ext = src.extension.ifEmpty { "jpg" }
                File(src.parentFile, "${base}_compressed.$ext")
            }

            FileOutputStream(target).use { out ->
                bitmap.compress(compressFormatFor(item.mimeType), quality.coerceIn(50, 95), out)
            }
            bitmap.recycle()

            if (preserveExif && savedExif.isNotEmpty()) {
                try {
                    val dstExif = ExifInterface(target.absolutePath)
                    savedExif.forEach { (k, v) -> dstExif.setAttribute(k, v) }
                    dstExif.saveAttributes()
                } catch (_: Exception) {
                }
            }

            val newSize = target.length()
            if (replaceOriginal) {
                if (newSize >= item.sizeBytes) {
                    target.delete()
                    return@withContext Result.success(0L)
                }
                if (target.renameTo(src)) {
                    Result.success((item.sizeBytes - newSize).coerceAtLeast(0L))
                } else {
                    target.copyTo(src, overwrite = true)
                    target.delete()
                    Result.success((item.sizeBytes - newSize).coerceAtLeast(0L))
                }
            } else {
                Result.success((item.sizeBytes - newSize).coerceAtLeast(0L))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun decodeScaledBitmap(path: String, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val longest = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / sample > maxDimension * 1.5f && sample < 16) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        val curLongest = max(decoded.width, decoded.height)
        if (curLongest <= maxDimension) return decoded
        val scale = maxDimension.toFloat() / curLongest.toFloat()
        val w = (decoded.width * scale).toInt().coerceAtLeast(1)
        val h = (decoded.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(decoded, w, h, true)
        if (scaled != decoded) decoded.recycle()
        return scaled
    }

    private fun compressFormatFor(mimeType: String): Bitmap.CompressFormat {
        return when (mimeType) {
            "image/png" -> Bitmap.CompressFormat.PNG
            "image/webp" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            else -> Bitmap.CompressFormat.JPEG
        }
    }
}
