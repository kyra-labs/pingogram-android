package dev.kyralabs.pingogram.feature.settings.ui.update

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateFile
import dev.kyralabs.pingogram.core.domain.model.AppUpdateNoteKind
import dev.kyralabs.pingogram.core.domain.model.AppUpdateNotes
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import kotlinx.collections.immutable.persistentListOf
import java.time.LocalDate

/** An update as a release names it, for previews and tests. */
internal val previewUpdate: AppUpdate =
    AppUpdate(
        versionName = "2.10.0",
        versionCode = 2_100_000,
        date = LocalDate.of(2027, 1, 5),
        notes =
            persistentListOf(
                AppUpdateNotes(
                    AppUpdateNoteKind.Added,
                    persistentListOf(
                        "Tap a message to open its menu, or let the menu open from the bottom",
                        "Choose which way to swipe to reply, or turn it off",
                        "See profile photos in full screen",
                    ),
                ),
                AppUpdateNotes(AppUpdateNoteKind.Changed, persistentListOf("A message's menu opens sooner")),
                AppUpdateNotes(AppUpdateNoteKind.Fixed, persistentListOf("Buttons no longer squeeze each other")),
            ),
        file = AppUpdateFile("pingogram-2.10.0-arm64-v8a.apk", size = 54_147_624, sha256 = ""),
    )

internal const val PREVIEW_BYTES = 31_000_000L

/** The page with [previewUpdate] at [step]. */
internal fun previewState(step: UpdateStep): UpdateUiState =
    UpdateUiState(installedVersion = "2.9.1", content = UpdateContent.Found(previewUpdate, step))

internal val previewUpToDate: UpdateUiState =
    UpdateUiState(
        installedVersion = "2.10.0",
        content = UpdateContent.UpToDate,
        lastChecked = LastChecked("9:41 AM", isToday = true),
    )

/** Every state of the page. */
internal class UpdatePreviewStates : PreviewParameterProvider<UpdateUiState> {
    override val values =
        sequenceOf(
            previewUpToDate.copy(content = UpdateContent.Checking),
            previewUpToDate,
            previewUpToDate.copy(content = UpdateContent.CheckFailed(isConnectionLost = true), isProxyOn = true),
            previewUpToDate.copy(content = UpdateContent.CheckFailed(isConnectionLost = false)),
            previewState(UpdateStep.Available),
            previewState(UpdateStep.Available).copy(isProxyOn = true),
            previewState(UpdateStep.Downloading(PREVIEW_BYTES)),
            previewState(UpdateStep.Waiting(PREVIEW_BYTES)),
            previewState(UpdateStep.NotAllowed),
            previewState(UpdateStep.Ready(isInCall = false)),
            previewState(UpdateStep.Ready(isInCall = true)),
            previewState(UpdateStep.Installing),
        ) + UpdateProblem.entries.map { previewState(UpdateStep.Failed(it, PREVIEW_BYTES)) }
}

@PingogramPreviews
@Composable
private fun UpdateScreenPreview(
    @PreviewParameter(UpdatePreviewStates::class) state: UpdateUiState,
) {
    PingogramPreview { UpdateScreen(state = state, onEvent = {}, onAllowInstalls = {}, onBack = {}) }
}
