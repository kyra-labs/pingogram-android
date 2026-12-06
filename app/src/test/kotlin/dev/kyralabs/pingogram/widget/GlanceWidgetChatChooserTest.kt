package dev.kyralabs.pingogram.widget

import android.app.Application
import android.content.Context
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.coroutines.ContinuationInterceptor

/** Keeping a picked chat in a Conversation widget ([GlanceWidgetChatChooser]) runs off the caller's thread. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class GlanceWidgetChatChooserTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `keeps the chat on its own dispatcher, not the caller's`() =
        runTest {
            val io = StandardTestDispatcher(testScheduler, name = "io")
            var ranOn: ContinuationInterceptor? = null
            val chooser =
                GlanceWidgetChatChooser(context, io) { _, _, _, _ ->
                    ranOn = currentCoroutineContext()[ContinuationInterceptor]
                    true
                }

            chooser.choose(appWidgetId = 7, slot = 1, chatId = 42)

            assertSame(io, ranOn)
        }

    @Test
    fun `passes the widget, account and chat on, and answers what the setup answered`() =
        runTest {
            val asked = mutableListOf<Triple<Int, Int, Long>>()
            val chooser =
                GlanceWidgetChatChooser(context, StandardTestDispatcher(testScheduler)) { given, widget, slot, chat ->
                    assertSame(context, given)
                    asked += Triple(widget, slot, chat)
                    widget == 7
                }

            assertEquals(true, chooser.choose(appWidgetId = 7, slot = 1, chatId = 42))
            assertEquals(false, chooser.choose(appWidgetId = 8, slot = 0, chatId = 5))
            assertEquals(listOf(Triple(7, 1, 42L), Triple(8, 0, 5L)), asked)
        }
}
