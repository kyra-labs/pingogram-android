package dev.kyralabs.pingogram.feature.settings.ui.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.link.rememberAppUriHandler
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.SettingsPageScaffold
import dev.kyralabs.pingogram.feature.settings.ui.tryOpen

/**
 * The Update page: hoists [UpdateViewModel], opens the links it asks for, and Android's page that lets Pingogram
 * install apps, after which it looks again whether it may. [onBack] leaves the page.
 */
@Composable
internal fun UpdateRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: UpdateViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = rememberAppUriHandler()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(UpdateEvent.Resumed) }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is UpdateEffect.OpenUrl -> {
                    uriHandler.tryOpen(effect.url)
                }

                UpdateEffect.InstallerNotOpened -> {
                    snackbarHostState.showSnackbar(
                        resources.getString(R.string.settings_update_installer_not_opened),
                    )
                }
            }
        }
    }
    UpdateScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onAllowInstalls = context::openInstallPermission,
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
}

/** Android's "Install unknown apps" page of Pingogram, or its app details if a system has no such page. */
private fun Context.openInstallPermission() {
    val app = Uri.fromParts("package", packageName, null)
    try {
        startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, app))
    } catch (_: ActivityNotFoundException) {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
        } catch (_: ActivityNotFoundException) {
            // No settings app to open; nothing else to do.
        }
    }
}

/**
 * Update (`docs/DESIGN_SYSTEM.md` §13.10): About's header with the version that can be had, or that there is none
 * newer; below it what went wrong or what Android wants to know, the changes, or the switch for the daily check; and
 * at the bottom, over the page as it scrolls, the one action that counts now ([UpdateActionArea]).
 */
@Composable
internal fun UpdateScreen(
    state: UpdateUiState,
    onEvent: (UpdateEvent) -> Unit,
    onAllowInstalls: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    SettingsPageScaffold(
        title = stringResource(R.string.settings_update_title),
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        bottomBar = { UpdateActionArea(state.content, onEvent, onAllowInstalls) },
    ) {
        UpdateHero(state)
        UpdateMessage(state.content)
        if (state.isProxyOn) UpdateProxyNote()
        val found = state.content as? UpdateContent.Found
        if (found == null) {
            UpdateSettings(state, onEvent)
        } else if (found.step != UpdateStep.NotAllowed) {
            // Before the first update only Android's question counts.
            UpdateNotes(found.update.notes)
        }
    }
}
