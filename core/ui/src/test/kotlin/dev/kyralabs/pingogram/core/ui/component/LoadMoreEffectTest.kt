package dev.kyralabs.pingogram.core.ui.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [LoadMoreEffect]: when a list that loads page by page asks for the next one. */
@RunWith(RobolectricTestRunner::class)
class LoadMoreEffectTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var listState: LazyListState
    private var items by mutableIntStateOf(MANY)
    private var pages by mutableIntStateOf(0)
    private var enabled by mutableStateOf(true)
    private var asked = 0

    @Before
    fun setUp() =
        composeRule.setContent {
            listState = rememberLazyListState()
            LoadMoreEffect(listState, enabled, pages) { asked++ }
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                items(items) { Box(Modifier.height(ROW)) }
            }
        }

    private fun scrollTo(index: Int) {
        composeRule.runOnIdle { runBlocking { listState.scrollToItem(index) } }
        composeRule.waitForIdle()
    }

    @Test
    fun `the end coming near asks, each time it does`() {
        composeRule.waitForIdle()
        assertEquals(0, asked)

        scrollTo(MANY - 1)
        assertEquals(1, asked)

        scrollTo(0)
        scrollTo(MANY - 1)
        assertEquals(2, asked)
    }

    @Test
    fun `a page that leaves the end near asks again, also one that added nothing to the list`() {
        items = FEW
        composeRule.waitForIdle()
        assertEquals(1, asked)

        items = FEW + 1
        composeRule.waitForIdle()
        assertEquals(2, asked)

        pages = 1
        composeRule.waitForIdle()
        assertEquals(3, asked)
    }

    @Test
    fun `a list that comes whole never asks`() {
        enabled = false
        scrollTo(MANY - 1)

        assertEquals(0, asked)
    }

    private companion object {
        const val FEW = 3
        const val MANY = 200
        val ROW = 72.dp
    }
}
