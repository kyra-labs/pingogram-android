package dev.kyralabs.pingogram.feature.settings.ui.home

import androidx.annotation.StringRes
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.SettingsPage
import dev.kyralabs.pingogram.feature.settings.ui.SettingsSubPage
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * What settings search looks through (`docs/DESIGN_SYSTEM.md` §13.9): every group's entries, Edit profile and the
 * user's QR code, the pages above them ([SubPageEntries]), then single settings found by their own names
 * ([SettingEntries]).
 */
internal val SearchEntries: List<HomeEntry> by lazy {
    HomeGroups.flatMap { it.entries } + AccountEntries + SubPageEntries + SettingEntries
}

/**
 * Settings that search finds by their own names, not only by their page's: every switch and every choice, in the order
 * of their pages (`SettingsSearchSwitchesTest` reads the switches from the sources). Each has its page's title as its
 * summary (where it is) and its page's icon. A tap opens the page it is on.
 */
internal val SettingEntries: List<HomeEntry> by lazy {
    privacySettings() + folderAndChatSettings() + notificationSettings() + dataSettings() + looks()
}

/** Privacy and security's settings, and those of the pages above it. */
private fun privacySettings(): List<HomeEntry> =
    settings(
        SettingsPage.PrivacySecurity,
        R.string.settings_incognito_keyboard,
        R.string.settings_clean_links,
        R.string.settings_send_typing_status,
        R.string.settings_contact_sync,
        R.string.settings_frequent_contacts,
        R.string.settings_share_phone_number,
        R.string.settings_birthdays_row,
        R.string.settings_secret_chat_previews,
        R.string.settings_hide_phone_numbers,
        R.string.settings_show_ids,
        R.string.settings_direct_share,
    ) +
        settings(SettingsSubPage.LastSeen, R.string.settings_privacy_read_time) +
        settings(
            SettingsSubPage.PasscodeLock,
            R.string.settings_passcode_section_auto_lock,
            R.string.settings_passcode_biometric,
            R.string.settings_passcode_screen_lock,
            R.string.settings_passcode_hide_content,
        ) +
        settings(SettingsPage.ActiveSessions, R.string.settings_sessions_ttl_section) +
        settings(SettingsSubPage.DeleteAccount, R.string.settings_delete_account_section_ttl)

/** The settings of Folder tabs, Chats and the pages above it, Stickers and Focus. */
private fun folderAndChatSettings(): List<HomeEntry> =
    settings(
        SettingsSubPage.FolderTabs,
        R.string.settings_edit_folders_button,
        R.string.settings_folder_tabs_at_bottom,
        R.string.settings_folder_tab_counters,
        R.string.settings_folder_tab_counters_include_muted,
    ) +
        settings(
            SettingsPage.Chats,
            R.string.settings_enter_sends_hardware,
            R.string.settings_enter_sends_on_screen,
            R.string.settings_send_silently,
            R.string.settings_confirm_bot_commands,
            R.string.settings_mini_apps,
            R.string.settings_undo_redo,
            R.string.settings_listen,
            R.string.settings_skip_silence,
            R.string.settings_drafts_button,
            R.string.settings_catch_up,
            R.string.settings_unanswered_button,
            R.string.settings_unanswered_after,
            R.string.settings_compact_chat_list,
            R.string.settings_notes_and_names,
        ) +
        settings(SettingsSubPage.DoubleTapReaction, R.string.settings_quick_reaction) +
        settings(SettingsSubPage.SwipeActions, R.string.settings_swipe_changes_folder) +
        settings(SettingsSubPage.MutedWords, R.string.settings_muted_words_switch) +
        settings(
            SettingsSubPage.Cleanup,
            R.string.settings_cleanup_switch,
            R.string.settings_cleanup_months,
        ) +
        settings(SettingsSubPage.Transcription, R.string.settings_transcription_automatic) +
        settings(SettingsSubPage.RaiseToListen, R.string.settings_pause_when_lowered) +
        settings(
            SettingsPage.Stickers,
            R.string.settings_stickers_suggest,
            R.string.settings_stickers_loop,
            R.string.settings_stickers_open_packs,
        ) +
        settings(SettingsPage.Focus, R.string.settings_focus_in_chat_list)

