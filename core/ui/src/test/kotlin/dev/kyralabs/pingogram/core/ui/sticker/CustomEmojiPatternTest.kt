package dev.kyralabs.pingogram.core.ui.sticker

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.CustomEmoji
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.model.StickerFormat
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

/**
 * [customEmojiPattern]: one picture, loaded once at the largest copy's size and kept while the color changes, and only
 * once the emoji is known; with a side of its own neither loaded nor drawn differently as the composable grows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class CustomEmojiPatternTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val loads = mutableListOf<Int>()
    private val renderer =
        CustomEmojiRenderer(
            stickers = null,
            stills = { _, size ->
                loads += size
                ImageBitmap(size, size).also { Canvas(it).drawRect(0f, 0f, size.toFloat(), size.toFloat(), Paint()) }
            },
        )

    @Test
    fun `loads one picture at the largest copy's size, once, however the color changes`() {
        renderer.emoji = persistentMapOf(ID to emoji)
        var ink by mutableStateOf(Color.Red)
        composeRule.setContent {
            Box(Modifier.size(SIDE.dp).customEmojiPattern(renderer, ID, ColorProducer { ink }))
        }
        composeRule.waitForIdle()

        ink = Color.Blue
        composeRule.waitForIdle()

        // 22% of the side, the largest copy (mdpi: one pixel per dp).
        assertEquals(listOf((SIDE * LARGEST).roundToInt()), loads)
    }

    @Test
    fun `waits for the emoji to be known, then loads it`() {
        composeRule.setContent {
            Box(Modifier.size(SIDE.dp).customEmojiPattern(renderer, ID, ColorProducer { Color.Red }))
        }
        composeRule.waitForIdle()
        val before = loads.toList()

        renderer.emoji = persistentMapOf(ID to emoji)
        composeRule.waitForIdle()

        assertEquals(emptyList<Int>(), before)
        assertEquals(1, loads.size)
    }

    @Test
    fun `with a side of its own it stays as it is while the composable grows, and fades`() {
        renderer.emoji = persistentMapOf(ID to emoji)
        var width by mutableStateOf(SIDE.dp)
        var alpha by mutableFloatStateOf(1f)
        composeRule.setContent {
            Box(Modifier.size(PAGE.dp).testTag(TAG), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width).customEmojiPattern(renderer, ID, { Color.Red }, SIDE.dp) { alpha })
            }
        }
        val before = redPixels()

        width = (SIDE * 2).dp
        assertEquals(before, redPixels())
        assertEquals(1, loads.size)

        alpha = 0f
        assertEquals(emptySet<Int>(), redPixels())
    }

    @Test
    fun `it stays where its content moves, without loading anything`() {
        renderer.emoji = persistentMapOf(ID to emoji)
        var isMoved by mutableStateOf(false)
        composeRule.setContent {
            val content =
                remember {
                    movableContentOf { Box(Modifier.size(SIDE.dp).customEmojiPattern(renderer, ID, { Color.Red })) }
                }
            Box(Modifier.size(PAGE.dp).testTag(TAG), contentAlignment = Alignment.Center) {
                if (isMoved) Row { content() } else Column { content() }
            }
        }
        val before = redPixels()

        isMoved = true

        assertEquals(before, redPixels())
        assertEquals(1, loads.size)
    }

    /** The pixels of the page that have any red, by index. */
    private fun redPixels(): Set<Int> {
        val map = composeRule.onNodeWithTag(TAG).captureToImage().toPixelMap()
        return map.buffer.indices
            .filter { Color(map.buffer[it]).let { color -> color.red > color.blue + VISIBLE } }
            .toSet()
            .also { assertEquals(PAGE * PAGE, map.buffer.size) }
    }

    private companion object {
        const val TAG = "page"
        const val PAGE = 400
        const val VISIBLE = 0.02f
        const val ID = 5L
        const val SIDE = 120
        const val LARGEST = 0.22f

        val emoji =
            CustomEmoji(
                id = ID,
                sticker =
                    Sticker(
                        setId = 1,
                        width = 100,
                        height = 100,
                        emoji = "⭐",
                        format = StickerFormat.Webp,
                        thumbnail = null,
                        file = FileRef(ID.toInt(), size = 1_000),
                    ),
                needsRepainting = true,
            )
    }
}
