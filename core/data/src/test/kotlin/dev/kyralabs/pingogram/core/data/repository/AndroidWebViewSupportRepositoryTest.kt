package dev.kyralabs.pingogram.core.data.repository

import android.util.AndroidRuntimeException
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.Executors

/** Whether WebView runs Mini Apps: both of androidx.webkit's features, asked off the main thread. */
@RunWith(RobolectricTestRunner::class)
class AndroidWebViewSupportRepositoryTest {
    private val asked = mutableListOf<String>()

    private fun repository(check: (String) -> Boolean): AndroidWebViewSupportRepository {
        val io = Executors.newSingleThreadExecutor { Thread(it, IO_THREAD) }.asCoroutineDispatcher()
        return AndroidWebViewSupportRepository(io) { feature ->
            // Without the " @coroutine#1" that coroutines' debug mode adds to the thread's name.
            asked += "$feature on ${Thread.currentThread().name.substringBefore(" @")}"
            check(feature)
        }
    }

    @Test
    fun `a WebView with the web message listener and document-start scripts runs Mini Apps`() =
        runBlocking {
            assertTrue(repository { true }.runsMiniApps())
            assertEquals(
                listOf(
                    "${WebViewFeature.WEB_MESSAGE_LISTENER} on $IO_THREAD",
                    "${WebViewFeature.DOCUMENT_START_SCRIPT} on $IO_THREAD",
                ),
                asked,
            )
        }

    @Test
    fun `a WebView without either feature runs none`() =
        runBlocking {
            assertFalse(repository { it != WebViewFeature.WEB_MESSAGE_LISTENER }.runsMiniApps())
            assertFalse(repository { it != WebViewFeature.DOCUMENT_START_SCRIPT }.runsMiniApps())
        }

    @Test
    fun `a device without WebView runs none`() =
        runBlocking {
            assertFalse(repository { throw AndroidRuntimeException("No WebView installed") }.runsMiniApps())
        }

    private companion object {
        const val IO_THREAD = "io"
    }
}
