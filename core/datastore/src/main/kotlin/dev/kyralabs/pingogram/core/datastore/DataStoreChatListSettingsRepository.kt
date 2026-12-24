package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettings
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.domain.repository.SwipeAction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ChatListSettingsRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]). Swipe actions and
 * the folder tabs' style are stored by name; a file that cannot be read, a missing key and an unknown name read as the
 * defaults.
 */
@Singleton
@Suppress("TooManyFunctions") // One setter per setting in ChatListSettingsRepository.
class DataStoreChatListSettingsRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : ChatListSettingsRepository {
        override val settings: Flow<ChatListSettings> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { preferences ->
                    val defaults = ChatListSettings()
                    ChatListSettings(
                        showStories = preferences[SHOW_STORIES] ?: defaults.showStories,
                        startSwipe = swipeActionOf(preferences[START_SWIPE]) ?: defaults.startSwipe,
                        endSwipe = swipeActionOf(preferences[END_SWIPE]) ?: defaults.endSwipe,
                        swipeChangesFolder = preferences[SWIPE_CHANGES_FOLDER] ?: defaults.swipeChangesFolder,
                        showEditFoldersButton = preferences[EDIT_FOLDERS_BUTTON] ?: defaults.showEditFoldersButton,
                        showChatTypeIcons = preferences[CHAT_TYPE_ICONS] ?: defaults.showChatTypeIcons,
                        folderTabStyle = folderTabStyleOf(preferences[FOLDER_TAB_STYLE]) ?: defaults.folderTabStyle,
                        catchUpIncludesMuted = preferences[CATCH_UP_INCLUDES_MUTED] ?: defaults.catchUpIncludesMuted,
                        showFolderTabCounters = preferences[FOLDER_TAB_COUNTERS] ?: defaults.showFolderTabCounters,
                        folderTabCountersIncludeMuted =
                            preferences[FOLDER_TAB_COUNTERS_INCLUDE_MUTED] ?: defaults.folderTabCountersIncludeMuted,
                        folderTabsAtBottom = preferences[FOLDER_TABS_AT_BOTTOM] ?: defaults.folderTabsAtBottom,
                        showDraftsButton = preferences[DRAFTS_BUTTON] ?: defaults.showDraftsButton,
                        showCatchUp = preferences[CATCH_UP] ?: defaults.showCatchUp,
                        showHolidayDecorations = preferences[HOLIDAY_DECORATIONS] ?: defaults.showHolidayDecorations,
                    )
                }.distinctUntilChanged()

        override suspend fun setShowStories(show: Boolean): Outcome<Unit> = dataStore.save { it[SHOW_STORIES] = show }

        override suspend fun setSwipeActions(
            start: SwipeAction,
            end: SwipeAction,
        ): Outcome<Unit> =
            dataStore.save {
                it[START_SWIPE] = start.name
                it[END_SWIPE] = end.name
            }

        override suspend fun setSwipeChangesFolder(changes: Boolean): Outcome<Unit> =
            dataStore.save { it[SWIPE_CHANGES_FOLDER] = changes }

        override suspend fun setShowEditFoldersButton(show: Boolean): Outcome<Unit> =
            dataStore.save { it[EDIT_FOLDERS_BUTTON] = show }

        override suspend fun setShowChatTypeIcons(show: Boolean): Outcome<Unit> =
            dataStore.save { it[CHAT_TYPE_ICONS] = show }

        override suspend fun setFolderTabStyle(style: FolderTabStyle): Outcome<Unit> =
            dataStore.save { it[FOLDER_TAB_STYLE] = style.name }

        override suspend fun setCatchUpIncludesMuted(include: Boolean): Outcome<Unit> =
            dataStore.save { it[CATCH_UP_INCLUDES_MUTED] = include }

        override suspend fun setShowFolderTabCounters(show: Boolean): Outcome<Unit> =
            dataStore.save { it[FOLDER_TAB_COUNTERS] = show }

        override suspend fun setFolderTabCountersIncludeMuted(include: Boolean): Outcome<Unit> =
            dataStore.save { it[FOLDER_TAB_COUNTERS_INCLUDE_MUTED] = include }

        override suspend fun setFolderTabsAtBottom(atBottom: Boolean): Outcome<Unit> =
            dataStore.save { it[FOLDER_TABS_AT_BOTTOM] = atBottom }

        override suspend fun setShowDraftsButton(show: Boolean): Outcome<Unit> =
            dataStore.save { it[DRAFTS_BUTTON] = show }

        override suspend fun setShowCatchUp(show: Boolean): Outcome<Unit> = dataStore.save { it[CATCH_UP] = show }

        override suspend fun setShowHolidayDecorations(show: Boolean): Outcome<Unit> =
            dataStore.save { it[HOLIDAY_DECORATIONS] = show }
    }

/**
 * Applies [change] to the settings file: [Outcome.Failure] when it cannot be written. Outside the repository, which
 * has a setter per setting.
 */
private suspend fun DataStore<Preferences>.save(change: (MutablePreferences) -> Unit): Outcome<Unit> =
    try {
        edit(change)
        Outcome.Success(Unit)
    } catch (error: IOException) {
        Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
    }

private fun swipeActionOf(name: String?): SwipeAction? = SwipeAction.entries.firstOrNull { it.name == name }

private fun folderTabStyleOf(name: String?): FolderTabStyle? = FolderTabStyle.entries.firstOrNull { it.name == name }

// The keys in the settings file; renaming one loses what users saved under it.
private val SHOW_STORIES = booleanPreferencesKey("chat_list.show_stories")
private val START_SWIPE = stringPreferencesKey("chat_list.swipe_start")
private val END_SWIPE = stringPreferencesKey("chat_list.swipe_end")
private val SWIPE_CHANGES_FOLDER = booleanPreferencesKey("chat_list.swipe_changes_folder")
private val EDIT_FOLDERS_BUTTON = booleanPreferencesKey("chat_list.edit_folders_button")
private val CHAT_TYPE_ICONS = booleanPreferencesKey("chat_list.chat_type_icons")
private val FOLDER_TAB_STYLE = stringPreferencesKey("chat_list.folder_tab_style")
private val CATCH_UP_INCLUDES_MUTED = booleanPreferencesKey("chat_list.catch_up_includes_muted")
private val FOLDER_TAB_COUNTERS = booleanPreferencesKey("chat_list.folder_tab_counters")
private val FOLDER_TAB_COUNTERS_INCLUDE_MUTED =
    booleanPreferencesKey("chat_list.folder_tab_counters_include_muted")
private val FOLDER_TABS_AT_BOTTOM = booleanPreferencesKey("chat_list.folder_tabs_at_bottom")
private val DRAFTS_BUTTON = booleanPreferencesKey("chat_list.drafts_button")
private val CATCH_UP = booleanPreferencesKey("chat_list.catch_up")
private val HOLIDAY_DECORATIONS = booleanPreferencesKey("chat_list.holiday_decorations")