/** The settings of Notifications, Reactions above it, and Keyword alerts. */
private fun notificationSettings(): List<HomeEntry> =
    settings(
        SettingsPage.Notifications,
        R.string.settings_notifications_all_accounts,
        R.string.settings_notifications_mentions,
        R.string.settings_notifications_pinned,
        R.string.settings_notifications_preview,
        R.string.settings_notifications_stories,
        R.string.settings_notifications_story_poster,
        R.string.settings_daily_digest,
        R.string.settings_contact_joined,
        // Found where the app offers them (SettingsSearchResults), as those from all accounts.
        R.string.settings_unified_push,
        R.string.settings_keep_connected,
    ) +
        settings(
            SettingsSubPage.ReactionNotifications,
            R.string.settings_reactions_preview,
            R.string.settings_reactions_messages,
            R.string.settings_reactions_stories,
            R.string.settings_reactions_poll_votes,
        ) +
        settings(
            SettingsPage.KeywordAlerts,
            R.string.settings_keyword_alerts_where,
            R.string.settings_keyword_alerts_when_muted,
            R.string.settings_keyword_alerts_in_chat_list,
        )

/** The settings of Data and storage, the proxies above it, Power saving and Backup. */
private fun dataSettings(): List<HomeEntry> =
    settings(
        SettingsPage.DataStorage,
        R.string.settings_downloads_keep_out_of_gallery,
        R.string.settings_photos_original,
        R.string.settings_call_data_saving,
        R.string.settings_prefer_ipv6,
    ) +
        settings(SettingsSubPage.Proxies, R.string.settings_proxy_auto_switch) +
        settings(
            SettingsPage.PowerSaving,
            R.string.settings_power_saving_stickers,
            R.string.settings_power_saving_autoplay,
            R.string.settings_power_saving_calls,
        ) +
        settings(SettingsPage.Backup, R.string.backup_automatic)

/** The settings of Appearance and the pages above it. */
private fun looks(): List<HomeEntry> =
    settings(
        SettingsPage.Appearance,
        R.string.settings_section_light_dark,
        R.string.settings_amoled,
        R.string.settings_color_theme_chat_wallpaper,
        R.string.settings_contrast,
        R.string.settings_chat_type_icons,
        R.string.settings_show_stories,
        R.string.settings_holiday_decorations,
    ) +
        settings(
            SettingsSubPage.ChatAppearance,
            R.string.settings_chat_text_size,
            R.string.settings_chat_bubble_corners,
            R.string.settings_chat_header,
            R.string.settings_group_bubbles,
            R.string.settings_shouts,
        ) +
        settings(
            SettingsSubPage.ChatWallpaper,
            R.string.settings_chat_wallpaper_dimming,
            R.string.settings_chat_wallpaper_blur,
        )

/** The settings called [titles] on [subPage], above a page of Settings home: a tap opens it, its parent below it. */
private fun settings(
    subPage: SettingsSubPage,
    @StringRes vararg titles: Int,
): List<HomeEntry> {
    val parent = parentEntry(subPage.parent)
    return titles.map { HomeEntry(HomeDestination.SubPage(subPage), it, subPageTitle(subPage), parent.icon) }
}

/** The settings called [titles] on [page], a page of Settings home. */
private fun settings(
    page: SettingsPage,
    @StringRes vararg titles: Int,
): List<HomeEntry> {
    val parent = parentEntry(page)
    return titles.map { HomeEntry(HomeDestination.Page(page), it, parent.title, parent.icon) }
}

/** Edit profile and the user's QR code, which the account card opens rather than a group. */
private val AccountEntries: List<HomeEntry> =
    listOf(
        page(
            SettingsPage.EditProfile,
            R.string.settings_edit_profile_button,
            R.string.settings_home_edit_profile_summary,
            UiR.drawable.ic_edit_filled,
        ),
        page(
            SettingsPage.MyQrCode,
            R.string.settings_my_qr_title,
            R.string.settings_home_qr_summary,
            UiR.drawable.ic_qr_code,
        ),
    )

/**
 * The pages above Settings home's pages that search finds, one per [SettingsSubPage]: each with its own title, its
 * parent page's title as its summary (where it is) and its parent's icon, so a word of the parent ("privacy") finds
 * them too. A tap opens the page with its parent below it.
 */
internal val SubPageEntries: List<HomeEntry> by lazy {
    SettingsSubPage.entries.map { subPage ->
        val parent = parentEntry(subPage.parent)
        HomeEntry(HomeDestination.SubPage(subPage), subPageTitle(subPage), parent.title, parent.icon)
    }
}

