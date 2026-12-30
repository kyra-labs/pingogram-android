package dev.kyralabs.pingogram.feature.settings.ui.update

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.domain.model.AppUpdate

/**
 * What the Update page shows (`REQUIREMENTS.md` FR-X34).
 *
 * @property installedVersion the version that is running, e.g. `2.9.1`.
 * @property checksDaily whether Pingogram looks for updates by itself once a day.
 * @property lastChecked when GitHub was last asked with success, in words, or null if never.
 * @property isProxyOn whether a proxy is on, which checking by hand and downloading do not go through.
 */
@Immutable
data class UpdateUiState(
    val installedVersion: String,
    val content: UpdateContent = UpdateContent.Checking,
    val checksDaily: Boolean = true,
    val lastChecked: LastChecked? = null,
    val isProxyOn: Boolean = false,
)

/** When the last check was: today at [text], a time, or at [text], a date and a time. */
@Immutable
data class LastChecked(
    val text: String,
    val isToday: Boolean,
)

/** What there is to say about updates. */
@Immutable
sealed interface UpdateContent {
    /** GitHub is asked, and no update is known yet. */
    data object Checking : UpdateContent

    data object UpToDate : UpdateContent

    /** The last check by hand failed; [isConnectionLost] when GitHub was not reached at all. */
    data class CheckFailed(
        val isConnectionLost: Boolean,
    ) : UpdateContent

    /** [update] can be had; [step] is how far it is. */
    data class Found(
        val update: AppUpdate,
        val step: UpdateStep,
    ) : UpdateContent
}

/** How far an update is, which decides the page's one action. */
@Immutable
sealed interface UpdateStep {
    /** Nothing runs; a stopped download keeps what is there. */
    data object Available : UpdateStep

    data class Downloading(
        val bytes: Long,
    ) : UpdateStep

    /** The phone is offline; the download goes on by itself. */
    data class Waiting(
        val bytes: Long,
    ) : UpdateStep

    /** Downloaded and checked, but Android wants to know first that Pingogram may install apps. */
    data object NotAllowed : UpdateStep

    /** Downloaded and checked; [isInCall] turns "Install" off, as the update would end the call. */
    data class Ready(
        val isInCall: Boolean,
    ) : UpdateStep

    data object Installing : UpdateStep

    /** [problem] stopped it; [bytes] are on the phone. */
    data class Failed(
        val problem: UpdateProblem,
        val bytes: Long,
    ) : UpdateStep
}

/** What can go wrong with an update. */
enum class UpdateProblem { NoConnection, NoRoom, NotGenuine, NotInstalled }

/** What the user does on the Update page, handled by [UpdateViewModel.onEvent]. */
sealed interface UpdateEvent {
    /** "Check now", and "Try again" after a failed check. */
    data object Check : UpdateEvent

    data class SetChecksDaily(
        val enabled: Boolean,
    ) : UpdateEvent

    /** "What's new in 2.10.0": the installed version's release notes on GitHub. */
    data object OpenReleaseNotes : UpdateEvent

    /** "Download", and "Try again" after a failed download. */
    data object Download : UpdateEvent

    data object CancelDownload : UpdateEvent

    data object Install : UpdateEvent

    /** "Open the installer", after Android refused the update. */
    data object OpenInstaller : UpdateEvent

    /** The page is in front again, maybe back from Android's settings. */
    data object Resumed : UpdateEvent
}

/** One-off side effects of [UpdateViewModel], handled once by its route. */
sealed interface UpdateEffect {
    /** Opens [url] in the browser. */
    data class OpenUrl(
        val url: String,
    ) : UpdateEffect

    /** Says that the file could not be opened in Android's installer. */
    data object InstallerNotOpened : UpdateEffect
}
