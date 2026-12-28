package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.compose.material3.Badge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.text.NumberFormat

/** A drawn chat's number of [unread] messages, in the digits of the app's language. */
@Composable
internal fun DemoBadge(unread: Int) {
    val colors = MaterialTheme.colorScheme
    Badge(containerColor = colors.primary, contentColor = colors.onPrimary) {
        Text(NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(unread))
    }
}