/** The entry of Settings home, or of the account card, that opens [page]. */
private fun parentEntry(page: SettingsPage): HomeEntry =
    (HomeGroups.flatMap { it.entries } + AccountEntries).first { it.destination == HomeDestination.Page(page) }

@StringRes
private fun subPageTitle(subPage: SettingsSubPage): Int =
    when (subPage) {
        SettingsSubPage.ColorTheme -> R.string.settings_color_theme
        SettingsSubPage.ChatAppearance -> R.string.settings_chat_appearance
        SettingsSubPage.ChatWallpaper -> R.string.settings_chat_wallpaper_row
        SettingsSubPage.DoubleTapReaction -> R.string.settings_double_tap
        SettingsSubPage.SwipeToReply -> R.string.settings_swipe_to_reply
        SettingsSubPage.MessageMenu -> R.string.settings_message_menu
        SettingsSubPage.SwipeActions -> R.string.settings_swipe_actions
        SettingsSubPage.ChatsShownFirst -> R.string.shown_first_title
        SettingsSubPage.MutedWords -> R.string.settings_muted_words
        SettingsSubPage.Cleanup -> R.string.settings_cleanup
        SettingsSubPage.Snippets -> R.string.settings_snippets
        SettingsSubPage.Transcription -> R.string.settings_transcription
        SettingsSubPage.RaiseToListen -> R.string.settings_raise_to_listen
        SettingsSubPage.FolderTabs -> R.string.settings_folder_tabs
        SettingsSubPage.PrivacyScreen -> R.string.settings_privacy_screen
        SettingsSubPage.TrendingStickers -> R.string.settings_stickers_trending
        SettingsSubPage.ArchivedStickers -> R.string.settings_stickers_archived
        SettingsSubPage.CustomEmoji -> R.string.settings_emoji
        SettingsSubPage.ReactionNotifications -> R.string.settings_reactions
        SettingsSubPage.AutoDownloadMobile -> R.string.settings_home_auto_download_mobile
        SettingsSubPage.AutoDownloadWiFi -> R.string.settings_home_auto_download_wifi
        SettingsSubPage.AutoDownloadRoaming -> R.string.settings_home_auto_download_roaming
        SettingsSubPage.Proxies -> R.string.settings_proxy
        SettingsSubPage.NetworkUsage -> R.string.settings_network_usage
        SettingsSubPage.Contributors -> R.string.settings_contributors_title
        SettingsSubPage.Licenses -> R.string.settings_about_licenses
        SettingsSubPage.Update -> R.string.settings_about_check_updates
        SettingsSubPage.LastSeen -> R.string.settings_privacy_last_seen
        SettingsSubPage.PhoneNumberPrivacy -> R.string.settings_privacy_phone_number
        SettingsSubPage.ProfilePhotoPrivacy -> R.string.settings_privacy_profile_photo
        SettingsSubPage.BioPrivacy -> R.string.settings_privacy_bio
        SettingsSubPage.BirthdayPrivacy -> R.string.settings_privacy_birthdate
        SettingsSubPage.ForwardedMessagesPrivacy -> R.string.settings_privacy_forwarded_messages
        SettingsSubPage.CallsPrivacy -> R.string.settings_privacy_calls
        SettingsSubPage.InvitationsPrivacy -> R.string.settings_privacy_chat_invites
        SettingsSubPage.VoiceMessagesPrivacy -> R.string.settings_privacy_voice_messages
        SettingsSubPage.NewChats -> R.string.settings_privacy_new_chats_question
        SettingsSubPage.BlockedUsers -> R.string.settings_blocked_users
        SettingsSubPage.Websites -> R.string.settings_websites
        SettingsSubPage.Passkeys -> R.string.settings_passkeys
        SettingsSubPage.TwoStepVerification -> R.string.settings_two_step_verification
        SettingsSubPage.PasscodeLock -> R.string.settings_passcode_lock
        SettingsSubPage.LockedChats -> R.string.locked_chats_title
        SettingsSubPage.AutoDelete -> R.string.settings_auto_delete
        SettingsSubPage.DeleteAccount -> R.string.settings_delete_account
        SettingsSubPage.LoginEmail -> R.string.settings_login_email
        SettingsSubPage.PersonalChannel -> R.string.settings_personal_channel
        SettingsSubPage.ProfileColor -> R.string.settings_profile_color
    }
