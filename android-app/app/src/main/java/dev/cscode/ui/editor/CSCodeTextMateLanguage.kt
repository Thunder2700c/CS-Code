package dev.cscode.ui.editor

import android.content.Context
import android.os.Bundle
import io.github.rosemoe.sora.lang.completion.CompletionHelper
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.completion.SimpleCompletionItem
import io.github.rosemoe.sora.lang.completion.SimpleSnippetCompletionItem
import io.github.rosemoe.sora.lang.completion.SnippetDescription
import io.github.rosemoe.sora.lang.completion.snippet.parser.CodeSnippetParser
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.util.MyCharacter
import org.eclipse.tm4e.core.grammar.IGrammar
import org.eclipse.tm4e.languageconfiguration.internal.model.LanguageConfiguration

/**
 * Custom [TextMateLanguage] subclass combining bundled TextMate syntax highlighting with
 * CS Code's built-in offline dictionaries, VS Code-style snippets, lightweight HTML
 * context boosting (`<tag ...>` attrs, `<style>` CSS, `<script>` JS), and active-file
 * identifier collection via `super.requireAutoComplete`.
 */
class CSCodeTextMateLanguage(
    private val appContext: Context,
    private val languageLabel: String,
    grammar: IGrammar,
    languageConfiguration: LanguageConfiguration?,
    grammarRegistry: GrammarRegistry,
    themeRegistry: ThemeRegistry,
    private val enableIdentifiers: Boolean = true,
) : TextMateLanguage(grammar, languageConfiguration, grammarRegistry, themeRegistry, enableIdentifiers) {

    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle,
    ) {
        if (!isAutoCompleteEnabled) return

        val prefix = CompletionHelper.computePrefix(content, position) { ch ->
            MyCharacter.isJavaIdentifierPart(ch) || ch == '-' || ch == '@' || ch == '!' || ch == ':' || ch == '.'
        }
        if (prefix.isEmpty()) return

        val lowerPrefix = prefix.lowercase()
        val lineText = content.getLine(position.line).toString()
        val prefixStart = (position.column - prefix.length).coerceAtLeast(0)
        val afterOpenAngle = prefixStart > 0 && lineText[prefixStart - 1] == '<'

        val inHtmlAttr = if (languageLabel == "HTML") isInsideOpenTag(lineText, prefixStart) else false
        val embeddedLang = if (languageLabel == "HTML") detectEmbeddedHtmlContext(content, position.line) else null

        val baseItems = CompletionRegistry.itemsFor(appContext, languageLabel)
        val extraItems = when (embeddedLang) {
            "CSS" -> CompletionRegistry.itemsFor(appContext, "CSS")
            "JS" -> CompletionRegistry.itemsFor(appContext, "JS")
            else -> emptyList()
        }

        val ranked = buildList {
            for (spec in baseItems) {
                val lowerLabel = spec.label.lowercase()
                if (!lowerLabel.startsWith(lowerPrefix) && !lowerLabel.contains(lowerPrefix)) continue
                val score = rankItem(lowerLabel, lowerPrefix, spec, inHtmlAttr, isEmbedded = false)
                add(score to spec)
            }
            for (spec in extraItems) {
                val lowerLabel = spec.label.lowercase()
                if (!lowerLabel.startsWith(lowerPrefix)) continue
                val score = rankItem(lowerLabel, lowerPrefix, spec, inHtmlAttr = false, isEmbedded = true)
                add(score to spec)
            }
        }
            .sortedByDescending { it.first }
            .take(40)

        for ((_, spec) in ranked) {
            if (CompletionHelper.checkCancelled()) return
            if (spec.isSnippet) {
                val body = if (afterOpenAngle && spec.isHtmlTag && spec.commitOrSnippet.startsWith("<")) {
                    spec.commitOrSnippet.substring(1)
                } else {
                    spec.commitOrSnippet
                }
                val parsed = runCatching { CodeSnippetParser.parse(body) }.getOrNull() ?: continue
                val item = SimpleSnippetCompletionItem(
                    spec.label,
                    spec.desc,
                    SnippetDescription(prefix.length, parsed, true),
                ).apply { kind(spec.kind) }
                publisher.addItem(item)
            } else {
                val item = SimpleCompletionItem(
                    spec.label,
                    spec.desc,
                    prefix.length,
                    spec.commitOrSnippet,
                ).kind(spec.kind)
                publisher.addItem(item)
            }
        }

        // Also include active-file identifiers collected automatically by TextMateAnalyzer
        super.requireAutoComplete(content, position, publisher, extraArguments)
    }

    private fun rankItem(
        lowerLabel: String,
        lowerPrefix: String,
        spec: CompletionSpec,
        inHtmlAttr: Boolean,
        isEmbedded: Boolean,
    ): Int {
        var score = when {
            lowerLabel == lowerPrefix -> 100
            lowerLabel.startsWith(lowerPrefix) -> 70
            else -> 20
        }
        if (inHtmlAttr && spec.isHtmlAttr) score += 45
        if (inHtmlAttr && spec.isHtmlTag) score -= 25
        if (!inHtmlAttr && spec.isHtmlTag) score += 10
        if (spec.isSnippet) score += 6
        if (isEmbedded) score -= 5
        return score
    }

    private fun isInsideOpenTag(line: String, prefixStart: Int): Boolean {
        val scanStart = (prefixStart - 120).coerceAtLeast(0)
        for (i in (prefixStart - 1) downTo scanStart) {
            val ch = line[i]
            if (ch == '>') return false
            if (ch == '<') return i + 1 < prefixStart && line[i + 1] != '/'
        }
        return false
    }

    private fun detectEmbeddedHtmlContext(content: ContentReference, currentLine: Int): String? {
        val minLine = (currentLine - 40).coerceAtLeast(0)
        for (ln in currentLine downTo minLine) {
            val lower = content.getLine(ln).toString().lowercase()
            if (lower.contains("</style")) return null
            if (lower.contains("</script")) return null
            if (lower.contains("<style")) return "CSS"
            if (lower.contains("<script")) return "JS"
        }
        return null
    }
}
