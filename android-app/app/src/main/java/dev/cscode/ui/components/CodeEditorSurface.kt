package dev.cscode.ui.components

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.cscode.core.JsonDiagnostic
import dev.cscode.ui.editor.TextMateManager
import dev.cscode.ui.theme.CSCodePalette
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticRegion
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticsContainer
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.SelectionMovement
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

/**
 * Stateful imperative handle to the active `sora-editor` `CodeEditor` view.
 * Avoids calling `editor.text.toString()` on every keystroke or Compose recomposition;
 * callers pull the current text lazily via [getTextSnapshot] only when saving, flushing
 * drafts, running formatters/WAMR extensions, or switching tabs.
 */
class EditorHandle {
    internal var editor: CodeEditor? = null
    internal var ignoreCallback: Boolean = false

    fun getTextSnapshot(): String? = editor?.text?.toString()

    fun replaceProgrammaticText(newText: String) {
        val e = editor ?: return
        ignoreCallback = true
        e.setText(newText)
        ignoreCallback = false
    }

    fun insertText(text: String) {
        val e = editor ?: return
        if (text == "\t") {
            val ac = e.getComponent(EditorAutoCompletion::class.java)
            if (ac.isCompletionInProgress && ac.select()) return
        }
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

    fun jumpToLine(oneBasedLine: Int, oneBasedCol: Int = 1) {
        val e = editor ?: return
        val lineIdx = (oneBasedLine - 1).coerceIn(0, (e.lineCount - 1).coerceAtLeast(0))
        val colIdx = (oneBasedCol - 1).coerceIn(0, e.text.getColumnCount(lineIdx))
        e.setSelection(lineIdx, colIdx)
        e.jumpToLine(lineIdx)
    }

    /** Returns an inline error message on invalid regex syntax, or null on success. */
    fun search(query: String, caseSensitive: Boolean, isRegex: Boolean): String? {
        val e = editor ?: return null
        if (query.isEmpty()) {
            e.searcher.stopSearch()
            return null
        }
        return try {
            val opts = io.github.rosemoe.sora.widget.EditorSearcher.SearchOptions(
                !caseSensitive,
                isRegex,
            )
            e.searcher.search(query, opts)
            null
        } catch (ex: Exception) {
            e.searcher.stopSearch()
            ex.message?.substringBefore('\n') ?: "Invalid search pattern"
        }
    }

    fun nextMatch() { editor?.searcher?.gotoNext() }
    fun prevMatch() { editor?.searcher?.gotoPrevious() }
    fun replaceCurrent(replacement: String) {
        val s = editor?.searcher ?: return
        if (s.isMatchedPositionSelected) s.replaceCurrentMatch(replacement)
    }

    fun replaceAll(replacement: String) { editor?.searcher?.replaceAll(replacement) }
    fun stopSearch() { editor?.searcher?.stopSearch() }
}

/**
 * Sacred high-contrast code canvas wrapping `io.github.rosemoe.sora.widget.CodeEditor`
 * with bundled MIT TextMate grammars, JetBrains Mono (OFL-1.1), and dynamic 11-theme colors.
 */
@Composable
fun CodeEditorSurface(
    tabKey: String,
    languageLabel: String,
    text: String,
    externalRevision: Int,
    fontSizeSp: Int,
    fontFamily: String,
    lineSpacingMultiplier: Float,
    tabSize: Int,
    insertSpaces: Boolean,
    wordWrap: Boolean,
    showLineNumbers: Boolean,
    bracketHighlight: Boolean,
    autoCompleteEnabled: Boolean,
    createIdentifiers: Boolean,
    diagnostic: JsonDiagnostic?,
    pendingJump: Pair<Int, Int>?,
    onJumpConsumed: () -> Unit,
    handle: EditorHandle,
    onContentDirty: (String) -> Unit,
    onCursorChanged: (Int, Int) -> Unit,
    onHighlightError: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val shape = RoundedCornerShape(20.dp)
    val lastBoundKey = remember { arrayOf("") }
    val lastExternalRev = remember { intArrayOf(-1) }
    val lastLangKey = remember { arrayOf("") }
    val lastThemeId = remember { arrayOf("") }
    val currentTabKey = remember { arrayOf(tabKey) }
    currentTabKey[0] = tabKey

    val resolvedTypeface = remember(fontFamily) {
        TextMateManager.resolveTypeface(context, fontFamily)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(shape)
            .background(palette.editorBg.copy(alpha = tokens.codeCanvasOpacity), shape)
            .border(1.dp, palette.border, shape),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize().padding(bottom = 8.dp),
            factory = { ctx ->
                CodeEditor(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    typefaceText = resolvedTypeface
                    typefaceLineNumber = resolvedTypeface
                    setLineSpacing(0f, lineSpacingMultiplier)
                    // Extra vertical scroll space keeps the last line comfortably above the horizontal scrollbar
                    setVerticalExtraSpaceFactor(0.55f)
                    subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                        // Never call this.text.toString() per keystroke! Signal dirty only.
                        if (!handle.ignoreCallback) {
                            onContentDirty(currentTabKey[0])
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
                view.typefaceText = resolvedTypeface
                view.typefaceLineNumber = resolvedTypeface
                view.setTextSize(fontSizeSp.toFloat())
                view.setLineSpacing(0f, lineSpacingMultiplier)
                view.setTabWidth(tabSize)
                view.setWordwrap(wordWrap)
                view.isLineNumberEnabled = showLineNumbers
                view.isHighlightBracketPair = bracketHighlight
                view.getComponent(EditorAutoCompletion::class.java).isEnabled = autoCompleteEnabled

                val langKey = "$languageLabel|$tabSize|$insertSpaces|$autoCompleteEnabled|$createIdentifiers|${palette.id}"
                if (lastLangKey[0] != langKey) {
                    val tmLang = TextMateManager.createLanguage(
                        context = context,
                        languageLabel = languageLabel,
                        palette = palette,
                        tabSize = tabSize,
                        insertSpaces = insertSpaces,
                        autoCompleteEnabled = autoCompleteEnabled,
                        createIdentifiers = createIdentifiers,
                    )
                    if (tmLang != null) {
                        view.setEditorLanguage(tmLang)
                    } else {
                        TextMateManager.lastError?.let(onHighlightError)
                        view.setEditorLanguage(EmptyLanguage())
                    }
                    lastLangKey[0] = langKey
                    lastThemeId[0] = ""
                } else {
                    (view.editorLanguage as? TextMateLanguage)?.let {
                        it.setTabSize(tabSize)
                        it.useTab(!insertSpaces)
                        it.isAutoCompleteEnabled = autoCompleteEnabled
                    }
                }

                if (lastThemeId[0] != palette.id) {
                    applyThemeScheme(view, palette, onHighlightError)
                    lastThemeId[0] = palette.id
                }

                // Only replace buffer on tab switch OR explicit external revision bump (Format/WAMR/Draft restore)
                if (lastBoundKey[0] != tabKey || lastExternalRev[0] != externalRevision) {
                    handle.ignoreCallback = true
                    view.setText(text)
                    lastBoundKey[0] = tabKey
                    lastExternalRev[0] = externalRevision
                    handle.ignoreCallback = false
                }

                if (pendingJump != null) {
                    handle.jumpToLine(pendingJump.first, pendingJump.second)
                    onJumpConsumed()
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

private fun applyThemeScheme(editor: CodeEditor, p: CSCodePalette, onHighlightError: (String) -> Unit) {
    val scheme = TextMateManager.createColorScheme(p) ?: run {
        TextMateManager.lastError?.let(onHighlightError)
        EditorColorScheme()
    }
    scheme.setColor(EditorColorScheme.WHOLE_BACKGROUND, p.editorBg.toArgb())
    scheme.setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, p.gutterBg.toArgb())
    scheme.setColor(EditorColorScheme.LINE_NUMBER, p.textMuted.copy(alpha = 0.55f).toArgb())
    scheme.setColor(EditorColorScheme.LINE_NUMBER_CURRENT, p.text.toArgb())
    scheme.setColor(EditorColorScheme.LINE_DIVIDER, p.border.toArgb())
    scheme.setColor(EditorColorScheme.TEXT_NORMAL, p.text.toArgb())
    scheme.setColor(EditorColorScheme.CURRENT_LINE, p.accent.copy(alpha = 0.09f).toArgb())
    scheme.setColor(EditorColorScheme.SELECTION_INSERT, p.accent.toArgb())
    scheme.setColor(EditorColorScheme.SELECTION_HANDLE, p.accent.toArgb())
    scheme.setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, p.accent.copy(alpha = 0.24f).toArgb())
    scheme.setColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_FOREGROUND, p.secondary.toArgb())
    scheme.setColor(EditorColorScheme.SCROLL_BAR_TRACK, android.graphics.Color.TRANSPARENT)
    scheme.setColor(EditorColorScheme.SCROLL_BAR_THUMB, p.textMuted.copy(alpha = 0.38f).toArgb())
    scheme.setColor(EditorColorScheme.SCROLL_BAR_THUMB_PRESSED, p.accent.copy(alpha = 0.72f).toArgb())
    scheme.setColor(EditorColorScheme.COMPLETION_WND_BACKGROUND, p.surfaceRaised.toArgb())
    scheme.setColor(EditorColorScheme.COMPLETION_WND_CORNER, p.border.toArgb())
    scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY, p.text.toArgb())
    scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY, p.textMuted.toArgb())
    scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_MATCHED, p.accent.toArgb())
    scheme.setColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT, p.accentSoft.toArgb())
    scheme.setColor(EditorColorScheme.PROBLEM_ERROR, p.danger.toArgb())
    scheme.setColor(EditorColorScheme.PROBLEM_WARNING, p.warning.toArgb())
    editor.colorScheme = scheme
}
