package dev.kyralabs.pingogram.feature.chat.ui

import android.content.pm.ApplicationInfo
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.ui.photoedit.LocalPhotoEditResults
import dev.kyralabs.pingogram.core.ui.photoedit.LocalPhotoEditorLauncher
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachInputs
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachPreview
import dev.kyralabs.pingogram.feature.chat.ui.content.PreviewImages
import dev.kyralabs.pingogram.feature.chat.ui.preview.AttachPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Goldens of the attach preview's photos with "Edit" (`docs/adr/0054-photo-editor.md` §4): one edited, with its
 * "Edited" mark, one whose edit is being applied, one as picked; light, dark, AMOLED, high contrast, right to left,
 * 200% font and landscape. Beside a video and an item being prepared, which have none, in light and dark: the preview
 * of [AttachScreenshotTest]'s `previewMedia`, with "Edit". Inspection mode, so Coil shows solid colors for the images
 * ([PreviewImages]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class AttachPhotoEditScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @Test
    fun amoled() = capture(ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = capture(ScreenshotVariant.HighContrast)

    @Test
    @Config(qualifiers = "+ldrtl")
    fun rtl() {
        supportRtl()
        capture(ScreenshotVariant.Rtl)
    }

    @Test
    @Config(fontScale = 2f)
    fun fontScale200() = capture(ScreenshotVariant.Light, "fontScale200")

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun landscape() = capture(ScreenshotVariant.Light, "landscape")

    @Test
    fun mediaLight() = capture(ScreenshotVariant.Light, stateName = "previewMedia", preview = AttachPreviewData.media)

    @Test
    fun mediaDark() = capture(ScreenshotVariant.Dark, stateName = "previewMedia", preview = AttachPreviewData.media)

    @Test
    fun failedLight() = captureFailed(ScreenshotVariant.Light)

    @Test
    fun failedDark() = captureFailed(ScreenshotVariant.Dark)

    @Test
    fun failedAmoled() = captureFailed(ScreenshotVariant.Amoled)

    @Test
    fun failedHighContrast() = captureFailed(ScreenshotVariant.HighContrast)

    @Test
    @Config(qualifiers = "+ldrtl")
    fun failedRtl() {
        supportRtl()
        captureFailed(ScreenshotVariant.Rtl)
    }

    @Test
    @Config(fontScale = 2f)
    fun failedFontScale200() = captureFailed(ScreenshotVariant.Light, "fontScale200")

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun failedLandscape() = captureFailed(ScreenshotVariant.Light, "landscape")

    /** A photo's edit could not be applied: its mark, the line above the caption, and the send button off. */
    private fun captureFailed(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
    ) = capture(variant, name, stateName = "previewEditFailed", preview = AttachPreviewData.editFailed)

    /** The sheet is a window of its own, mirrored only where the app says it supports it, as Pingogram's does. */
    private fun supportRtl() {
        val info = RuntimeEnvironment.getApplication().applicationInfo
        info.flags = info.flags or ApplicationInfo.FLAG_SUPPORTS_RTL
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
        stateName: String = "previewEdited",
        preview: AttachPreview = AttachPreviewData.edited,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalPhotoEditorLauncher provides { _, _, _ -> },
                LocalPhotoEditResults provides SavedStateHandle(),
            ) {
                ScreenshotTheme(variant) {
                    PreviewImages {
                        ChatScreen(
                            state = ChatPreviewData.privateChat.copy(attachPreview = preview),
                            onEvent = {},
                            onBack = {},
                            attach = AttachInputs(),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, "$stateName.$name"))
    }
}
