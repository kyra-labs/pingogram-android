package dev.kyralabs.pingogram.feature.chat.ui.attach

import android.net.Uri
import android.os.Build
import android.os.ext.SdkExtensions
import android.widget.photopicker.EmbeddedPhotoPickerFeatureInfo
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.photopicker.embedded.compose.EmbeddedPhotoPicker
import androidx.photopicker.embedded.compose.EmbeddedPhotoPickerState
import androidx.photopicker.embedded.compose.rememberEmbeddedPhotoPickerState
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import kotlinx.collections.immutable.ImmutableList
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Whether this device can show the system's Photo Picker inside the attach menu: Android 14 with SDK extension 23
 * (`androidx.photopicker`; from it the picker scrolls while collapsed), which needs no permission. Elsewhere the
 * menu keeps its tiles, Gallery among them.
 */
@get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal val embeddedGallerySupported: Boolean
    get() =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) >= EMBEDDED_PICKER_EXTENSION

/**
 * The attach menu where the gallery is embedded (`docs/DESIGN_SYSTEM.md` §6 "Attach menu"): the system's Photo Picker
 * on top, so a photo is one tap and "Add" away, and the other [options] in one row below it that scrolls sideways.
 * The [GalleryHandle] above the picker opens the system's whole picker ([onOpenGallery]) and, dragged down, closes the
 * [menu]. The picker is taken out as soon as the [menu] starts closing, as its surface would lag behind the panel.
 * [onMediaPicked] gets the picked photos and videos, at most [MAX_PICKED_MEDIA].
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@RequiresExtension(extension = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, version = EMBEDDED_PICKER_EXTENSION)
@Composable
internal fun AttachGalleryMenu(
    menu: AttachMenuState,
    options: ImmutableList<AttachOption>,
    onPick: (AttachOption) -> Unit,
    onOpenGallery: () -> Unit,
    onMediaPicked: (List<Uri>) -> Unit,
    modifier: Modifier = Modifier,
    firstOption: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val motion = MaterialTheme.motionScheme
    val currentOnPicked by rememberUpdatedState(onMediaPicked)
    lateinit var state: EmbeddedPhotoPickerState
    state =
        rememberEmbeddedPhotoPickerState(
            onSelectionComplete = { currentOnPicked(state.selectedMedia.take(MAX_PICKED_MEDIA)) },
        )
    val picked = state.selectedMedia
    val pull = rememberGalleryPullState()
    Column(modifier = modifier) {
        Column(
            modifier =
                Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val shrink = pull.offset.coerceAtLeast(0f).roundToInt()
                    layout(placeable.width, (placeable.height - shrink).coerceAtLeast(0)) { placeable.place(0, 0) }
                },
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            GalleryHandle(
                onPull = pull::pull,
                onRelease = pull::release,
                onOpenGallery = onOpenGallery,
                onDismiss = menu::closeFlung,
            )
            GalleryPicker(open = menu.isOpen, state = state, extraHeight = { (-pull.offset).coerceAtLeast(0f) })
            AnimatedVisibility(
                visible = picked.isNotEmpty(),
                enter = expandVertically(motion.defaultSpatialSpec()),
                exit = shrinkVertically(motion.defaultSpatialSpec()),
            ) {
                val count = picked.size.coerceAtMost(MAX_PICKED_MEDIA)
                Button(
                    onClick = { currentOnPicked(picked.take(MAX_PICKED_MEDIA)) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.small),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(pluralStringResource(R.plurals.attach_gallery_add, count, count))
                }
            }
            AttachOptionsRow(options, onPick, firstOption)
        }
    }
}

/**
 * The grip above the gallery. A drag up or a tap opens the system's whole picker, a drag down closes the menu; the
 * embedded picker takes every touch on itself, so the app owns this gesture.
 */
