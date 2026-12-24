package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.time.LocalDate

/** [DataStoreHolidaySnowRepository] on a real Preferences DataStore in a temporary file. */
class DataStoreHolidaySnowRepositoryTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun `it never fell at first, and the day it last fell is kept`() =
        runTest {
            val store =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { File(directory, "settings.preferences_pb") },
                )
            val repository = DataStoreHolidaySnowRepository(store)
            assertNull(repository.lastFell.first())

            repository.setLastFell(LocalDate.of(2026, 12, 31))
            repository.setLastFell(LocalDate.of(2027, 1, 1))

            assertEquals(LocalDate.of(2027, 1, 1), repository.lastFell.first())
            assertEquals(LocalDate.of(2027, 1, 1), DataStoreHolidaySnowRepository(store).lastFell.first())
        }

    @Test
    fun `a file that can be neither read nor written reads as never fallen, and saving does not fail`() =
        runTest {
            val broken =
                object : DataStore<Preferences> {
                    override val data: Flow<Preferences> = flow { throw IOException("unreadable") }

                    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                        throw IOException("disk full")
                }
            val repository = DataStoreHolidaySnowRepository(broken)

            repository.setLastFell(LocalDate.of(2026, 12, 24))

            assertNull(repository.lastFell.first())
        }
}
