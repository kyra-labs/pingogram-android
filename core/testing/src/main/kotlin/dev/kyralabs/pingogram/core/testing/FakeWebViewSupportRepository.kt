package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.domain.repository.WebViewSupportRepository

/** [WebViewSupportRepository] answering [runsMiniApps], a WebView that runs them at first; counts the checks. */
class FakeWebViewSupportRepository(
    var runsMiniApps: Boolean = true,
) : WebViewSupportRepository {
    var checks = 0
        private set

    override suspend fun runsMiniApps(): Boolean {
        checks++
        return runsMiniApps
    }
}
