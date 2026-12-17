package dev.kyralabs.pingogram.core.data.usecase

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.repository.MiniAppSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.domain.repository.WebViewSupportRepository
import dev.kyralabs.pingogram.core.domain.usecase.CheckMainMiniApp
import dev.kyralabs.pingogram.core.domain.usecase.MiniAppCheck
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Provider

/**
 * [CheckMainMiniApp] in its order: the setting, then WebView, then the bot, read from the active account (each call
 * asks for its repository, as an account switch replaces it). Nothing later is asked once one says no.
 */
class DefaultCheckMainMiniApp
    @Inject
    constructor(
        private val settings: MiniAppSettingsRepository,
        private val webView: WebViewSupportRepository,
        private val users: Provider<UserRepository>,
    ) : CheckMainMiniApp {
        override suspend fun check(botUserId: Long): MiniAppCheck =
            when {
                !settings.enabled.first() -> {
                    MiniAppCheck.MiniAppsOff
                }

                !webView.runsMiniApps() -> {
                    MiniAppCheck.NeedsWebView
                }

                else -> {
                    when (val read = users.get().getUser(botUserId)) {
                        is Outcome.Success -> read.value.miniAppCheck()
                        is Outcome.Failure -> MiniAppCheck.Failed(read.error)
                    }
                }
            }

        /** Telegram's reason where this bot is restricted for the user; otherwise its Mini App opens, with its name. */
        private fun User.miniAppCheck(): MiniAppCheck =
            if (restrictionReason.isNotEmpty()) {
                MiniAppCheck.Restricted(restrictionReason)
            } else {
                MiniAppCheck.Open(listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" "))
            }
    }
