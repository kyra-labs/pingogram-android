package dev.kyralabs.pingogram.buildlogic

import java.net.URI
import java.net.URISyntaxException
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Which builds of `:app` may update themselves from GitHub's releases (`docs/RELEASE.md`, "In-app updates"): the APKs
 * of `release`, and `benchmarkRelease` when [feed] names an address to try the updater with. Google Play forbids it to
 * the apps it installs, so a build that packages a [bundle] never may, nor do the unsigned APKs that stores sign.
 */
class SelfUpdate(
    private val bundle: Boolean,
    private val unsignedRelease: Boolean,
    feed: String?,
) {
    /** The value of [FEED_PROPERTY], or null when it is not set. */
    val feed: String? = feed?.takeIf(String::isNotBlank)?.also(::requireReachable)

    fun isEnabled(buildType: String?): Boolean =
        when {
            bundle -> false
            buildType == RELEASE -> !unsignedRelease
            buildType == FEED_BUILD_TYPE -> feed != null
            else -> false
        }

    /**
     * The address About's "Support Pingogram" opens in a build of [buildType], or null where the build has no such row:
     * only the APKs that update themselves, GitHub's, carry it. A store's build or bundle holds no donation link
     * (`docs/PLAY_STORE.md` §1, Donations).
     */
    fun supportUrl(buildType: String?): String? = SUPPORT_URL.takeIf { isEnabled(buildType) }

    /** Why [variant] of [buildType] cannot be built at all as asked, or null when it can. */
    fun refusal(
        variant: String,
        buildType: String?,
    ): String? =
        "-P$FEED_PROPERTY is only for trying the updater with $FEED_BUILD_TYPE, not for $variant. Leave it out."
            .takeIf { feed != null && buildType != FEED_BUILD_TYPE }

    /** Why [variant] of [buildType] cannot be packaged as a bundle as asked, or null when it can. */
    fun bundleRefusal(
        variant: String,
        buildType: String?,
    ): String? =
        when {
            feed != null -> {
                "-P$FEED_PROPERTY is only for APKs, not for the bundle of $variant. Leave it out."
            }

            isEnabled(buildType) -> {
                "$FORBIDDEN Ask for the bundle of $variant by its task's full name, " +
                    "`bundle${variant.replaceFirstChar(Char::uppercaseChar)}`, which leaves the updater out."
            }

            else -> {
                null
            }
        }

    companion object {
        /** The address the updater reads instead of GitHub's, for trying it on a phone. */
        const val FEED_PROPERTY = "pingogram.updateFeed"

        /** Lets an app update itself without asking the user each time: the updater's, in `src/selfUpdate`. */
        const val PERMISSION = "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION"

        /** Where a voluntary donation to Pingogram's developer goes; it unlocks nothing (`docs/API_TERMS.md` 3.1). */
        const val SUPPORT_URL = "https://buymeacoffee.com/kyralabs"

        private const val RELEASE = "release"
        private const val FEED_BUILD_TYPE = "benchmarkRelease"
        private const val FORBIDDEN =
            "A bundle must not hold the in-app updater, which Google Play forbids (docs/PLAY_STORE.md §3)."
        private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

        /** Why a bundle of [variant] cannot have this [mergedManifest], or null when it can. */
        fun manifestRefusal(
            variant: String,
            mergedManifest: String,
        ): String? {
            if (!requestsPermission(mergedManifest)) return null
            return "$FORBIDDEN The merged manifest of $variant requests $PERMISSION. Declare it in " +
                "app/src/selfUpdate/AndroidManifest.xml only; if a library brings it, remove it with tools:node."
        }

        /** Reads the elements, as a comment may name the permission. */
        private fun requestsPermission(manifest: String): Boolean {
            val elements =
                DocumentBuilderFactory
                    .newInstance()
                    .apply { isNamespaceAware = true }
                    .newDocumentBuilder()
                    .parse(manifest.byteInputStream())
                    .getElementsByTagName("*")
            return (0 until elements.length)
                .map(elements::item)
                .filter { it.nodeName.startsWith("uses-permission") }
                .any { it.attributes.getNamedItemNS(ANDROID_NAMESPACE, "name")?.nodeValue == PERMISSION }
        }

        /** The app refuses cleartext to every other host than localhost, so it could never read such a [feed]. */
        private fun requireReachable(feed: String) {
            val address =
                try {
                    URI(feed)
                } catch (_: URISyntaxException) {
                    null
                }
            val reachable =
                when (address?.scheme) {
                    "https" -> address.host != null
                    "http" -> address.host == "localhost"
                    else -> false
                }
            require(reachable) {
                "-P$FEED_PROPERTY must be an https:// or an http://localhost address (with `adb reverse`), but is " +
                    "\"$feed\"."
            }
        }
    }
}
