package dev.cscode.ui.components

import android.graphics.Typeface
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.cscode.core.JsonDiagnostic
import dev.cscode.ui.theme.CSCodePalette
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticRegion
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticsContainer
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.SelectionMovement
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

/**
 * Controller handle letting the Compose accessory bar, Jump-to-Line, and Find/Replace drive
 * the native `sora-editor` 0.24.4 view without storing View leaks inside ViewModel.
 */
class EditorHandle {
    internal var editor: CodeEditor? = null

    fun insertText(text: String) {
        val e = editor ?: return
        val cursorOffset = if (text == "{}" || text == "()" || text == "[]" || text == "<>" || text == "\"\"" || text == "''") 1 else text.length
        e.insertText(text, cursorOffset)
    }

    fun move(direction: String) {
        val e = editor ?: return
        val mv = when (direction) {
            "LEFT" -> SelectionMovement.LEFT
            "RIGHT" -> SelectionMovement.RIGHT
            "UP" -> SelectionMovement.UP
            "DOWN" -> SelectionMovement.DOWN
            else -> return
        }
        e.moveSelection(mv)
    }

    fun undo() { editor?.undo() }
    fun redo() { editor?.redo() }
    fun jumpToLine(oneBasedLine: Int) {
        val e = editor ?: return
        val target = (oneBasedLine - 1).coerceIn(0, (e.lineCount - 1).coerceAtLeast(0))
        e.jumpToLine(target)
    }

    fun search(query: String, caseSensitive: Boolean, isRegex: Boolean) {
        val e = editor ?: return
        if (query.isEmpty()) {
            e.searcher.stopSearch()
            return
        }
        val opts = io.github.rosemoe.sora.widget.EditorSearcher.SearchOptions(
            !caseSensitive,
            isRegex,
        )
        e.searcher.search(query, opts)
    }

    fun nextMatch() { editor?.searcher?.gotoNext() }
    fun prevMatch() { editor?.searcher?.gotoPrevious() }
    fun replaceCurrent(replacement: String) {
        val s = editor?.searcher ?: return
        if (s.isMatchedPositionSelected) s.replaceThis(replacement)
    }

    fun replaceAll(replacement: String) { editor?.searcher?.replaceAll(replacement) }
    fun stopSearch() { editor?.searcher?.stopSearch() }
}

/**
 * Sacred high-contrast code canvas wrapping `io.github.rosemoe.sora.widget.CodeEditor`.
 * Near-opaque backing (0.97 dark / 0.99 light) — zero blur over scrolling code text.
 */
@Composable
fun CodeEditorSurface(
    tabKey: String,
    text: String,
    fontSizeSp: Int,
    tabSize: Int,
    wordWrap: Boolean,
    showLineNumbers: Boolean,
    diagnostic: JsonDiagnostic?,
    handle: EditorHandle,
    onTextChanged: (String) -> Unit,
    onCursorChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val shape = RoundedCornerShape(20.dp)
    val lastBoundKey = remember { arrayOf("") }
    val ignoreCallback = remember { booleanArrayOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(shape)
            .background(palette.editorBg.copy(alpha = tokens.codeCanvasOpacity), shape)
            .border(1.dp, palette.border, shape),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                CodeEditor(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    typefaceText = Typeface.MONOSPACE
                    typefaceLineNumber = Typeface.MONOSPACE
                    applyThemeScheme(this, palette)
                    subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                        if (!ignoreCallback[0]) {
                            onTextChanged(this.text.toString())
                        }
                    }
                    subscribeEvent(SelectionChangeEvent::class.java) { event, _ ->
                        onCursorChanged(event.left.line, event.left.column)
                    }
                    handle.editor = this
                }
            },
            update = { view ->
                handle.editor = view
                applyThemeScheme(view, palette)
                view.setTextSize(fontSizeSp.toFloat())
                view.setTabWidth(tabSize)
                view.setWordwrap(wordWrap)
                view.isLineNumberEnabled = showLineNumbers

                if (lastBoundKey[0] != tabKey) {
                    ignoreCallback[0] = true
                    view.setText(text)
                    lastBoundKey[0] = tabKey
                    ignoreCallback[0] = false
                }

                if (diagnostic != null && !diagnostic.ok && diagnostic.line >= 1) {
                    val container = DiagnosticsContainer()
                    val content = view.text
                    val lineIdx = (diagnostic.line - 1).coerceIn(0, (content.lineCount - 1).coerceAtLeast(0))
                    val lineLen = content.getColumnCount(lineIdx)
                    val colIdx = (diagnostic.column - 1).coerceIn(0, lineLen)
                    val startIdx = content.getCharIndex(lineIdx, colIdx)
                    val endIdx = (startIdx + 1).coerceAtMost(content.length)
                    container.addDiagnostic(
                        DiagnosticRegion(
                            startIdx,
                            endIdx,
                            DiagnosticRegion.SEVERITY_ERROR,
                        ),
                    )
                    view.setDiagnostics(container)
                } else {
                    view.setDiagnostics(null)
                }
            },
            onRelease = { view ->
                if (handle.editor === view) handle.editor = null
                view.release()
            },
        )
    }
}

private fun applyThemeScheme(editor: CodeEditor, p: CSCodePalette) {
    val scheme = EditorColorScheme().apply {
        setColor(EditorColorScheme.WHOLE_BACKGROUND, p.editorBg.toArgb())
        setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, p.gutterBg.toArgb())
        setColor(EditorColorScheme.LINE_NUMBER, p.textMuted.copy(alpha = 0.55f).toArgb())
        setColor(EditorColorScheme.LINE_NUMBER_CURRENT, p.text.toArgb())
        setColor(EditorColorScheme.LINE_DIVIDER, p.border.toArgb())
        setColor(EditorColorScheme.TEXT_NORMAL, p.text.toArgb())
        setColor(EditorColorScheme.CURRENT_LINE, p.accent.copy(alpha = 0.09f).toArgb())
        setColor(EditorColorScheme.SELECTION_INSERT, p.accent.toArgb())
        setColor(EditorColorScheme.SELECTION_HANDLE, p.accent.toArgb())
        setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, p.accent.copy(alpha = 0.24f).toArgb())
        setColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_FOREGROUND, p.secondary.toArgb())
        setColor(EditorColorScheme.PROBLEM_ERROR, p.danger.toArgb())
        setColor(EditorColorScheme.PROBLEM_WARNING, p.warning.toArgb())
    }
    editor.colorScheme = scheme
}
