package com.lifora.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.core.data.capture.ClipHistoryRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.records.LinkData
import com.lifora.core.model.records.LinkTools
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject

/** Copied and saved YouTube / Facebook links show their title and picture, in the clipboard, in Links and on their page. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w400dp-h860dp-xxhdpi")
class LinksSmokeTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var records: RecordRepository
    private val context: Context = ApplicationProvider.getApplicationContext()

    private val reel = "https://www.facebook.com/reel/1234567890"
    private val post = "https://www.facebook.com/groups/99/posts/55"
    private val title = "ঘরে বসে ৫ মিনিটে নাস্তা: সহজ রেসিপি"

    @Before
    fun setUp() {
        com.lifora.core.common.Feedback.muted = true
        hilt.inject()
        runBlocking {
            link(reel, title, "Rannaghor", "https://scontent.xx.fbcdn.net/reel.jpg", 0xFFEF4444.toInt(), video = true)
            link(post, "Community cleanup this Friday", "Dhaka Volunteers", "https://scontent.xx.fbcdn.net/post.jpg", 0xFF0EA5E9.toInt(), video = false)
        }
    }

    private suspend fun link(url: String, title: String, about: String, image: String, color: Int, video: Boolean) {
        records.save(Record("", RecordKind.LINK, title = title, body = about).withData(LinkData.serializer(), LinkData(url, "Facebook", video, image, "page", key = LinkTools.normalize(url), addedAt = System.currentTimeMillis())))
        // The picture as if it had been fetched before (LinkThumbs' own cache).
        val name = MessageDigest.getInstance("SHA-1").digest(image.toByteArray()).joinToString("") { "%02x".format(it) } + ".img"
        val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 640f, 360f, color, 0xFF111827.toInt(), Shader.TileMode.CLAMP) })
        File(File(context.cacheDir, "link_thumbs").apply { mkdirs() }, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/$name.png")
    }

    private fun wait(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 45_000)
    private fun go(where: String) = compose.runOnUiThread { SharedIntake.accept(Intent(com.lifora.app.widget.QUICK_ACTION, Uri.parse("lifora://quick/$where"))) }

    @Test
    fun titlesAndPicturesAreShown() {
        compose.waitUntilAtLeastOneExists(hasText("Not now").and(hasClickAction()), 45_000)
        compose.onAllNodes(hasText("Not now").and(hasClickAction())).onFirst().performClick()
        wait("Total cash")

        // Only copied: the clipboard shows what the address is.
        runBlocking { ClipHistoryRepository.from(context).add("$reel/?mibextid=wwXIfr", "share") }
        go("clipboard")
        wait(title)
        Thread.sleep(800)
        shot("lk_01_clipboard")

        go("links")
        wait("Community cleanup")
        Thread.sleep(800)
        shot("lk_02_links")

        // A post does not play, but its picture is there.
        compose.onAllNodes(hasText("Community cleanup", substring = true)).onFirst().performClick()
        wait("Description")
        Thread.sleep(800)
        shot("lk_03_post")
    }
}
