package dev.kyralabs.pingogram.feature.settings.ui.network

import android.content.Context
import android.content.res.Resources
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.SettingsRow
import kotlinx.coroutines.launch

/**
 * "Paste proxies": reads the clipboard's text only when tapped, and hands it to [ProxiesEvent.PasteProxies], which adds
 * every proxy link in it.
 */
@Composable
internal fun PasteProxiesRow(
    enabled: Boolean,
    shapes: ListItemShapes,
    onEvent: (ProxiesEvent) -> Unit,
) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    SettingsRow(
        title = stringResource(R.string.settings_proxy_paste),
        shapes = shapes,
        supportingContent = { Text(stringResource(R.string.settings_proxy_paste_summary)) },
        onClick = { scope.launch { onEvent(ProxiesEvent.PasteProxies(clipboard.text(context))) } },
        enabled = enabled,
    )
}

/** The text of every item of the clipboard, one per line; empty when it holds none. */
private suspend fun Clipboard.text(context: Context): String {
    val clip = getClipEntry()?.clipData ?: return ""
    return (0 until clip.itemCount).joinToString("\n") { clip.getItemAt(it).coerceToText(context) }
}

/** "Added 2 proxies", "1 was already in your list", or both. */
internal fun pastedMessage(
    resources: Resources,
    pasted: ProxiesEffect.Pasted,
): String {
    val added = resources.getQuantityString(R.plurals.settings_proxy_pasted, pasted.added, pasted.added)
    val known = resources.getQuantityString(R.plurals.settings_proxy_pasted_known, pasted.known, pasted.known)
    return when {
        pasted.known == 0 -> added
        pasted.added == 0 -> known
        else -> resources.getString(R.string.settings_proxy_pasted_both, added, known)
    }
}
