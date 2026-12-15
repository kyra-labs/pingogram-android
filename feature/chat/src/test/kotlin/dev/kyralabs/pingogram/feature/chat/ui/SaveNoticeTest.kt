package dev.kyralabs.pingogram.feature.chat.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The snackbar once files were saved to Downloads, as the folder chosen for them could or could not be reached. */
@RunWith(RobolectricTestRunner::class)
class SaveNoticeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun notice(effect: SelectionEffect) =
        context.selectionNotice(
            effect,
            context.resources,
            copyText = {},
            showsStorageRationale = false,
            requestStoragePermission = {},
        )

    @Test
    fun `files saved where they should go say Downloads`() {
        assertEquals("Saved to Downloads", notice(SelectionEffect.Saved(1)))
        assertEquals("3 files saved to Downloads", notice(SelectionEffect.Saved(3)))
    }

    @Test
    fun `a file that missed an unreachable folder says where it went`() {
        assertEquals(
            "Couldn't reach Holiday; saved to Download/Pingogram",
            notice(SelectionEffect.Saved(1, unreachableFolder = "Holiday")),
        )
    }

    @Test
    fun `several files that missed an unreachable folder say how many`() {
        assertEquals(
            "Couldn't reach Holiday; 3 files saved to Download/Pingogram",
            notice(SelectionEffect.Saved(3, unreachableFolder = "Holiday")),
        )
        assertEquals(
            "Couldn't reach Holiday; 2 of 3 files saved to Download/Pingogram",
            notice(SelectionEffect.Saved(2, of = 3, unreachableFolder = "Holiday")),
        )
    }
}
