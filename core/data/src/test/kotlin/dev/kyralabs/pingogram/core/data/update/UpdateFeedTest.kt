package dev.kyralabs.pingogram.core.data.update

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.SocketTimeoutException
import java.net.URL

/** What the app asks GitHub, where it lets itself be sent, and what it makes of the answer. */
@RunWith(RobolectricTestRunner::class)
class UpdateFeedTest {
    private val fake = FakeHttp { body = updateJson().toByteArray() }

    private fun TestScope.feed(addresses: UpdateAddresses = UpdateAddresses()) =
        UpdateFeed(addresses, UpdateHttp(addresses, fake::open), StandardTestDispatcher(testScheduler))

    @Test
    fun `asks for the newest release's file, and says nothing about the phone`() =
        runTest {
            val answer = feed().newestRelease()

            val request = fake.requests.single()
            assertEquals(MANIFEST, request.url.toString())
            assertEquals("GET", request.requestMethod)
            assertEquals(
                mapOf("User-Agent" to "Pingogram", "Accept-Encoding" to "identity"),
                request.sentHeaders,
            )
            assertEquals(listOf(10_000, 10_000), listOf(request.connectTimeout, request.readTimeout))
            assertFalse(request.instanceFollowRedirects)
            assertTrue(request.disconnected)
            assertEquals(UpdateFeedAnswer.Release(checkNotNull(UpdateManifestParser.parse(updateJson()))), answer)
        }

    @Test
    fun `follows GitHub to its file server`() =
        runTest {
            fake.redirects(MANIFEST, TAGGED, FILE_SERVER) { body = updateJson().toByteArray() }

            assertTrue(feed().newestRelease() is UpdateFeedAnswer.Release)
            assertEquals(listOf(MANIFEST, TAGGED, FILE_SERVER), fake.requests.map { it.url.toString() })
            assertTrue(fake.requests.all { it.disconnected && it.sentHeaders["User-Agent"] == "Pingogram" })
        }

    @Test
    fun `goes nowhere else`() =
        runTest {
            val elsewhere =
                listOf(
                    "http://github.com/kyra-labs/pingogram-android/releases/download/v2.10.0/update.json",
                    "https://example.org/update.json",
                    "https://github.com.example.org/update.json",
                    "https://evilgithubusercontent.com/update.json",
                    "https://gist.github.com/update.json",
                    "https://github.com:8443/update.json",
                    "https://someone@github.com/update.json",
                    "//example.org/update.json",
                    "file:///data/local/tmp/update.json",
                )

            elsewhere.forEach { address ->
                fake.requests.clear()
                fake.redirects(MANIFEST, address) { body = updateJson().toByteArray() }

                assertEquals(address, UpdateFeedAnswer.NoConnection, feed().newestRelease())
                assertEquals(address, listOf(MANIFEST), fake.requests.map { it.url.toString() })
            }
        }

    @Test
    fun `gives up on redirects that never end or lead nowhere`() =
        runTest {
            fake.answer = {
                code = 302
                answerHeaders["Location"] = MANIFEST
            }
            assertEquals(UpdateFeedAnswer.NoConnection, feed().newestRelease())
            assertEquals(6, fake.requests.size)

            fake.answer = { code = 302 }
            assertEquals(UpdateFeedAnswer.NoConnection, feed().newestRelease())
        }

    @Test
    fun `tells no connection from an answer it cannot use`() =
        runTest {
            fake.answer = { failure = SocketTimeoutException("timeout") }
            assertEquals(UpdateFeedAnswer.NoConnection, feed().newestRelease())
            fake.answer = {
                body = updateJson().toByteArray()
                breaksAfter = 100
            }
            assertEquals(UpdateFeedAnswer.NoConnection, feed().newestRelease())

            fake.answer = { code = 404 }
            assertEquals(UpdateFeedAnswer.Unusable, feed().newestRelease())
            fake.answer = { body = updateJson { put("format", 2) }.toByteArray() }
            assertEquals(UpdateFeedAnswer.Unusable, feed().newestRelease())
        }

    @Test
    fun `reads 256 KB and no more`() =
        runTest {
            val json = updateJson().toByteArray()
            fake.answer = { body = json + ByteArray(UpdateFeed.MAX_BYTES - json.size) { ' '.code.toByte() } }
            assertTrue(feed().newestRelease() is UpdateFeedAnswer.Release)

            fake.answer = { body = json + ByteArray(UpdateFeed.MAX_BYTES - json.size + 1) { ' '.code.toByte() } }
            assertEquals(UpdateFeedAnswer.Unusable, feed().newestRelease())
        }

    @Test
    fun `builds the APK's address itself`() {
        val update =
            checkNotNull(
                checkNotNull(UpdateManifestParser.parse(updateJson()))
                    .updateFor(InstalledBuild(1, "foss", sdk = 36, abis = listOf("arm64-v8a"))),
            )

        assertEquals(
            "https://github.com/kyra-labs/pingogram-android/releases/download/v2.10.0/pingogram-2.10.0-arm64-v8a.apk",
            UpdateAddresses().apk(update).toString(),
        )
        assertEquals(
            "http://localhost:8000/pingogram-2.10.0-arm64-v8a.apk",
            UpdateAddresses(TEST_FEED).apk(update).toString(),
        )
    }

    @Test
    fun `a test build asks for the address it was given, and stays on that server`() =
        runTest {
            val addresses = UpdateAddresses(TEST_FEED)

            assertTrue(feed(addresses).newestRelease() is UpdateFeedAnswer.Release)
            assertEquals(listOf(TEST_FEED), fake.requests.map { it.url.toString() })
            assertFalse(addresses.allows(URL("http://localhost:9090/update.json")))
            assertFalse(addresses.allows(URL("https://localhost:8000/update.json")))
            assertFalse(addresses.allows(URL(MANIFEST)))
            assertFalse(UpdateAddresses().allows(URL(TEST_FEED)))
        }

    @Test
    fun `a test address may be a computer's own HTTPS server`() {
        val addresses = UpdateAddresses("https://example.org/pingogram/update.json")

        assertEquals("https://example.org/pingogram/update.json", addresses.manifest.toString())
        assertTrue(addresses.allows(URL("https://example.org/pingogram/pingogram-2.10.0-arm64-v8a.apk")))
        assertFalse(addresses.allows(URL("http://example.org/pingogram/update.json")))
        assertFalse(addresses.allows(URL(MANIFEST)))
    }

    private companion object {
        const val RELEASES = "https://github.com/kyra-labs/pingogram-android/releases"
        const val MANIFEST = "$RELEASES/latest/download/update.json"
        const val TAGGED = "$RELEASES/download/v2.10.0/update.json"
        const val TEST_FEED = "http://localhost:8000/update.json"
        const val FILE_SERVER = "https://release-assets.githubusercontent.com/github-production-release-asset/1?sp=r"
    }
}
