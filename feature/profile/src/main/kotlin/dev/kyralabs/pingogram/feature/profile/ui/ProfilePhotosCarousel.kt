package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.carousel.CarouselItemScope
import androidx.compose.material3.carousel.HorizontalUncontainedCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import dev.kyralabs.pingogram.core.ui.transition.ShownPicture
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
import dev.kyralabs.pingogram.feature.profile.R
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * The user's profile photos (`docs/DESIGN_SYSTEM.md` §6 "Profile header"): a `titleSmallEmphasized` heading, then a
 * [HorizontalUncontainedCarousel] of square photos, `sizes.profilePhotoItem` each, masked to `extraLarge` corners, the
 * first at the window margin ([margin]). Each loads the smallest of its sizes that fills it, faded in over a tonal
 * placeholder, and is a picture for screen readers ("Profile photo 2 of 5"). The next page loads as the carousel
 * nears the last photo loaded ([ProfileEvent.LoadMorePhotos]). Shown only with more than one photo: the first is the
 * avatar already.
 *
 * With [onOpenPhoto] a tap opens a photo, told its id, in full screen: it flies there from its place and back
 * (`docs/adr/0053-media-viewer-flight.md`), its corners `large` while it is pressed, and the carousel follows the photo
 * the viewer shows ([CarouselFollowsViewer]).
 */
@Composable
internal fun ProfilePhotosCarousel(
    photos: ProfilePhotos,
    onEvent: (ProfileEvent) -> Unit,
    margin: Dp,
    modifier: Modifier = Modifier,
    onOpenPhoto: ((photoId: Long) -> Unit)? = null,
) {
    if (photos.totalCount <= 1 || photos.items.size <= 1) return
    val items = photos.items
    val state = rememberCarouselState { items.size }
    val itemSize = MaterialTheme.sizes.profilePhotoItem
    val itemSizePx = with(LocalDensity.current) { itemSize.roundToPx() }
    val resources = LocalResources.current
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(state, items.size, photos.totalCount) {
        if (items.size >= photos.totalCount) return@LaunchedEffect
        snapshotFlow { state.currentItem >= items.size - LOAD_MORE_THRESHOLD }
            .distinctUntilChanged()
            .filter { it }
            .collect { currentOnEvent(ProfileEvent.LoadMorePhotos) }
    }
    if (onOpenPhoto != null) CarouselFollowsViewer(state, items)
    Column(modifier) {
        ProfileSectionHeader(stringResource(R.string.profile_section_photos), Modifier.padding(horizontal = margin))
        HorizontalUncontainedCarousel(
            state = state,
            itemWidth = itemSize,
            modifier = Modifier.fillMaxWidth().height(itemSize),
            itemSpacing = MaterialTheme.spacing.extraSmall,
            contentPadding = PaddingValues(horizontal = margin),
        ) { index ->
            val item = items[index]
            val fileId = remember(item, itemSizePx) { item.photo.fileIdFor(itemSizePx) }
            val description =
                remember(index, photos.totalCount) {
                    resources.getString(R.string.profile_photo_position, index + 1, photos.totalCount)
                }
            val shown = remember(fileId) { ShownPicture() }
            val cut =
                if (onOpenPhoto == null) {
                    Modifier.maskClip(MaterialTheme.shapes.extraLarge)
                } else {
                    Modifier.opensPhoto(this, item.id, onOpenPhoto)
                }
            ProfileImage(
                fileId = fileId,
                sizePx = itemSizePx,
                modifier = cut.fillMaxSize().semantics { contentDescription = description },
                shown = shown.takeIf { onOpenPhoto != null },
            )
        }
    }
}

/** Cuts photo [photoId] to [item]'s mask, its corners changed by a press, and opens it with [onOpen] on a tap. */
@Composable
private fun Modifier.opensPhoto(
    item: CarouselItemScope,
    photoId: Long,
    onOpen: (photoId: Long) -> Unit,
): Modifier {
    val shapes = MaterialTheme.shapes
    val interactions = remember { MutableInteractionSource() }
    val shape = rememberPressedShape(interactions, shapes.extraLarge.topStart, shapes.large.topStart).corners
    val drawInfo = item.carouselItemDrawInfo
    val mask = remember(drawInfo) { { drawInfo.maskRect } }
    val origin = mediaOrigin(photoId, shape, MediaFlightPlace.ProfileCarousel, mask)
    return with(item) { origin.maskClip(shape) }.clickable(
        interactionSource = interactions,
        indication = LocalIndication.current,
        onClickLabel = stringResource(R.string.profile_open_photo),
        role = Role.Image,
        onClick = { onOpen(photoId) },
    )
}

/** How near the last photo loaded the next page is asked for. */
private const val LOAD_MORE_THRESHOLD = 4
