package dev.kyralabs.pingogram.core.ui.text

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources

/**
 * A text for [count] things that leaves the number out for a single one ("Every hour", "Every 2 hours"): the string
 * [one] when [count] is exactly 1, else the plural [plural], whose only argument is [count]. The plural's own "one"
 * form has the number too, as some languages use it for 0 or 21 as well (`docs/TRANSLATING.md`).
 */
@Composable
@ReadOnlyComposable
fun countStringResource(
    @StringRes one: Int,
    @PluralsRes plural: Int,
    count: Int,
): String = LocalResources.current.getCountString(one, plural, count)

/** [countStringResource] outside composition. */
fun Resources.getCountString(
    @StringRes one: Int,
    @PluralsRes plural: Int,
    count: Int,
): String = if (count == 1) getString(one) else getQuantityString(plural, count, count)
