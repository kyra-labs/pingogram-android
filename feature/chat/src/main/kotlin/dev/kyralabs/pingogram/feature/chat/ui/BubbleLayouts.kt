package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.ui.translation.BubbleFrame
import dev.kyralabs.pingogram.feature.chat.ui.translation.BubbleMotion
import dev.kyralabs.pingogram.feature.chat.ui.translation.LeavingLabelLayoutId
import dev.kyralabs.pingogram.feature.chat.ui.translation.LeavingMetaLayoutId
import dev.kyralabs.pingogram.feature.chat.ui.translation.ShownBubble
import dev.kyralabs.pingogram.feature.chat.ui.translation.ShownMeta
import dev.kyralabs.pingogram.feature.chat.ui.translation.TextWindow
import kotlin.math.ceil
import kotlin.math.max

// The frames of a text bubble and of a media bubble as one custom layout each (`docs/PERFORMANCE.md` §4): every piece
// is measured once, in one pass, with no nested rows, columns or boxes and no intrinsic measurements (but for the reply
// quote's own width while a change moves the bubble's).

/**
 * The slots of a text bubble's layout ([rememberTextBubbleMeasurePolicy]), in the order of its `contents`: what goes
 * above the text (the header and padded content), the text, the link preview and the meta.
 */
internal object TextBubbleSlots {
    const val ABOVE = 0
    const val TEXT = 1
    const val PREVIEW = 2
    const val META = 3
}

/**
 * The slots of a media bubble's layout ([rememberMediaBubbleMeasurePolicy]), in the order of its `contents`: the
 * header, the media, the meta on its pill over the media, then the caption's text, link preview and meta.
 */
internal object MediaBubbleSlots {
    const val HEADER = 0
    const val MEDIA = 1
    const val OVERLAY_META = 2
    const val TEXT = 3
    const val PREVIEW = 4
    const val META = 5
}

/** Layout id on [ReplyQuoteBlock] so bubble layouts size it to the bubble's inner width without widening it. */
internal object ReplyQuoteLayoutId

/** The spacing of a bubble's layout, from the theme's spacing tokens. */
internal class BubbleSpacing(
    /** Between the content and the bubble's sides. */
    val horizontal: Dp,
    /** Between the content and the bubble's top and bottom; also around an overlay meta's pill. */
    val vertical: Dp,
    /** Between the pieces stacked in the bubble. */
    val gap: Dp,
    /** Between the text's last line and the meta that follows it. */
    val metaGap: Dp,
)

/** The bubble's spacing: `spacing.medium` at the sides, `spacing.small` at the top and bottom, `extraSmall` between. */
@Composable
internal fun rememberBubbleSpacing(): BubbleSpacing {
    val spacing = MaterialTheme.spacing
    return remember(spacing) {
        BubbleSpacing(
            horizontal = spacing.medium,
            vertical = spacing.small,
            gap = spacing.extraSmall,
            metaGap = spacing.small,
        )
    }
}

/**
 * The measure policy of a text bubble (padded content and text), its slots in [TextBubbleSlots] order: inside the
 * bubble's padding, from the top start, what goes above the text, then the text with the meta after its last line where
 * there is room for it ([textLayout]), else on a line of its own at the text's end; with a link preview, the text, the
 * preview and the meta each on its own line, the meta at the end. Each piece `gap` apart. While [shown] changes to or
 * from a translation or a summary, it is on its way from its old layout to that one ([BubbleFrame]).
 */
@Composable
internal fun rememberTextBubbleMeasurePolicy(
    textLayout: TextLayoutHolder,
    shown: ShownBubble? = null,
): MultiContentMeasurePolicy {
    val spacing = rememberBubbleSpacing()
    return remember(spacing, textLayout, shown) { TextBubbleMeasurePolicy(spacing, textLayout, shown) }
}

/**
 * The measure policy of a media bubble, its slots in [MediaBubbleSlots] order, as wide as its constraints (the
 * modifier gives it the media's width): the header in the bubble's padding, the media edge to edge with the overlay
 * meta's pill over its bottom end, then the caption in the bubble's padding, laid out as a text bubble's text
 * ([rememberTextBubbleMeasurePolicy]), also while [shown] changes it.
 */
@Composable
internal fun rememberMediaBubbleMeasurePolicy(
    textLayout: TextLayoutHolder,
    placement: MediaPlacement,
    shown: ShownBubble? = null,
): MultiContentMeasurePolicy {
    val spacing = rememberBubbleSpacing()
    return remember(spacing, textLayout, placement, shown) {
        MediaBubbleMeasurePolicy(spacing, textLayout, placement, shown)
    }
}

