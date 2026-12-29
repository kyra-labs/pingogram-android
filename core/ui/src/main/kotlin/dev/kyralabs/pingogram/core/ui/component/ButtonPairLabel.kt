package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign

/**
 * The label of a button in a [ButtonPair]: a `Text` whose lines are centred in the button once it needs more than one,
 * which only a stacked button's can. On one line it is where every other button's label is: centring it too would move
 * it by up to a pixel, as Android rounds the place of a centred line.
 */
@Composable
fun ButtonPairLabel(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
) {
    var wraps by remember { mutableStateOf(false) }
    Text(
        text = text,
        modifier = modifier,
        textAlign = if (wraps) TextAlign.Center else null,
        onTextLayout = { wraps = it.lineCount > 1 },
        style = style,
    )
}
