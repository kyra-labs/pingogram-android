package dev.kyralabs.pingogram.core.ui.sticker

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
 * once the emoji is known.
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
                ImageBitmap(size, size)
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

    private companion object {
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