private class TextBubbleMeasurePolicy(
    private val spacing: BubbleSpacing,
    private val textLayout: TextLayoutHolder,
    private val shown: ShownBubble?,
) : MultiContentMeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<List<Measurable>>,
        constraints: Constraints,
    ): MeasureResult {
        val horizontal = spacing.horizontal.roundToPx()
        val vertical = spacing.vertical.roundToPx()
        val inner = constraints.offset(-(2 * horizontal), -(2 * vertical)).copy(minWidth = 0, minHeight = 0)
        val texts = measurables[TextBubbleSlots.TEXT]
        val metas = measurables[TextBubbleSlots.META]
        val leaving = LeavingPieces.measure(shown, texts, metas, inner)
        val section =
            measureBubbleSection(
                above = measurables[TextBubbleSlots.ABOVE],
                text = texts.lastOrNull(),
                preview = measurables[TextBubbleSlots.PREVIEW].firstOrNull(),
                meta = metas.shownMeta(),
                constraints = inner,
                spacing = spacing,
                textLayout = textLayout,
                quoteWidth = shown?.widthOnTheWay()?.minus(2 * horizontal),
            )
        val width = constraints.constrainWidth(section.width + 2 * horizontal)
        val height = constraints.constrainHeight(section.height + 2 * vertical)
        val moving = MovingSection(section, leaving, shown, horizontal, vertical, vertical, width, height)
        return layout(moving.frame.width, moving.frame.height) { moving.place(this) }
    }
}

private class MediaBubbleMeasurePolicy(
    private val spacing: BubbleSpacing,
    private val textLayout: TextLayoutHolder,
    private val placement: MediaPlacement,
    private val shown: ShownBubble?,
) : MultiContentMeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<List<Measurable>>,
        constraints: Constraints,
    ): MeasureResult {
        val horizontal = spacing.horizontal.roundToPx()
        val vertical = spacing.vertical.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val padded = loose.offset(-(2 * horizontal), -(2 * vertical))
        val media = MediaWithMeta.measure(measurables, loose, vertical)
        val caption = measureCaption(measurables, padded)
        val mediaInnerWidth = max((media.width - 2 * horizontal).coerceAtLeast(0), caption?.width ?: 0)
        val header =
            measurables[MediaBubbleSlots.HEADER].takeIf { it.isNotEmpty() }?.let {
                measureBubbleSection(it, null, null, null, padded, spacing, textLayout, quoteCapWidth = mediaInnerWidth)
            }
        val headerHeight = header.outerHeight(vertical)
        val contentWidth = maxOf(header.outerWidth(horizontal), media.width, caption.outerWidth(horizontal))
        val width = constraints.constrainWidth(contentWidth)
        val height = constraints.constrainHeight(headerHeight + media.height + caption.outerHeight(vertical))
        val moving =
            caption?.let {
                val top = headerHeight + media.height + vertical
                val leaving = measureLeaving(measurables, padded)
                MovingSection(it, leaving, shown, horizontal, top, vertical, width, height)
            }
        val frame = moving?.frame ?: BubbleFrame(width, height)
        placement.rect = media.mediaRect(frame.width, headerHeight, ltr = layoutDirection == LayoutDirection.Ltr)
        return layout(frame.width, frame.height) {
            header?.place(this, horizontal, vertical)
            media.place(this, headerHeight)
            moving?.place(this)
        }
    }

    /** The text, the link preview and the meta below the media; null without any. */
    private fun MeasureScope.measureCaption(
        measurables: List<List<Measurable>>,
        constraints: Constraints,
    ): BubbleSection? {
        val text = measurables[MediaBubbleSlots.TEXT].lastOrNull()
        val preview = measurables[MediaBubbleSlots.PREVIEW].firstOrNull()
        val meta = measurables[MediaBubbleSlots.META].shownMeta()
        if (text == null && preview == null && meta == null) return null
        return measureBubbleSection(emptyList(), text, preview, meta, constraints, spacing, textLayout)
    }

    private fun measureLeaving(
        measurables: List<List<Measurable>>,
        constraints: Constraints,
    ) = LeavingPieces.measure(
        shown,
        measurables[MediaBubbleSlots.TEXT],
        measurables[MediaBubbleSlots.META],
        constraints,
    )

    private fun BubbleSection?.outerWidth(padding: Int) = if (this == null) 0 else width + 2 * padding

    private fun BubbleSection?.outerHeight(padding: Int) = if (this == null) 0 else height + 2 * padding
}

