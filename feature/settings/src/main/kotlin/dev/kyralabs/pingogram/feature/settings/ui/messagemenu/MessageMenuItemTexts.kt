package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/** The action's name, as the menu has it. */
internal val MessageMenuItem.nameRes: Int
    @StringRes get() =
        when (this) {
            MessageMenuItem.Reactions -> R.string.settings_message_menu_reactions
            MessageMenuItem.SeenBy -> R.string.settings_message_menu_seen_by
            MessageMenuItem.ReplyElsewhere -> R.string.settings_message_menu_reply_elsewhere
            MessageMenuItem.RemindMe -> R.string.settings_message_menu_remind_me
            MessageMenuItem.Copy -> R.string.settings_message_menu_copy
            MessageMenuItem.Translate -> R.string.settings_message_menu_translate
            MessageMenuItem.Summarize -> R.string.settings_message_menu_summarize
            MessageMenuItem.AddToCalendar -> R.string.settings_message_menu_add_to_calendar
            MessageMenuItem.OpenInMaps -> R.string.settings_message_menu_open_in_maps
            MessageMenuItem.Listen -> R.string.settings_message_menu_listen
            MessageMenuItem.CopyLink -> R.string.settings_message_menu_copy_link
            MessageMenuItem.Forward -> R.string.settings_message_menu_forward
            MessageMenuItem.Edit -> R.string.settings_message_menu_edit
            MessageMenuItem.Pin -> R.string.settings_message_menu_pin
            MessageMenuItem.Bookmark -> R.string.settings_message_menu_bookmark
            MessageMenuItem.SaveToDownloads -> R.string.settings_message_menu_save_to_downloads
            MessageMenuItem.Select -> R.string.settings_message_menu_select
            MessageMenuItem.Report -> R.string.settings_message_menu_report
        }

/** What the switch covers, where the name alone doesn't say it. */
internal val MessageMenuItem.summaryRes: Int?
    @StringRes get() =
        when (this) {
            MessageMenuItem.Reactions -> R.string.settings_message_menu_reactions_summary
            MessageMenuItem.SeenBy -> R.string.settings_message_menu_seen_by_summary
            else -> null
        }

/** The action's icon in the menu. */
internal val MessageMenuItem.iconRes: Int
    @DrawableRes get() =
        when (this) {
            MessageMenuItem.Reactions -> UiR.drawable.ic_mood
            MessageMenuItem.SeenBy -> UiR.drawable.ic_done_all
            MessageMenuItem.ReplyElsewhere -> UiR.drawable.ic_chat_paste_go
            MessageMenuItem.RemindMe -> UiR.drawable.ic_alarm
            MessageMenuItem.Copy -> UiR.drawable.ic_content_copy
            MessageMenuItem.Translate -> UiR.drawable.ic_translate
            MessageMenuItem.Summarize -> UiR.drawable.ic_summarize
            MessageMenuItem.AddToCalendar -> UiR.drawable.ic_edit_calendar
            MessageMenuItem.OpenInMaps -> UiR.drawable.ic_location_on
            MessageMenuItem.Listen -> UiR.drawable.ic_graphic_eq
            MessageMenuItem.CopyLink -> UiR.drawable.ic_link
            MessageMenuItem.Forward -> UiR.drawable.ic_forward
            MessageMenuItem.Edit -> UiR.drawable.ic_edit
            MessageMenuItem.Pin -> UiR.drawable.ic_push_pin
            MessageMenuItem.Bookmark -> UiR.drawable.ic_bookmark
            MessageMenuItem.SaveToDownloads -> UiR.drawable.ic_download
            MessageMenuItem.Select -> UiR.drawable.ic_check_circle
            MessageMenuItem.Report -> UiR.drawable.ic_flag
        }
