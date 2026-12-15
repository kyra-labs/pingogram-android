package dev.kyralabs.pingogram.core.data.repository

import android.util.AndroidRuntimeException
import androidx.webkit.WebViewFeature
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.IO
import dev.kyralabs.pingogram.core.domain.repository.WebViewSupportRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * [WebViewSupportRepository] on androidx.webkit's own checks ([WebViewFeature.isFeatureSupported]), never a parsed
 * version: whether WebView has [WebViewFeature.WEB_MESSAGE_LISTENER] and [WebViewFeature.DOCUMENT_START_SCRIPT].
 * The first check loads WebView, so it runs on [io]. A device without WebView (none installed, or it is disabled)
 * throws Android's `MissingWebViewPackageException`, an [AndroidRuntimeException]: it runs no Mini Apps.
 */
class AndroidWebViewSupportRepository internal constructor(
    private val io: CoroutineDispatcher,
    private val isFeatureSupported: (String) -> Boolean,
) : WebViewSupportRepository {
    @Inject
    constructor(
        @Dispatcher(IO) io: CoroutineDispatcher,
    ) : this(io, WebViewFeature::isFeatureSupported)

    override suspend fun runsMiniApps(): Boolean =
        withContext(io) {
            try {
                BRIDGE_FEATURES.all(isFeatureSupported)
            } catch (_: AndroidRuntimeException) {
                false
            }
        }

    private companion object {
        val BRIDGE_FEATURES = listOf(WebViewFeature.WEB_MESSAGE_LISTENER, WebViewFeature.DOCUMENT_START_SCRIPT)
    }
}
