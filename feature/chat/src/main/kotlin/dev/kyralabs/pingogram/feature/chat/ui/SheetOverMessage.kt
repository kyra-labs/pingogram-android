package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import dev.kyralabs.pingogram.core.ui.component.rememberSheetTop
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * The sheet of a message's actions over the list of messages: the [key] of the message's row there, null where it has
 * none, how far below the row's top edge it was pressed ([pressedAt], null for a screen reader or a button), and where
 * the sheet's [top] edge is in the window, null before it is laid out.
 */
@Immutable
internal class SheetOverMessage(
    val key: Any?,
    val pressedAt: Float?,
    val top: () -> Float?,
)

/**
 * Has the list under the sheet of [sheetState], the actions of message [messageId] of [items], keep that message in
 * view above it ([keepsMessageAboveSheet]) for as long as this shows; nothing without a [lift].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeepMessageAbove(
    sheetState: SheetState,
    messageId: Long,
    items: List<ChatItem>?,
    lift: MessageLiftState?,
) {
    if (lift == null) return
    val top = rememberSheetTop(sheetState)
    val key = items?.firstOrNull { it is ChatItem.Bubble && it.id == messageId }?.key
    val pressedAt = remember(lift, messageId) { lift.pressedAt(messageId) }
    DisposableEffect(lift, messageId) { onDispose { lift.forgetPress() } }
    DisposableEffect(lift, key, pressedAt, top) {
        val sheet = SheetOverMessage(key, pressedAt, top)
        lift.sheet = sheet
        onDispose { if (lift.sheet === sheet) lift.sheet = null }
    }
}

/**
 * Moves this [list] of messages up with the sheet of a message's actions ([MessageLiftState.sheet]), only as far as the
 * message needs to stand above it ([SpaceAboveSheet]), and back down with it. The list does not scroll: it moves in
 * the draw phase, so nothing counts as read and it comes to rest where it was. What changes at once meanwhile, such as
 * a message that gets longer or is deleted, moves it on the motion scheme's spatial spring.
 */
@Composable
internal fun Modifier.keepsMessageAboveSheet(
    lift: MessageLiftState,
    list: LazyListState,
): Modifier =
    this then
        KeepAboveSheetElement(
            lift = lift,
            list = list,
            gap = MaterialTheme.spacing.small,
            line = MaterialTheme.chatStyle.messageText.lineHeight,
            spring = MaterialTheme.motionScheme.defaultSpatialSpec(),
        )

private data class KeepAboveSheetElement(
    private val lift: MessageLiftState,
    private val list: LazyListState,
    private val gap: Dp,
    private val line: TextUnit,
    private val spring: FiniteAnimationSpec<Float>,
) : ModifierNodeElement<KeepAboveSheetNode>() {
    override fun create() = KeepAboveSheetNode(lift, list, gap, line, spring)

    override fun update(node: KeepAboveSheetNode) {
        node.lift = lift
        node.list = list
        node.gap = gap
        node.line = line
        node.spring = spring
    }
}

private class KeepAboveSheetNode(
    var lift: MessageLiftState,
    var list: LazyListState,
    var gap: Dp,
    var line: TextUnit,
    var spring: FiniteAnimationSpec<Float>,
) : Modifier.Node(),
    LayoutModifierNode {
    /** Where the message's row was when [offset] was last asked for, and the answer. */
    private var row: RowUnderSheet? = null
    private var shown = 0f

    /** How far the list still is from where it belongs, after something changed at once, and how fast it goes there. */
    private var left by mutableFloatStateOf(0f)
    private var speed = 0f
    private var settling: Job? = null

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            // A new block every time, so that the layer takes the list's new layout in the frame that laid it out.
            placeable.placeWithLayer(0, 0) { translationY = -offset() }
        }
    }

    override fun onDetach() {
        row = null
        shown = 0f
        left = 0f
        speed = 0f
    }

    private fun offset(): Float {
        val now = lift.sheet?.let { RowUnderSheet(it, list.layoutInfo) }
        val space =
            now
                ?.sheet
                ?.top
                ?.invoke()
                ?.let(::spaceAbove)
        val target = if (space == null) 0f else now.offsetIn(space)
        if (!isSame(row, now)) settleFrom(shown - target)
        row = now
        shown = (target + left).coerceIn(0f, space?.most ?: Float.MAX_VALUE)
        return shown
    }

    private fun isSame(
        before: RowUnderSheet?,
        now: RowUnderSheet?,
    ): Boolean = if (before == null || now == null) before === now else now.isWhereItWas(before)

    private fun spaceAbove(sheetTop: Float): SpaceAboveSheet {
        val coordinates = requireLayoutCoordinates()
        return with(requireDensity()) {
            SpaceAboveSheet(
                sheetTop = sheetTop - coordinates.positionInWindow().y,
                barsBottom = list.layoutInfo.afterContentPadding.toFloat(),
                listBottom = coordinates.size.height.toFloat(),
                gap = gap.toPx(),
                line = line.toPx(),
            )
        }
    }

    private fun settleFrom(distance: Float) {
        // Where nothing jumped, a movement under way goes on.
        if (distance == left) return
        settling?.cancel()
        left = distance
        settling =
            coroutineScope.launch {
                animate(distance, 0f, initialVelocity = speed, animationSpec = spring) { value, velocity ->
                    left = value
                    speed = velocity
                }
            }
    }
}

/**
 * Where [layout], a list that runs from the bottom up, has the row of the message under [sheet], without how far the
 * list moved for it ([keepsMessageAboveSheet]).
 */
private class RowUnderSheet(
    val sheet: SheetOverMessage,
    private val layout: LazyListLayoutInfo,
) {
    private val entry = layout.visibleItemsInfo.find { it.key == sheet.key }

    fun offsetIn(space: SpaceAboveSheet): Float {
        if (entry == null) return 0f
        val top = layout.topOf(entry).toFloat()
        val bottom = top + entry.size
        val shownTop = max(top, layout.afterContentPadding.toFloat())
        val shownBottom = min(bottom, (layout.viewportSize.height - layout.beforeContentPadding).toFloat())
        val pressed = sheet.pressedAt?.let { top + it } ?: ((shownTop + shownBottom) / 2)
        return space.offsetOf(top, bottom, pressed)
    }

    /**
     * Whether the row under the same sheet is as tall as it was and where it was in the list, [before]. That counts
     * from the list's lower end, so a closing keyboard, which moves that bit by bit, is no jump.
     */
    fun isWhereItWas(before: RowUnderSheet): Boolean =
        sheet === before.sheet && entry?.size == before.entry?.size && entry?.offset == before.entry?.offset
}