/** The meta a bubble shows, among those of its meta's slot: not what fades out over it ([ShownMeta]). */
private fun List<Measurable>.shownMeta(): Measurable? =
    firstOrNull { it.layoutId !== LeavingMetaLayoutId && it.layoutId !== LeavingLabelLayoutId }

/**
 * What fades out in a bubble whose text changes ([BubbleMotion]): the texts before the one it shows, each measured as
 * it was, so none is laid out again, its whole [meta] where the bubble has none anymore, and the meta's labels.
 */
private class LeavingPieces(
    private val texts: List<Placeable>,
    private val labels: List<Placeable>,
    val meta: Placeable?,
) {
    /** The texts where the shown one starts, at [x], [textTop]; the labels where the meta starts, [inset] up. */
    fun place(
        scope: Placeable.PlacementScope,
        x: Int,
        textTop: Int,
        frame: BubbleFrame,
        inset: Int,
    ) = with(scope) {
        val bottom = frame.labelBottom - inset
        texts.forEach { it.placeRelative(x, textTop) }
        meta?.placeRelative(frame.metaEnd - meta.width, bottom - meta.height)
        labels.forEach { it.placeRelative(frame.metaEnd - frame.metaWidth, bottom - it.height) }
    }

    companion object {
        fun measure(
            shown: ShownBubble?,
            texts: List<Measurable>,
            metas: List<Measurable>,
            constraints: Constraints,
        ): LeavingPieces? =
            shown?.motion?.let {
                LeavingPieces(
                    texts = texts.dropLast(1).map { it.measure(constraints) },
                    labels = metas.filter { it.layoutId === LeavingLabelLayoutId }.map { it.measure(constraints) },
                    meta = metas.find { it.layoutId === LeavingMetaLayoutId }?.measure(constraints),
                )
            }
    }
}

/**
 * The [section] with a bubble's text at [x], [y] in it, [inset] from its bottom, and what fades out over it
 * ([leaving]). The bubble is [width] by [height] at rest; while [shown] changes, [frame] is on its way there, and the
 * link preview and the meta go with it.
 */
@Suppress("LongParameterList") // The section, what changes in it, its place and its bubble's size.
private class MovingSection(
    private val section: BubbleSection,
    private val leaving: LeavingPieces?,
    shown: ShownBubble?,
    private val x: Int,
    private val y: Int,
    private val inset: Int,
    width: Int,
    height: Int,
) {
    private val natural = section.frame(x, y, width, height)

    /** The bubble's frame now. */
    val frame = shown?.layOut(natural) ?: natural

    init {
        shown?.motion?.let { it.window = window(it) }
    }

    /** What the texts show through: not the part of the meta that moves over them. */
    private fun window(motion: BubbleMotion): TextWindow {
        val metaHeight = leaving?.meta?.height ?: section.metaHeight
        val slidingWidth = motion.slidingWidth
        return TextWindow(
            width = frame.width,
            bottom = if (natural.previewTop == BubbleFrame.NONE) frame.height else frame.previewTop,
            start = x,
            top = y + section.textTop,
            metaStart = if (slidingWidth > 0) frame.metaEnd - slidingWidth else frame.width,
            metaTop = frame.metaBottom - inset - metaHeight,
        )
    }

    fun place(scope: Placeable.PlacementScope) {
        leaving?.place(scope, x, y + section.textTop, frame, inset)
        section.place(scope, x, y, frame, natural)
    }
}

/**
 * A media bubble's media and the meta on its pill over the media's bottom end, `inset` from its edges, as a box would
 * stack them: as large as the larger of the two (with the inset).
 */
