package app.samedream.platform.web

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Keep the game heading centered, with a separate navigation row on narrow screens. */
@Composable
fun PortalHeader(
    modifier: Modifier = Modifier,
    showLink: Boolean = true,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val top = if (maxWidth < 540.dp) 48.dp else 0.dp
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = top),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
        if (showLink) PortalReturnLink(Modifier.align(Alignment.TopStart).size(108.dp, 44.dp))
    }
}

@Composable
internal expect fun PortalReturnLink(modifier: Modifier)
