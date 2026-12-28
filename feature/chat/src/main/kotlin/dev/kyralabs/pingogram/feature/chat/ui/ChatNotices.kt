package dev.kyralabs.pingogram.feature.chat.ui

import android.content.Context
import android.content.res.Resources
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import dev.kyralabs.pingogram.core.ui.text.bidiIsolated
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.voice.voiceNoticeActionLabel
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Shows [message], the snackbar of [effect], with the action its effect has ([actionLabelOf]), which runs [onAction]
 * with the effect when tapped: after forwarding to one other chat ([ChatEffect.Forwarded.openChatId]) it opens the
 * chat, after saving one file ([SelectionEffect.Saved.open]) it opens the file (a snackbar follows if no app can, the
 * text [onAction] returns), before the storage permission it goes
 * on to ask for it, after a refusal it opens the app's settings; the same for the microphone a voice message needs.
 * "Mini Apps are off" ([ChatEffect.MiniAppsOff]) offers "Settings" (Settings → Chats), and an outdated WebView
 * ([ChatEffect.MiniAppsNeedWebView]) "Update" (its app page), each running [miniAppAction], where the app gives it. A
 * snackbar with an action stays until it is dismissed or replaced (Material's default). Returns once the snackbar is
 * gone.
 */
internal suspend fun SnackbarHostState.showNotice(
    message: String,
    effect: ChatEffect,
    resources: Resources,
    miniAppAction: (() -> Unit)? = null,
    onAction: (ChatEffect) -> String,
) {
    // Settings → Chats (LocalMiniAppSettingsLauncher) or WebView's app page (LocalWebViewUpdateLauncher).
    val miniAppLabel = miniAppActionLabel(effect)
    val miniApp = miniAppAction.takeIf { miniAppLabel != null }
    val label = if (miniApp != null) miniAppLabel else actionLabelOf(effect)
    val performed = showSnackbar(message, label?.let(resources::getString)) == SnackbarResult.ActionPerformed
    val next = if (performed && miniApp == null) onAction(effect) else ""
    if (performed) miniApp?.invoke()
    if (next.isNotEmpty()) showSnackbar(next)
}

/** The action of a Mini App's snackbar that the app gives: "Settings" or "Update"; null for other effects. */
@StringRes
private fun miniAppActionLabel(effect: ChatEffect): Int? =
    when (effect) {
        ChatEffect.MiniAppsOff -> UiR.string.mini_apps_settings
        ChatEffect.MiniAppsNeedWebView -> UiR.string.mini_apps_update_webview
        else -> null
    }

/** The action of [effect]'s snackbar; null where it has none. */
@StringRes
private fun actionLabelOf(effect: ChatEffect): Int? =
    when {
        effect is ChatEffect.Forwarded && effect.openChatId != null -> R.string.forward_open_chat
        effect is SelectionEffect.Saved && effect.open != null -> R.string.save_open
        effect == SelectionEffect.RequestStoragePermission -> R.string.save_storage_continue
        effect == SelectionEffect.StoragePermissionDenied -> R.string.save_storage_settings
        effect is VoiceEffect -> voiceNoticeActionLabel(effect)
        effect == TranscriptionEffect.ExplainMicrophone -> R.string.transcription_permission_allow
        effect == TranscriptionEffect.MicrophoneDenied -> R.string.transcription_permission_settings
        else -> null
    }

/**
 * The text of the snackbar of a [SelectionEffect]; empty where none shows. Copied messages go to the clipboard
 * through [copyText], under their senders and times ([copiedText]), with a snackbar before Android 13 ([copiedNotice]);
 * the storage permission is asked for at once through [requestStoragePermission] unless [showsStorageRationale],
 * which explains first.
 */
internal fun Context.selectionNotice(
    effect: SelectionEffect,
    resources: Resources,
    copyText: Context.(text: String) -> Unit,
    showsStorageRationale: Boolean,
    requestStoragePermission: () -> Unit,
): String =
    when (effect) {
        is SelectionEffect.CopyMessages -> {
            copyText(copiedText(effect.messages, resources))
            copiedNotice(resources)
        }

        SelectionEffect.LimitReached -> {
            resources.getQuantityString(R.plurals.selection_limit, MAX_SELECTED, MAX_SELECTED)
        }

        SelectionEffect.Reported -> {
            resources.getString(R.string.report_sent)
        }

        SelectionEffect.RequestStoragePermission -> {
            if (showsStorageRationale) {
                resources.getString(R.string.save_storage_rationale)
            } else {
                requestStoragePermission()
                ""
            }
        }

        SelectionEffect.StoragePermissionDenied -> {
            resources.getString(R.string.save_storage_denied)
        }

        SelectionEffect.Saving -> {
            resources.getString(R.string.save_downloading)
        }

        is SelectionEffect.Saved, is SelectionEffect.SavedToGallery,
        SelectionEffect.SaveFailed, SelectionEffect.GallerySaveFailed,
        -> {
            savedNotice(effect, resources)
        }
    }

/**
 * One snackbar once a save ended (`docs/DESIGN_SYSTEM.md` §6 "Selection mode"): "Saved to Downloads", "5 files saved to
 * Downloads", "3 photos and videos saved to the gallery", "4 of 5 files saved to Downloads" where some could not be,
 * that none could be, or that they went into Download/Pingogram instead of an unreachable folder ([fellBackNotice]).
 */
private fun savedNotice(
    effect: SelectionEffect,
    resources: Resources,
): String =
    when (effect) {
        is SelectionEffect.Saved -> {
            when {
                effect.unreachableFolder != null -> {
                    fellBackNotice(effect, effect.unreachableFolder, resources)
                }

                effect.count < effect.of -> {
                    resources.getQuantityString(R.plurals.save_done_partial, effect.of, effect.count, effect.of)
                }

                effect.count == 1 -> {
                    resources.getString(R.string.save_done)
                }

                else -> {
                    resources.getQuantityString(R.plurals.save_done_many, effect.count, effect.count)
                }
            }
        }

        is SelectionEffect.SavedToGallery -> {
            if (effect.count < effect.of) {
                resources.getQuantityString(R.plurals.save_gallery_partial, effect.of, effect.count, effect.of)
            } else {
                resources.getQuantityString(R.plurals.save_gallery_done, effect.count, effect.count)
            }
        }

        SelectionEffect.GallerySaveFailed -> {
            resources.getString(R.string.save_gallery_failed)
        }

        else -> {
            resources.getString(R.string.save_failed)
        }
    }

/**
 * "Couldn't reach Holiday; saved to Download/Pingogram" (`docs/DESIGN_SYSTEM.md` §6 "Downloads", "Folder and gallery"):
 * the files [effect] counts went there because the folder chosen for Downloads, [folder], could not be reached.
 */
private fun fellBackNotice(
    effect: SelectionEffect.Saved,
    folder: String,
    resources: Resources,
): String =
    when {
        effect.count < effect.of -> {
            resources.getQuantityString(R.plurals.save_fell_back_partial, effect.of, folder, effect.count, effect.of)
        }

        effect.count == 1 -> {
            resources.getString(R.string.save_fell_back, folder)
        }

        else -> {
            resources.getQuantityString(R.plurals.save_fell_back_many, effect.count, folder, effect.count)
        }
    }

/** The snackbar after a copy: none from Android 13 on, which confirms copies itself. */
internal fun copiedNotice(resources: Resources): String =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) resources.getString(R.string.message_copied) else ""

