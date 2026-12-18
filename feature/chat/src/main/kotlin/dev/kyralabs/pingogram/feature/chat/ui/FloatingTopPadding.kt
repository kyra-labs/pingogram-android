package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.IntState
import androidx.compose.runtime.Stable
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/**
 * [base] with [floating] pixels more at the top: room for what floats over the top of the messages (the stack of the
 * conversation's top bars), so the oldest message clears it. [floating] is read where the padding is, in layout, so a
 * bar growing in or shrinking away remeasures the list without composing it.
 */
@Stable
internal class FloatingTopPadding(
    private val base: PaddingValues,
    private val floating: IntState,
    private val density: Density,
) : PaddingValues {
    override fun calculateTopPadding(): Dp = base.calculateTopPadding() + with(density) { floating.intValue.toDp() }

    override fun calculateBottomPadding(): Dp = base.calculateBottomPadding()

    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = base.calculateLeftPadding(layoutDirection)

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
        base.calculateRightPadding(layoutDirection)
}

/**
 * This padding with [horizontal] more at each side and [bottom] more at the bottom, each side read when the padding is,
 * so a [FloatingTopPadding] stays read in layout.
 */
internal fun PaddingValues.inset(
    horizontal: Dp,
    bottom: Dp,
): PaddingValues {
    val base = this
    return object : PaddingValues {
        override fun calculateTopPadding(): Dp = base.calculateTopPadding()

        override fun calculateBottomPadding(): Dp = base.calculateBottomPadding() + bottom

        override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
            base.calculateLeftPadding(layoutDirection) + horizontal

        override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
            base.calculateRightPadding(layoutDirection) + horizontal
    }
}

/**
 * This padding with its top down to at least [floating] pixels, where the stack of the conversation's top bars ends:
 * its first bar keeps this padding's top above it, so the stack's height includes it. [floating] is read in layout, as
 * [FloatingTopPadding] reads it, so the media's way to and from the viewer follows a bar growing in or shrinking away.
 */
internal fun PaddingValues.belowFloating(
    floating: IntState,
    density: Density,
): PaddingValues {
    val base = this
    return object : PaddingValues {
        override fun calculateTopPadding(): Dp =
            maxOf(base.calculateTopPadding(), with(density) { floating.intValue.toDp() })

        override fun calculateBottomPadding(): Dp = base.calculateBottomPadding()

        override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
            base.calculateLeftPadding(layoutDirection)

        override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
            base.calculateRightPadding(layoutDirection)
    }
}