private class MediaWithMeta(
    private val media: List<Placeable>,
    private val meta: Placeable?,
    private val inset: Int,
    val width: Int,
    val height: Int,
) {
    fun place(
        scope: Placeable.PlacementScope,
        y: Int,
    ) = with(scope) {
        media.forEach { it.placeRelative(0, y) }
        meta?.placeRelative(width - inset - meta.width, y + height - inset - meta.height)
    }

    /**
     * Where [place] puts the media in a bubble [bubbleWidth] wide, at the start as placeRelative mirrors it ([ltr] or
     * not): what the bubble's container is painted around ([MediaPlacement]).
     */
    fun mediaRect(
        bubbleWidth: Int,
        y: Int,
        ltr: Boolean,
    ): IntRect {
        val mediaWidth = media.maxOfOrNull { it.width } ?: 0
        val left = if (ltr) 0 else bubbleWidth - mediaWidth
        return IntRect(left, y, left + mediaWidth, y + (media.maxOfOrNull { it.height } ?: 0))
    }

    companion object {
        fun measure(
            measurables: List<List<Measurable>>,
            constraints: Constraints,
            inset: Int,
        ): MediaWithMeta {
            val media = measurables[MediaBubbleSlots.MEDIA].map { it.measure(constraints) }
            val meta =
                measurables[MediaBubbleSlots.OVERLAY_META].firstOrNull()?.measure(
                    constraints.offset(-(2 * inset), -(2 * inset)),
                )
            val metaWidth = meta?.let { it.width + 2 * inset } ?: 0
            val metaHeight = meta?.let { it.height + 2 * inset } ?: 0
            return MediaWithMeta(
                media = media,
                meta = meta,
                inset = inset,
                width = max(media.maxOfOrNull { it.width } ?: 0, metaWidth),
                height = max(media.maxOfOrNull { it.height } ?: 0, metaHeight),
            )
        }
    }
}

/**
 * A padded part of a bubble, measured: the whole content of a text bubble, a media bubble's header or caption. Its
 * lines stack `gap` apart from its top as a column's children would, each placeable at the start of its line or, where
 * it is added [atEnd][add], at the section's end.
 */