/**
 * Several messages as one text, as the official apps copy them: each under "Ada Lovelace, [Oct 19, 9:41 AM]" (its
 * sender and when it was sent, [scheduledTime]'s format), a blank line between them.
 */
internal fun Context.copiedText(
    messages: List<CopiedMessage>,
    resources: Resources,
): String =
    messages.joinToString(separator = "\n\n") { message ->
        val header =
            resources.getString(
                R.string.selection_copy_header,
                message.sender.resolve(resources),
                scheduledTime(message.date),
            )
        "$header\n${message.text}"
    }

/**
 * The snackbar after forwarding ([ChatEffect.Forwarded], [ChatEffect.ForwardFailed]): "Forwarded to Ada" for one
 * chat whose name the sheet showed, else "Forwarded to 3 chats"; or why it failed, with "Not forwarded to 2 chats."
 * first where other chats got the messages. Empty for other effects.
 */
internal fun forwardNotice(
    resources: Resources,
    effect: ChatEffect,
    showErrorDetails: Boolean,
): String =
    when (effect) {
        is ChatEffect.Forwarded -> {
            val title = effect.chatTitle
            if (title != null) {
                resources.getString(R.string.forward_done_to, title.resolve(resources).bidiIsolated()).bidiIsolated()
            } else {
                resources.getQuantityString(R.plurals.forward_done, effect.count, effect.count)
            }
        }

        is ChatEffect.ForwardFailed -> {
            val reason = errorMessage(resources, effect.error, showErrorDetails)
            if (effect.forwarded == 0) {
                reason
            } else {
                resources.getQuantityString(R.plurals.forward_failed_some, effect.failed, effect.failed, reason)
            }
        }

        else -> {
            ""
        }
    }
