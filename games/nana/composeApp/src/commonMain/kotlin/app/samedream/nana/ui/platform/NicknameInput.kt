package app.samedream.nana.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Native text editing keeps browser font fallback and input-method composition available. */
@Composable
expect fun NicknameInput(
    value: String,
    onValueChange: (String) -> Unit,
    isVisible: Boolean = true,
    modifier: Modifier = Modifier,
)
