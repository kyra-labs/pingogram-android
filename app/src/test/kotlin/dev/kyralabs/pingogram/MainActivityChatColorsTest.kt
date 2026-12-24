package dev.kyralabs.pingogram

import android.graphics.Color
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.ProfileFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.ui.ChatsScript
import dev.kyralabs.pingogram.ui.ChatsScript.ADA
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import dev.kyralabs.pingogram.ui.ChatsScript.GRACE_TITLE
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import dev.kyralabs.pingogram.feature.chat.R as ChatR
import dev.kyralabs.pingogram.feature.contacts.R as ContactsR
import dev.kyralabs.pingogram.feature.profile.R as ProfileR

/** [MainActivity] provides the chats' wallpapers: without them every chat would silently keep the app's colors. */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xhdpi")
class MainActivityChatColorsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready)
            .also(ChatsScript::install)
            .also {
                it.on(TdApi.GetUserFullInfo::class, TdResult.Success(ProfileFixtures.userFullInfo(bio = BIO)))
                it.on(TdApi.SearchChatMessages::class, TdResult.Success(TdApi.FoundChatMessages(0, emptyArray(), 0)))
                it.on(TdApi.GetUserProfilePhotos::class, TdResult.Success(TdApi.ChatPhotos(0, emptyArray())))
            }

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Test
    fun `a chat opens on its own wallpaper, not the account's`() {
        openAdasChat()

        assertFalse(shows(ACCOUNT))
        // Its dialogs take the colors too: the wallpaper's are warm, the app's are blue.
        composeRule.onNode(hasContentDescription(string(ChatR.string.chat_more_options))).performClick()
        composeRule.onNode(hasText(string(ChatR.string.chat_menu_delete))).performClick()
        composeRule.waitForIdle()
        assertWarm(pixels(composeRule.onNode(isDialog())))
    }

    @Test
    fun `the person's profile and the contact editor have their chat's colors`() {
        openAdasChat()

        openProfile()

        assertWarm(pixels(composeRule.onNode(isRoot())))
        composeRule.onNode(hasText(string(ProfileR.string.profile_add_contact))).performScrollTo().performClick()
        await(hasText(string(ContactsR.string.contacts_first_name)))
        composeRule.waitForIdle()
        assertWarm(pixels(composeRule.onNode(isRoot())))
    }

    @Test
    @Config(qualifiers = "w1600dp-h1000dp-mdpi")
    fun `the profile beside the conversation has its colors, the list the app's`() {
        openAdasChat()

        openProfile()

        assertWarm(pixels(composeRule.onNode(hasText(BIO))))
        assertFalse(isWarm(pixels(composeRule.onNode(row(GRACE_TITLE)))))
    }

    private fun openAdasChat() {
        await(row(ADA_TITLE))
        // Makes the repositories, as PingogramApplication does before TDLib starts, so they hear the updates.
        composeRule.activity.chatWallpapers.known(ADA)
        runBlocking {
            tdlib.emit(TdApiFixtures.myIdOption(ME))
            tdlib.emit(TdApi.UpdateDefaultBackground(false, fill(ACCOUNT)))
            tdlib.emit(TdApi.UpdateChatBackground(ADA, TdApi.ChatBackground(fill(OWN), 0)))
        }
        composeRule.onNode(row(ADA_TITLE)).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { shows(OWN) }
    }

    /** Through the conversation's title. */
    private fun openProfile() {
        val title =
            SemanticsMatcher("opens the profile") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == string(ChatR.string.chat_open_profile)
            }
        composeRule.onNode(title).performClick()
        await(hasText(BIO))
        composeRule.waitForIdle()
    }

    private fun row(title: String) = hasContentDescription(title, substring = true) and hasClickAction()

    private fun await(matcher: SemanticsMatcher) =
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    /** Most of [pixels] are of a warm scheme, as [OWN] gives; the app's is blue. */
    private fun isWarm(pixels: IntArray) = pixels.count { Color.red(it) > Color.blue(it) } > pixels.size / 2

    private fun assertWarm(pixels: IntArray) = assertTrue(isWarm(pixels))

    private fun shows(color: Int): Boolean = pixels(composeRule.onNode(isRoot())).any { it and RGB == color }

    private fun pixels(node: SemanticsNodeInteraction): IntArray {
        val image = node.captureToImage().asAndroidBitmap()
        return IntArray(image.width * image.height).also {
            image.getPixels(it, 0, image.width, 0, 0, image.width, image.height)
        }
    }

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    private fun fill(color: Int) =
        TdApi.Background(
            color.toLong(),
            false,
            false,
            "",
            null,
            TdApi.BackgroundTypeFill(TdApi.BackgroundFillSolid(color)),
        )

    private companion object {
        const val OWN = 0xB4744B
        const val ACCOUNT = 0x2156C4
        const val ME = 1L
        const val BIO = "Poet of the Analytical Engine"
        const val RGB = 0xFFFFFF
        const val TIMEOUT_MILLIS = 10_000L
    }
}
