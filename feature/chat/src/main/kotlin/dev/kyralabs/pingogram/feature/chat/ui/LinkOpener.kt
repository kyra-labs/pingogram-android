package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import dev.kyralabs.pingogram.core.domain.model.isTelegramLink
import dev.kyralabs.pingogram.core.ui.link.appLink
import dev.kyralabs.pingogram.core.ui.link.openUnchanged
import dev.kyralabs.pingogram.core.ui.link.rememberAppUriHandler

/**
 * Opens a tapped link of a message with the app's handler ([rememberUriOpener]), which opens Telegram's own links
 * ([isTelegramLink]) in Pingogram. Where [lift] shows the parts' menus (the conversation, its pinned and scheduled
 * pages), a link that leaves Pingogram for another site is asked about first ([asksBeforeOpening],
 * [MessageLiftState.askToOpen], [TappedLinkDialog]). A link no app opens does nothing.
 */
@Composable
internal fun rememberLinkOpener(lift: MessageLiftState): LinkInteractionListener {
    val openUri = rememberUriOpener()
    return remember(openUri, lift) {
        LinkInteractionListener { link ->
            val url = (link as? LinkAnnotation.Url)?.url ?: return@LinkInteractionListener
            if (lift.showsPartMenus && asksBeforeOpening(url)) lift.askToOpen(url) else openUri(url)
        }
    }
}

/** Opens [url] as tapping a link to it does with this listener ([rememberLinkOpener]). */
internal fun LinkInteractionListener.open(url: String) = onClick(appLink(url, styles = null, listener = this))

/**
 * Whether opening [url] asks first ("Open this link?"): any link but a Telegram link, which opens in Pingogram
 * ([isTelegramLink]), and an e-mail address or a phone number (`mailto:`, `tel:`), which only open the mail app or
 * the dialer (owner decision 2026-12-13).
 */
internal fun asksBeforeOpening(url: String): Boolean {
    val scheme = url.trim().substringBefore(':', missingDelimiterValue = "").lowercase()
    return !isTelegramLink(url) && scheme !in DIRECT_SCHEMES
}

/** The schemes of links that open at once, without asking: an e-mail address's and a phone number's. */
private val DIRECT_SCHEMES = setOf("mailto", "tel")

/**
 * Opens a URI with the app's handler ([rememberAppUriHandler]), [unchanged] exactly as given (a sponsored message's
 * link, [openUnchanged]); false if no app on the device opens it.
 */
@Composable
internal fun rememberUriOpener(unchanged: Boolean = false): (String) -> Boolean {
    val uriHandler = rememberAppUriHandler()
    return remember(uriHandler, unchanged) {
        { uri ->
            try {
                if (unchanged) uriHandler.openUnchanged(uri) else uriHandler.openUri(uri)
                true
            } catch (_: IllegalArgumentException) {
                // No app on the device opens it.
                false
            }
        }
    }
}
