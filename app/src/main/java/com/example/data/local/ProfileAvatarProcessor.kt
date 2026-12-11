package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

sealed interface ProfilePhotoResult {
    data class Ok(val filePath: String) : ProfilePhotoResult
    data object Unreadable : ProfilePhotoResult
    data object TooLarge : ProfilePhotoResult
    data object IoError : ProfilePhotoResult
}

data class ExifTransform(
    val rotationDegrees: Float,
    val flipHorizontal: Boolean
)

data class SquareCropRect(
    val left: Int,
    val top: Int,
    val size: Int
)

/**
 * Safely decodes, orients, center-crops, scales (512x512 JPEG q90), and atomically writes
 * local profile avatars to `filesDir/profile/avatar_<time>.jpg`.
 */
object ProfileAvatarProcessor {

    const val MAX_DECODE_SIDE_PX = 1024
    const val OUTPUT_SIZE_PX = 512
    const val JPEG_QUALITY = 90
    const val MAX_SOURCE_DIMENSION_PX = 20_000
    const val MAX_SOURCE_PIXELS = 150_000_000L
    const val MAX_BACKUP_AVATAR_BYTES = 150 * 1024
    const val PROFILE_DIR_NAME = "profile"
    const val AVATAR_FILE_PREFIX = "avatar_"