@Composable
private fun GalleryHandle(
    onPull: (Float) -> Unit,
    onRelease: suspend (Float) -> Unit,
    onOpenGallery: () -> Unit,
    onDismiss: (Float) -> Unit,
) {
    val threshold = LocalViewConfiguration.current.touchSlop * HANDLE_DRAG_SLOPS
    var dragged by remember { mutableFloatStateOf(0f) }
    var armed by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val label = stringResource(R.string.attach_gallery_expand)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(MaterialTheme.spacing.medium)
                .draggable(
                    state =
                        rememberDraggableState {
                            dragged += it
                            onPull(dragged)
                            val past = abs(dragged) > threshold
                            if (past != armed) {
                                armed = past
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                    orientation = Orientation.Vertical,
                    onDragStarted = {
                        dragged = 0f
                        armed = false
                    },
                    onDragStopped = { velocity ->
                        when {
                            dragged < -threshold -> {
                                onOpenGallery()
                                onRelease(velocity)
                            }

                            dragged > threshold -> {
                                onDismiss(velocity)
                            }

                            else -> {
                                onRelease(velocity)
                            }
                        }
                    },
                ).clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = label,
                    onClick = onOpenGallery,
                ).semantics { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(width = MaterialTheme.spacing.extraLarge * 2, height = MaterialTheme.spacing.extraSmall)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.shapes.extraLarge),
        )
    }
}

@RequiresExtension(extension = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, version = EMBEDDED_PICKER_EXTENSION)
private fun galleryFeatureInfo(): EmbeddedPhotoPickerFeatureInfo =
    EmbeddedPhotoPickerFeatureInfo
        .Builder()
        .setCollapsedModeScrollingEnabled(true)
        .setMaxSelectionLimit(MAX_PICKED_MEDIA)
        .build()

/** The [options] as tiles in one row that scrolls sideways, [firstOption] on the first one's button. */
@Composable
private fun AttachOptionsRow(
    options: ImmutableList<AttachOption>,
    onPick: (AttachOption) -> Unit,
    modifier: Modifier = Modifier,
    firstOption: Modifier = Modifier,
) {
    val chips = options.filter { it != AttachOption.Gallery }
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = MaterialTheme.spacing.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
    ) {
        items(chips, key = { it }) { option ->
            AssistChip(
                onClick = { onPick(option) },
                label = { Text(stringResource(option.label)) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(option.icon),
                        contentDescription = null,
                        modifier = Modifier.size(AssistChipDefaults.IconSize),
                    )
                },
                modifier = if (option == chips.first()) firstOption else Modifier,
                colors =
                    AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        leadingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                border = null,
            )
        }
    }
}

internal const val EMBEDDED_PICKER_EXTENSION = 23

private const val HANDLE_DRAG_SLOPS = 3

@RequiresExtension(extension = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, version = EMBEDDED_PICKER_EXTENSION)
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@Composable
private fun GalleryPicker(
    open: Boolean,
    state: EmbeddedPhotoPickerState,
    extraHeight: () -> Float,
) {
    val base = MaterialTheme.sizes.inputPanelHeight
    val modifier =
        Modifier.fillMaxWidth().layout { measurable, constraints ->
            val height = base.roundToPx() + extraHeight().roundToInt()
            val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
    Box(modifier) {
        GalleryPlaceholder()
        if (open) {
            EmbeddedPhotoPicker(
                state = state,
                embeddedPhotoPickerFeatureInfo = remember { galleryFeatureInfo() },
                modifier = Modifier.fillMaxSize().clip(MaterialTheme.shapes.large),
            )
        }
    }
}

/**
 * Tonal tiles in the picker's grid, behind its surface: what the place shows until the system's picker has drawn its
 * thumbnails (`docs/DESIGN_SYSTEM.md` §11: tonal placeholders, no shimmer).
 */
@Composable
private fun GalleryPlaceholder() {
    val gap = MaterialTheme.spacing.extraSmall
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(
        modifier = Modifier.fillMaxSize().clipToBounds(),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        repeat(PLACEHOLDER_ROWS) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                repeat(PLACEHOLDER_COLUMNS) {
                    Box(Modifier.weight(1f).aspectRatio(1f).background(color, MaterialTheme.shapes.small))
                }
            }
        }
    }
}

private const val PLACEHOLDER_COLUMNS = 3
private const val PLACEHOLDER_ROWS = 6
