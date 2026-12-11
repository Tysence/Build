package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Offline storage and async LRU loader for note photo attachments.
 *
 * - Stores compressed, EXIF-oriented photos (max 1280 px on longest side, JPEG q88) inside
 *   `filesDir/note_photos/`.
 * - Uses a private `FileProvider` URI inside `cacheDir/note_camera/` for zero-permission
 *   system camera capture via `ActivityResultContracts.TakePicture`.
 * - Never decodes bitmaps on the main thread.
 */
object NotePhotoStorage {

    const val NOTES_PHOTO_DIR = "note_photos"
    const val CAMERA_CACHE_DIR = "note_camera"
    const val MAX_STORED_SIDE_PX = 1280
    const val JPEG_QUALITY = 88

    private val sequence = AtomicInteger(0)

    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.byteCount.coerceAtLeast(1)
    }

    fun photosDir(context: Context): File = File(context.filesDir, NOTES_PHOTO_DIR)

    fun createCameraCaptureTarget(context: Context): Pair<File, Uri>? {
        val cacheDir = File(context.cacheDir, CAMERA_CACHE_DIR)
        if (!cacheDir.exists() && !cacheDir.mkdirs()) return null
        val file = File(
            cacheDir,
            "capture_${System.currentTimeMillis()}_${sequence.incrementAndGet()}.jpg"
        )
        return runCatching {
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, file)
            file to uri
        }.getOrNull()
    }

    fun cleanupCameraCache(context: Context) {
        val cacheDir = File(context.cacheDir, CAMERA_CACHE_DIR)
        cacheDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private sealed interface DecodeOutcome {
        data class Ok(val bitmap: Bitmap) : DecodeOutcome
        data object TooLarge : DecodeOutcome
        data object Unreadable : DecodeOutcome
    }

    suspend fun saveFromUri(
        context: Context,
        uri: Uri,
        nowMs: Long = System.currentTimeMillis()
    ): ProfilePhotoResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver

        // BitmapFactory.decodeStream always returns null when inJustDecodeBounds = true,
        // so check stream open success rather than the decode return value.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val openedStream = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
                true
            } ?: false
        }.getOrDefault(false)
        if (!openedStream && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return@withContext ProfilePhotoResult.Unreadable
        }

        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                return@withContext ProfilePhotoResult.Unreadable
            }
        } else if (ProfileAvatarProcessor.isDimensionsTooLarge(rawW, rawH)) {
            return@withContext ProfilePhotoResult.TooLarge
        }

        val decoded = when (val outcome = decodeOrientedBounded(context, uri, rawW, rawH)) {
            is DecodeOutcome.Ok -> outcome.bitmap
            DecodeOutcome.TooLarge -> return@withContext ProfilePhotoResult.TooLarge
            DecodeOutcome.Unreadable -> return@withContext ProfilePhotoResult.Unreadable
        }

        try {
            val normalized = if (decoded.config == Bitmap.Config.ARGB_8888) {
                decoded
            } else {
                runCatching { decoded.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: decoded
            }
            try {
                val scaled = scaleDownIfNeeded(normalized, MAX_STORED_SIDE_PX)
                try {
                    writeAtomically(context, scaled, nowMs)
                } finally {
                    if (scaled !== normalized && !scaled.isRecycled) scaled.recycle()
                }
            } finally {
                if (normalized !== decoded && !normalized.isRecycled) normalized.recycle()
            }
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    fun deletePhotoFiles(paths: Collection<String>) {
        paths.forEach { path ->
            if (path.isNotBlank()) {
                runCatching { File(path).delete() }
            }
        }
    }

    fun deleteAllNotePhotos(context: Context) {
        photosDir(context).listFiles()?.forEach { runCatching { it.delete() } }
        cleanupCameraCache(context)
        cache.evictAll()
    }

    fun getCached(path: String, maxSidePx: Int): Bitmap? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        val key = "$path:${file.lastModified()}:$maxSidePx"
        return cache.get(key)?.takeIf { !it.isRecycled }
    }

    suspend fun load(path: String, maxSidePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (path.isBlank()) return@withContext null
        val file = File(path)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return@withContext null
        val key = "$path:${file.lastModified()}:$maxSidePx"
        cache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = ProfileAvatarProcessor.computeInSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                maxSidePx.coerceAtLeast(128)
            )
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
        if (decoded != null) {
            cache.put(key, decoded)
        }
        decoded
    }

    private fun decodeOrientedBounded(
        context: Context,
        uri: Uri,
        rawW: Int,
        rawH: Int
    ): DecodeOutcome {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            var tooLarge = false
            val decoded = runCatching {
                val source = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    if (ProfileAvatarProcessor.isDimensionsTooLarge(w, h)) {
                        tooLarge = true
                        throw IllegalArgumentException("Image exceeds maximum dimensions")
                    }
                    val longest = max(w, h)
                    if (longest > MAX_STORED_SIDE_PX && w > 0 && h > 0) {
                        val scale = MAX_STORED_SIDE_PX.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).roundToInt().coerceAtLeast(1),
                            (h * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()
            if (tooLarge) return DecodeOutcome.TooLarge
            if (decoded != null) return DecodeOutcome.Ok(decoded)
        }

        if (rawW <= 0 || rawH <= 0) return DecodeOutcome.Unreadable
        val opts = BitmapFactory.Options().apply {
            inSampleSize = ProfileAvatarProcessor.computeInSampleSize(rawW, rawH, MAX_STORED_SIDE_PX)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val sampled = runCatching {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull() ?: return DecodeOutcome.Unreadable

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val transform = ProfileAvatarProcessor.exifOrientationToTransform(orientation)
        if (transform.rotationDegrees == 0f && !transform.flipHorizontal) {
            return DecodeOutcome.Ok(sampled)
        }

        val matrix = Matrix().apply {
            if (transform.flipHorizontal) postScale(-1f, 1f)
            if (transform.rotationDegrees != 0f) postRotate(transform.rotationDegrees)
        }
        val oriented = runCatching {
            val rotated = Bitmap.createBitmap(
                sampled, 0, 0, sampled.width, sampled.height, matrix, true
            )
            if (rotated !== sampled) sampled.recycle()
            rotated
        }.getOrElse { sampled }
        return DecodeOutcome.Ok(oriented)
    }

    private fun scaleDownIfNeeded(source: Bitmap, maxSidePx: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxSidePx || source.width <= 0 || source.height <= 0) return source
        val ratio = maxSidePx.toFloat() / longest.toFloat()
        val w = (source.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (source.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }

    private fun writeAtomically(
        context: Context,
        bitmap: Bitmap,
        nowMs: Long
    ): ProfilePhotoResult {
        val dir = photosDir(context)
        if (!dir.exists() && !dir.mkdirs()) return ProfilePhotoResult.IoError
        val destName = "note_${nowMs}_${sequence.incrementAndGet()}.jpg"
        val dest = File(dir, destName)
        val tmp = File(dir, "$destName.tmp")
        return try {
            val ok = FileOutputStream(tmp).use { out ->
                val compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.flush()
                runCatching { out.fd.sync() }
                compressed
            }
            if (!ok || !tmp.exists() || tmp.length() <= 0L) {
                runCatching { tmp.delete() }
                return ProfilePhotoResult.IoError
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            if (!dest.exists() || dest.length() <= 0L) {
                runCatching { dest.delete() }
                ProfilePhotoResult.IoError
            } else {
                ProfilePhotoResult.Ok(dest.absolutePath)
            }
        } catch (_: Throwable) {
            runCatching { tmp.delete() }
            ProfilePhotoResult.IoError
        }
    }
}

@Composable
fun rememberNotePhoto(path: String, maxSidePx: Int = 512): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = NotePhotoStorage.getCached(path, maxSidePx)?.asImageBitmap(),
        key1 = path,
        key2 = maxSidePx
    ) {
        value = if (path.isBlank()) {
            null
        } else {
            NotePhotoStorage.load(path, maxSidePx)?.asImageBitmap()
        }
    }
    return bitmap
}
