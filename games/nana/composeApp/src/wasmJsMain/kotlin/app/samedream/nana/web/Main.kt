package app.samedream.nana.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import app.samedream.nana.ui.screens.NanaApp
import kotlinx.browser.document
import kotlinx.browser.window
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.configureWebResources

private fun jsFontVersion(): String = js("(typeof window !== 'undefined' && window.__NANA_FONT_VER ? String(window.__NANA_FONT_VER) : '')")
private fun jsSharedFontUrl(): String = js("(typeof window !== 'undefined' && window.__SHARED_FONT_URL ? String(window.__SHARED_FONT_URL) : '')")

@OptIn(ExperimentalComposeUiApi::class, ExperimentalResourceApi::class)
fun main() {
    val fontVer = runCatching { jsFontVersion() }.getOrDefault("")
    val sharedFontUrl = runCatching { jsSharedFontUrl() }.getOrDefault("").trim()
    if (fontVer.isNotEmpty() || sharedFontUrl.isNotEmpty()) {
        configureWebResources {
            resourcePathMapping { path ->
                val rel = "./${path.removePrefix("./")}"
                when {
                    sharedFontUrl.isNotEmpty() && path.substringBefore('?').endsWith(".ttf") -> sharedFontUrl
                    fontVer.isNotEmpty() && path.endsWith(".ttf") && !path.contains("?") -> "$rel?v=$fontVer"
                    else -> rel
                }
            }
        }
    }
    document.getElementById("loading")?.let { el ->
        el.parentNode?.removeChild(el)
    }
    val initialHash = window.location.hash
    val initialJoinCode = Regex("""#/join/([A-Za-z0-9]{4,8})""")
        .find(initialHash)
        ?.groupValues
        ?.get(1)
        ?.uppercase()
    ComposeViewport(document.body!!) {
        NanaApp(initialJoinRoomCode = initialJoinCode)
    }
}
