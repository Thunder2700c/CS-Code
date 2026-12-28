package dev.cscode.ui.editor

import android.content.Context
import android.graphics.Typeface
import android.util.Log
import dev.cscode.ui.theme.CSCodePalette
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.DefaultGrammarDefinition
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import org.eclipse.tm4e.core.registry.IGrammarSource
import org.eclipse.tm4e.core.registry.IThemeSource
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads CS Code's 17 bundled MIT-licensed `.tmLanguage.json` grammars and synthesizes
 * matching VS Code-compatible TextMate color themes from any of the 11 [CSCodePalette]s.
 *
 * Key invariants verified against `sora-editor:0.24.4`:
 * 1. Initialize [GrammarRegistry.getInstance] BEFORE loading themes into [ThemeRegistry]
 *    so `GrammarRegistry`'s `ThemeChangeListener` receives the active theme's color map.
 * 2. Use [IThemeSource.fromString] (never a one-shot `InputStream`) and set `themeModel.isDark`.
 * 3. Log and surface any grammar/theme error cleanly instead of swallowing to monochrome white.
 */
object TextMateManager {
    private const val TAG = "CSCodeTextMate"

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
    @Volatile var lastError: String? = null
        private set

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

    private fun ensureRegistriesSynced(palette: CSCodePalette): Pair<GrammarRegistry, ThemeRegistry> {
        // CRITICAL: Initialize GrammarRegistry FIRST so its ThemeChangeListener is registered!
        val grammarRegistry = GrammarRegistry.getInstance()
        val themeRegistry = ThemeRegistry.getInstance()
        val model = buildThemeModel(palette)
        themeRegistry.loadTheme(model, true)
        grammarRegistry.setTheme(model)
        return grammarRegistry to themeRegistry
    }

    fun buildThemeModel(palette: CSCodePalette): ThemeModel {
        themeCache[palette.id]?.let { existing ->
            if (existing.isLoaded) return existing
        }
        val json = buildThemeJson(palette)
        val source = IThemeSource.fromString(IThemeSource.ContentType.JSON, json)
        return ThemeModel(source, palette.id).apply {
            isDark = palette.isDark
            load()
        }.also { model ->
            themeCache[palette.id] = model
        }
    }

    fun createColorScheme(palette: CSCodePalette): TextMateColorScheme? {
        return try {
            val (_, themeRegistry) = ensureRegistriesSynced(palette)
            val model = buildThemeModel(palette)
            lastError = null
            TextMateColorScheme.create(themeRegistry, model)
        } catch (t: Throwable) {
            lastError = "Theme load failed (${palette.id}): ${t.message ?: t::class.simpleName}"
            Log.e(TAG, lastError!!, t)
            null
        }
    }

    fun createLanguage(
        context: Context,
        languageLabel: String,
        palette: CSCodePalette,
        tabSize: Int,
        insertSpaces: Boolean,
        autoCompleteEnabled: Boolean = true,
        createIdentifiers: Boolean = true,
    ): TextMateLanguage? {
        val assetFile = grammarFileByLang[languageLabel] ?: return null
        return try {
            val (grammarRegistry, themeRegistry) = ensureRegistriesSynced(palette)
            val scopeName = scopeCache.getOrPut(assetFile) {
                context.assets.open("textmate/$assetFile").use { stream ->
                    val grammarSource = IGrammarSource.fromInputStream(stream, assetFile, Charsets.UTF_8)
                    val def = DefaultGrammarDefinition.withGrammarSource(
                        grammarSource,
                        assetFile.removeSuffix(".tmLanguage.json"),
                        null,
                    )
                    val loaded = grammarRegistry.loadGrammar(def)
                    loaded.scopeName ?: error("Grammar '$assetFile' returned null scopeName")
                }
            }
            // Ensure theme color map is synced after grammar registration
            grammarRegistry.setTheme(buildThemeModel(palette))
            val grammar = grammarRegistry.findGrammar(scopeName)
                ?: error("Grammar '$scopeName' missing after load")
            val langCfg = grammarRegistry.findLanguageConfiguration(scopeName)
            lastError = null
            CSCodeTextMateLanguage(
                appContext = context.applicationContext,
                languageLabel = languageLabel,
                grammar = grammar,
                languageConfiguration = langCfg,
                grammarRegistry = grammarRegistry,
                themeRegistry = themeRegistry,
                enableIdentifiers = createIdentifiers,
            ).apply {
                setTabSize(tabSize)
                useTab(!insertSpaces)
                isAutoCompleteEnabled = autoCompleteEnabled
            }
        } catch (t: Throwable) {
            lastError = "Grammar load failed ($assetFile): ${t.message ?: t::class.simpleName}"
            Log.e(TAG, lastError!!, t)
            null
        }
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
        val tag = if (p.isDark) "#7DD3FC" else "#0369A1"
        val fn = if (p.isDark) "#F9A8D4" else "#9D174D"
        val prop = if (p.isDark) "#93C5FD" else "#1D4ED8"
        val punct = if (p.isDark) "#94A3B8" else "#64748B"
        val cmt = p.textMuted.hex()
        val op = if (p.isDark) "#FDA4AF" else "#9F1239"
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
            { "scope": ["comment", "punctuation.definition.comment"], "settings": { "foreground": "$cmt", "fontStyle": "italic" } },
            { "scope": ["keyword", "storage.type", "meta.tag.sgml", "markup.heading"], "settings": { "foreground": "$kw" } },
            { "scope": ["keyword.operator"], "settings": { "foreground": "$op" } },
            { "scope": ["punctuation.definition.tag", "punctuation.separator", "punctuation.terminator"], "settings": { "foreground": "$punct" } },
            { "scope": ["string", "markup.inline.raw"], "settings": { "foreground": "$str" } },
            { "scope": ["constant.numeric", "constant.language", "constant.other", "constant.character"], "settings": { "foreground": "$num" } },
            { "scope": ["entity.name.tag", "entity.name.section", "support.class", "variable.language"], "settings": { "foreground": "$tag" } },
            { "scope": ["entity.name.function", "support.function"], "settings": { "foreground": "$fn" } },
            { "scope": ["support.type.property-name", "entity.other.attribute-name", "variable.other"], "settings": { "foreground": "$prop" } },
            { "scope": ["markup.bold"], "settings": { "fontStyle": "bold", "foreground": "$kw" } },
            { "scope": ["markup.italic"], "settings": { "fontStyle": "italic" } },
            { "scope": ["markup.underline.link"], "settings": { "foreground": "$tag" } }
          ]
        }
        """.trimIndent()
    }
}
