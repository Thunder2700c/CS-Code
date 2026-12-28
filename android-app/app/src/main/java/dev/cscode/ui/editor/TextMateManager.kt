package dev.cscode.ui.editor

import android.content.Context
import android.graphics.Typeface
import dev.cscode.ui.theme.CSCodePalette
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.DefaultGrammarDefinition
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import org.eclipse.tm4e.core.registry.IGrammarSource
import org.eclipse.tm4e.core.registry.IThemeSource
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads CS Code's 17 bundled MIT-licensed `.tmLanguage.json` grammars and synthesizes
 * matching VS Code-compatible TextMate color themes from any of the 11 [CSCodePalette]s.
 */
object TextMateManager {
    private val grammarFileByLang = mapOf(
        "HTML" to "html.tmLanguage.json",
        "CSS" to "css.tmLanguage.json",
        "JS" to "javascript.tmLanguage.json",
        "JSON" to "json.tmLanguage.json",
        "MD" to "markdown.tmLanguage.json",
        "BLOOD" to "blood.tmLanguage.json",
        "MCFN" to "mcfunction.tmLanguage.json",
        "CFG" to "ini.tmLanguage.json",
        "TOML" to "toml.tmLanguage.json",
        "XML" to "xml.tmLanguage.json",
        "YAML" to "yaml.tmLanguage.json",
        "GD" to "gdscript.tmLanguage.json",
        "PY" to "python.tmLanguage.json",
        "C" to "c.tmLanguage.json",
        "CPP" to "c.tmLanguage.json",
        "RS" to "rust.tmLanguage.json",
        "GLSL" to "glsl.tmLanguage.json",
        "SH" to "shell.tmLanguage.json",
    )

    private val themeCache = ConcurrentHashMap<String, ThemeModel>()
    private val scopeCache = ConcurrentHashMap<String, String>()
    @Volatile private var jetBrainsRegular: Typeface? = null

    fun resolveTypeface(context: Context, fontFamily: String): Typeface {
        if (fontFamily == "jetbrains") {
            jetBrainsRegular?.let { return it }
            val loaded = runCatching {
                Typeface.createFromAsset(context.assets, "fonts/JetBrainsMono-Regular.ttf")
            }.getOrNull()
            if (loaded != null) {
                jetBrainsRegular = loaded
                return loaded
            }
        }
        return Typeface.MONOSPACE
    }

    fun buildThemeModel(palette: CSCodePalette): ThemeModel {
        themeCache[palette.id]?.let { return it }
        val json = buildThemeJson(palette)
        val source = IThemeSource.fromInputStream(
            ByteArrayInputStream(json.toByteArray(Charsets.UTF_8)),
            "${palette.id}.json",
            Charsets.UTF_8,
        )
        return ThemeModel(source, palette.id).also { model ->
            themeCache[palette.id] = model
        }
    }

    fun createColorScheme(palette: CSCodePalette): TextMateColorScheme? {
        return runCatching {
            val registry = ThemeRegistry.getInstance()
            val model = buildThemeModel(palette)
            registry.loadTheme(model, true)
            TextMateColorScheme.create(registry)
        }.getOrNull()
    }

    fun createLanguage(
        context: Context,
        languageLabel: String,
        palette: CSCodePalette,
        tabSize: Int,
        insertSpaces: Boolean,
    ): TextMateLanguage? {
        val assetFile = grammarFileByLang[languageLabel] ?: return null
        return runCatching {
            val themeModel = buildThemeModel(palette)
            val themeRegistry = ThemeRegistry.getInstance()
            themeRegistry.loadTheme(themeModel, true)
            val grammarRegistry = GrammarRegistry.getInstance()
            val scopeName = scopeCache.getOrPut(assetFile) {
                val stream = context.assets.open("textmate/$assetFile")
                val grammarSource = IGrammarSource.fromInputStream(stream, assetFile, Charsets.UTF_8)
                val def = DefaultGrammarDefinition.withGrammarSource(
                    grammarSource,
                    assetFile.removeSuffix(".tmLanguage.json"),
                    null,
                )
                grammarRegistry.loadGrammar(def).scopeName
            }
            TextMateLanguage.create(scopeName, grammarRegistry, themeRegistry, false).apply {
                setTabSize(tabSize)
                useTab(!insertSpaces)
                isAutoCompleteEnabled = false
            }
        }.getOrNull()
    }

    private fun androidx.compose.ui.graphics.Color.hex(): String {
        val r = (red * 255f).toInt().coerceIn(0, 255)
        val g = (green * 255f).toInt().coerceIn(0, 255)
        val b = (blue * 255f).toInt().coerceIn(0, 255)
        return String.format("#%02X%02X%02X", r, g, b)
    }

    private fun buildThemeJson(p: CSCodePalette): String {
        val kw = if (p.isDark) "#FB7185" else "#BE123C"
        val str = if (p.isDark) "#86EFAC" else "#15803D"
        val num = if (p.isDark) "#FCD34D" else "#B45309"
        val type = if (p.isDark) "#7DD3FC" else "#0369A1"
        val fn = if (p.isDark) "#E2E8F0" else "#0F172A"
        val prop = if (p.isDark) "#93C5FD" else "#1D4ED8"
        val cmt = p.textMuted.hex()
        val op = if (p.isDark) "#CBD5E1" else "#475569"
        val bg = p.editorBg.hex()
        val fg = p.text.hex()
        val gutter = p.gutterBg.hex()
        val accent = p.accent.hex()
        val border = p.border.hex()
        val lineSel = if (p.isDark) "#1A1218" else "#FCECEF"

        return """
        {
          "name": "${p.name}",
          "type": "${if (p.isDark) "dark" else "light"}",
          "colors": {
            "editor.background": "$bg",
            "editor.foreground": "$fg",
            "editorLineNumber.foreground": "$cmt",
            "editorLineNumber.activeForeground": "$fg",
            "editorGutter.background": "$gutter",
            "editor.lineHighlightBackground": "$lineSel",
            "editorCursor.foreground": "$accent",
            "editor.selectionBackground": "${if (p.isDark) "#4C1D2E" else "#FBCFE8"}",
            "editorWidget.border": "$border"
          },
          "tokenColors": [
            { "scope": ["comment"], "settings": { "foreground": "$cmt", "fontStyle": "italic" } },
            { "scope": ["keyword", "storage.type", "markup.heading"], "settings": { "foreground": "$kw" } },
            { "scope": ["keyword.operator"], "settings": { "foreground": "$op" } },
            { "scope": ["string", "markup.inline.raw"], "settings": { "foreground": "$str" } },
            { "scope": ["constant.numeric", "constant.language", "constant.other"], "settings": { "foreground": "$num" } },
            { "scope": ["entity.name.tag", "entity.name.section", "support.class", "variable.language"], "settings": { "foreground": "$type" } },
            { "scope": ["entity.name.function", "support.function"], "settings": { "foreground": "$fn" } },
            { "scope": ["support.type.property-name", "entity.other.attribute-name", "variable.other"], "settings": { "foreground": "$prop" } },
            { "scope": ["markup.bold"], "settings": { "fontStyle": "bold", "foreground": "$kw" } },
            { "scope": ["markup.italic"], "settings": { "fontStyle": "italic" } },
            { "scope": ["markup.underline.link"], "settings": { "foreground": "$type" } }
          ]
        }
        """.trimIndent()
    }
}
