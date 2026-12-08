package com.lifora.app

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.app.widget.renderPrayerWidget
import com.lifora.core.data.reminders.PrayerSettings
import com.lifora.core.model.UserSettings
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime

/** The prayer widget shows when each prayer starts, its azan and its jamaat, in both sizes. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w400dp-h860dp-xxhdpi")
class PrayerWidgetTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun show(table: Boolean, heightDp: Int, name: String): View {
        val (views, next) = renderPrayerWidget(context, PrayerSettings(context), UserSettings(), LocalDateTime.of(2026, 12, 8, 13, 10), table)
        assertTrue(next != null)
        val d = context.resources.displayMetrics.density
        val parent = FrameLayout(context)
        val v = views.apply(context, parent)
        parent.addView(v, FrameLayout.LayoutParams((340 * d).toInt(), (heightDp * d).toInt()))
        parent.measure(View.MeasureSpec.makeMeasureSpec((340 * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((heightDp * d).toInt(), View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, parent.measuredWidth, parent.measuredHeight)
        val bmp = android.graphics.Bitmap.createBitmap(parent.measuredWidth, parent.measuredHeight, android.graphics.Bitmap.Config.ARGB_8888)
        // A wallpaper-like dark backdrop behind the see-through widget.
        android.graphics.Canvas(bmp).apply { drawColor(0xFF1E293B.toInt()); parent.draw(this) }
        java.io.File("build/screens").mkdirs()
        java.io.FileOutputStream("build/screens/widget_$name.png").use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        return v
    }

    private fun texts(v: View): List<String> = buildList {
        fun walk(x: View) {
            if (x is TextView) add(x.text.toString())
            if (x is android.view.ViewGroup) (0 until x.childCount).forEach { walk(x.getChildAt(it)) }
        }
        walk(v)
    }

    @Test
    fun tableShowsStartAzanAndJamaat() {
        val v = show(table = true, heightDp = 230, name = "prayer_table")
        val all = texts(v)
        assertTrue(all.toString(), all.any { it == "Azan" } && all.any { it == "Jamaat" } && all.any { it == "Starts" })
        // Five prayers, each with three times.
        assertTrue(all.toString(), all.count { Regex("""^\d{1,2}:\d{2}$""").matches(it) } >= 15)
    }

    @Test
    fun compactShowsThreeTimesInEachColumn() {
        val v = show(table = false, heightDp = 140, name = "prayer_compact")
        val cells = texts(v).filter { it.contains("Az ") && it.contains("Jm ") }
        assertTrue(texts(v).toString(), cells.size == 5)
    }

    @Test
    @Config(qualifiers = "bn-w400dp-h860dp-xxhdpi")
    fun banglaTable() {
        val all = texts(show(table = true, heightDp = 230, name = "prayer_table_bn"))
        assertTrue(all.toString(), all.any { it == "আজান" } && all.any { it == "জামাত" })
    }
}