private class BubbleSection(
    capacity: Int,
    private val gap: Int,
    private val metaGap: Int,
) {
    private val placeables = ArrayList<Placeable>(capacity)
    private val xs = IntArray(capacity)
    private val ys = IntArray(capacity)
    private val atEnd = BooleanArray(capacity)
    private var lines = 0
    private var previewIndex = NONE
    private var metaIndex = NONE

    /** The top of the text, or of where it would be: what goes above it ends there. */
    var textTop = 0
        private set

    /** How tall the meta is, which is at the bottom; 0 without one. */
    val metaHeight: Int get() = placeables.getOrNull(metaIndex)?.height ?: 0

    /** As wide as its widest line. */
    var width = 0
        private set

    /** The bottom of its last line. */
    var height = 0
        private set

    /** Adds a line [lineWidth] wide and [lineHeight] tall below the others, `gap` apart, and returns its top. */
    fun line(
        lineWidth: Int,
        lineHeight: Int,
    ): Int {
        val top = if (lines == 0) 0 else height + gap
        lines++
        width = max(width, lineWidth)
        height = top + lineHeight
        return top
    }

    /** Puts [placeable] at [x], [y] from the section's top start, or at its end ([atEnd]). */
    fun add(
        placeable: Placeable,
        x: Int,
        y: Int,
        atEnd: Boolean = false,
    ) {
        val index = placeables.size
        xs[index] = x
        ys[index] = y
        this.atEnd[index] = atEnd
        placeables += placeable
    }

    /** Puts [placeable] on a line of its own below the others, at its start or at the section's end ([atEnd]). */
    fun addLine(
        placeable: Placeable,
        atEnd: Boolean = false,
    ) = add(placeable, 0, line(placeable.width, placeable.height), atEnd)

    /**
     * Puts [text] and [meta] on one line block below the others, the meta at its bottom end: after the text's last line
     * ([textLayout] in [layoutDirection]), `metaGap` from it, where that fits in [maxWidth], else below the text.
     */
    fun addTextWithMeta(
        text: Placeable,
        meta: Placeable,
        maxWidth: Int,
        layoutDirection: LayoutDirection,
        textLayout: TextLayoutHolder,
    ) {
        val size = textWithMetaSize(text, meta, maxWidth, layoutDirection, textLayout)
        val top = line(size.width, size.height)
        textTop = top
        add(text, 0, top)
        metaIndex = placeables.size
        add(meta, size.width - meta.width, top + size.height - meta.height)
    }

    /** Adds [body] below the lines already in this section, placing `meta` inline with `text` when it fits. */
    fun addBody(
        body: MeasuredBody,
        maxWidth: Int,
        layoutDirection: LayoutDirection,
        textLayout: TextLayoutHolder,
    ) {
        if (body.text != null && body.preview == null && body.meta != null) {
            addTextWithMeta(body.text, body.meta, maxWidth, layoutDirection, textLayout)
        } else {
            body.text?.let {
                addLine(it)
                textTop = ys[placeables.lastIndex]
            }
            body.preview?.let {
                previewIndex = placeables.size
                addLine(it)
            }
            body.meta?.let {
                metaIndex = placeables.size
                addLine(it, atEnd = true)
            }
        }
    }

    /** The width [body] will take when added by [addBody]. */
    fun bodyWidth(
        body: MeasuredBody,
        maxWidth: Int,
        layoutDirection: LayoutDirection,
        textLayout: TextLayoutHolder,
    ): Int =
        if (body.text != null && body.preview == null && body.meta != null) {
            textWithMetaSize(body.text, body.meta, maxWidth, layoutDirection, textLayout).width
        } else {
            maxOf(body.text?.width ?: 0, body.preview?.width ?: 0, body.meta?.width ?: 0)
        }

    private fun textWithMetaSize(
        text: Placeable,
        meta: Placeable,
        maxWidth: Int,
        layoutDirection: LayoutDirection,
        textLayout: TextLayoutHolder,
    ): TextWithMetaSize {
        val lineWidth = textLayout.lastLineWidth(layoutDirection) ?: text.width
        val inlineWidth = if (lineWidth > 0) lineWidth + metaGap + meta.width else meta.width
        val inline = inlineWidth <= maxWidth
        return TextWithMetaSize(
            width = max(text.width, if (inline) inlineWidth else meta.width),
            height = if (inline) max(text.height, meta.height) else text.height + meta.height,
        )
    }

    /**
     * Puts the section at [x], [y] in its bubble, which is laid out as [frame] on its way to [natural]: the link
     * preview and the meta are where the frame has them, and at rest, without either frame, where they are here.
     */
    fun place(
        scope: Placeable.PlacementScope,
        x: Int,
        y: Int,
        frame: BubbleFrame? = null,
        natural: BubbleFrame? = null,
    ) = with(scope) {
        val moves = frame != null && natural != null && frame != natural
        // From the start; placeRelative mirrors the pieces in right-to-left layouts.
        placeables.forEachIndexed { index, placeable ->
            var left = x + start(index)
            var top = y + ys[index]
            if (moves && index == metaIndex) {
                left += frame.metaEnd - natural.metaEnd
                top += frame.metaBottom - natural.height
            } else if (moves && index == previewIndex) {
                top += frame.previewTop - natural.previewTop
            }
            placeable.placeRelative(left, top)
        }
    }

    private fun start(index: Int) = if (atEnd[index]) width - placeables[index].width else xs[index]

    /** A bubble [bubbleWidth] by [bubbleHeight] with this section at [x], [y], at rest. */
    fun frame(
        x: Int,
        y: Int,
        bubbleWidth: Int,
        bubbleHeight: Int,
    ): BubbleFrame {
        val meta = placeables.getOrNull(metaIndex)
        return BubbleFrame(
            width = bubbleWidth,
            height = bubbleHeight,
            previewTop = if (previewIndex == NONE) NONE else y + ys[previewIndex],
            metaEnd = meta?.let { x + start(metaIndex) + it.width } ?: NONE,
            metaWidth = meta?.width ?: NONE,
        )
    }

    private companion object {
        const val NONE = BubbleFrame.NONE
    }
}

private class MeasuredBody(
    val text: Placeable?,
    val preview: Placeable?,
    val meta: Placeable?,
)

private class TextWithMetaSize(
    val width: Int,
    val height: Int,
)

/** The text, the link preview and the meta: the most a section holds below what goes above the text. */
private const val SECTION_BODY_PIECES = 3

/**
 * Measures [above], [text], [preview] and [meta] with [constraints] and stacks them `gap` apart at the start, as a
 * column would: [above] each on its own line; the [text] with the [meta] after its last line ([textLayout]) when there
 * is no [preview] and the line leaves room for it, else on a line of its own at the text's end, without a gap; with a
 * [preview], the text, the preview and the meta each on its own line, the meta at the section's end.
 *
 * When [above] includes a reply quote ([ReplyQuoteLayoutId]), the other pieces are measured first so the quote can be
 * measured once at least as wide as the rest of the bubble: up to `constraints.maxWidth` in a text bubble (so a long
 * quote widens the bubble as usual), or capped to [quoteCapWidth] in a media bubble (so it never widens the photo).
 * While the bubble's width moves, the quote is as wide as the bubble is now ([quoteWidth]).
 */
