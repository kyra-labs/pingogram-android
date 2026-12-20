package dev.kyralabs.pingogram.feature.profile.ui

import androidx.lifecycle.viewModelScope
import dev.kyralabs.pingogram.core.data.repository.TdlibAccentColorRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** [ProfileHuesViewModel] on the real repository: no hues before TDLib announces the colors, then each one's. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileHuesViewModelTest {
    private val client = FakeTdlibClient()
    private val created = mutableListOf<ProfileHuesViewModel>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    @Test
    fun `maps each announced profile color to the sender hue nearest its palette`() =
        runTest {
            val colors = TdlibAccentColorRepository(client, backgroundScope)
            advanceUntilIdle()
            val viewModel = ProfileHuesViewModel(colors).also { created += it }
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.hueIndices.collect {} }
            assertTrue(viewModel.hueIndices.value.isEmpty())

            client.emit(
                TdApi.UpdateProfileAccentColors(
                    arrayOf(profileColor(id = 0, light = BLUE_RGB), profileColor(id = 5, light = RED_RGB)),
                    intArrayOf(0, 5),
                ),
            )
            advanceUntilIdle()

            assertEquals(mapOf(0 to BLUE, 5 to RED), viewModel.hueIndices.value)
        }

    @Test
    fun `starts from the colors TDLib already announced`() =
        runTest {
            val colors = TdlibAccentColorRepository(client, backgroundScope)
            advanceUntilIdle()
            client.emit(TdApi.UpdateProfileAccentColors(arrayOf(profileColor(id = 3, light = RED_RGB)), intArrayOf(3)))
            advanceUntilIdle()

            val viewModel = ProfileHuesViewModel(colors).also { created += it }

            assertEquals(mapOf(3 to RED), viewModel.hueIndices.value)
        }

    private fun profileColor(
        id: Int,
        light: Int,
    ): TdApi.ProfileAccentColor {
        val palette = TdApi.ProfileAccentColors(intArrayOf(light), intArrayOf(), intArrayOf())
        return TdApi.ProfileAccentColor(id, palette, palette, 0, 0)
    }

    private companion object {
        // A deep blue and a deep red, and the places of the sender hues they look like (tools/theme's order).
        const val BLUE_RGB = 0x1565C0
        const val RED_RGB = 0xC62828
        const val RED = 0
        const val BLUE = 5
    }
}
