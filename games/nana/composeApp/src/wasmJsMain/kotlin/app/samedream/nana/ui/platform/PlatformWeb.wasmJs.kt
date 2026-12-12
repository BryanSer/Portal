package app.samedream.nana.ui.platform

import app.samedream.platform.web.BrowserCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.WebElementView
import kotlinx.browser.document
import org.w3c.dom.HTMLDivElement

actual fun defaultServerBaseUrl(): String =
    BrowserCapabilities.currentHttpOrigin("https://nana.samedream.app")

actual fun buildInviteUrl(roomCode: String): String {
    val origin = defaultServerBaseUrl().trimEnd('/')
    return "$origin/#/join/${roomCode.trim().uppercase()}"
}

actual fun buildAgentInviteUrl(roomCode: String): String {
    val origin = defaultServerBaseUrl().trimEnd('/')
    return "$origin/agent/join/${roomCode.trim().uppercase()}"
}

actual fun buildAgentGuideUrl(): String {
    val origin = defaultServerBaseUrl().trimEnd('/')
    return "$origin/agent"
}

actual fun copyTextToClipboard(text: String) {
    BrowserCapabilities.copyTextToClipboard(text)
}

actual fun openExternalUrl(url: String) {
    BrowserCapabilities.openExternalUrl(url)
}

actual fun saveLocalStorage(key: String, value: String) {
    BrowserCapabilities.saveLocalStorage(key, value)
}

actual fun loadLocalStorage(key: String): String? =
    BrowserCapabilities.loadLocalStorage(key)

actual fun removeLocalStorage(key: String) {
    BrowserCapabilities.removeLocalStorage(key)
}

actual fun setUrlHash(hash: String) {
    BrowserCapabilities.setUrlHash(hash)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun WebHtmlBlock(
    html: String,
    modifier: Modifier,
) {
    WebElementView(
        modifier = modifier,
        factory = {
            (document.createElement("div") as HTMLDivElement).apply {
                style.width = "100%"
                style.height = "100%"
                style.boxSizing = "border-box"
                style.margin = "0"
                style.fontFamily = "-apple-system, BlinkMacSystemFont, 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', sans-serif"
                style.color = "#2F241D"
                innerHTML = html
            }
        },
        update = { div ->
            if (div.innerHTML != html) {
                div.innerHTML = html
            }
        },
    )
}