@Suppress("LongParameterList") // The section's four slots, its constraints, spacing, text layout and media cap.
private fun MeasureScope.measureBubbleSection(
    above: List<Measurable>,
    text: Measurable?,
    preview: Measurable?,
    meta: Measurable?,
    constraints: Constraints,
    spacing: BubbleSpacing,
    textLayout: TextLayoutHolder,
    quoteCapWidth: Int? = null,
    quoteWidth: Int? = null,
): BubbleSection {
    val section =
        BubbleSection(above.size + SECTION_BODY_PIECES, spacing.gap.roundToPx(), spacing.metaGap.roundToPx())
    val quoteIndex = above.indexOfFirst { it.layoutId === ReplyQuoteLayoutId }
    if (quoteIndex < 0) {
        above.forEach { section.addLine(it.measure(constraints)) }
        val body = MeasuredBody(text?.measure(constraints), preview?.measure(constraints), meta?.measure(constraints))
        section.addBody(body, constraints.maxWidth, layoutDirection, textLayout)
        return section
    }
    val others = arrayOfNulls<Placeable>(above.size)
    var othersWidth = quoteCapWidth ?: 0
    for (index in above.indices) {
        if (index != quoteIndex) {
            val measured = above[index].measure(constraints)
            others[index] = measured
            othersWidth = max(othersWidth, measured.width)
        }
    }
    val body = MeasuredBody(text?.measure(constraints), preview?.measure(constraints), meta?.measure(constraints))
    othersWidth = max(othersWidth, section.bodyWidth(body, constraints.maxWidth, layoutDirection, textLayout))
    val quote = MeasuredQuote.measure(above[quoteIndex], constraints, othersWidth, quoteCapWidth, quoteWidth)
    for (other in others) {
        if (other == null) section.addQuote(quote) else section.addLine(other)
    }
    section.addBody(body, constraints.maxWidth, layoutDirection, textLayout)
    return section
}

/** A reply quote, measured, and how wide its line is: more or less than the [quote] while the bubble's width moves. */
private class MeasuredQuote(
    val quote: Placeable,
    val lineWidth: Int,
) {
    companion object {
        /**
         * [quote] at least as wide as the pieces around it ([othersWidth]), and up to [capWidth] where it is given;
         * at [widthNow] while the bubble's width moves, its line as wide as it will be then.
         */
        fun measure(
            quote: Measurable,
            constraints: Constraints,
            othersWidth: Int,
            capWidth: Int?,
            widthNow: Int?,
        ): MeasuredQuote {
            val maxWidth = capWidth?.coerceAtMost(constraints.maxWidth) ?: constraints.maxWidth
            val atRest = constraints.copy(minWidth = othersWidth.coerceAtMost(maxWidth), maxWidth = maxWidth)
            if (widthNow == null) return quote.measure(atRest).let { MeasuredQuote(it, it.width) }
            return MeasuredQuote(
                quote = quote.measure(Constraints.fixedWidth(widthNow.coerceIn(0, constraints.maxWidth))),
                // Where it is going, without measuring it twice.
                lineWidth = atRest.constrainWidth(quote.maxIntrinsicWidth(Constraints.Infinity)),
            )
        }
    }
}

private fun BubbleSection.addQuote(quote: MeasuredQuote) =
    add(quote.quote, 0, line(quote.lineWidth, quote.quote.height))

/**
 * A bubble text's latest layout, which its `onTextLayout` keeps and the bubble's layout reads right after measuring
 * the text, to put the meta after its last line: the text's layout result cached for sizing the bubble, not
 * composition state.
 */
internal class TextLayoutHolder {
    var result: TextLayoutResult? = null

    /**
     * How wide the last line is, so the meta can follow it; the text's full width when the line runs against the
     * layout's direction (right-to-left text in a left-to-right layout), as the meta would cover its end then. Null
     * before the text's first layout.
     */
    fun lastLineWidth(layoutDirection: LayoutDirection): Int? {
        val layout = result?.takeIf { it.lineCount > 0 } ?: return null
        val last = layout.lineCount - 1
        val lineDirection = layout.getParagraphDirection(layout.getLineStart(last))
        val againstLayout = (lineDirection == ResolvedTextDirection.Rtl) != (layoutDirection == LayoutDirection.Rtl)
        return if (againstLayout) {
            layout.size.width
        } else {
            ceil(layout.getLineRight(last) - layout.getLineLeft(last)).toInt()
        }
    }
}
