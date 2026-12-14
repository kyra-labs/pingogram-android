package dev.kyralabs.pingogram.feature.chat.ui.composer

import android.content.ClipDescription
import android.net.Uri
import android.os.Bundle
import android.view.inputmethod.InputContentInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Where content received on the composer goes ([receivedRoute], design choice A1), and the keyboard's grant on it
 * ([keyboardGrant]): only one PNG or WebP image the keyboard inserted may be a sticker sent at once; whatever is
 * pasted, and a keyboard's GIF, photo or several files, open in the attach preview.
 */
@RunWith(RobolectricTestRunner::class)
class KeyboardContentTest {
    private val one = ReceivedFiles(listOf("content://keyboard/1"), isMedia = true)

    @Test
    fun `a PNG or WebP the keyboard inserts may be a sticker`() {
        assertEquals(ReceivedRoute.Sticker, receivedRoute(one, listOf("image/png"), fromKeyboard = true))
        assertEquals(ReceivedRoute.Sticker, receivedRoute(one, listOf("image/webp"), fromKeyboard = true))
        assertEquals(ReceivedRoute.Sticker, receivedRoute(one, listOf("image/PNG"), fromKeyboard = true))
    }

    @Test
    fun `a pasted sticker opens the preview`() {
        assertEquals(ReceivedRoute.Preview, receivedRoute(one, listOf("image/png"), fromKeyboard = false))
        assertEquals(ReceivedRoute.Preview, receivedRoute(one, listOf("image/webp"), fromKeyboard = false))
    }

    @Test
    fun `a keyboard's GIF or photo opens the preview`() {
        assertEquals(ReceivedRoute.Preview, receivedRoute(one, listOf("image/gif"), fromKeyboard = true))
        assertEquals(ReceivedRoute.Preview, receivedRoute(one, listOf("image/jpeg"), fromKeyboard = true))
        assertEquals(ReceivedRoute.Preview, receivedRoute(one, listOf("video/mp4"), fromKeyboard = true))
        assertEquals(ReceivedRoute.Preview, receivedRoute(one, emptyList(), fromKeyboard = true))
    }

    @Test
    fun `several images from the keyboard open the preview`() {
        val two = ReceivedFiles(listOf("content://keyboard/1", "content://keyboard/2"), isMedia = true)

        assertEquals(ReceivedRoute.Preview, receivedRoute(two, listOf("image/png"), fromKeyboard = true))
    }

    @Test
    fun `the keyboard's grant comes from Compose's extras, and none without them`() {
        val info =
            InputContentInfo(Uri.parse("content://keyboard/1"), ClipDescription("sticker", arrayOf("image/png")))
        val extras = Bundle().apply { putParcelable("EXTRA_INPUT_CONTENT_INFO", info) }

        assertNotNull(keyboardGrant(extras)?.also { it.release() })
        assertNull(keyboardGrant(Bundle()))
        assertNull(keyboardGrant(null))
    }
}
