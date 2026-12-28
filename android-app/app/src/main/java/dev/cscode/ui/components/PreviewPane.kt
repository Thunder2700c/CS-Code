package dev.cscode.ui.components

import android.annotation.SuppressLint
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.clickable
import dev.cscode.core.ConsoleLevel
import dev.cscode.core.OpenTab
import dev.cscode.data.WorkspaceRepository
import dev.cscode.ui.theme.CSCodePalette
import dev.cscode.ui.theme.LocalCSPalette
import java.io.ByteArrayInputStream
import java.io.FileInputStream

private const val PREVIEW_HOST = "cscode.local"
private const val PREVIEW_BASE_URL = "https://$PREVIEW_HOST/"

/**
 * Sandboxed offline WebView preview for HTML/CSS/JS workspaces and Markdown documents.
 * - Blocks ALL external network requests (`blockNetworkLoads = true` + host check).
 * - Confines local file reads strictly within the active workspace root (rejects `../`).
 * - Captures JS console output and uncaught errors via `WebChromeClient.onConsoleMessage`.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PreviewPane(
    activeTab: OpenTab?,
    workspaceRootUri: String?,
    repo: WorkspaceRepository,
    onConsoleLog: (ConsoleLevel, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    var reloadNonce by remember { mutableIntStateOf(0) }
    val shape = RoundedCornerShape(18.dp)
    val isMarkdown = activeTab?.languageLabel == "MD"
    val activeRelPath = remember(workspaceRootUri, activeTab?.uriString, activeTab?.title) {
        val tab = activeTab ?: return@remember ""
        if (!workspaceRootUri.isNullOrBlank()) {
            repo.relativePathInWorkspace(workspaceRootUri, tab.uriString) ?: tab.title
        } else {
            tab.title
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.surfaceRaised)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = when {
                    isMarkdown -> "Markdown Preview (offline)"
                    activeTab?.languageLabel == "HTML" -> "https://$PREVIEW_HOST/$activeRelPath"
                    else -> "Offline Sandbox Preview"
                },
                color = palette.textMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = "Reload",
                color = palette.accent,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { reloadNonce++ }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }

        val payloadKey = "${activeTab?.uriString}_${activeRelPath}_${reloadNonce}_${activeTab?.content?.hashCode()}_${palette.id}"
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.apply {
                        javaScriptEnabled = !isMarkdown
                        domStorageEnabled = false
                        allowFileAccess = false
                        allowContentAccess = false
                        @Suppress("DEPRECATION")
                        allowFileAccessFromFileURLs = false
                        @Suppress("DEPRECATION")
                        allowUniversalAccessFromFileURLs = false
                        blockNetworkLoads = true
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                            val level = when (msg.messageLevel()) {
                                ConsoleMessage.MessageLevel.ERROR -> ConsoleLevel.ERROR
                                ConsoleMessage.MessageLevel.WARNING -> ConsoleLevel.WARN
                                ConsoleMessage.MessageLevel.TIP,
                                ConsoleMessage.MessageLevel.DEBUG -> ConsoleLevel.INFO
                                else -> ConsoleLevel.LOG
                            }
                            val src = "${msg.sourceId().substringAfterLast('/')}:${msg.lineNumber()}"
                            onConsoleLog(level, msg.message(), src)
                            return true
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView,
                            request: WebResourceRequest,
                        ): WebResourceResponse? {
                            val url = request.url
                            if (url.scheme != "https" || url.host != PREVIEW_HOST) {
                                return WebResourceResponse(
                                    "text/plain",
                                    "UTF-8",
                                    403,
                                    "Offline Sandbox",
                                    emptyMap(),
                                    ByteArrayInputStream(ByteArray(0)),
                                )
                            }
                            val rel = normalizeRelativePath(url.path?.trimStart('/').orEmpty())
                                ?: return WebResourceResponse(
                                    "text/plain",
                                    "UTF-8",
                                    403,
                                    "Path Blocked",
                                    emptyMap(),
                                    ByteArrayInputStream(ByteArray(0)),
                                )
                            if (activeTab != null && (rel.isEmpty() || rel == activeRelPath)) {
                                if (activeTab.languageLabel == "HTML") {
                                    return WebResourceResponse(
                                        "text/html",
                                        "UTF-8",
                                        ByteArrayInputStream(activeTab.content.toByteArray(Charsets.UTF_8)),
                                    )
                                }
                            }
                            val root = workspaceRootUri ?: return notFoundResponse()
                            val mime = guessMime(rel)
                            val localFile = repo.resolveWorkspaceFile(root, rel)
                            if (localFile != null) {
                                return WebResourceResponse(mime, "UTF-8", FileInputStream(localFile))
                            }
                            val doc = repo.resolveWorkspaceDocument(root, rel)
                            if (doc != null) {
                                val ins = ctx.contentResolver.openInputStream(doc.uri) ?: return notFoundResponse()
                                return WebResourceResponse(mime, "UTF-8", ins)
                            }
                            return notFoundResponse()
                        }
                    }
                    tag = ""
                }
            },
            update = { webView ->
                webView.settings.javaScriptEnabled = !isMarkdown
                if (webView.tag != payloadKey) {
                    webView.tag = payloadKey
                    when {
                        activeTab == null -> {
                            webView.loadDataWithBaseURL(
                                PREVIEW_BASE_URL,
                                styledNoticeHtml("Open an HTML or Markdown file to preview offline.", palette),
                                "text/html",
                                "UTF-8",
                                null,
                            )
                        }
                        isMarkdown -> {
                            webView.loadDataWithBaseURL(
                                PREVIEW_BASE_URL,
                                renderMarkdownToHtml(activeTab.content, palette),
                                "text/html",
                                "UTF-8",
                                null,
                            )
                        }
                        activeTab.languageLabel == "HTML" -> {
                            webView.loadUrl("${PREVIEW_BASE_URL}$activeRelPath")
                        }
                        else -> {
                            webView.loadDataWithBaseURL(
                                PREVIEW_BASE_URL,
                                styledNoticeHtml("Preview supports HTML workspaces and Markdown (.md) files.", palette),
                                "text/html",
                                "UTF-8",
                                null,
                            )
                        }
                    }
                }
            },
            onRelease = { webView ->
                webView.stopLoading()
                webView.destroy()
            },
        )
    }
}

private fun notFoundResponse() = WebResourceResponse(
    "text/plain",
    "UTF-8",
    404,
    "Not Found",
    emptyMap(),
    ByteArrayInputStream(ByteArray(0)),
)

/**
 * Normalizes a URL path strictly inside the workspace root (resolves harmless `.` / `sub/../a`,
 * rejects escaping `..` above root, backslashes, or NUL bytes).
 */
