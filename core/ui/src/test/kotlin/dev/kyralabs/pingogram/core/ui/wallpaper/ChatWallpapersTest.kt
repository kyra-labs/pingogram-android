package dev.kyralabs.pingogram.core.ui.wallpaper

import dev.kyralabs.pingogram.core.domain.model.AccountWallpapers
import dev.kyralabs.pingogram.core.domain.model.ChatWallpaperOverride
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.domain.model.WallpaperImage
import dev.kyralabs.pingogram.core.testing.FakeWallpaperRepository
import dev.kyralabs.pingogram.core.testing.FakeWallpaperSeedRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** A chat's wallpaper, at once and later: the account's for each theme, the chat's own over it, the colors' seed. */
class ChatWallpapersTest {
    private var repository = FakeWallpaperRepository(AccountWallpapers(light = LIGHT, dark = DARK))
    private val seeds = FakeWallpaperSeedRepository()
    private val wallpapers = ChatWallpapers({ repository }, seeds) { MutableStateFlow(null) }

    /** The chat's wallpaper as known at once, which is also what the flow says first. */
    private suspend fun now(): ConversationWallpaper =
        wallpapers.known(CHAT).also { assertEquals(it, wallpapers.wallpaper(CHAT).first()) }

    @Test
    fun `shows the account's wallpaper for the theme, with the dimming kept on the device`() =
        runTest {
            val shown = now().copy(accountDimming = 45)

            assertEquals(LIGHT to 45, shown.of(dark = false))
            assertEquals(DARK to 45, shown.of(dark = true))
        }

    @Test
    fun `a chat's own wallpaper wins in both themes, with its dimming, known at once, until it is removed`() =
        runTest {
            repository.setChat(CHAT, ChatWallpaperOverride(OWN, darkThemeDimming = 50))
            assertEquals(OWN to 50, now().of(dark = false))
            assertEquals(OWN to 50, now().of(dark = true))

            repository.setChat(CHAT, null)
            assertEquals(LIGHT, now().of(dark = false).first)
        }

    @Test
    fun `a photo's colors come from its kept seed, found and kept once`() =
        runTest {
            repository.setChat(CHAT, ChatWallpaperOverride(OWN, darkThemeDimming = 50))
            assertNull(now().forTheme(dark = false).seed)

            wallpapers.keepSeed(OWN.id, SEED)

            assertEquals(SEED, now().forTheme(dark = false).seed)
            assertEquals(mapOf(OWN.id to SEED), seeds.seeds.value)
        }

    @Test
    fun `a fill's colors come from its own colors, a pattern keeps the app's`() =
        runTest {
            assertEquals(0xFFFFFFFF.toInt(), now().forTheme(dark = false).seed)

            repository.setChat(CHAT, ChatWallpaperOverride(PATTERN, darkThemeDimming = 0))
            assertNull(now().forTheme(dark = false).seed)
        }

    @Test
    fun `another chat's wallpaper changes nothing here`() =
        runTest {
            repository.setChat(CHAT + 1, ChatWallpaperOverride(OWN, darkThemeDimming = 50))

            assertEquals(LIGHT, now().of(dark = false).first)
        }

    @Test
    fun `another account's wallpapers show once it is the one in use`() =
        runTest {
            repository = FakeWallpaperRepository(AccountWallpapers(light = DARK))

            assertEquals(DARK, now().of(dark = false).first)
        }

    private fun ConversationWallpaper.of(dark: Boolean): Pair<Wallpaper?, Int> =
        forTheme(dark).let { it.wallpaper to it.darkThemeDimming }

    private companion object {
        const val CHAT = 7L
        const val SEED = 0xFFB4744B.toInt()
        val LIGHT = Wallpaper.Fill(1, persistentListOf(0xFFFFFF))
        val DARK = Wallpaper.Fill(2, persistentListOf(0x000000))
        val OWN = Wallpaper.Photo(3, WallpaperImage(FileRef(30, 0)), isBlurred = false)
        val PATTERN = Wallpaper.Pattern(4, WallpaperImage(FileRef(40, 0), isVector = true), 50, false)
    }
}
