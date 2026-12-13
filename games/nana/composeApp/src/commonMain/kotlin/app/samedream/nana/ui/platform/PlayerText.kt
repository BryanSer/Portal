package app.samedream.nana.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit

// Native views sit above the Compose canvas. Hide background labels under dialogs.
internal val LocalPlayerTextVisible = compositionLocalOf { true }

/** Player-supplied text or a message containing it. Never interpreted as HTML. */
@Composable
internal expect fun PlayerText(
    text: String,
    fontSize: TextUnit,
    color: Color,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
    singleLine: Boolean = false,
    textAlign: TextAlign = TextAlign.Start,
)