private fun normalizeRelativePath(raw: String): String? {
    if (raw.contains('\u0000') || raw.contains('\\')) return null
    val stack = mutableListOf<String>()
    for (seg in raw.split('/')) {
        when (seg) {
            "", "." -> continue
            ".." -> {
                if (stack.isEmpty()) return null
                stack.removeAt(stack.lastIndex)
            }
            else -> stack.add(seg)
        }
    }
    return stack.joinToString("/")
}

private fun guessMime(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
    "html", "htm" -> "text/html"
    "css" -> "text/css"
    "js", "mjs" -> "application/javascript"
    "json" -> "application/json"
    "svg" -> "image/svg+xml"
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "txt", "md" -> "text/plain"
    else -> "application/octet-stream"
}

private fun escapeHtml(raw: String): String = raw
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private fun styledNoticeHtml(msg: String, p: CSCodePalette): String {
    val bg = colorHex(p.editorBg)
    val fg = colorHex(p.textMuted)
    return "<!doctype html><html><body style=\"background:$bg;color:$fg;font-family:monospace;font-size:13px;padding:18px;\">${escapeHtml(msg)}</body></html>"
}

/**
 * Pure offline, XSS-safe Markdown -> HTML renderer (escapes all raw HTML, zero external requests).
 */
internal fun renderMarkdownToHtml(markdown: String, p: CSCodePalette): String {
    val bg = colorHex(p.editorBg)
    val fg = colorHex(p.text)
    val muted = colorHex(p.textMuted)
    val accent = colorHex(p.accent)
    val card = colorHex(p.surfaceRaised)
    val border = colorHex(p.border)

    val sb = StringBuilder()
    var inCode = false
    var inList = false
    for (rawLine in markdown.lines()) {
        if (rawLine.trimStart().startsWith("```")) {
            if (inList) { sb.append("</ul>"); inList = false }
            if (!inCode) { sb.append("<pre><code>"); inCode = true }
            else { sb.append("</code></pre>"); inCode = false }
            continue
        }
        if (inCode) {
            sb.append(escapeHtml(rawLine)).append('\n')
            continue
        }
        val t = rawLine.trim()
        if (t.isEmpty()) {
            if (inList) { sb.append("</ul>"); inList = false }
            continue
        }
        when {
            t.startsWith("### ") -> { closeList(sb, inList).also { inList = false }; sb.append("<h3>").append(inlineMd(t.drop(4))).append("</h3>") }
            t.startsWith("## ") -> { closeList(sb, inList).also { inList = false }; sb.append("<h2>").append(inlineMd(t.drop(3))).append("</h2>") }
            t.startsWith("# ") -> { closeList(sb, inList).also { inList = false }; sb.append("<h1>").append(inlineMd(t.drop(2))).append("</h1>") }
            t.startsWith("> ") -> { closeList(sb, inList).also { inList = false }; sb.append("<blockquote>").append(inlineMd(t.drop(2))).append("</blockquote>") }
            t == "---" || t == "***" -> { closeList(sb, inList).also { inList = false }; sb.append("<hr/>") }
            t.startsWith("- ") || t.startsWith("* ") -> {
                if (!inList) { sb.append("<ul>"); inList = true }
                sb.append("<li>").append(inlineMd(t.drop(2))).append("</li>")
            }
            else -> {
                closeList(sb, inList).also { inList = false }
                sb.append("<p>").append(inlineMd(t)).append("</p>")
            }
        }
    }
    if (inList) sb.append("</ul>")
    if (inCode) sb.append("</code></pre>")

    return """
    <!doctype html>
    <html>
    <head>
      <meta charset="utf-8"/>
      <style>
        body { background:$bg; color:$fg; font-family:sans-serif; font-size:14px; line-height:1.58; padding:16px; margin:0; }
        h1,h2,h3 { margin:14px 0 8px; line-height:1.3; }
        h1 { font-size:20px; border-bottom:1px solid $border; padding-bottom:6px; }
        h2 { font-size:17px; }
        h3 { font-size:15px; color:$accent; }
        p { margin:8px 0; }
        code { background:$card; border:1px solid $border; border-radius:4px; padding:1px 5px; font-family:monospace; font-size:12.5px; }
        pre { background:$card; border:1px solid $border; border-radius:10px; padding:12px; overflow-x:auto; }
        pre code { border:none; padding:0; background:transparent; }
        blockquote { border-left:3px solid $accent; margin:10px 0; padding:4px 12px; color:$muted; }
        hr { border:none; border-top:1px solid $border; margin:14px 0; }
        ul { padding-left:20px; margin:8px 0; }
        .link-label { color:$accent; text-decoration:underline; }
      </style>
    </head>
    <body>$sb</body>
    </html>
    """.trimIndent()
}

private fun closeList(sb: StringBuilder, inList: Boolean) {
    if (inList) sb.append("</ul>")
}

private fun inlineMd(input: String): String {
    var s = escapeHtml(input)
    s = Regex("`([^`]+)`").replace(s) { "<code>${it.groupValues[1]}</code>" }
    s = Regex("\\*\\*([^*]+)\\*\\*").replace(s) { "<strong>${it.groupValues[1]}</strong>" }
    s = Regex("\\*([^*]+)\\*").replace(s) { "<em>${it.groupValues[1]}</em>" }
    s = Regex("\\[([^\\]]+)]\\(([^)]+)\\)").replace(s) { "<span class=\"link-label\">${it.groupValues[1]}</span>" }
    return s
}

private fun colorHex(c: androidx.compose.ui.graphics.Color): String =
    String.format(
        "#%02X%02X%02X",
        (c.red * 255f).toInt().coerceIn(0, 255),
        (c.green * 255f).toInt().coerceIn(0, 255),
        (c.blue * 255f).toInt().coerceIn(0, 255),
    )