    /**
     * Picks the smallest power-of-2 `inSampleSize` so that `max(rawW / s, rawH / s) <= maxSidePx`.
     */
    fun computeInSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        maxSidePx: Int = MAX_DECODE_SIDE_PX
    ): Int {
        if (rawWidth <= 0 || rawHeight <= 0 || maxSidePx <= 0) return 1
        var sampleSize = 1
        while (max(rawWidth / sampleSize, rawHeight / sampleSize) > maxSidePx) {
            sampleSize *= 2
        }
        return sampleSize
    }

    /**
     * Maps an EXIF orientation tag to rotation degrees + horizontal mirror flag.
     */
    fun exifOrientationToTransform(orientation: Int): ExifTransform = when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> ExifTransform(0f, true)
        ExifInterface.ORIENTATION_ROTATE_180 -> ExifTransform(180f, false)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> ExifTransform(180f, true)
        ExifInterface.ORIENTATION_TRANSPOSE -> ExifTransform(90f, true)
        ExifInterface.ORIENTATION_ROTATE_90 -> ExifTransform(90f, false)
        ExifInterface.ORIENTATION_TRANSVERSE -> ExifTransform(270f, true)
        ExifInterface.ORIENTATION_ROTATE_270 -> ExifTransform(270f, false)
        else -> ExifTransform(0f, false)
    }

    /**
     * Computes the centered square crop bounds inside a bitmap of [width] x [height].
     */
    fun computeCenterSquareCrop(width: Int, height: Int): SquareCropRect {
        val side = min(width, height).coerceAtLeast(1)
        val left = ((width - side) / 2).coerceAtLeast(0)
        val top = ((height - side) / 2).coerceAtLeast(0)
        return SquareCropRect(left = left, top = top, size = side)
    }

    fun isDimensionsTooLarge(width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        return width > MAX_SOURCE_DIMENSION_PX ||
            height > MAX_SOURCE_DIMENSION_PX ||
            width.toLong() * height.toLong() > MAX_SOURCE_PIXELS
    }

    fun profileDir(context: Context): File = File(context.filesDir, PROFILE_DIR_NAME)

    private sealed interface DecodeOutcome {
        data class Ok(val bitmap: Bitmap) : DecodeOutcome
        data object TooLarge : DecodeOutcome
        data object Unreadable : DecodeOutcome
    }

    fun saveFromUri(
        context: Context,
        uri: Uri,
        nowMs: Long = System.currentTimeMillis()
    ): ProfilePhotoResult {
        val resolver = context.contentResolver

        // Pass 1: Read bounds without allocating pixels.
        // Note: BitmapFactory.decodeStream ALWAYS returns null when inJustDecodeBounds = true,
        // so only check that the stream opened cleanly and inspect bounds.outWidth/outHeight.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val openedStream = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
                true
            } ?: false
        }.getOrDefault(false)
        if (!openedStream && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return ProfilePhotoResult.Unreadable
        }

        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) {
            // Some HEIC/modern formats on API 28+ may not report bounds via BitmapFactory;
            // fall through to ImageDecoder if on API 28+, else reject as unreadable.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                return ProfilePhotoResult.Unreadable
            }
        } else if (isDimensionsTooLarge(rawW, rawH)) {
            return ProfilePhotoResult.TooLarge
        }

        // Pass 2: Decode with bounded dimensions (longest side <= 1024 px) and EXIF orientation
        val decoded: Bitmap = when (val outcome = decodeOrientedBounded(context, uri, rawW, rawH)) {
            is DecodeOutcome.Ok -> outcome.bitmap
            DecodeOutcome.TooLarge -> return ProfilePhotoResult.TooLarge
            DecodeOutcome.Unreadable -> return ProfilePhotoResult.Unreadable
        }

        return try {
            val normalized = ensureSoftwareArgb8888(decoded)
            try {
                val squared = centerCropAndScale(normalized, OUTPUT_SIZE_PX)
                try {
                    writeAtomically(context, squared, nowMs)
                } finally {
                    if (squared !== normalized && !squared.isRecycled) squared.recycle()
                }
            } finally {
                if (normalized !== decoded && !normalized.isRecycled) normalized.recycle()
            }
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    /**
     * Restores an avatar from validated backup JPEG bytes (<= 150 KB).
     */
    fun saveFromBackupBytes(
        context: Context,
        bytes: ByteArray,
        nowMs: Long = System.currentTimeMillis()
    ): ProfilePhotoResult {
        if (bytes.isEmpty() || bytes.size > MAX_BACKUP_AVATAR_BYTES) {
            return ProfilePhotoResult.TooLarge
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return ProfilePhotoResult.Unreadable
        }
        if (isDimensionsTooLarge(bounds.outWidth, bounds.outHeight)) {
            return ProfilePhotoResult.TooLarge
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DECODE_SIDE_PX)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: return ProfilePhotoResult.Unreadable
        return try {
            val squared = centerCropAndScale(decoded, OUTPUT_SIZE_PX)
            try {
                writeAtomically(context, squared, nowMs)
            } finally {
                if (squared !== decoded && !squared.isRecycled) squared.recycle()
            }
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    fun readAvatarBytesForBackup(path: String): ByteArray? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        val len = file.length()
        if (len <= 0L || len > MAX_BACKUP_AVATAR_BYTES.toLong()) return null
        return runCatching { file.readBytes() }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() && it.size <= MAX_BACKUP_AVATAR_BYTES }
    }

    /**
     * Deletes previous avatar files (both `filesDir/profile/avatar_*.jpg` and legacy
     * `filesDir/profile_avatar_*.jpg`) AFTER the new path has been safely persisted.
     */
    fun deleteOldAvatars(context: Context, keepPath: String?) {
        val keepCanonical = keepPath?.takeIf { it.isNotBlank() }?.let {
            runCatching { File(it).canonicalPath }.getOrDefault(it)
        }
        profileDir(context).listFiles()?.forEach { file ->
            if (file.isFile && (file.name.startsWith(AVATAR_FILE_PREFIX) || file.name.endsWith(".tmp"))) {
                val canon = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                if (keepCanonical == null || canon != keepCanonical) {
                    runCatching { file.delete() }
                }
            }
        }
        // Clean up legacy root-level avatars from earlier app versions
        context.filesDir.listFiles { f -> f.isFile && f.name.startsWith("profile_avatar_") }
            ?.forEach { file ->
                val canon = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                if (keepCanonical == null || canon != keepCanonical) {
                    runCatching { file.delete() }
                }
            }
    }

    private fun decodeOrientedBounded(
        context: Context,
        uri: Uri,
        rawW: Int,
        rawH: Int
    ): DecodeOutcome {
        val resolver = context.contentResolver

        // API 28+: ImageDecoder applies EXIF orientation automatically and scales during decode.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            var tooLarge = false
            val decoded = runCatching {
                val source = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    if (isDimensionsTooLarge(w, h)) {
                        tooLarge = true
                        throw IllegalArgumentException("Image exceeds maximum dimensions")
                    }
                    val longest = max(w, h)
                    if (longest > MAX_DECODE_SIDE_PX && w > 0 && h > 0) {
                        val scale = MAX_DECODE_SIDE_PX.toFloat() / longest.toFloat()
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

        val sampleSize = computeInSampleSize(rawW, rawH, MAX_DECODE_SIDE_PX)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val sampled = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            }
        }.getOrNull() ?: return DecodeOutcome.Unreadable

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val transform = exifOrientationToTransform(orientation)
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

    private fun ensureSoftwareArgb8888(source: Bitmap): Bitmap {
        if (source.config == Bitmap.Config.ARGB_8888) return source
        return runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: source
    }

    private fun centerCropAndScale(source: Bitmap, targetSizePx: Int): Bitmap {
        val crop = computeCenterSquareCrop(source.width, source.height)
        val cropped = if (crop.left == 0 && crop.top == 0 &&
            crop.size == source.width && crop.size == source.height
        ) {
            source
        } else {
            Bitmap.createBitmap(source, crop.left, crop.top, crop.size, crop.size)
        }
        if (cropped.width == targetSizePx && cropped.height == targetSizePx) {
            return cropped
        }
        val scaled = Bitmap.createScaledBitmap(cropped, targetSizePx, targetSizePx, true)
        if (cropped !== source && scaled !== cropped) {
            cropped.recycle()
        }
        return scaled
    }

    private fun writeAtomically(
        context: Context,
        bitmap: Bitmap,
        nowMs: Long
    ): ProfilePhotoResult {
        val dir = profileDir(context)
        if (!dir.exists() && !dir.mkdirs()) {
            return ProfilePhotoResult.IoError
        }
        var dest = File(dir, "${AVATAR_FILE_PREFIX}${nowMs}.jpg")
        var suffix = 1
        while (dest.exists()) {
            dest = File(dir, "${AVATAR_FILE_PREFIX}${nowMs}_${suffix++}.jpg")
        }
        val tmp = File(dir, "${dest.name}.tmp")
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
                // Fallback copy-and-delete if filesystem rename fails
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
