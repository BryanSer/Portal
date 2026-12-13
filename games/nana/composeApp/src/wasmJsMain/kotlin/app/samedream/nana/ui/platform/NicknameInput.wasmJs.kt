package app.samedream.nana.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.WebElementView
import kotlinx.browser.document
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.KeyboardEvent

private class NicknameEditingState {
    var composing = false
    var lastPublishedValue = ""
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun NicknameInput(
    value: String,
    onValueChange: (String) -> Unit,
    isVisible: Boolean,
    modifier: Modifier,
) {
    val editing = remember { NicknameEditingState() }
    val currentOnValueChange = rememberUpdatedState(onValueChange)

    WebElementView(
        modifier = modifier,
        factory = {
            val root = document.createElement("div") as HTMLDivElement
            root.style.cssText = "width:100%;height:100%;box-sizing:border-box;padding-top:6px;"
            val stylesheet = document.createElement("style")
            stylesheet.textContent = """
                .nana-nickname-label {
                  display:block;position:relative;width:100%;height:100%;box-sizing:border-box;
                  font-family:-apple-system,BlinkMacSystemFont,"PingFang SC","Hiragino Sans GB","Microsoft YaHei",sans-serif;
                }
                .nana-nickname-label > span {
                  position:absolute;top:-6px;left:10px;padding:0 4px;background:#FFFCF6;
                  color:#6B594B;font-size:12px;line-height:14px;pointer-events:none;
                }
                input[data-nana-nickname] {
                  display:block;box-sizing:border-box;width:100%;height:100%;min-width:0;
                  margin:0;padding:12px 14px;border:1px solid #8C7055;border-radius:10px;
                  color:#2F241D;background:#FFFCF6;
                  font-family:inherit;font-size:16px;font-weight:400;line-height:1.4;outline:none;
                }
                input[data-nana-nickname]::placeholder { color:#978475;opacity:1; }
                input[data-nana-nickname]:focus { border:2px solid #C8533B;padding:11px 13px; }
                .nana-nickname-label:focus-within > span { color:#C8533B; }
            """.trimIndent()
            val label = document.createElement("label")
            label.className = "nana-nickname-label"
            val caption = document.createElement("span")
            caption.textContent = "你的昵称（免注册即玩）"
            val input = document.createElement("input") as HTMLInputElement
            input.type = "text"
            input.name = "nickname"
            input.placeholder = "输入昵称，如：阿七"
            input.maxLength = 14
            input.setAttribute("autocomplete", "nickname")
            input.setAttribute("autocapitalize", "none")
            input.setAttribute("spellcheck", "false")
            input.setAttribute("enterkeyhint", "done")
            input.setAttribute("data-nana-nickname", "")
            input.value = value
            editing.lastPublishedValue = value

            fun publishValue() {
                if (editing.composing) return
                // Browsers may temporarily exceed maxlength while an IME is composing.
                // Match the existing Kotlin/JS limit of 14 UTF-16 code units after commit.
                val clipped = input.value.take(input.maxLength)
                val next = if (clipped.lastOrNull()?.isHighSurrogate() == true) clipped.dropLast(1) else clipped
                if (input.value != next) {
                    val start = input.selectionStart
                    val end = input.selectionEnd
                    input.value = next
                    if (start != null && end != null) {
                        input.setSelectionRange(start.coerceAtMost(next.length), end.coerceAtMost(next.length))
                    }
                }
                if (next != editing.lastPublishedValue) {
                    editing.lastPublishedValue = next
                    currentOnValueChange.value(next)
                }
            }

            input.addEventListener("compositionstart", { editing.composing = true })
            input.addEventListener("compositionend", {
                editing.composing = false
                publishValue()
            })
            input.addEventListener("input", { publishValue() })
            input.addEventListener("blur", {
                editing.composing = false
                publishValue()
            })
            for (eventName in listOf("keydown", "keyup")) {
                input.addEventListener(eventName, { event ->
                    val key = (event as? KeyboardEvent)?.key.orEmpty()
                    // Keep native editing keys away from Compose's canvas shortcuts.
                    // Browser defaults, focus traversal, and Escape remain available.
                    if (key != "Tab" && key != "Escape" &&
                        (editing.composing || key.length == 1 || key in listOf(
                            "Backspace", "Delete", "ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown",
                            "Home", "End", "Enter", "Dead", "Process",
                        ))
                    ) {
                        event.stopPropagation()
                    }
                })
            }
            label.appendChild(caption)
            label.appendChild(input)
            root.appendChild(stylesheet)
            root.appendChild(label)
            root
        },
        update = { root ->
            val input = root.querySelector("input") as HTMLInputElement
            if (!isVisible && !input.disabled) input.blur()
            input.disabled = !isVisible
            root.style.visibility = if (isVisible) "visible" else "hidden"
            root.style.setProperty("pointer-events", if (isVisible) "auto" else "none")
            root.setAttribute("aria-hidden", (!isVisible).toString())
            // Avoid touching value on normal recompositions, which preserves the caret,
            // selection, and any active composition in the existing DOM node.
            if (!editing.composing && input.value != value) {
                val start = input.selectionStart
                val end = input.selectionEnd
                input.value = value
                editing.lastPublishedValue = value
                if (start != null && end != null) {
                    input.setSelectionRange(start.coerceAtMost(value.length), end.coerceAtMost(value.length))
                }
            }
        },
    )
}
