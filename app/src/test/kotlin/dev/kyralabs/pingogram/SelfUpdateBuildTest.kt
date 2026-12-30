package dev.kyralabs.pingogram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Only a GitHub release's APKs update themselves (docs/RELEASE.md, "In-app updates"): not the build tested here. */
class SelfUpdateBuildTest {
    @Test
    fun `a debug build neither updates itself nor names a feed or the support address`() {
        assertFalse(BuildConfig.SELF_UPDATE)
        assertEquals("", BuildConfig.UPDATE_FEED)
        assertEquals("", BuildConfig.SUPPORT_URL)
    }
}
