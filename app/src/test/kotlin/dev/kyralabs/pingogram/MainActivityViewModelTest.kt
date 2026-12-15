package dev.kyralabs.pingogram

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.data.repository.TdlibAuthRepository
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.PasscodeSettings
import dev.kyralabs.pingogram.core.domain.model.PasscodeType
import dev.kyralabs.pingogram.core.domain.model.SharedContent
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.repository.LockState
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.testing.FakeAppLockRepository
import dev.kyralabs.pingogram.core.testing.FakeAppearanceRepository
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.testing.FakePasscodeRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.navigation.ChatToOpen
import dev.kyralabs.pingogram.share.IncomingShare
import dev.kyralabs.pingogram.startup.FirstFrameSettings
import dev.kyralabs.pingogram.startup.SplashStateTrace
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource
import kotlin.time.TimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class MainActivityViewModelTest {
    private val client = FakeTdlibClient()
    private val timeSource = TestTimeSource()

    // The settings are read already unless a test says otherwise.
    private val appearance = FakeAppearanceRepository(initial = AppearanceSettings())
    private val appLock = FakeAppLockRepository()
    private val passcodes = FakePasscodeRepository()
    private val chatLock = FakeChatLockRepository(unlocked = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // Through the real TDLib repository on FakeTdlibClient, as the app wires it.
    private fun TestScope.viewModel(
        appearanceRepository: FakeAppearanceRepository = appearance,
        authRepository: TdlibAuthRepository =
            TdlibAuthRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), TimeSource.Monotonic),
        trace: SplashStateTrace = SplashStateTrace.None,
    ): MainActivityViewModel =
        MainActivityViewModel(
            authRepository,
            kept(appearanceRepository),
            appLock,
            passcodes,
            timeSource,
            lazyOf(chatLock),
            trace,
        ).also { runCurrent() }

    /** [appearanceRepository]'s settings as the app keeps them, read once per process ([FirstFrameSettings]). */
    private fun TestScope.kept(appearanceRepository: FakeAppearanceRepository): StateFlow<AppearanceSettings?> =
        appearanceRepository.appearance.stateIn(backgroundScope, SharingStarted.Eagerly, initialValue = null)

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

    private val MainActivityViewModel.state get() = uiState.value

    @Test
    fun `is loading while TDLib starts`() =
        runTest {
            val viewModel = viewModel()
            assertEquals(MainActivityUiState.Loading, viewModel.state)

            tdlib(TdApiFixtures.waitTdlibParameters())

            assertEquals(MainActivityUiState.Loading, viewModel.state)
        }

    @Test
    fun `knows the login only once TDLib answers`() =
        runTest {
            val viewModel = viewModel()
            tdlib(TdApiFixtures.waitTdlibParameters())
            assertFalse(viewModel.loginKnown.value)

            tdlib(TdApiFixtures.waitPhoneNumber())

            assertTrue(viewModel.loginKnown.value)
        }

    @Test
    fun `is signed in once TDLib is ready`() =
        runTest {
            val viewModel = viewModel()

            tdlib(TdApiFixtures.ready())

            assertEquals(MainActivityUiState.SignedIn, viewModel.state)
        }

    @Test
    fun `is signed out on every step but ready`() =
        runTest {
            val signedOutSteps =
                TdApiFixtures.allAuthorizationStates().filterNot {
                    it is TdApi.AuthorizationStateReady || it is TdApi.AuthorizationStateWaitTdlibParameters
                }
            signedOutSteps.forEach { step ->
                // A new view model starts from TDLib's current step.
                client.authState.value = checkNotNull(AuthState.from(step))

                assertEquals(MainActivityUiState.SignedOut, viewModel().state, "for ${AuthState.from(step)}")
            }
        }

    @Test
    fun `logging out signs out and stays signed out while TDLib starts over`() =
        runTest {
            client.authState.value = AuthState.Ready
            val viewModel = viewModel()

            viewModel.uiState.test {
                assertEquals(MainActivityUiState.SignedIn, awaitItem())

                tdlib(TdApiFixtures.loggingOut())
                assertEquals(MainActivityUiState.SignedOut, awaitItem())

                // Closed creates a new TDLib instance, which starts over from its parameters.
                tdlib(TdApiFixtures.closing())
                tdlib(TdApiFixtures.closed())
                tdlib(TdApiFixtures.waitTdlibParameters())
                tdlib(TdApiFixtures.waitPhoneNumber())
                expectNoEvents()
            }
        }

    @Test
    fun `a session that closes without logging out signs out`() =
        runTest {
            client.authState.value = AuthState.Ready
            val viewModel = viewModel()

            tdlib(TdApiFixtures.closed())

            assertEquals(MainActivityUiState.SignedOut, viewModel.state)
        }

    @Test
    fun `logging in again after a logout signs in`() =
        runTest {
            client.authState.value = AuthState.Ready
            val viewModel = viewModel()
            tdlib(TdApiFixtures.loggingOut())
            tdlib(TdApiFixtures.closed())
            tdlib(TdApiFixtures.waitPhoneNumber())
            tdlib(TdApiFixtures.waitCode())

            tdlib(TdApiFixtures.ready())

            assertEquals(MainActivityUiState.SignedIn, viewModel.state)
        }

    @Test
    fun `keeps the splash screen while loading, for at most 300 ms`() =
        runTest {
            val viewModel = viewModel()
            assertTrue(viewModel.keepSplashScreen())

            timeSource += 299.milliseconds
            assertTrue(viewModel.keepSplashScreen())

            timeSource += 1.milliseconds
            assertFalse(viewModel.keepSplashScreen())
        }

    @Test
    fun `releases the splash screen as soon as TDLib reports a step`() =
        runTest {
            val viewModel = viewModel()

            tdlib(TdApiFixtures.waitPhoneNumber())

            assertFalse(viewModel.keepSplashScreen())
        }

    @Test
    fun `knows the login from TDLib's current step without waiting for the login steps`() =
        runTest {
            // The login steps' dispatcher never gets to run, as Default busy with the start's other work.
            val busy = StandardTestDispatcher(TestCoroutineScheduler())
            val viewModel = viewModel(authRepository = TdlibAuthRepository(client, backgroundScope, busy, timeSource))
            assertTrue(viewModel.keepSplashScreen())

            // TDLib reported Ready; its update has not reached the login steps.
            client.authState.value = AuthState.Ready

            assertFalse(viewModel.keepSplashScreen())
            assertEquals(MainActivityUiState.SignedIn, viewModel.state)
        }

    @Test
    fun `stays signed in as the login steps catch up with TDLib's current step`() =
        runTest {
            val viewModel = viewModel()
            client.authState.value = AuthState.Ready
            assertFalse(viewModel.keepSplashScreen())

            viewModel.uiState.test {
                assertEquals(MainActivityUiState.SignedIn, awaitItem())
                // The steps TDLib reported before Ready, then Ready itself, arrive late.
                client.emit(TdApi.UpdateAuthorizationState(TdApiFixtures.waitTdlibParameters()))
                client.emit(TdApi.UpdateAuthorizationState(TdApiFixtures.ready()))
                runCurrent()
                expectNoEvents()
            }
        }

    @Test
    fun `traces when each state the splash screen waits for becomes known`() =
        runTest {
            val trace = RecordingSplashStateTrace()
            val unread = FakeAppearanceRepository()
            appLock.setState(LockState.Unknown)
            viewModel(unread, trace = trace)
            assertEquals(setOf("PG:loginKnown", "PG:appearanceKnown", "PG:lockKnown"), trace.open)

            appLock.setState(LockState.Unlocked)
            runCurrent()
            tdlib(TdApiFixtures.ready())
            unread.save(AppearanceSettings())
            runCurrent()

            // With no sign-in hint, which the view model has at once here, nothing is assumed.
            assertEquals(
                listOf("PG:loginAssumed", "PG:lockKnown", "PG:loginKnown", "PG:appearanceKnown"),
                trace.ended,
            )
            assertEquals(emptySet<String>(), trace.open)
        }

    @Test
    fun `has no appearance until the settings are read`() =
        runTest {
            val unread = FakeAppearanceRepository()

            assertNull(viewModel(unread).appearance.value)
        }

    @Test
    fun `follows the appearance settings`() =
        runTest {
            val viewModel = viewModel()
            assertEquals(AppearanceSettings(), viewModel.appearance.value)

            appearance.save(AppearanceSettings(themeMode = ThemeMode.Dark, amoled = true))
            runCurrent()

            assertEquals(AppearanceSettings(themeMode = ThemeMode.Dark, amoled = true), viewModel.appearance.value)
        }

    @Test
    fun `a view model made after the settings were read has them at once`() =
        runTest {
            val read = kept(appearance)
            runCurrent()

            val viewModel =
                MainActivityViewModel(
                    TdlibAuthRepository(
                        client,
                        backgroundScope,
                        StandardTestDispatcher(testScheduler),
                        TimeSource.Monotonic,
                    ),
                    read,
                    appLock,
                    passcodes,
                    timeSource,
                    lazyOf(chatLock),
                )

            // Nothing ran since: the activity's first composition finds them (main.awaitSettings).
            assertEquals(AppearanceSettings(), viewModel.appearance.value)
        }

    @Test
    fun `keeps the splash screen until the settings are read, for at most 300 ms`() =
        runTest {
            client.authState.value = AuthState.Ready
            val unread = FakeAppearanceRepository()
            val viewModel = viewModel(unread)
            assertTrue(viewModel.keepSplashScreen())

            timeSource += 299.milliseconds
            assertTrue(viewModel.keepSplashScreen())

            timeSource += 1.milliseconds
            assertFalse(viewModel.keepSplashScreen())
        }

    @Test
    fun `releases the splash screen once both the login step and the settings are known`() =
        runTest {
            val unread = FakeAppearanceRepository()
            val viewModel = viewModel(unread)

            tdlib(TdApiFixtures.waitPhoneNumber())
            assertTrue(viewModel.keepSplashScreen())

            unread.save(AppearanceSettings(themeMode = ThemeMode.Light))
            runCurrent()
            assertFalse(viewModel.keepSplashScreen())
        }

    @Test
    fun `a new view model after process death starts from TDLib's current step`() =
        runTest {
            client.authState.value = AuthState.Ready

            val viewModel = viewModel()

            assertEquals(MainActivityUiState.SignedIn, viewModel.state)
            assertFalse(viewModel.keepSplashScreen())
        }

    @Test
    fun `knows a step TDLib already reported as it is made, before the splash screen asks`() =
        runTest {
            client.authState.value = AuthState.Ready
            val trace = RecordingSplashStateTrace()

            val viewModel =
                MainActivityViewModel(
                    TdlibAuthRepository(
                        client,
                        backgroundScope,
                        StandardTestDispatcher(testScheduler),
                        TimeSource.Monotonic,
                    ),
                    kept(appearance),
                    appLock,
                    passcodes,
                    timeSource,
                    lazyOf(chatLock),
                    trace,
                )

            // Nothing ran since: a warm start's first composition shows the app, not progress.
            assertEquals(MainActivityUiState.SignedIn, viewModel.state)
            assertTrue("PG:loginKnown" in trace.ended)
        }

    @Test
    fun `a chat to open waits until it is opened, and a newer one replaces it`() =
        runTest {
            val viewModel = viewModel()
            assertEquals(null, viewModel.chatToOpen.value)

            viewModel.openChat(100)
            viewModel.openChat(200, messageId = 7)
            assertEquals(ChatToOpen(200, messageId = 7), viewModel.chatToOpen.value)

            viewModel.onChatOpened()
            assertEquals(null, viewModel.chatToOpen.value)
        }

    @Test
    fun `a page to open waits until it is opened`() =
        runTest {
            val viewModel = viewModel()
            assertNull(viewModel.pageToOpen.value)

            viewModel.setPageToOpen(PageToOpen.LockedChats)
            assertEquals(PageToOpen.LockedChats, viewModel.pageToOpen.value)

            viewModel.setPageToOpen(null)
            assertNull(viewModel.pageToOpen.value)
        }

    @Test
    fun `leaving the app and coming back reaches the locked chats too`() =
        runTest {
            val viewModel = viewModel()

            viewModel.onAppHidden()
            viewModel.onAppShown()

            assertEquals(1, chatLock.hiddenCount)
            assertFalse(chatLock.unlocked.value)
        }

    @Test
    fun `a share waits until it is opened, and a newer one replaces it`() =
        runTest {
            val viewModel = viewModel()
            val first = IncomingShare(SharedContent(FormattedText("Hi", persistentListOf())))
            val second = IncomingShare(SharedContent(FormattedText("Look", persistentListOf())), chatId = 100)
            assertEquals(null, viewModel.shareToOpen.value)

            viewModel.openShare(first)
            viewModel.openShare(second)
            assertEquals(second, viewModel.shareToOpen.value)

            viewModel.onShareOpened()
            assertEquals(null, viewModel.shareToOpen.value)
        }

    @Test
    fun `keeps the splash screen until the lock is known, for at most 300 ms`() =
        runTest {
            client.authState.value = AuthState.Ready
            appLock.setState(LockState.Unknown)
            val viewModel = viewModel()
            assertTrue(viewModel.keepSplashScreen())

            appLock.setState(LockState.Locked)
            assertEquals(LockState.Locked, viewModel.lock.value)
            assertFalse(viewModel.keepSplashScreen())
        }

    @Test
    fun `tells the lock when the app leaves the screen and comes back`() =
        runTest {
            val viewModel = viewModel()

            viewModel.onAppHidden()
            viewModel.onAppShown()

            assertEquals(1, appLock.hiddenCount)
            assertEquals(1, appLock.shownCount)
        }

    @Test
    fun `asks for the locked chats only once the app leaves the screen, not while it starts`() =
        runTest {
            var asked = 0
            val viewModel =
                MainActivityViewModel(
                    TdlibAuthRepository(
                        client,
                        backgroundScope,
                        StandardTestDispatcher(testScheduler),
                        TimeSource.Monotonic,
                    ),
                    kept(appearance),
                    appLock,
                    passcodes,
                    timeSource,
                    lazy {
                        asked++
                        chatLock
                    },
                ).also { runCurrent() }

            // docs/audit/performance-review-2026-11.md, W2: they are the shown account's, which the registry names.
            assertEquals(0, asked)
            viewModel.onAppHidden()
            viewModel.onAppShown()
            assertEquals(1, asked)
        }

    @Test
    fun `hides the content from recent apps only with a passcode and the setting on`() =
        runTest {
            val viewModel = viewModel()
            assertFalse(viewModel.hideContent.value)

            passcodes.setPasscode("1234", PasscodeType.Pin)
            runCurrent()
            assertTrue(viewModel.hideContent.value)

            passcodes.setHideContent(false)
            runCurrent()
            assertFalse(viewModel.hideContent.value)
        }

    @Test
    fun `shows the content in recent apps without a passcode, whatever the setting`() =
        runTest {
            val withoutPasscode = FakePasscodeRepository(PasscodeSettings(hideContent = true))

            val viewModel =
                MainActivityViewModel(
                    TdlibAuthRepository(
                        client,
                        backgroundScope,
                        StandardTestDispatcher(testScheduler),
                        TimeSource.Monotonic,
                    ),
                    kept(appearance),
                    appLock,
                    withoutPasscode,
                    timeSource,
                    lazyOf(chatLock),
                ).also { runCurrent() }

            assertFalse(viewModel.hideContent.value)
        }
}
