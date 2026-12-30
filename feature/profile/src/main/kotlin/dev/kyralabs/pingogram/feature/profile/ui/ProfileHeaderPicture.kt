package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.ui.component.Avatar
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import dev.kyralabs.pingogram.core.ui.transition.ShownPicture
import dev.kyralabs.pingogram.core.ui.transition.clipCorners
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginPicture
import dev.kyralabs.pingogram.feature.profile.R

/**
 * The picture in the header of a profile and of a group's or channel's page (`docs/DESIGN_SYSTEM.md` §6 "Profile
 * header"), cut once, to [shape]. An `Avatar` shows only the photo's small size (160 px), too coarse for a picture this
 * large: here the big one fades in over it, decoded at the size it is drawn. Where that one cannot be loaded, e.g.
 * offline, the small one stays.
 *
 * With [onOpenPhoto] a tap opens the photo, told its id, in full screen. The picture is less round while it is pressed,
 * and flies there and back (`docs/adr/0053-media-viewer-flight.md`), but not while the bar is [collapsing], as [shape]
 * is another then. With [pull] it also grows to the page's width as it is pulled down there ([WidePicture]), and
 * [sharpPhoto] has the sizes for that. A picture made of initials does neither.
 */
@Composable
internal fun ProfileHeaderPicture(
    header: ProfileHeader,
    name: String,
    shape: Shape,
    modifier: Modifier = Modifier,
    collapsing: Boolean = false,
    onOpenPhoto: ((photoId: Long) -> Unit)? = null,
    pull: HeaderPicturePull? = null,
    sharpPhoto: Photo? = null,
) {
    val size = MaterialTheme.sizes.avatarProfile
    val description = stringResource(R.string.profile_photo_description, name)
    val photo = header.photo
    val fade = remember(photo?.small?.id, photo?.big?.id) { PictureFade() }
    val cut =
        if (photo == null || photo.id == 0L || onOpenPhoto == null) {
            modifier.clip(shape)
        } else {
            if (pull != null) PullsPicture(pull, fade)
            modifier.opensPicture(photo.id, shape, collapsing, pull, onOpenPhoto)
        }
    Box(
        cut.size(size).clearAndSetSemantics {
            contentDescription = description
            role = Role.Image
        },
    ) {
        if (photo != null && pull?.isLifted == true) WidePicture(sharpPhoto, photo.big.id, pull)
        Avatar(
            photo = null,
            name = name,
            id = header.userId,
            size = size,
            modifier = Modifier.graphicsLayer { alpha = fade.placeholderAlpha },
            placeholderIcon = header.placeholderIcon,
            shape = header.avatarShape,
        )
        if (photo != null) PhotoSizes(photo, fade)
    }
}

/** Tells [pull] that this picture can be pulled once a size of it has loaded, and puts it to rest with another one. */
@Composable
private fun PullsPicture(
    pull: HeaderPicturePull,
    fade: PictureFade,
) = DisposableEffect(pull, fade) {
    pull.hasPicture = { fade.smallShown.bitmap != null || fade.bigShown.bitmap != null }
    onDispose {
        pull.hasPicture = { false }
        pull.drop()
    }
}

/**
 * Cuts the picture of photo [photoId] to [shape], which a press and a [pull] change, and opens it with [onOpen] on a
 * tap.
 */
@Composable
private fun Modifier.opensPicture(
    photoId: Long,
    shape: Shape,
    collapsing: Boolean,
    pull: HeaderPicturePull?,
    onOpen: (photoId: Long) -> Unit,
): Modifier {
    val interactions = remember { MutableInteractionSource() }
    val shapes = MaterialTheme.shapes
    val pressed =
        rememberPressedShape(
            interactions = interactions,
            rest = remember(pull, shapes) { pulledShape(CIRCLE_PERCENT, shapes.extraLarge, pull) },
            pressed = remember(pull, shapes) { pulledShape(PRESSED_PERCENT, shapes.large, pull) },
        )
    val isPulled = remember(pull) { { pull != null && pull.progress > 0f } }
    val cut = remember(pressed, shape, collapsing) { if (collapsing) shape else pressed.over(shape, isPulled) }
    val origin =
        if (collapsing) this else mediaOrigin(photoId, pressed.corners, MediaFlightPlace.ProfileHeader)
    return origin.clip(cut).clipCorners(pressed.corners, isPulled).clickable(
        interactionSource = interactions,
        indication = LocalIndication.current,
        onClickLabel = stringResource(R.string.profile_open_photo),
        onClick = { onOpen(photoId) },
    )
}

/** The small size of [photo] and the big one over it, as far in as [fade] says. */
@Composable
private fun PhotoSizes(
    photo: ProfilePhoto,
    fade: PictureFade,
) {
    val sizePx = with(LocalDensity.current) { MaterialTheme.sizes.avatarProfile.roundToPx() }
    MovingImage(
        fileId = photo.small.id,
        sizePx = sizePx,
        fade = fade.small,
        modifier =
            Modifier
                .fillMaxSize()
                .mediaOriginPicture(placeholder = true, picture = fade.smallShown)
                .graphicsLayer { alpha = fade.smallAlpha },
        shown = fade.smallShown,
    )
    MovingImage(
        fileId = photo.big.id,
        sizePx = sizePx,
        fade = fade.big,
        modifier =
            Modifier
                .fillMaxSize()
                .mediaOriginPicture(picture = fade.bigShown)
                .graphicsLayer { alpha = fade.big.value },
        shown = fade.bigShown,
    )
}

/**
 * How far a header photo's sizes have faded in, from 0 to 1. What is under one stays opaque until that one covers it,
 * so nothing behind the picture shines through on the way, and is not drawn from then on. Read in the draw phase.
 * [smallShown] and [bigShown] keep the decoded copies, the better of which the picture flies to the viewer with.
 */
@Stable
private class PictureFade {
    val small = Animatable(0f)
    val big = Animatable(0f)
    val smallShown = ShownPicture()
    val bigShown = ShownPicture()

    val placeholderAlpha: Float get() = if (small.value < 1f && big.value < 1f) 1f else 0f
    val smallAlpha: Float get() = if (big.value < 1f) small.value else 0f
}

/** The corners of a circle, and of a pressed one: 0.7 as round. */
private const val CIRCLE_PERCENT = 50
private const val PRESSED_PERCENT = 35
