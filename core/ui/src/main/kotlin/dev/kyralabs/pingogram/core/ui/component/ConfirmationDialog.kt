package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.R

/**
 * An `AlertDialog` that confirms a destructive action, shared by the features that ask before
 * something cannot be undone (`docs/DESIGN_SYSTEM.md` §6): [title], [text], "Cancel" ([onDismiss])
 * and [confirm] in `error` ([onConfirm]), both text buttons with the press morph.
 */
@Composable
fun ConfirmationDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(confirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.dialog_cancel))
            }
        },
        title = { Text(title) },
        text = { Text(text) },
    )
}
