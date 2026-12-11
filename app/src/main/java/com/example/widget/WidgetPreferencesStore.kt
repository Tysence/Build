package com.example.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

private val Context.widgetPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "build_widget_prefs"
)

/**
 * Offline DataStore for all Build home-screen widget customizations + zero-permission
 * private image persistence for Photo Picker backgrounds.
 */
class WidgetPreferencesStore(
    private val context: Context,
    private val dataStore: DataStore<Preferences> = context.applicationContext.widgetPrefsDataStore
) {
    private fun keyStyle(type: BuildWidgetType) = stringPreferencesKey("${type.name}_content_style")
    private fun keyActivityFilter(type: BuildWidgetType) = stringPreferencesKey("${type.name}_activity_filter")
    private fun keyFocusFilter(type: BuildWidgetType) = stringPreferencesKey("${type.name}_focus_filter")
    private fun keyDotColor(type: BuildWidgetType) = intPreferencesKey("${type.name}_dot_color")
    private fun keyBgMode(type: BuildWidgetType) = stringPreferencesKey("${type.name}_bg_mode")
    private fun keyBgColor(type: BuildWidgetType) = intPreferencesKey("${type.name}_bg_color")
    private fun keyBgImage(type: BuildWidgetType) = stringPreferencesKey("${type.name}_bg_image")
    private fun keyFollowSystem(type: BuildWidgetType) = booleanPreferencesKey("${type.name}_follow_system")
    private fun keyOpacity(type: BuildWidgetType) = intPreferencesKey("${type.name}_opacity")
    private fun keyBorder(type: BuildWidgetType) = booleanPreferencesKey("${type.name}_border")

    val allCustomizationsFlow: Flow<AllWidgetCustomizations> = dataStore.data.map { prefs ->
        AllWidgetCustomizations(
            dailyProgress = readType(prefs, BuildWidgetType.DAILY_PROGRESS),
            focusTime = readType(prefs, BuildWidgetType.FOCUS_TIME),
            dailyActivity = readType(prefs, BuildWidgetType.DAILY_ACTIVITY)
        )
    }

    suspend fun getSnapshot(): AllWidgetCustomizations = allCustomizationsFlow.first()

    suspend fun getCustomization(type: BuildWidgetType): WidgetCustomization =
        getSnapshot()[type]

    suspend fun save(customization: WidgetCustomization) {
        val type = customization.widgetType
        dataStore.edit { prefs ->
            prefs[keyStyle(type)] = customization.contentStyle.name
            prefs[keyActivityFilter(type)] = customization.activityFilter.name
            prefs[keyFocusFilter(type)] = customization.focusSessionFilter
            prefs[keyDotColor(type)] = customization.dotColorArgb
            prefs[keyBgMode(type)] = customization.backgroundMode.name
            prefs[keyBgColor(type)] = customization.backgroundColorArgb
            prefs[keyBgImage(type)] = customization.backgroundImagePath
            prefs[keyFollowSystem(type)] = customization.followSystemTheme
            prefs[keyOpacity(type)] = customization.opacityPercent.coerceIn(0, 100)
            prefs[keyBorder(type)] = customization.showBorder
        }
    }

    suspend fun reset(type: BuildWidgetType) {
        val defaults = WidgetCustomization.defaultFor(type)
        val oldPath = getCustomization(type).backgroundImagePath
        save(defaults)
        if (oldPath.isNotBlank()) {
            runCatching { File(oldPath).delete() }
        }
    }

    /**
     * Imports a user-selected Photo Picker URI into app-private storage downsampled to a safe
     * maximum edge (960px) as opaque JPEG, so no runtime storage permission is needed and
     * widgets stay well below Android's RemoteViews bitmap memory cap.
     */
    suspend fun importBackgroundImage(type: BuildWidgetType, sourceUri: Uri): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val appCtx = context.applicationContext
                val decoded = decodePickerBitmap(appCtx, sourceUri, maxDimensionPx = 960)
                    ?: return@withContext null

                val dir = File(appCtx.filesDir, "widget_backgrounds").apply { mkdirs() }
                // Use a timestamped filename so Glance / Compose preview immediately sees a fresh path
                val outFile = File(dir, "bg_${type.name.lowercase()}_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { stream ->
                    decoded.compress(Bitmap.CompressFormat.JPEG, 86, stream)
                }
                decoded.recycle()

                // Clean up older background files for the same widget type
                dir.listFiles()?.forEach { file ->
                    if (file.name.startsWith("bg_${type.name.lowercase()}_") &&
                        file.absolutePath != outFile.absolutePath
                    ) {
                        runCatching { file.delete() }
                    }
                }
                outFile.absolutePath
            }.getOrNull()
        }

    private fun decodePickerBitmap(context: Context, uri: Uri, maxDimensionPx: Int): Bitmap? {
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

    private fun readType(prefs: Preferences, type: BuildWidgetType): WidgetCustomization {
        val def = WidgetCustomization.defaultFor(type)
        val rawPath = prefs[keyBgImage(type)] ?: def.backgroundImagePath
        val validPath = if (rawPath.isNotBlank() && File(rawPath).exists()) rawPath else ""
        val bgMode = parseEnum(prefs[keyBgMode(type)], def.backgroundMode).let {
            if (it == WidgetBackgroundMode.IMAGE && validPath.isBlank()) WidgetBackgroundMode.COLOR else it
        }
        return WidgetCustomization(
            widgetType = type,
            contentStyle = parseEnum(prefs[keyStyle(type)], def.contentStyle),
            activityFilter = parseEnum(prefs[keyActivityFilter(type)], def.activityFilter),
            focusSessionFilter = prefs[keyFocusFilter(type)] ?: def.focusSessionFilter,
            dotColorArgb = prefs[keyDotColor(type)] ?: def.dotColorArgb,
            backgroundMode = bgMode,
            backgroundColorArgb = prefs[keyBgColor(type)] ?: def.backgroundColorArgb,
            backgroundImagePath = validPath,
            followSystemTheme = prefs[keyFollowSystem(type)] ?: def.followSystemTheme,
            opacityPercent = (prefs[keyOpacity(type)] ?: def.opacityPercent).coerceIn(0, 100),
            showBorder = prefs[keyBorder(type)] ?: def.showBorder
        )
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }
}
