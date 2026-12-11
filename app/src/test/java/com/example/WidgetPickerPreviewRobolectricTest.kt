package com.example

import android.content.Context
import android.content.res.XmlResourceParser
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetPickerPreviewRobolectricTest {

    private val allowedViewClasses: Set<Class<out View>> = setOf(
        LinearLayout::class.java,
        FrameLayout::class.java,
        RelativeLayout::class.java,
        GridLayout::class.java,
        TextView::class.java,
        ImageView::class.java,
        ProgressBar::class.java
    )

    @Test
    fun renderPreviewLayoutsToPngWhenRequested() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shouldExport =
            System.getProperty("generateWidgetPreviewPngs") == "true" ||
                System.getenv("GENERATE_WIDGET_PREVIEW_PNGS") == "true"

        val specs = listOf(
            PreviewRenderSpec(R.layout.widget_preview_daily_progress, "widget_preview_daily_progress.png", 240, 148),
            PreviewRenderSpec(R.layout.widget_preview_daily_activity, "widget_preview_daily_activity.png", 320, 152),
            PreviewRenderSpec(R.layout.widget_preview_focus_time, "widget_preview_focus_time.png", 320, 158)
        )

        val outDir = File("src/main/res/drawable-nodpi")
        for (spec in specs) {
            val bitmap = renderLayoutToBitmap(context, spec.layoutRes, spec.widthDp, spec.heightDp)
            assertTrue("Rendered preview ${spec.fileName} must be non-empty", bitmap.width > 0 && bitmap.height > 0)
            assertTrue("Rendered preview ${spec.fileName} must contain visible pixels", hasNonTransparentPixels(bitmap))

            if (shouldExport) {
                outDir.mkdirs()
                val outFile = File(outDir, spec.fileName)
                FileOutputStream(outFile).use { stream ->
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                }
            }
            bitmap.recycle()
        }
    }

    @Test
    fun providerXmlsDeclareExistingPreviewLayoutAndPreviewImage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val providers = listOf(
            Triple(R.xml.widget_daily_progress_info, "widget_preview_daily_progress", "widget_preview_daily_progress"),
            Triple(R.xml.widget_daily_activity_info, "widget_preview_daily_activity", "widget_preview_daily_activity"),
            Triple(R.xml.widget_focus_time_info, "widget_preview_focus_time", "widget_preview_focus_time")
        )

        for ((xmlRes, expectedLayoutName, expectedDrawableName) in providers) {
            val attrs = readAppWidgetProviderAttributes(context, xmlRes)

            val previewLayoutResId = attrs["previewLayout"] ?: 0
            val previewImageResId = attrs["previewImage"] ?: 0

            assertNotEquals("Provider must declare android:previewLayout", 0, previewLayoutResId)
            assertNotEquals("Provider must declare android:previewImage", 0, previewImageResId)

            assertEquals("layout", context.resources.getResourceTypeName(previewLayoutResId))
            assertEquals(expectedLayoutName, context.resources.getResourceEntryName(previewLayoutResId))

            assertEquals("drawable", context.resources.getResourceTypeName(previewImageResId))
            assertEquals(expectedDrawableName, context.resources.getResourceEntryName(previewImageResId))

            val decoded = BitmapFactory.decodeResource(context.resources, previewImageResId)
            assertNotNull("Fallback PNG $expectedDrawableName must decode cleanly", decoded)
            assertTrue("Fallback PNG $expectedDrawableName must have non-zero size", decoded.width > 100 && decoded.height > 60)
            decoded.recycle()
        }
    }

    @Test
    fun previewLayoutsInflateAndContainOnlyAllowedRemoteViewsClasses() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inflater = LayoutInflater.from(context)
        val layouts = listOf(
            R.layout.widget_preview_daily_progress,
            R.layout.widget_preview_daily_activity,
            R.layout.widget_preview_focus_time
        )

        for (layoutRes in layouts) {
            val root = inflater.inflate(layoutRes, null, false)
            assertNotNull("Layout $layoutRes must inflate cleanly", root)
            val allViews = collectAllViews(root)
            assertTrue("Layout $layoutRes should have child views", allViews.size >= 3)
            for (view in allViews) {
                assertTrue(
                    "View ${view.javaClass.name} in ${context.resources.getResourceEntryName(layoutRes)} is not in allowed RemoteViews classes",
                    allowedViewClasses.contains(view.javaClass)
                )
            }
        }
    }

    private fun renderLayoutToBitmap(
        context: Context,
        layoutRes: Int,
        widthDp: Int,
        heightDp: Int
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val widthPx = (widthDp * density).toInt()
        val heightPx = (heightDp * density).toInt()

        val view = LayoutInflater.from(context).inflate(layoutRes, null, false)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, widthPx, heightPx)

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        return bitmap
    }

    private fun hasNonTransparentPixels(bitmap: Bitmap): Boolean {
        val stepX = (bitmap.width / 20).coerceAtLeast(1)
        val stepY = (bitmap.height / 20).coerceAtLeast(1)
        var nonEmpty = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                if ((bitmap.getPixel(x, y) ushr 24) > 0) nonEmpty++
                x += stepX
            }
            y += stepY
        }
        return nonEmpty > 20
    }

    private fun readAppWidgetProviderAttributes(context: Context, xmlRes: Int): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        val parser: XmlResourceParser = context.resources.getXml(xmlRes)
        parser.use { xml ->
            var event = xml.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && xml.name == "appwidget-provider") {
                    for (i in 0 until xml.attributeCount) {
                        val attrName = xml.getAttributeName(i)
                        if (attrName == "previewLayout" || attrName == "previewImage") {
                            result[attrName] = xml.getAttributeResourceValue(i, 0)
                        }
                    }
                    break
                }
                event = xml.next()
            }
        }
        return result
    }

    private fun collectAllViews(root: View): List<View> {
        val out = mutableListOf<View>()
        fun walk(v: View) {
            out.add(v)
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    walk(v.getChildAt(i))
                }
            }
        }
        walk(root)
        return out
    }

    private data class PreviewRenderSpec(
        val layoutRes: Int,
        val fileName: String,
        val widthDp: Int,
        val heightDp: Int
    )
}
