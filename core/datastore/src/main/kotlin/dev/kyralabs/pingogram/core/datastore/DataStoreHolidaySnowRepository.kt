package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import dev.kyralabs.pingogram.core.domain.repository.HolidaySnowRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [HolidaySnowRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]). A file that cannot be
 * read reads as never fallen, and one that cannot be written leaves the day unsaved: at worst, it snows twice.
 */
@Singleton
class DataStoreHolidaySnowRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : HolidaySnowRepository {
        override val lastFell: Flow<LocalDate?> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { it[LAST_FELL]?.let(LocalDate::ofEpochDay) }
                .distinctUntilChanged()

        override suspend fun setLastFell(day: LocalDate) {
            try {
                dataStore.edit { it[LAST_FELL] = day.toEpochDay() }
            } catch (_: IOException) {
                // It may fall once more today.
            }
        }
    }

// A key of the settings file; renaming it lets the snow fall once more that day.
private val LAST_FELL = longPreferencesKey("holiday_snow.last_fell")
