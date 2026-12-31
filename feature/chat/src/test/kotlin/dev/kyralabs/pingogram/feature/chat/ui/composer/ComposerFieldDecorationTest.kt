package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * [fieldDecorator]: the text spans the bar's field whichever way the layout runs, so a short message sits at the
 * start of it, and a one-line comment field centres its text in its 56 dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ComposerFieldDecorationTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var field = Rect.Zero
    private var text = Rect.Zero

    @Test
    fun `in the bar the field takes the whole width however short the message, left to right`() {
        setField(inBar = true, direction = LayoutDirection.Ltr, minHeight = BAR_HEIGHT, content = "Hi")

        assertEquals(FIELD_WIDTH.value * density(), field.width, 1f)
    }

    @Test
    fun `in the bar the field takes the whole width however short the message, right to left`() {
        setField(inBar = true, direction = LayoutDirection.Rtl, minHeight = BAR_HEIGHT, content = ARABIC)

        assertEquals(FIELD_WIDTH.value * density(), field.width, 1f)
    }

    @Test
    fun `in a comment field a single line sits at the vertical centre`() {
        setField(inBar = false, direction = LayoutDirection.Ltr, minHeight = COMMENT_HEIGHT)

        assertEquals(COMMENT_HEIGHT.value * density(), field.height, 1f)
        assertEquals(field.center.y, text.center.y, 1f)
    }

    private fun density() = composeRule.density.density

    private fun setField(
        inBar: Boolean,
        direction: LayoutDirection,
        minHeight: Dp,
        content: String = "Hi",
    ) {
        val composerText = ComposerText(FormattedText(content, persistentListOf()))
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.width(FIELD_WIDTH)) {
                        Field(composerText, inBar, minHeight)
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun Field(
        composerText: ComposerText,
        inBar: Boolean,
        minHeight: Dp,
    ) {
        val interactionSource = remember { MutableInteractionSource() }
        val decorator =
            fieldDecorator(
                text = composerText,
                lineLimits = LIMITS,
                scrollInBar = if (inBar) rememberScrollState() else null,
                outputTransformation = OutputTransformation {},
                interactionSource = interactionSource,
                colors = TextFieldDefaults.colors(),
                placeholder = "Message",
                hint = null,
                customEmoji = null,
            )
        BasicTextField(
            state = composerText.state,
            modifier =
                Modifier
                    .testTag(FIELD)
                    .heightIn(min = minHeight)
                    .onGloballyPositioned { field = it.boundsInRoot() },
            lineLimits = LIMITS,
            interactionSource = interactionSource,
            decorator =
                TextFieldDecorator { inner ->
                    decorator.Decoration {
                        Box(
                            Modifier.onGloballyPositioned { text = it.boundsInRoot() },
                            propagateMinConstraints = true,
                        ) { inner() }
                    }
                },
        )
    }

    private companion object {
        const val FIELD = "field"
        const val ARABIC = "\u0645\u0631\u062D\u0628\u0627"
        val LIMITS = TextFieldLineLimits.MultiLine(1, 6)
        val FIELD_WIDTH = 320.dp
        val BAR_HEIGHT = 48.dp
        val COMMENT_HEIGHT = 56.dp
    }
}
