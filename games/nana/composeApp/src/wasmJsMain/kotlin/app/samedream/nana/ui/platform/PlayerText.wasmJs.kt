package app.samedream.nana.ui.platform

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.WebElementView
import kotlinx.browser.document
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.Node
import kotlin.math.ceil

// A WebElementView does not supply an intrinsic size to Compose. Measure with
// the same fallback fonts, wrapping and width as the final browser element.
private fun measureLabel(text: String, css: String, maxWidth: Float): DpSize {
    val probe = document.createElement("div") as HTMLDivElement
    probe.style.cssText = "$css;position:fixed;visibility:hidden;left:0;top:0;width:max-content"
    if (maxWidth.isFinite()) probe.style.maxWidth = "${maxWidth}px"
    probe.textContent = text
    // ComposeViewport hosts its content in a shadow tree. A node appended to the
    // unslotted body has no layout box, even if its text is present in the DOM.
    val container: Node = document.body?.shadowRoot ?: document.documentElement!!
    container.appendChild(probe)
    return try {
        val rect = probe.getBoundingClientRect()
        DpSize(ceil(rect.width).dp, ceil(rect.height).dp)
    } finally {
        probe.remove()
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun PlayerText(
    text: String,
    fontSize: TextUnit,
    color: Color,
    modifier: Modifier,
    fontWeight: FontWeight,
    singleLine: Boolean,
    textAlign: TextAlign,
) {
    val visible = LocalPlayerTextVisible.current
    val size = with(LocalDensity.current) { fontSize.toDp().value }
    val css = remember(size, fontWeight, singleLine, textAlign) {
        val align = if (textAlign == TextAlign.Center) "center" else "start"
        val wrap = if (singleLine) "white-space:pre;text-overflow:ellipsis" else "white-space:pre-wrap;overflow-wrap:anywhere"
        "font:${fontWeight.weight} ${size}px/1.45 system-ui,'PingFang SC','Microsoft YaHei','Apple Color Emoji','Segoe UI Emoji',sans-serif;" +
            "box-sizing:border-box;margin:0;padding:0;overflow:hidden;pointer-events:none;user-select:none;text-align:$align;$wrap"
    }
    BoxWithConstraints(modifier) {
        val labelSize = remember(text, css, maxWidth) { measureLabel(text, css, maxWidth.value) }
        val bounds = Modifier.size(labelSize)
        if (!visible) {
            Spacer(bounds)
        } else {
            WebElementView(
                modifier = bounds,
                factory = {
                    (document.createElement("div") as HTMLDivElement).apply {
                        setAttribute("data-nana-player-text", "")
                    }
                },
                update = { label ->
                    // Let the Compose scroll containers receive gestures over names.
                    (label.parentElement as? HTMLElement)?.style?.setProperty("pointer-events", "none")
                    label.style.cssText = "$css;color:#${(color.toArgb() and 0xffffff).toString(16).padStart(6, '0')}"
                    if (label.textContent != text) label.textContent = text
                },
            )
        }
    }
}
