package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Offline, zero-permission app-private storage for Focus Time custom background photos
 * imported via Android's Photo Picker (PickVisualMedia).
 */
object FocusBackgroundStorage {

    private const val DIR_NAME = "focus_backgrounds"
    private const val MAX_EDGE_PX = 1600

    suspend fun importBackgroundFromUri(context: Context, sourceUri: Uri): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val appCtx = context.applicationContext
                val decoded = decodeBitmap(appCtx, sourceUri, MAX_EDGE_PX) ?: return@withContext null
                val dir = File(appCtx.filesDir, DIR_NAME).apply { mkdirs() }
                val outFile = File(dir, "focus_bg_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { stream ->
                    decoded.compress(Bitmap.CompressFormat.JPEG, 88, stream)
                }
                decoded.recycle()

                // Remove stale previous custom focus background files
                dir.listFiles()?.forEach { file ->
                    if (file.absolutePath != outFile.absolutePath) {
                        runCatching { file.delete() }
                    }
                }
                outFile.absolutePath
            }.getOrNull()
        }

    suspend fun clearAll(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.applicationContext.filesDir, DIR_NAME)
            dir.listFiles()?.forEach { file ->
                runCatching { file.delete() }
            }
        }
        Unit
    }

    private fun decodeBitmap(context: Context, uri: Uri, maxDimensionPx: Int): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width.coerceAtLeast(1)
                val h = info.size.height.coerceAtLeast(1)
                val maxEdge = max(w, h)
                if (maxEdge > maxDimensionPx) {
                    val scale = maxDimensionPx.toFloat() / maxEdge.toFloat()
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val w = bounds.outWidth.coerceAtLeast(1)
            val h = bounds.outHeight.coerceAtLeast(1)
            var sample = 1
            while (max(w / sample, h / sample) > maxDimensionPx * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }
    }
}
