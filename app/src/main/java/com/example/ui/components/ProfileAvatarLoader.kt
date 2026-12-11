package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * In-memory LRU cache + IO-dispatcher decoder for the local profile avatar,
 * eliminating synchronous `BitmapFactory.decodeFile` calls on the UI thread.
 */
object ProfileAvatarLoader {

    private val cache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.byteCount.coerceAtLeast(1)
    }

    fun cacheKey(path: String, lastModified: Long): String = "$path:$lastModified"

    fun getCached(path: String): Bitmap? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        val key = cacheKey(path, file.lastModified())
        return cache.get(key)?.takeIf { !it.isRecycled }
    }

    suspend fun load(path: String): Bitmap? = withContext(Dispatchers.IO) {
        if (path.isBlank()) return@withContext null
        val file = File(path)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return@withContext null
        val key = cacheKey(path, file.lastModified())
        cache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        if (decoded != null) {
            cache.put(key, decoded)
        }
        decoded
    }

    fun evictAll() {
        cache.evictAll()
    }
}

@Composable
fun rememberProfileAvatar(path: String): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = ProfileAvatarLoader.getCached(path)?.asImageBitmap(),
        key1 = path
    ) {
        if (path.isBlank()) {
            value = null
        } else {
            value = ProfileAvatarLoader.load(path)?.asImageBitmap()
        }
    }
    return bitmap
}
