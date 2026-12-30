package dev.kyralabs.pingogram.feature.profile.ui

import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.createBitmap
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.CustomEmoji
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.model.StickerFormat
import dev.kyralabs.pingogram.core.ui.sticker.CustomEmojiRenderer
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of a profile header with a background emoji (`docs/DESIGN_SYSTEM.md` §13.12, owner decision 2026-12-19): the
 * pattern beside the avatar in the ink of the header's hue, clear of the name, the status and the pills, in light,
 * dark, AMOLED, high contrast, at 200% font and in landscape. The emoji is test artwork, not a Telegram one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ProfileHeaderPatternScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @Test
    fun amoled() = capture(ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = capture(ScreenshotVariant.HighContrast)

    @Test
    @Config(fontScale = 2f)
    fun fontScale200() = capture(ScreenshotVariant.Light, "fontScale200")

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun landscape() = capture(ScreenshotVariant.Dark, "landscape")

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
    ) {
        val content = ProfilePreviewData.content
        val state =
            content.copy(
                header = content.header.copy(profileColor = PROFILE_COLOR, backgroundEmojiId = PATTERN_EMOJI),
            )
        val renderer = patternRenderer()
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalCustomEmoji provides renderer) {
                    ProfileScreen(
                        gridState = rememberLazyGridState(),
                        state = state,
                        media = ProfilePreviewData.media,
                        onEvent = {},
                        onMediaEvent = {},
                        onBack = {},
                        mediaActions = SharedMediaActions({ _, _ -> }, { _, _ -> }, {}),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(
            "src/test/snapshots/dev.kyralabs.pingogram.feature.profile.ui.ProfileHeaderPatternScreenshotTest.$name.png",
        )
    }

    private companion object {
        /** A blue profile color (the theme's sixth sender hue). */
        const val PROFILE_COLOR = 5
    }
}

/** The background emoji of a header in tests, which [patternRenderer] draws. */
internal const val PATTERN_EMOJI = 42L

/** Draws [PATTERN_EMOJI] as a four-leaf shape. */
internal fun patternRenderer(): CustomEmojiRenderer =
    CustomEmojiRenderer(stickers = null, stills = { _, size -> picture(size) }).apply {
        emoji = persistentMapOf(PATTERN_EMOJI to clover)
    }

/** A four-leaf shape in black, which the pattern repaints in the header's ink. */
private fun picture(size: Int): ImageBitmap {
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BLACK }
    val half = size / 2f
    val leaf = half * LEAF
    canvas.drawCircle(half, half - leaf, leaf, paint)
    canvas.drawCircle(half, half + leaf, leaf, paint)
    canvas.drawCircle(half - leaf, half, leaf, paint)
    canvas.drawCircle(half + leaf, half, leaf, paint)
    return bitmap.asImageBitmap()
}

private val clover =
    CustomEmoji(
        id = PATTERN_EMOJI,
        sticker =
            Sticker(
                setId = 1,
                width = 100,
                height = 100,
                emoji = "🍀",
                format = StickerFormat.Webp,
                thumbnail = null,
                file = FileRef(PATTERN_EMOJI.toInt(), size = 1_000),
            ),
        needsRepainting = true,
    )

private const val LEAF = 0.5f

// Test artwork, not a theme color.
private const val BLACK = 0xFF000000.toInt()
