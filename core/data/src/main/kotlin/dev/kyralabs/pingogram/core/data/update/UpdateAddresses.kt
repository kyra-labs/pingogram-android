package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import java.net.URL

/**
 * Where the updater may go: the releases of Pingogram's repository on GitHub, or, in a test build, [feed], the address
 * of an `update.json` with the APKs beside it, which the build has checked (`docs/RELEASE.md`, "In-app updates"). The
 * addresses are made here, never read from a file.
 */
internal class UpdateAddresses(
    feed: String = "",
) {
    private val testFeed: URL? = feed.takeIf(String::isNotEmpty)?.let(::URL)

    /** The newest release's `update.json`; GitHub never counts a pre-release as the latest. */
    val manifest: URL = testFeed ?: URL("$RELEASES/latest/download/update.json")

    /** The APK of [update]. */
    fun apk(update: AppUpdate): URL =
        testFeed?.let { URL(it, update.file.name) }
            ?: URL("$RELEASES/download/v${update.versionName}/${update.file.name}")

    /**
     * Whether a request may go to [url], first or redirected: GitHub and its file servers over HTTPS on the usual port,
     * and the test feed's own server.
     */
    fun allows(url: URL): Boolean {
        if (testFeed != null) {
            return url.protocol == testFeed.protocol && url.host == testFeed.host && url.port == testFeed.port
        }
        val host = url.host.lowercase()
        return url.protocol == "https" &&
            url.port in USUAL_PORTS &&
            url.userInfo == null &&
            (host == GITHUB || host.endsWith(FILE_SERVERS))
    }

    private companion object {
        const val GITHUB = "github.com"

        /** GitHub redirects a release's files to a host of this domain. */
        const val FILE_SERVERS = ".githubusercontent.com"
        const val RELEASES = "https://$GITHUB/kyra-labs/pingogram-android/releases"

        /** The port left out, or HTTPS's own. */
        val USUAL_PORTS = setOf(-1, 443)
    }
}
