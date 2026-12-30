package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant

/**
 * The in-app updater's [AppUpdateRecord] in the app's settings ([SettingsDataStore]). A file that cannot be read and
 * missing keys read as the defaults. Made by hand, not by Hilt, so that R8 can drop it from the Play build
 * (`docs/adr/0056-in-app-updater.md`).
 */
class DataStoreAppUpdateStore(
    private val dataStore: DataStore<Preferences>,
) {
    val record: Flow<AppUpdateRecord> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { it.toRecord() }
            .distinctUntilChanged()

    suspend fun setChecksDaily(enabled: Boolean): Outcome<Unit> = write { it[CHECKS_DAILY] = enabled }

    /** GitHub answered at [time], with [release] if it is newer than the installed version. */
    suspend fun saveCheck(
        time: Instant,
        release: String?,
    ): Outcome<Unit> =
        write { preferences ->
            preferences[LAST_CHECKED] = time.toEpochMilli()
            preferences.remove(LAST_FAILED)
            if (release == null) preferences.remove(RELEASE) else preferences[RELEASE] = release
        }

    suspend fun saveFailure(time: Instant): Outcome<Unit> = write { it[LAST_FAILED] = time.toEpochMilli() }

    suspend fun hideCard(
        versionCode: Long,
        until: Instant,
    ): Outcome<Unit> =
        write { preferences ->
            preferences[HIDDEN_VERSION] = versionCode
            preferences[HIDDEN_UNTIL] = until.toEpochMilli()
        }

    private suspend fun write(change: (MutablePreferences) -> Unit): Outcome<Unit> =
        try {
            dataStore.edit(change)
            Outcome.Success(Unit)
        } catch (error: IOException) {
            Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
        }
}

private fun Preferences.toRecord() =
    AppUpdateRecord(
        checksDaily = this[CHECKS_DAILY] ?: true,
        lastCheckedAt = this[LAST_CHECKED]?.let(Instant::ofEpochMilli),
        lastFailedAt = this[LAST_FAILED]?.let(Instant::ofEpochMilli),
        release = this[RELEASE],
        hiddenVersionCode = this[HIDDEN_VERSION],
        hiddenUntil = this[HIDDEN_UNTIL]?.let(Instant::ofEpochMilli),
    )

// The keys in the settings file; renaming one loses what is saved under it.
private val CHECKS_DAILY = booleanPreferencesKey("updates.checks_daily")
private val LAST_CHECKED = longPreferencesKey("updates.last_checked")
private val LAST_FAILED = longPreferencesKey("updates.last_failed")
private val RELEASE = stringPreferencesKey("updates.release")
private val HIDDEN_VERSION = longPreferencesKey("updates.card_hidden_version")
private val HIDDEN_UNTIL = longPreferencesKey("updates.card_hidden_until")
