package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlin.math.roundToInt

/**
 * The parts of a profile's header that a pull moves ([HeaderPicturePull]): its picture, name and status. Each is
 * composed once: the bar shows them at rest, and while the header is pulled the layer behind the bar does
 * ([HeaderLayers]), as Material clips the bar's rows. Moving there and back they keep their state, and a screen reader
 * its place. [measureRoom] notes where the bar has them, so the layer starts from exactly there.
 */
@Stable
internal class HeaderParts(
    val pull: HeaderPicturePull?,
) {
    val picture =
        movableContentOf { header: ProfileHeader, collapsing: Boolean, onOpenPhoto: ((Long) -> Unit)?, sharp: Photo? ->
            ProfileAvatar(header, collapsing, onOpenPhoto, pull, sharp)
        }
    val name = movableContentOf { header: ProfileHeader -> ProfileName(header, expanded = true) }
    val status = movableContentOf { header: ProfileHeader -> ProfileSubtitle(header) }

    val pictureRest = RestingPlace()
    val nameRest = RestingPlace()
    val statusRest = RestingPlace()

    /** Where the pulled picture is in the header, and what a tap on it does where the bar lies over it. */
    var pulledPicture = IntRect.Zero
    var onTapPicture: () -> Unit = {}

    /** The bar and the page's size, as they were laid out last. */
    var bar: LayoutCoordinates? = null
    var page = IntSize.Zero
    private var measuredPage = IntSize.Zero

    /** Whether the page, and the [name] and [status] on it, still take the room that was measured. */
    fun isAsMeasured(
        name: Placeable,
        status: Placeable,
    ): Boolean = page == measuredPage && name.height == nameRest.size.height && status.height == statusRest.size.height

    /**
     * The way the picture has, with the bar still [collapsedBy] pixels short of its full height. Null where so large a
     * picture takes too much of the page's height, or would push the name or the status out of it.
     */
    fun measureRoom(collapsedBy: Int): HeaderPictureRoom? {
        val bar = bar?.takeIf { it.isAttached }
        if (bar == null || !listOf(pictureRest, nameRest, statusRest).all { it.measure(bar) }) return null
        measuredPage = page
        val height = bar.size.height + collapsedBy
        val top = height + pictureRest.fromBottom
        val way = page.width - (top + pictureRest.size.height)
        val fits = way > 0 && page.width <= page.height * MOST_OF_HEIGHT && height + way <= page.height
        return if (fits) HeaderPictureRoom(way, page.width, top) else null
    }
}

/** The parts of a header, which tell its [pull] how far the picture can go, however far the bar is collapsed. */
@Composable
internal fun rememberHeaderParts(
    pull: HeaderPicturePull?,
    scrollBehavior: TopAppBarScrollBehavior,
): HeaderParts {
    val parts = remember(pull) { HeaderParts(pull) }
    SideEffect { pull?.measureRoom = { parts.measureRoom(-scrollBehavior.state.heightOffset.roundToInt()) } }
    return parts
}

/** The expanded row of the bar: the picture, whose shape morphs while [collapsing], above the name. */
@Composable
internal fun ExpandedTitle(
    parts: HeaderParts,
    isLifted: Boolean,
    header: ProfileHeader,
    collapsing: Boolean,
    onOpenPhoto: ((photoId: Long) -> Unit)?,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Resting(parts.pictureRest, isLifted) { parts.picture(header, collapsing, onOpenPhoto, null) }
        Spacer(Modifier.size(MaterialTheme.spacing.medium))
        Resting(parts.nameRest, isLifted) { parts.name(header) }
    }
}

/** How much of the page's height a picture as wide as the page may take. */
private const val MOST_OF_HEIGHT = 0.6f
