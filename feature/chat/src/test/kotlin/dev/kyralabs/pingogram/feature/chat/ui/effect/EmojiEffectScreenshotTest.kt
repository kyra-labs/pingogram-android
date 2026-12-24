package dev.kyralabs.pingogram.feature.chat.ui.effect

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatContent
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.NEWEST
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.WITH_EFFECT
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.emoji
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A big emoji's effect half-way, over the messages and below the bars (`docs/DESIGN_SYSTEM.md` §6 "Emoji effects"). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = COMPACT)
class EmojiEffectScreenshotTest(
    private val variant: ScreenshotVariant,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun effect() {
        val screen = EmojiEffectScreen(composeRule, variant, ::burst)
        screen.effects.answer = { WITH_EFFECT }
        val chat = ChatPreviewData.privateChat
        val messages = (chat.content as ChatContent.Content).items
        val emoji = emoji(NEWEST)
        screen.state =
            chat.copy(
                content =
                    chat.content.copy(items = (messages.take(BELOW) + emoji + messages.drop(BELOW)).toImmutableList()),
            )
        screen.show()

        screen.tap(NEWEST)
        screen.drawUntil { screen.haptics.isNotEmpty() }
        screen.draw(HALF_WAY)

        composeRule.onRoot().captureRoboImage(goldenPath(javaClass, "effect_${variant.goldenName}"))
    }

    /** Our own artwork: a sun for the emoji, and for its effect dots that fly apart, the largest to the right. */
    private fun burst(
        isEffect: Boolean,
        progress: Float,
        bitmap: Bitmap,
    ) {
        bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val center = bitmap.width / 2f
        if (!isEffect) {
            paint.color = COLORS.first().toArgb()
            canvas.drawCircle(center, center, center * SUN, paint)
            return
        }
        repeat(DOTS) { dot ->
            val angle = 2 * PI * dot / DOTS
            val distance = center * progress * REACH
            paint.color = COLORS[dot % COLORS.size].toArgb()
            canvas.drawCircle(
                center + distance * cos(angle).toFloat(),
                center + distance * sin(angle).toFloat(),
                center * (SMALLEST + GROWTH * (1 + cos(angle).toFloat())),
                paint,
            )
        }
    }

    companion object {
        /** How many messages are newer than the emoji. */
        private const val BELOW = 4
        private const val HALF_WAY = 18
        private const val SUN = 0.8f
        private const val DOTS = 12
        private const val REACH = 0.85f
        private const val SMALLEST = 0.05f
        private const val GROWTH = 0.04f
        private val COLORS = listOf(Color(0xFFFFB300), Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFF43A047))

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = listOf(ScreenshotVariant.Light, ScreenshotVariant.Dark, ScreenshotVariant.Rtl)
    }
}
