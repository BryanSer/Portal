package app.samedream.ui.platform

import app.samedream.platform.web.BrowserCapabilities

actual fun defaultServerBaseUrl(): String =
    BrowserCapabilities.currentHttpOrigin(AppBuildConfig.DEFAULT_SERVER_URL)

actual fun buildInviteUrl(roomCode: String): String {
    val origin = defaultServerBaseUrl().trimEnd('/')
    return "$origin/#/join/$roomCode"
}

actual fun buildAgentInviteUrl(roomCode: String): String {
    val origin = defaultServerBaseUrl().trimEnd('/')
    return "$origin/agent/join/$roomCode"
}

actual fun buildAgentGuideUrl(): String {
    val origin = defaultServerBaseUrl().trimEnd('/')
    return "$origin/agent"
}

actual fun buildImportUrl(encodedPayload: String): String {
    val origin = defaultServerBaseUrl().trimEnd('/')
    return "$origin/#/import?d=$encodedPayload"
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
