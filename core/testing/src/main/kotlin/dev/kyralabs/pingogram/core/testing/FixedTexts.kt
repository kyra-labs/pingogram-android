package dev.kyralabs.pingogram.core.testing

import android.content.res.Resources

/**
 * These resources with [texts] in place of the strings of these ids, to provide as `LocalResources` in a test of how
 * a screen lays out long texts. The test writes the texts itself, so neither a reworded string nor a corrected
 * translation breaks it.
 */
@Suppress("DEPRECATION") // The framework has no other way to answer for some strings and pass the rest on.
fun Resources.withTexts(texts: Map<Int, String>): Resources =
    object : Resources(assets, displayMetrics, configuration) {
        override fun getText(id: Int): CharSequence = texts[id] ?: super.getText(id)
    }
