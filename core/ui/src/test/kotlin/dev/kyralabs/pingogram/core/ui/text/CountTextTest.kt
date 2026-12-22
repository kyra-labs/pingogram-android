package dev.kyralabs.pingogram.core.ui.text

import android.content.res.Resources
import dev.kyralabs.pingogram.core.ui.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CountTextTest {
    private val resources: Resources = RuntimeEnvironment.getApplication().resources

    private fun text(count: Int) = resources.getCountString(R.string.list_separator, R.plurals.duration_hours, count)

    @Test
    fun `exactly one shows the string without the number`() {
        assertEquals(resources.getString(R.string.list_separator), text(1))
    }

    @Test
    fun `every other count, 0 and 21 too, shows the plural with its number`() {
        assertEquals(listOf("0 hours", "2 hours", "21 hours"), listOf(0, 2, 21).map(::text))
    }
}
