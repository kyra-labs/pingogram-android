package dev.kyralabs.pingogram

import dev.kyralabs.pingogram.core.data.repository.TdlibAuthRepository
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.testing.FakeAppLockRepository
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakePasscodeRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.startup.SplashStateTrace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.time.TestTimeSource
import kotlin.time.TimeSource

/** The start from the shown account's sign-in hint (`docs/adr/0050-start-from-the-last-known-sign-in-state.md`). */
@OptIn(ExperimentalCoroutinesApi::class)
class MainActivityLoginHintViewModelTest {
    private val client = FakeTdlibClient()
    private val hint = MutableStateFlow<Boolean?>(null)
    private val trace = RecordingSplashStateTrace()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): MainActivityViewModel =
        MainActivityViewModel(
            TdlibAuthRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), TimeSource.Monotonic),
            MutableStateFlow(AppearanceSettings()),
            FakeAppLockRepository(),
            FakePasscodeRepository(),
            TestTimeSource(),
            lazyOf(FakeChatLockRepository(unlocked = true)),
            trace,
            hint,
        ).also { runCurrent() }

    /** The sections still open, and those ended, in order. */
    private class RecordingSplashStateTrace : SplashStateTrace {
        val open = mutableSetOf<String>()
        val ended = mutableListOf<String>()

        override fun begin(name: String) {
            open += name
        }

        override fun end(name: String) {
            if (open.remove(name)) ended += name
        }
    }

    private suspend fun TestScope.tdlib(state: TdApi.AuthorizationState) {
        client.emitAuthorizationState(state)
        runCurrent()
    }

    @Test
    fun `a signed-in hint shows the app at once, while the login stays unknown until TDLib answers`() =
        runTest {
            hint.value = true
            val viewModel = viewModel()

            assertEquals(MainActivityUiState.SignedIn, viewModel.uiState.value)
            assertFalse(viewModel.loginKnown.value)
            assertFalse(viewModel.keepSplashScreen())
            assertEquals(setOf("PG:loginAssumed", "PG:lockKnown", "PG:appearanceKnown"), trace.ended.toSet())
            assertEquals(setOf("PG:loginKnown"), trace.open)

            tdlib(TdApiFixtures.waitTdlibParameters())
            assertFalse(viewModel.loginKnown.value)

            tdlib(TdApiFixtures.ready())

            assertEquals(MainActivityUiState.SignedIn, viewModel.uiState.value)
            assertTrue(viewModel.loginKnown.value)
            assertEquals("PG:loginKnown", trace.ended.last())
            assertFalse("PG:loginHintWrong" in trace.ended)
        }

    @Test
    fun `a hint read after the view model was made still starts it signed in`() =
        runTest {
            val viewModel = viewModel()
            assertEquals(MainActivityUiState.Loading, viewModel.uiState.value)
            assertTrue("PG:loginAssumed" in trace.open)

            hint.value = true
            runCurrent()

            assertEquals(MainActivityUiState.SignedIn, viewModel.uiState.value)
            assertTrue("PG:loginAssumed" in trace.ended)
        }

    @Test
    fun `TDLib signed out corrects a signed-in hint, and the trace marks the wrong start`() =
        runTest {
            hint.value = true
            val viewModel = viewModel()

            tdlib(TdApiFixtures.waitPhoneNumber())

            assertEquals(MainActivityUiState.SignedOut, viewModel.uiState.value)
            assertTrue(viewModel.loginKnown.value)
            assertEquals(listOf("PG:loginHintWrong", "PG:loginKnown"), trace.ended.takeLast(2))
        }

    @Test
    fun `without a signed-in hint the start waits for TDLib, as before`() =
        runTest {
            hint.value = false
            val viewModel = viewModel()

            tdlib(TdApiFixtures.waitTdlibParameters())

            assertEquals(MainActivityUiState.Loading, viewModel.uiState.value)
            assertFalse(viewModel.loginKnown.value)
            assertTrue(viewModel.keepSplashScreen())

            tdlib(TdApiFixtures.ready())

            assertEquals(MainActivityUiState.SignedIn, viewModel.uiState.value)
            assertTrue(viewModel.loginKnown.value)
        }

    @Test
    fun `a hint read after TDLib answered changes nothing`() =
        runTest {
            val viewModel = viewModel()
            tdlib(TdApiFixtures.waitPhoneNumber())

            hint.value = true
            runCurrent()

            assertEquals(MainActivityUiState.SignedOut, viewModel.uiState.value)
            assertFalse("PG:loginHintWrong" in trace.ended)
        }

    @Test
    fun `logging out later is no wrong hint`() =
        runTest {
            hint.value = true
            viewModel()
            tdlib(TdApiFixtures.ready())

            tdlib(TdApiFixtures.loggingOut())

            assertFalse("PG:loginHintWrong" in trace.ended)
        }
}
