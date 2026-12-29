package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TwoRowsTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.ui.component.AvatarShape
import dev.kyralabs.pingogram.core.ui.component.HiddenTitle
import dev.kyralabs.pingogram.core.ui.component.RoundBackButton
import dev.kyralabs.pingogram.core.ui.component.rememberPolygon
import dev.kyralabs.pingogram.core.ui.component.rememberTwoRowTitles
import dev.kyralabs.pingogram.core.ui.sticker.EmojiStatus
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.core.ui.sticker.customEmojiPattern
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.text.spokenList
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.SenderHue
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.rememberMorphShape
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.profile.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The profile's header (`docs/DESIGN_SYSTEM.md` §3.3, §6 "Profile header"): Material's large flexible top app bar,
 * built from its parts like the settings pages' medium one ([TwoRowsTopAppBar], whose title slot says which row it
 * fills), so the name takes `displaySmallEmphasized` on its expanded row and `titleLargeEmphasized` collapsed. The
 * expanded row holds the avatar above the name, centered, and the status
 * ("online" in `primary`, "last seen …", "bot") with the account's labels below it; the bar is that much taller than
 * the large flexible bar's own expanded height, and grows with the font scale. [scrollBehavior]
 * (`exitUntilCollapsedScrollBehavior`) collapses it as the page scrolls, to the name alone beside back.
 *
 * The avatar is a circle while the bar is expanded (a forum's a rounded square, `AvatarShape.ofChat`) and morphs into a
 * `MaterialShapes.Cookie9Sided` as it collapses
 * past half way, and back, on the motion scheme's default spatial spring (`rememberMorphShape`, which snaps with
 * reduced motion); the morph progress is read in the draw phase, and the collapse only flips a derived boolean.
 *
 * Transparent on the page's color. Without [onBack] there is no back button. [actions] go at the bar's end, told
 * whether the bar is collapsed past half way (the profile's Call shows only then, and its ⋮ menu always). A tap on the
 * picture opens its photo with [onOpenPhoto], where given; that picture also grows as the page is pulled down with
 * [pull] ([HeaderLayers]), as wide as the page the size of [sharpPhoto] that fills it.
 */
@Composable
internal fun ProfileTopBar(
    header: ProfileHeader?,
    scrollBehavior: TopAppBarScrollBehavior,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onOpenPhoto: ((photoId: Long) -> Unit)? = null,
    pull: HeaderPicturePull? = null,
    sharpPhoto: Photo? = null,
    actions: @Composable RowScope.(collapsed: Boolean) -> Unit = {},
) {
    val collapsing by remember(scrollBehavior) { derivedStateOf { scrollBehavior.state.collapsedFraction > HALF } }
    // Each row's title and the status only while that row can show (docs/PERFORMANCE.md, "Overdraw"): the hidden
    // copy held an emoji status that kept playing.
    val titles = rememberTwoRowTitles(scrollBehavior)
    val typography = MaterialTheme.typography
    val colors = TopAppBarDefaults.topAppBarColors(Color.Transparent, Color.Transparent)
    val parts = rememberHeaderParts(pull, scrollBehavior)
    val isLifted = pull?.isLifted == true
    val barBehavior =
        remember(scrollBehavior, pull) { pull?.let { scrollBehavior.withoutDrag() } ?: scrollBehavior }
    HeaderLayers(
        parts = parts,
        tint = profileTint(header?.profileColor),
        modifier = if (pull == null) modifier else modifier.dragsHeaderPicture(pull, scrollBehavior),
        layer = {
            if (isLifted && header != null) {
                PulledParts(parts, header, colors.titleContentColor, onOpenPhoto, sharpPhoto)
            }
        },
    ) {
        TwoRowsTopAppBar(
            title = { expanded ->
                if (header != null) {
                    if (!titles.shows(expanded)) {
                        HiddenTitle(
                            if (expanded) typography.displaySmallEmphasized else typography.titleLargeEmphasized,
                        )
                    } else if (expanded) {
                        ExpandedTitle(parts, isLifted, header, collapsing, onOpenPhoto)
                    } else {
                        ProfileName(header, expanded = false)
                    }
                }
            },
            subtitle = { expanded ->
                if (header != null && expanded && titles.shows(expanded = true)) {
                    Resting(parts.statusRest, isLifted) { parts.status(header) }
                }
            },
            navigationIcon = { if (onBack != null) ProfileBackButton(onBack) },
            actions = { actions(collapsing) },
            titleHorizontalAlignment = Alignment.CenterHorizontally,
            collapsedHeight = TopAppBarDefaults.LargeAppBarCollapsedHeight,
            expandedHeight = expandedHeight(),
            colors = colors,
            scrollBehavior = barBehavior,
        )
    }
}

/**
 * The header's tint for profile color [profileColor] (td_api.tl `profile_accent_color_id`): the tinted fill of the
 * theme's sender hue nearest the color ([LocalProfileHues], §13.12), the id picking one until TDLib announced the
 * colors; transparent without a profile color.
 */
@Composable
private fun profileTint(profileColor: Int?): Color =
    if (profileColor == null || profileColor < 0) Color.Transparent else profileHue(profileColor).tinted.container

/** The theme's sender hue of profile color [profileColor], 0 or more ([profileTint]). */
@Composable
private fun profileHue(profileColor: Int): SenderHue =
    MaterialTheme.pingogramColors.senderHues[LocalProfileHues.current[profileColor] ?: profileColor]

/**
 * The bar's expanded height, as much as its expanded row holds in the current font scale: the collapsed row, then the
 * avatar, `spacing.medium`, the name's line, the status's line and `spacing.extraLarge` under it ([ProfileSubtitle]).
 * The lines are measured as the text lays them out (taller than their line height at large font scales), once per
 * style and density. The large flexible bar sets that row on its bottom edge, so the avatar starts right under the
 * collapsed row.
 */
@Composable
private fun expandedHeight(): Dp {
    val typography = MaterialTheme.typography
    val spacing = MaterialTheme.spacing
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val name = typography.displaySmallEmphasized.userContent
    val status = typography.bodyLarge
    val lines =
        remember(name, status, density) {
            with(density) {
                val nameLine = measurer.measure(LINE_SAMPLE, name, maxLines = 1).size.height
                val statusLine = measurer.measure(LINE_SAMPLE, status, maxLines = 1).size.height
                (nameLine + statusLine).toDp()
            }
        }
    return TopAppBarDefaults.LargeAppBarCollapsedHeight + MaterialTheme.sizes.avatarProfile + lines +
        spacing.medium + spacing.extraLarge
}

/**
 * The bar's back button. Its circle starts on the window margin, past the bar's own `spacing.extraSmall`
 * (`docs/DESIGN_SYSTEM.md` §6 "Profile header", §13.10 "Top bar").
 */
@Composable
private fun ProfileBackButton(onBack: () -> Unit) {
    val spacing = MaterialTheme.spacing
    RoundBackButton(
        label = stringResource(R.string.profile_back),
        onClick = onBack,
        modifier = Modifier.padding(start = spacing.windowMarginCompact - spacing.extraSmall),
    )
}

/**
 * The name, a heading: [expanded], under the picture, in `displaySmallEmphasized`, up to two lines and smaller rather
 * than cut off at large font scales; collapsed in `titleLargeEmphasized` on one line. A verified badge follows it in
 * `primary`.
 */
@Composable
internal fun ProfileName(
    header: ProfileHeader,
    expanded: Boolean,
) {
    val name = header.name.resolve()
    val typography = MaterialTheme.typography
    val style = if (expanded) typography.displaySmallEmphasized else typography.titleLargeEmphasized
    val verified = stringResource(R.string.profile_badge_verified)
    val resources = LocalResources.current
    Row(
        modifier =
            Modifier.semantics(mergeDescendants = true) {
                heading()
                if (header.isVerified) contentDescription = spokenList(resources, listOf(name, verified))
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
    ) {
        Text(
            text = name,
            modifier = Modifier.weight(1f, fill = false),
            maxLines = if (expanded) EXPANDED_TITLE_MAX_LINES else 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            autoSize = if (expanded) TextAutoSize.StepBased(maxFontSize = style.fontSize) else null,
            style = style.userContent,
        )
        if (header.isVerified) {
            Icon(
                painter = painterResource(UiR.drawable.ic_verified_filled),
                contentDescription = null,
                modifier = Modifier.size(MaterialTheme.sizes.inlineIcon),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        EmojiStatus(header.emojiStatusId, large = expanded)
    }
}

/**
 * The header's picture ([ProfileHeaderPicture]), cut to the shape that morphs while [collapsing], with the header's
 * background emoji as a pattern beside it, where there is one ([rememberPatternInk]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ProfileAvatar(
    header: ProfileHeader,
    collapsing: Boolean,
    onOpenPhoto: ((photoId: Long) -> Unit)?,
    pull: HeaderPicturePull?,
    sharpPhoto: Photo?,
) {
    val size = MaterialTheme.sizes.avatarProfile
    val start = header.avatarShape.rememberPolygon(size)
    val shape = rememberMorphShape(start, MaterialShapes.Cookie9Sided, morphed = collapsing)
    val renderer = LocalCustomEmoji.current
    val ink = rememberPatternInk(header)
    val pattern =
        if (renderer != null && ink != null) {
            Modifier.customEmojiPattern(renderer, header.backgroundEmojiId, ink, size) {
                1f - (pull?.progress ?: 0f) / PATTERN_GONE_AT
            }
        } else {
            Modifier
        }
    ProfileHeaderPicture(header, header.name.resolve(), shape, pattern, collapsing, onOpenPhoto, pull, sharpPhoto)
}

/**
 * The color of the header's background emoji pattern (td_api.tl `profile_background_custom_emoji_id`) beside the
 * avatar: the ink of its profile color's hue (§13.12, owner decision 2026-12-19). The pattern is decorative and stays
 * within the avatar's height, so never behind the name, the status or the pills. Null without a profile color or the
 * emoji: no pattern.
 */
@Composable
private fun rememberPatternInk(header: ProfileHeader): ColorProducer? {
    val ink =
        if (header.backgroundEmojiId == 0L ||
            header.profileColor < 0
        ) {
            null
        } else {
            profileHue(header.profileColor).ink
        }
    return remember(ink) { ink?.let { color -> ColorProducer { color } } }
}

/**
 * The status under the name ("online" in `primary`, anything else in `onSurfaceVariant`) in `bodyLarge`, then the
 * account's labels: "Premium" on `tertiaryContainer` (a status, never an offer), "Scam" or "Fake" on `errorContainer`;
 * `spacing.extraLarge` under it, inside the header's tint, before its bottom edge.
 */
@Composable
internal fun ProfileSubtitle(header: ProfileHeader) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.padding(bottom = MaterialTheme.spacing.extraLarge),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        header.status?.let { status ->
            Text(
                text = status.resolve(),
                // At large font scales a long status ends in an ellipsis rather than pushing the labels out.
                modifier = Modifier.weight(1f, fill = false),
                color = if (header.isOnline) colors.primary else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (header.isPremium) {
            ProfileLabel(
                stringResource(R.string.profile_badge_premium),
                colors.tertiaryContainer,
                colors.onTertiaryContainer,
            )
        }
        when (header.warning) {
            ProfileWarning.Scam -> {
                ProfileLabel(
                    stringResource(R.string.profile_badge_scam),
                    colors.errorContainer,
                    colors.onErrorContainer,
                )
            }

            ProfileWarning.Fake -> {
                ProfileLabel(
                    stringResource(R.string.profile_badge_fake),
                    colors.errorContainer,
                    colors.onErrorContainer,
                )
            }

            null -> {}
        }
    }
}

/** A label after the status: `labelMediumEmphasized` on a pill of [container]. */
@Composable
internal fun ProfileLabel(
    text: String,
    container: Color,
    content: Color,
) {
    val spacing = MaterialTheme.spacing
    Text(
        text = text,
        modifier =
            Modifier
                .background(container, CircleShape)
                .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
        color = content,
        maxLines = 1,
        style = MaterialTheme.typography.labelMediumEmphasized,
    )
}

/** The lines the name may take on the bar's expanded row, as Material's flexible bars wrap a title. */
private const val EXPANDED_TITLE_MAX_LINES = 2

/** The text whose line [expandedHeight] measures: its height is the line's, whatever the name or status says. */
private const val LINE_SAMPLE = " "

/** How far the picture is pulled when the pattern beside it has faded out. */
private const val PATTERN_GONE_AT = 0.4f

/** How far the bar collapses before the avatar morphs. */
private const val HALF = 0.5f
