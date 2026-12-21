package dev.kyralabs.pingogram.buildlogic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IconSourcesTest {
    private fun vector(
        comment: String = "Material Symbols Rounded \"add\" (wght 400, GRAD 0, opsz 24, FILL 0)",
        size: String = "24dp",
        viewport: Int = 960,
        body: String = FILLED_PATH,
    ): String =
        """
        <?xml version="1.0" encoding="utf-8"?>
        <!-- $comment -->
        <vector xmlns:android="http://schemas.android.com/apk/res/android"
            android:width="$size"
            android:height="$size"
            android:viewportWidth="$viewport"
            android:viewportHeight="$viewport">
            $body
        </vector>
        """.trimIndent()

    private fun stroke(width: String) =
        """<path android:strokeColor="@android:color/white" android:strokeWidth="$width" """ +
            """android:pathData="M0 0L9 9" />"""

    @Test
    fun `a Rounded symbol at optical size 24 passes`() {
        assertEquals(emptyList<String>(), IconSources.violations(vector()))
    }

    @Test
    fun `a drawable from npm's optical-size-48 SVGs fails`() {
        val npm =
            vector(comment = "Material Symbols Rounded \"mic\", Apache License 2.0: npm @material-symbols/svg-400")

        assertEquals(1, IconSources.violations(npm).size)
        assertTrue("optical size 48" in IconSources.violations(npm).single())
    }

    @Test
    fun `a glyph taken from npm's variable fonts at optical size 24 passes`() {
        val font =
            vector(
                comment =
                    "Material Symbols Rounded \"alarm\" (wght 400, GRAD 0, opsz 24, FILL 1). Generated from the " +
                        "variable font's glyph at those axes (npm material-symbols 0.49.0)",
            )

        assertEquals(emptyList<String>(), IconSources.violations(font))
    }

    @Test
    fun `the generated drawables' comment, naming Material Symbols and its repository, passes`() {
        val generated =
            vector(
                comment =
                    "Material Symbols Rounded \"mic\" (wght 400, GRAD 0, opsz 24, FILL 0). Generated from the " +
                        "variable font's glyph (Material Symbols 2.975, google/material-design-icons)",
            )

        assertEquals(emptyList<String>(), IconSources.violations(generated))
    }

    @Test
    fun `a stroke of 80 on the 960 grid passes, a thinner or thicker one fails`() {
        assertEquals(emptyList<String>(), IconSources.violations(vector(body = stroke("80"))))
        assertEquals(1, IconSources.violations(vector(body = stroke("60"))).size)
        assertTrue("60" in IconSources.violations(vector(body = stroke("60"))).single())
        assertEquals(1, IconSources.violations(vector(body = stroke("100"))).size)
    }

    @Test
    fun `a stroke is measured on the 960 grid, through its groups' scale`() {
        assertEquals(emptyList<String>(), IconSources.violations(vector(viewport = 24, body = stroke("2"))))
        val mirrored = """<group android:scaleX="-1" android:pivotX="480">${stroke("80")}</group>"""
        val halved = """<group android:scaleX="0.5" android:scaleY="0.5">${stroke("160")}</group>"""
        val thin = """<group android:scaleX="0.5" android:scaleY="0.5">${stroke("80")}</group>"""

        assertEquals(emptyList<String>(), IconSources.violations(vector(body = mirrored)))
        assertEquals(emptyList<String>(), IconSources.violations(vector(body = halved)))
        assertEquals(1, IconSources.violations(vector(body = thin)).size)
    }

    @Test
    fun `artwork larger than an icon, and shapes, are not measured`() {
        val artwork = vector(size = "108dp", viewport = 108, body = stroke("1"))
        assertEquals(emptyList<String>(), IconSources.violations(artwork))
        val shape = """<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="oval" />"""
        assertEquals(emptyList<String>(), IconSources.violations(shape))
    }

    private companion object {
        const val FILLED_PATH =
            """<path android:fillColor="@android:color/white" android:pathData="M440-440H240v-80h200v80H520Z" />"""
    }
}
