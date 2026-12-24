package dev.kyralabs.pingogram.widget

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.usecase.OfferedChats
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.ui.ActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** When the widget's chat picker ([WidgetChatPickerContent]) asks for more chats. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetChatPickerContentTest {
    @get:Rule(order = 0)
    val activityRegistration = ActivityRegistration(ComponentActivity::class.java)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(WidgetChatPickerState())
    private var asked = 0

    private fun askedWith(state: WidgetChatPickerState): Int {
        this.state = state
        composeRule.waitForIdle()
        return asked
    }

    @Test
    fun `asks for the first page, and for the next after each page that shows no chat, but not in a search`() {
        composeRule.setContent {
            PingogramTheme { WidgetChatPickerContent(state, {}, {}, onLoadMore = { asked++ }) }
        }

        assertEquals(1, askedWith(WidgetChatPickerState()))
        assertEquals(2, askedWith(WidgetChatPickerState(load = OfferedChats.Load(pages = 1))))
        assertEquals(3, askedWith(WidgetChatPickerState(load = OfferedChats.Load(pages = 2))))
        assertEquals(3, askedWith(WidgetChatPickerState(load = OfferedChats.Load(isSearch = true))))
    }
}
