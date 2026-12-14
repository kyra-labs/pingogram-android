package dev.kyralabs.pingogram.feature.calls.history

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.calls.ui.COMPACT
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Recent calls asks for its next page while the end of the list shows, again after each page that leaves it in view,
 * so short pages (TDLib may return fewer calls than asked) never leave the list stuck on one screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class RecentCallsPagingTest {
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

    private val events = mutableListOf<RecentCallsEvent>()
    private var content by mutableStateOf<RecentCallsContent>(RecentCallsContent.Loading)

    private val loadMores get() = events.count { it == RecentCallsEvent.LoadMore }

    @Test
    fun `asks for another page after a page that still fits the screen`() {
        show(page(rows = SHORT))
        assertEquals(1, loadMores)

        content = page(rows = SHORT, loadingMore = true)
        composeRule.waitForIdle()
        val beforeNextPage = loadMores
        content = page(rows = LONGER)
        composeRule.waitForIdle()

        assertTrue("No page asked for after the second one", loadMores > beforeNextPage)
    }

    @Test
    fun `asks for nothing once the last page is in`() {
        show(page(rows = SHORT, reachedEnd = true))

        assertEquals(0, loadMores)
    }

    @Test
    fun `does not ask again after a failed page`() {
        show(page(rows = SHORT, loadingMore = true))
        val beforeFailure = loadMores
        content = page(rows = SHORT, pageError = DomainError.Network)
        composeRule.waitForIdle()

        assertEquals(beforeFailure, loadMores)
    }

    private fun show(first: RecentCallsContent) {
        content = first
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                RecentCallsScreen(RecentCallsUiState(CallFilter.All, content), onEvent = { events += it }, onBack = {})
            }
        }
        composeRule.waitForIdle()
    }

    /** The first [rows] of the preview's calls, all of which fit a compact phone's screen. */
    private fun page(
        rows: Int,
        loadingMore: Boolean = false,
        pageError: DomainError? = null,
        reachedEnd: Boolean = false,
    ) = RecentCallsContent.Calls(previewRows.take(rows).toImmutableList(), loadingMore, pageError, reachedEnd)

    private companion object {
        val previewRows = (RecentCallsPreviewStates.calls.content as RecentCallsContent.Calls).items
        const val SHORT = 3
        const val LONGER = 6
    }
}
