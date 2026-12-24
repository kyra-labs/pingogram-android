package dev.kyralabs.pingogram.core.ui.wallpaper

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.domain.model.ChatWallpaperOverride
import dev.kyralabs.pingogram.core.domain.model.Contrast
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.domain.model.WallpaperImage
import dev.kyralabs.pingogram.core.testing.FakeWallpaperRepository
import dev.kyralabs.pingogram.core.testing.FakeWallpaperSeedRepository
import dev.kyralabs.pingogram.core.ui.component.RecompositionCounter
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.contentColorScheme
import dev.kyralabs.pingogram.core.ui.theme.fillSeed
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** A chat's page in its conversation's colors: from the first frame, a photo's once found, and nothing without one. */
@RunWith(RobolectricTestRunner::class)
class ChatColorsThemeTest {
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

    private val repository = FakeWallpaperRepository()
    private val seeds = FakeWallpaperSeedRepository()
    private val myUserId = MutableStateFlow<Long?>(ME)

    /** Every primary the page was composed with, in order. */
    private val primaries = mutableListOf<Color>()

    private fun setContent(content: @Composable () -> Unit) =
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                CompositionLocalProvider(
                    LocalChatWallpapers provides ChatWallpapers({ repository }, seeds) { myUserId },
                    content = content,
                )
            }
        }

    @Composable
    private fun Page() {
        primaries += MaterialTheme.colorScheme.primary
    }

    private fun primaryOf(seed: Int) = contentColorScheme(Color(seed), dark = false, Contrast.Standard).primary

    @Test
    fun `a page opened from the conversation has its chat's own colors in its first frame, not the account's`() {
        repository.announce(light = ACCOUNT, dark = ACCOUNT)
        repository.setChat(CHAT, ChatWallpaperOverride(OWN, darkThemeDimming = 0))
        var conversation: Color? = null
        var pageShown by mutableStateOf(false)
        setContent {
            ChatColorsTheme(CHAT) { conversation = MaterialTheme.colorScheme.primary }
            if (pageShown) ChatColorsTheme(CHAT) { Page() }
        }
        val own = primaryOf(fillSeed(listOf(OWN_COLOR)))
        composeRule.waitUntil { conversation == own }

        pageShown = true
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        composeRule.waitForIdle()

        assertEquals(setOf(own), primaries.toSet())
    }

    @Test
    fun `a person's page has the private chat's colors in its first frame, and one's own the app's`() {
        repository.announce(light = ACCOUNT, dark = ACCOUNT)
        repository.setChat(CHAT, ChatWallpaperOverride(OWN, darkThemeDimming = 0))
        repository.setChat(ME, ChatWallpaperOverride(OWN, darkThemeDimming = 0))
        var app: Color? = null
        var conversation: Color? = null
        val mine = mutableListOf<Color>()
        var pagesShown by mutableStateOf(false)
        setContent {
            app = MaterialTheme.colorScheme.primary
            ChatColorsTheme(CHAT) { conversation = MaterialTheme.colorScheme.primary }
            if (pagesShown) {
                PersonColorsTheme(CHAT) { Page() }
                PersonColorsTheme(ME) { mine += MaterialTheme.colorScheme.primary }
            }
        }
        val own = primaryOf(fillSeed(listOf(OWN_COLOR)))
        composeRule.waitUntil { conversation == own }

        pagesShown = true
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        composeRule.waitForIdle()

        assertEquals(setOf(own), primaries.toSet())
        assertEquals(setOf(app), mine.toSet())
    }

    @Test
    fun `a person's page keeps its state as the app learns whose it is`() {
        repository.setChat(CHAT, ChatWallpaperOverride(OWN, darkThemeDimming = 0))
        myUserId.value = null
        var starts = 0
        setContent {
            PersonColorsTheme(CHAT) {
                remember { starts++ }
                Page()
            }
        }
        composeRule.waitForIdle()

        myUserId.value = ME

        composeRule.waitUntil { primaries.last() == primaryOf(fillSeed(listOf(OWN_COLOR))) }
        assertEquals(1, starts)
    }

    @Test
    fun `a photo's seed is found and kept once the page's way in has ended`() {
        repository.setChat(CHAT, ChatWallpaperOverride(PHOTO, darkThemeDimming = 0))
        // A destination's entry is resumed once its transition ends.
        val entry = Entry()
        composeRule.runOnUiThread { entry.lifecycle.currentState = Lifecycle.State.STARTED }
        var loads = 0
        val pixels =
            WallpaperSeedPixels {
                loads++
                IntArray(PIXELS) { OWN_COLOR }
            }
        setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides entry) {
                ChatColorsTheme(rememberConversationWallpaper(CHAT), pixels = pixels) { Page() }
            }
        }
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        composeRule.waitForIdle()
        assertEquals(0, loads)

        composeRule.runOnUiThread { entry.lifecycle.currentState = Lifecycle.State.RESUMED }

        composeRule.waitUntil { seeds.seeds.value.isNotEmpty() }
        val found = primaryOf(seeds.seeds.value.getValue(PHOTO.id))
        composeRule.waitUntil { primaries.last() == found }
        assertEquals(1, loads)
    }

    @Test
    fun `without a wallpaper the page keeps the app's colors, and nothing composes again`() {
        repository.announce(light = null, dark = null)
        var app: Color? = null
        // Before the content is set, so it knows everything that composed once and counts the second time.
        val counter = RecompositionCounter().apply { start() }
        setContent {
            app = MaterialTheme.colorScheme.primary
            ChatColorsTheme(CHAT) { Page() }
        }
        composeRule.waitForIdle()
        counter.reset()

        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        composeRule.waitForIdle()

        assertEquals(emptyList<String>(), counter.recomposedOwn)
        assertEquals(listOf(app), primaries)
    }

    private class Entry : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    private companion object {
        const val CHAT = 7L
        const val ME = 8L
        const val OWN_COLOR = 0xFFB4744B.toInt()
        const val PIXELS = 64
        const val SETTLED_MILLIS = 2_000L
        val ACCOUNT = Wallpaper.Fill(1, persistentListOf(0x2156C4))
        val OWN = Wallpaper.Fill(2, persistentListOf(0xB4744B))
        val PHOTO = Wallpaper.Photo(3, WallpaperImage(FileRef(30, 0)), isBlurred = false)
    }
}
