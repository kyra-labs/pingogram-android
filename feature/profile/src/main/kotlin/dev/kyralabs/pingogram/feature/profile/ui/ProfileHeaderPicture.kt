package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.ui.component.Avatar
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.profile.R

/**
 * The picture in the header of a profile and of a group's or channel's page (`docs/DESIGN_SYSTEM.md` §6 "Profile
 * header"), cut once, to [shape]. An `Avatar` shows only the photo's small size (160 px), too coarse for a picture this
 * large: here the big one fades in over it, decoded at the size it is drawn. Where that one cannot be loaded, e.g.
 * offline, the small one stays.
 */
@Composable
internal fun ProfileHeaderPicture(
    header: ProfileHeader,
    name: String,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    val size = MaterialTheme.sizes.avatarProfile
    val description = stringResource(R.string.profile_photo_description, name)
    val photo = header.photo
    val fade = remember(photo?.small?.id, photo?.big?.id) { PictureFade() }
    Box(
        modifier.clip(shape).size(size).clearAndSetSemantics {
            contentDescription = description
            role = Role.Image
        },
    ) {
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

/** The small size of [photo] and the big one over it, as far in as [fade] says. */
@Composable
private fun PhotoSizes(
    photo: ProfilePhoto,
    fade: PictureFade,
) {
    val size = MaterialTheme.sizes.avatarProfile
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    FadingImage(photo.small.id, sizePx, fade.small, Modifier.size(size).graphicsLayer { alpha = fade.smallAlpha })
    FadingImage(photo.big.id, sizePx, fade.big, Modifier.size(size).graphicsLayer { alpha = fade.big.value })
}

/**
 * How far a header photo's sizes have faded in, from 0 to 1. What is under one stays opaque until that one covers it,
 * so nothing behind the picture shines through on the way, and is not drawn from then on. Read in the draw phase.
 */
@Stable
private class PictureFade {
    val small = Animatable(0f)
    val big = Animatable(0f)

    val placeholderAlpha: Float get() = if (small.value < 1f && big.value < 1f) 1f else 0f
    val smallAlpha: Float get() = if (big.value < 1f) small.value else 0f
}
