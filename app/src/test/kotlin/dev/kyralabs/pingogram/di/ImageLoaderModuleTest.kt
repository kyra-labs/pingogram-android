package dev.kyralabs.pingogram.di

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import coil3.ColorImage
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.decode.DataSource
import coil3.memory.MemoryCache
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FileUpload
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.testing.FakeAccountGraphs
import dev.kyralabs.pingogram.core.ui.image.TdlibFileFetcher
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.seconds

/**
 * The app's Coil image loader: TDLib files through the fetcher, from the account each image names or the active one,
 * cached in memory only, until another account becomes active or a TDLib closes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ImageLoaderModuleTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = RuntimeEnvironment.getApplication()

    // mainCoroutineContext
    @OptIn(ExperimentalCoilApi::class)
    @Test
    fun `loads TDLib files from disk, then from the memory cache, and never caches them on disk`() {
        val image = folder.newFile("photo.png")
        val bitmap = Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888)
        image.outputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 0, output) }
        val files = DownloadedFiles(mapOf(FILE_ID to image.path))
        // Coil resumes requests on the main thread, which this test blocks under Robolectric.
        val imageLoader =
            tdlibImageLoader(context, TdlibFileFetcher.Factory(files))
                .newBuilder()
                .mainCoroutineContext(Dispatchers.Unconfined)
                .build()

        val first = imageLoader.load(FILE_ID)
        val second = imageLoader.load(FILE_ID)

        assertEquals(DataSource.DISK, first.dataSource)
        assertEquals(DataSource.MEMORY_CACHE, second.dataSource)
        assertNull(imageLoader.diskCache)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `clears the memory cache when another account becomes active or any account's TDLib closes, and only then`() =
        runTest {
            val firstSteps = MutableSharedFlow<AuthStep>()
            val secondSteps = MutableSharedFlow<AuthStep>()
            val graphs =
                FakeAccountGraphs(
                    persistentListOf(
                        account(0, DownloadedFiles(emptyMap()), firstSteps),
                        account(1, DownloadedFiles(emptyMap()), secondSteps),
                    ),
                )
            val imageLoader = tdlibImageLoader(context, factoryOf(graphs))
            imageLoader.clearMemoryCacheOn(graphs.staleAccountFiles(), backgroundScope)
            runCurrent()
            val memoryCache = checkNotNull(imageLoader.memoryCache)

            fun cacheOne() {
                memoryCache[MemoryCache.Key("tdlib-file:$FILE_ID")] = MemoryCache.Value(ColorImage())
            }

            cacheOne()
            secondSteps.emit(AuthStep.LoggingOut)
            runCurrent()
            val afterLoggingOut = memoryCache.keys.size
            graphs.active.value = 1
            runCurrent()
            val afterSwitch = memoryCache.keys.size
            cacheOne()
            firstSteps.emit(AuthStep.Closed)
            runCurrent()

            assertEquals(1, afterLoggingOut)
            assertEquals(0, afterSwitch)
            assertTrue(memoryCache.keys.isEmpty())
        }

    @Test
    fun `keeps the most recently used quarter of the memory cache once the app's screens are out of sight`() =
        runTest {
            val imageLoader =
                ImageLoaderModule.imageLoader(
                    context,
                    FakeAccountGraphs(persistentListOf()),
                    backgroundScope,
                )
            val memoryCache = checkNotNull(imageLoader.memoryCache)
            val eighth = memoryCache.maxSize / 8
            repeat(4) { file ->
                memoryCache[MemoryCache.Key("tdlib-file:$file")] = MemoryCache.Value(ColorImage(size = eighth))
            }

            context.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN - 1)
            val beforeHidden = memoryCache.size
            context.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)

            assertEquals(4 * eighth, beforeHidden)
            assertEquals(2 * eighth, memoryCache.size)
        }

    @Test
    fun `the memory cache holds two full-screen pictures, at most a quarter of the memory class`() {
        // Phones at 1440 × 3120 and 1080 × 2400 with 256 MB; a tablet whose two screens pass a quarter of 64 MB.
        assertEquals(2L * 4 * 1440 * 3120, memoryCacheBytes(1440, 3120, memoryClassMb = 256))
        assertEquals(2L * 4 * 1080 * 2400, memoryCacheBytes(1080, 2400, memoryClassMb = 256))
        assertEquals(64L * 1024 * 1024 / 4, memoryCacheBytes(2960, 1848, memoryClassMb = 64))
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp-420dpi")
    fun `sizes the module's memory cache for the largest window, at two of its screens`() =
        runTest {
            shadowOf(context.getSystemService(ActivityManager::class.java)).setMemoryClass(256)
            val imageLoader =
                ImageLoaderModule.imageLoader(
                    context,
                    FakeAccountGraphs(persistentListOf()),
                    backgroundScope,
                )
            val (width, height) = context.largestWindowPx()
            val display = context.resources.displayMetrics

            assertEquals(display.widthPixels to display.heightPixels, width to height)
            assertEquals(2L * 4 * width * height, checkNotNull(imageLoader.memoryCache).maxSize)
        }

    private fun factoryOf(graphs: FakeAccountGraphs) =
        TdlibFileFetcher.Factory(
            filesOf = { slot -> graphs.repositories(slot)?.fileRepository() },
            activeSlot = { graphs.active.value },
        )

    private fun ImageLoader.load(fileId: Int): SuccessResult =
        runBlocking {
            withTimeout(10.seconds) {
                val request =
                    ImageRequest
                        .Builder(context)
                        .data(TdlibFileImage(fileId))
                        .size(SIZE_PX)
                        // Robolectric has no hardware bitmaps.
                        .allowHardware(false)
                        .build()
                val result = execute(request)
                check(result is SuccessResult) { "Not loaded: ${(result as ErrorResult).throwable}" }
                result
            }
        }

    private companion object {
        const val FILE_ID = 7
        const val SIZE_PX = 4
    }
}

/** Files that are on the device already, at the given paths. */
internal class DownloadedFiles(
    private val paths: Map<Int, String>,
) : FileRepository {
    val observed = mutableListOf<Int>()

    override fun observe(fileId: Int): Flow<FileState> {
        observed += fileId
        return paths[fileId]?.let { path -> flowOf(FileState.Downloaded(path, size = 0)) } ?: flowOf()
    }

    override fun observeUpload(fileId: Int): Flow<FileUpload> = flowOf()

    override suspend fun download(
        fileId: Int,
        priority: DownloadPriority,
    ): Outcome<Unit> = error("Already downloaded: $fileId")

    override suspend fun cancelDownload(fileId: Int): Outcome<Unit> = error("Not downloading: $fileId")

    override suspend fun cancelShownDownload(fileId: Int): Outcome<Unit> = error("Not downloading: $fileId")
}
