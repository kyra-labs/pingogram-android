package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.domain.model.Contrast
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.component.performToggle
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import dev.kyralabs.pingogram.core.ui.theme.isDark
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.theme.themeColorScheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.core.ui.R as UiR

// The Appearance page's groups (docs/DESIGN_SYSTEM.md §13.10, owner decision 2026-11-19): how the app and its chats
// look and feel under the finger; how chats behave is on the Chats page.

/**
 * The page's groups: the sample conversation ([ChatPreview]), "Light and dark" with the three
 * modes as cards ([ThemeModeCards]) and AMOLED black, "Colors" with every color theme as a chip in a row that scrolls
 * sideways ([ColorThemeRow]) and the contrast, "Chat list" ([ChatListGroup]), "Chats" with the rows of
 * the Chat appearance page and of the wallpaper's ([ChatAppearanceItem], [ChatWallpaperItem]), and "Vibration" with
 * the switch for every vibration under the finger.
 */
@Composable
internal fun AppearanceContent(
    state: AppearanceUiState.Content,
    onEvent: (AppearanceEvent) -> Unit,
    pages: AppearancePages,
    wallpaperSchemes: WallpaperSchemes?,
    systemContrast: Contrast?,
) {
    val settings = state.settings
    SettingsGroup {
        item { shapes -> SettingsSegment(shapes) { ChatPreview(Modifier.clip(shapes.shape)) } }
    }
    SettingsGroup(title = stringResource(R.string.settings_section_light_dark)) {
        item { shapes ->
            SettingsSegment(shapes) {
                ThemeModeCards(settings, wallpaperSchemes) { onEvent(AppearanceEvent.SetThemeMode(it)) }
            }
        }
        item { shapes ->
            SwitchItem(
                title = stringResource(R.string.settings_amoled),
                summary = stringResource(R.string.settings_amoled_summary),
                checked = settings.amoled,
                shapes = shapes,
                onCheckedChange = { onEvent(AppearanceEvent.SetAmoled(it)) },
            )
        }
    }
    SettingsGroup(title = stringResource(R.string.settings_section_colors)) {
        item { shapes ->
            ColorThemeRow(settings, wallpaperSchemes, shapes, pages.onOpenColorTheme) {
                onEvent(AppearanceEvent.SetColorTheme(it))
            }
        }
        item { shapes ->
            ContrastItem(
                contrast = systemContrast ?: settings.contrast,
                followsSystem = systemContrast != null,
                fallbackTheme =
                    ColorThemeOption.Palette(settings.palette).takeIf {
                        wallpaperSchemes != null && settings.dynamicColor && settings.contrast != Contrast.Standard
                    },
                shapes = shapes,
                onSelect = { onEvent(AppearanceEvent.SetContrast(it)) },
            )
        }
    }
    ChatListGroup(state.chatList, onEvent)
    SettingsGroup(title = stringResource(R.string.settings_section_chats)) {
        item { shapes -> ChatAppearanceItem(settings.chat, shapes, pages.onOpenChatAppearance) }
        item { shapes ->
            ChatWallpaperItem(settings.chat.wallpaper, state.wallpapers, shapes, pages.onOpenWallpaper)
        }
    }
    SettingsGroup(title = stringResource(R.string.settings_section_vibration)) {
        item { shapes ->
            TouchVibrationItem(settings.touchVibration, shapes) { onEvent(AppearanceEvent.SetTouchVibration(it)) }
        }
    }
}

/**
 * The switch for every vibration under the finger, its own too: turned on, its row asks for the tick while everything
 * is still silent. So that tick comes once the theme plays again, as a sign that it works; only after a tap here, not
 * as the page opens with the switch on.
 */
@Composable
private fun TouchVibrationItem(
    checked: Boolean,
    shapes: ListItemShapes,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptics = LocalAppHaptics.current
    val playsAgain = haptics.isOn
    var owesTick by remember { mutableStateOf(false) }
    LaunchedEffect(playsAgain) {
        if (playsAgain && owesTick) {
            owesTick = false
            haptics.performToggle(checked = true)
        }
    }
    SwitchItem(
        title = stringResource(R.string.settings_touch_vibration),
        summary = stringResource(R.string.settings_touch_vibration_summary),
        checked = checked,
        shapes = shapes,
        onCheckedChange = {
            owesTick = it && !haptics.isOn
            onCheckedChange(it)
        },
    )
}

/** "Reset" at the end of the page's top bar: a tonal button, with Undo in its snackbar. */
@Composable
internal fun ResetAppearanceButton(onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes()) {
        Text(stringResource(R.string.settings_appearance_reset))
    }
}

/**
 * The color themes as chips ([ThemeChip]) in a row that scrolls sideways, the wallpaper's colors first where the
 * device offers them, the chosen one morphed into a cookie; below them the chosen theme's name in the emphasized
 * weight, whether the wallpaper's colors are on, and "All themes", which opens the Theme page with its preview.
 */
@Composable
private fun ColorThemeRow(
    settings: AppearanceSettings,
    wallpaperSchemes: WallpaperSchemes?,
    shapes: ListItemShapes,
    onOpenThemes: () -> Unit,
    onSelect: (ColorThemeOption) -> Unit,
) {
    val selected = settings.colorTheme(wallpaperAvailable = wallpaperSchemes != null)
    val dark = settings.themeMode.isDark()
    val spacing = MaterialTheme.spacing
    SettingsSegment(shapes) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup()
                    .padding(start = spacing.large, end = spacing.large, top = spacing.large),
            horizontalArrangement = Arrangement.spacedBy(spacing.medium),
        ) {
            if (wallpaperSchemes != null) {
                ThemeChip(
                    scheme = if (dark) wallpaperSchemes.dark else wallpaperSchemes.light,
                    name = ColorThemeOption.Wallpaper.name(),
                    selected = selected == ColorThemeOption.Wallpaper,
                    onClick = { onSelect(ColorThemeOption.Wallpaper) },
                )
            }
            ThemePalettes.forEach { palette ->
                val option = ColorThemeOption.Palette(palette)
                ThemeChip(
                    scheme = themeColorScheme(palette, dark, Contrast.Standard),
                    name = option.name(),
                    selected = selected == option,
                    onClick = { onSelect(option) },
                )
            }
        }
        ColorThemeCaption(selected, wallpaperAvailable = wallpaperSchemes != null, onOpenThemes)
    }
}

/**
 * Below the chips: the chosen theme's name in the emphasized weight, whether the wallpaper's colors are on, and
 * "All themes".
 */
@Composable
private fun ColorThemeCaption(
    selected: ColorThemeOption,
    wallpaperAvailable: Boolean,
    onOpenThemes: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = spacing.large, end = spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val name = selected.name()
        val status =
            when {
                !wallpaperAvailable || selected == ColorThemeOption.ChatWallpaper -> null
                selected == ColorThemeOption.Wallpaper -> stringResource(R.string.settings_wallpaper_colors_on)
                else -> stringResource(R.string.settings_wallpaper_colors_off)
            }
        Text(
            text =
                buildAnnotatedString {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) {
                        withStyle(MaterialTheme.typography.bodyMediumEmphasized.toSpanStyle()) { append(name) }
                    }
                    if (status != null) append(stringResource(R.string.settings_color_theme_status, status))
                },
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = onOpenThemes, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.settings_color_theme_all))
        }
    }
}
