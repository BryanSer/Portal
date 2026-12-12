package app.samedream.nana.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

expect fun defaultServerBaseUrl(): String
expect fun buildInviteUrl(roomCode: String): String
expect fun buildAgentInviteUrl(roomCode: String): String
expect fun buildAgentGuideUrl(): String
expect fun copyTextToClipboard(text: String)
expect fun openExternalUrl(url: String)
expect fun saveLocalStorage(key: String, value: String)
expect fun loadLocalStorage(key: String): String?
expect fun removeLocalStorage(key: String)
expect fun setUrlHash(hash: String)

/**
 * Embeds a native browser DOM HTML block (via Compose WebElementView on wasmJs) so long,
 * non-animated text blocks (like rules prose, Japanese/Traditional tribute names, and links)
 * render with the browser's built-in system fonts at 0 KB extra webfont cost.
 */
@Composable
expect fun WebHtmlBlock(
    html: String,
    modifier: Modifier = Modifier,
)
