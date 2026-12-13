package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import dev.kyralabs.pingogram.core.domain.model.isTelegramLink
import dev.kyralabs.pingogram.core.ui.link.openUnchanged
import dev.kyralabs.pingogram.core.ui.link.rememberAppUriHandler

/**
 * Opens a tapped link of a message with the app's handler ([rememberUriOpener]), which opens Telegram's own links
 * ([isTelegramLink]) in Pingogram. Where [lift] shows the parts' menus (the conversation and its pinned page), any
 * other link, which leaves Pingogram, is asked about first ([MessageLiftState.askToOpen], [TappedLinkDialog]). A link
 * no app opens does nothing.
 */
@Composable
internal fun rememberLinkOpener(lift: MessageLiftState): LinkInteractionListener {
    val openUri = rememberUriOpener()
    return remember(openUri, lift) {
        LinkInteractionListener { link ->
            val url = (link as? LinkAnnotation.Url)?.url ?: return@LinkInteractionListener
            if (lift.showsPartMenus && !isTelegramLink(url)) lift.askToOpen(url) else openUri(url)
        }
    }
}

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
