package dev.kyralabs.pingogram.core.domain.model

import kotlin.math.roundToInt

/**
 * How conversations look (`REQUIREMENTS.md` FR-S1, Chat settings; `docs/DESIGN_SYSTEM.md` §3.2, §4): the size of
 * message text, the corners of bubbles and the wallpaper behind them. Part of [AppearanceSettings]; the defaults are
 * the conversation as it looks before the user changes anything.
 *
 * @property textScale what message text's size (`bodyLarge`) is multiplied by, [MIN_TEXT_SCALE]–[MAX_TEXT_SCALE] in
 *   steps of [TEXT_SCALE_STEP]; on top of the system's font scale.
 * @property bubbleCorners the shape scale's step for a bubble's round corners.
 * @property wallpaper what the conversation's messages sit on.
 * @property groupBubbles how the bubbles of a group's people are colored.
 * @property wallpaperDimming how much the account's photo or fill wallpaper is dimmed in dark theme, 0–100 percent
 *   ([MAX_WALLPAPER_DIMMING]), [DEFAULT_WALLPAPER_DIMMING] until the user changes it. Kept on the device: TDLib keeps
 *   a dimming only for a chat's own wallpaper (owner decision 2026-11-20, `docs/TDLIB.md` "Backgrounds").
 * @property headerStyle how much the conversation's top bar shows.
 * @property shouts whether a short word in capitals in a group shows large, without a bubble (`docs/DESIGN_SYSTEM.md`
 *   §13.6); on until the user turns it off.
 */
data class ChatAppearance(
    val textScale: Float = DEFAULT_TEXT_SCALE,
    val bubbleCorners: BubbleCorners = BubbleCorners.ExtraLarge,
    val wallpaper: ChatWallpaper = ChatWallpaper.None,
    val groupBubbles: GroupBubbles = GroupBubbles.Default,
    val wallpaperDimming: Int = DEFAULT_WALLPAPER_DIMMING,
    val headerStyle: ChatHeaderStyle = ChatHeaderStyle.Compact,
    val shouts: Boolean = true,
) {
    companion object {
        const val MAX_WALLPAPER_DIMMING = 100

        /** How much a wallpaper dims in dark theme before the user changes it (owner decision 2026-11-20). */
        const val DEFAULT_WALLPAPER_DIMMING = 30

        const val DEFAULT_TEXT_SCALE = 1f
        const val MIN_TEXT_SCALE = 0.75f
        const val MAX_TEXT_SCALE = 1.3f
        const val TEXT_SCALE_STEP = 0.05f

        /** [scale] on the nearest step within the range: what a stored or dragged value becomes. */
        fun textScaleOf(scale: Float): Float {
            if (scale.isNaN()) return DEFAULT_TEXT_SCALE
            val percent = (scale.coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE) * PERCENT).roundToInt()
            // In whole percents, so every step is the float nearest its value (0.75 + 11 × 0.05 is not 1.3).
            val step = (percent - MIN_PERCENT + STEP_PERCENT / 2) / STEP_PERCENT
            return (MIN_PERCENT + step * STEP_PERCENT) / PERCENT
        }

        private const val PERCENT = 100f
        private const val MIN_PERCENT = 75
        private const val STEP_PERCENT = 5
    }
}

/**
 * How a group's incoming bubbles are colored (`docs/DESIGN_SYSTEM.md` §13.6): [Default], for new users, as in private
 * chats, every bubble on the incoming color with the sender's name in it; [Tinted] each tinted toward its sender's hue,
 * the name inside in the hue's ink; [Vibrant] each filled with the hue, the name above it. Owner decision (2026-12-11):
 * the three options, replacing Automatic, which was vivid in groups of up to 50 members and tinted in larger ones.
 */
enum class GroupBubbles {
    Default,
    Tinted,
    Vibrant,
    ;

    /** Whether bubbles take their sender's hue at all. */
    val hasHues: Boolean get() = this != Default

    /** Whether a hued bubble is filled with its hue (else tinted toward it). */
    val isVibrant: Boolean get() = this == Vibrant
}

/**
 * How much the conversation's top bar shows (`docs/DESIGN_SYSTEM.md` §13.5, owner decision 2026-12-04): [Compact],
 * the default, a standard bar with the chat's avatar and name at its start and every other action in "More options";
 * [Detailed] the taller centred bar with a group's people and the chat's actions as buttons.
 */
enum class ChatHeaderStyle {
    Compact,
    Detailed,
}

/**
 * A bubble's round corners, as steps of the Material 3 Expressive shape scale (12, 16, 20, 28 and 32 dp). Where a
 * bubble meets another message of its group the corners stay `extraSmall` whatever this is. [ExtraLarge], the
 * default, makes a one-line bubble a full pill.
 */
enum class BubbleCorners {
    Medium,
    Large,
    LargeIncreased,
    ExtraLarge,
    ExtraLargeIncreased,
}

/**
 * The conversation's background: none (the conversation's `surface`), one of the theme's roles as a light tint, or a
 * gradient between two of them; never an image (image wallpapers are in the backlog). Drawn from the current theme,
 * so they follow the wallpaper's colors, the color theme, dark theme and contrast.
 */
enum class ChatWallpaper {
    None,
    Neutral,
    Primary,
    Secondary,
    Tertiary,
    PrimaryToTertiary,
    SecondaryToPrimary,
    TertiaryToSecondary,
    NeutralToPrimary,
}
