package app.samedream.platform.web

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.WebElementView
import kotlinx.browser.document
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.HTMLDivElement

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun PortalReturnLink(modifier: Modifier) {
    WebElementView(
        modifier = modifier,
        factory = {
            (document.createElement("div") as HTMLDivElement).apply {
                innerHTML = """
                    <style>
                      .portal-return {
                        display:flex; align-items:center; justify-content:center; gap:6px;
                        box-sizing:border-box; width:104px; height:38px; margin:2px;
                        border:1.5px solid #b49371; border-radius:12px; box-shadow:0 2px #decbb3;
                        color:#563d2b; background:#fffdf7; text-decoration:none;
                        font:600 14px/1.2 -apple-system,BlinkMacSystemFont,"PingFang SC","Microsoft YaHei",sans-serif;
                      }
                      .portal-return:hover { background:#fff2d8; border-color:#956c44 }
                      .portal-return:active { transform:translateY(2px); box-shadow:none }
                      .portal-return:focus-visible { outline:2px solid #2767ac; outline-offset:0 }
                    </style>
                    <a class="portal-return" href="https://samedream.app/">
                      <svg aria-hidden="true" width="17" height="17" viewBox="0 0 24 24" fill="none"
                           stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
                        <path d="M20 12H4m7-7-7 7 7 7"/>
                      </svg>
                      返回门户
                    </a>
                """.trimIndent()
                val home = document.querySelector("link[rel=home]")?.getAttribute("href")
                if (!home.isNullOrBlank()) (querySelector("a") as HTMLAnchorElement).href = home
            }
        },
    )
}
