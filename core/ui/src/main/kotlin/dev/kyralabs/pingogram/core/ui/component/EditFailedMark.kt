package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.theme.sizes

/**
 * The error icon on an `errorContainer` circle, over a photo whose edit could not be applied
 * (`docs/adr/0054-photo-editor.md` §2). Decorative: the photo's description says it.
 */
@Composable
fun EditFailedMark(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .size(MaterialTheme.sizes.contentIcon)
                .background(MaterialTheme.colorScheme.errorContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_error),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}
