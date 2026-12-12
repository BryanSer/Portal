package app.samedream.platform.web

import kotlinx.browser.window

/** Browser capabilities shared by the independent game applications. */
object BrowserCapabilities {
    fun currentHttpOrigin(fallback: String): String {
        val origin = window.location.origin
        return if (origin.startsWith("http://") || origin.startsWith("https://")) origin else fallback
    }

    fun copyTextToClipboard(text: String) {
        runCatching { jsCopyToClipboard(text) }
    }

    fun openExternalUrl(url: String) {
        runCatching { jsOpenExternalUrl(url) }
    }

    fun saveLocalStorage(key: String, value: String) {
        runCatching { jsSetLocalStorage(key, value) }
    }

    fun loadLocalStorage(key: String): String? =
        runCatching { jsGetLocalStorage(key) }.getOrNull()

    fun removeLocalStorage(key: String) {
        runCatching { jsRemoveLocalStorage(key) }
    }

    fun setUrlHash(hash: String) {
        runCatching { jsSetHash(hash) }
    }
}

private fun jsCopyToClipboard(text: String): Unit = js(
    "(navigator.clipboard && navigator.clipboard.writeText ? navigator.clipboard.writeText(text).catch(function(){}) : undefined)"
)

private fun jsOpenExternalUrl(url: String): Unit = js(
    "(window.open ? window.open(url, '_blank', 'noopener,noreferrer') : undefined)"
)

private fun jsSetLocalStorage(key: String, value: String): Unit = js(
    "(window.localStorage ? window.localStorage.setItem(key, value) : undefined)"
)

private fun jsGetLocalStorage(key: String): String? = js(
    "(window.localStorage ? window.localStorage.getItem(key) : null)"
)

private fun jsRemoveLocalStorage(key: String): Unit = js(
    "(window.localStorage ? window.localStorage.removeItem(key) : undefined)"
)

private fun jsSetHash(hash: String): Unit = js(
    "(window.history && window.history.replaceState ? window.history.replaceState(null, '', hash || window.location.pathname) : (window.location.hash = hash))"
)
