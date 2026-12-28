package dev.cscode.ui.editor

import android.content.Context
import android.util.Log
import io.github.rosemoe.sora.lang.completion.CompletionItemKind
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

data class CompletionSpec(
    val label: String,
    val desc: String,
    val kind: CompletionItemKind,
    val commitOrSnippet: String,
    val isSnippet: Boolean,
    val isHtmlAttr: Boolean = false,
    val isHtmlTag: Boolean = false,
)

/**
 * Loads CS Code's compact built-in offline completion & snippet dictionaries from
 * `assets/completions/` (`html.json`, `css.json`, `javascript.json`, `keywords.json`).
 * Zero network, zero cloud AI, zero bundled compilers.
 */
object CompletionRegistry {
    private const val TAG = "CSCodeCompletion"
    private val cache = ConcurrentHashMap<String, List<CompletionSpec>>()

    fun itemsFor(context: Context, languageLabel: String): List<CompletionSpec> {
        return cache.getOrPut(languageLabel) {
            runCatching { loadFor(context, languageLabel) }
                .onFailure { Log.e(TAG, "Failed loading completion dictionary for $languageLabel", it) }
                .getOrDefault(emptyList())
        }
    }

    private fun loadFor(context: Context, languageLabel: String): List<CompletionSpec> {
        return when (languageLabel) {
            "HTML" -> loadHtml(context)
            "CSS" -> loadCss(context)
            "JS" -> loadJs(context)
            else -> loadKeywords(context, languageLabel)
        }
    }

    private fun readJson(context: Context, assetName: String): JSONObject {
        return context.assets.open("completions/$assetName").bufferedReader(Charsets.UTF_8).use {
            JSONObject(it.readText())
        }
    }

    private fun loadHtml(context: Context): List<CompletionSpec> {
        val obj = readJson(context, "html.json")
        val out = mutableListOf<CompletionSpec>()
        obj.optJSONArray("snippets")?.forEachObject { s ->
            out += CompletionSpec(
                label = s.getString("label"),
                desc = s.optString("desc", "snippet"),
                kind = CompletionItemKind.Snippet,
                commitOrSnippet = s.getString("body"),
                isSnippet = true,
            )
        }
        obj.optJSONArray("tags")?.forEachString { tag ->
            out += CompletionSpec(
                label = tag,
                desc = "HTML5 <$tag>",
                kind = CompletionItemKind.Snippet,
                commitOrSnippet = "<$tag>$0</$tag>",
                isSnippet = true,
                isHtmlTag = true,
            )
        }
        obj.optJSONArray("voidTags")?.forEachObject { v ->
            val label = v.getString("label")
            out += CompletionSpec(
                label = label,
                desc = "HTML5 <$label />",
                kind = CompletionItemKind.Snippet,
                commitOrSnippet = v.getString("body"),
                isSnippet = true,
                isHtmlTag = true,
            )
        }
        obj.optJSONArray("attributes")?.forEachString { attr ->
            out += CompletionSpec(
                label = attr,
                desc = "attr",
                kind = CompletionItemKind.Property,
                commitOrSnippet = if (attr.endsWith("-")) attr else "$attr=\"$0\"",
                isSnippet = !attr.endsWith("-"),
                isHtmlAttr = true,
            )
        }
        return out
    }

    private fun loadCss(context: Context): List<CompletionSpec> {
        val obj = readJson(context, "css.json")
        val out = mutableListOf<CompletionSpec>()
        obj.optJSONArray("snippets")?.forEachObject { s ->
            out += CompletionSpec(
                label = s.getString("label"),
                desc = s.optString("desc", "CSS snippet"),
                kind = CompletionItemKind.Snippet,
                commitOrSnippet = s.getString("body"),
                isSnippet = true,
            )
        }
        obj.optJSONArray("properties")?.forEachString { prop ->
            out += CompletionSpec(
                label = prop,
                desc = "CSS prop",
                kind = CompletionItemKind.Property,
                commitOrSnippet = "$prop: $0;",
                isSnippet = true,
            )
        }
        obj.optJSONArray("values")?.forEachString { v ->
            out += CompletionSpec(
                label = v,
                desc = "value",
                kind = CompletionItemKind.Constant,
                commitOrSnippet = v,
                isSnippet = false,
            )
        }
        return out
    }

    private fun loadJs(context: Context): List<CompletionSpec> {
        val obj = readJson(context, "javascript.json")
        val out = mutableListOf<CompletionSpec>()
        obj.optJSONArray("snippets")?.forEachObject { s ->
            out += CompletionSpec(
                label = s.getString("label"),
                desc = s.optString("desc", "JS snippet"),
                kind = CompletionItemKind.Snippet,
                commitOrSnippet = s.getString("body"),
                isSnippet = true,
            )
        }
        obj.optJSONArray("keywords")?.forEachString { kw ->
            out += CompletionSpec(
                label = kw,
                desc = "keyword",
                kind = CompletionItemKind.Keyword,
                commitOrSnippet = kw,
                isSnippet = false,
            )
        }
        obj.optJSONArray("apis")?.forEachString { api ->
            out += CompletionSpec(
                label = api,
                desc = "Web API",
                kind = CompletionItemKind.Method,
                commitOrSnippet = api,
                isSnippet = false,
            )
        }
        return out
    }

    private fun loadKeywords(context: Context, languageLabel: String): List<CompletionSpec> {
        val obj = readJson(context, "keywords.json")
        val arr = obj.optJSONArray(languageLabel) ?: return emptyList()
        return buildList {
            arr.forEachString { kw ->
                add(
                    CompletionSpec(
                        label = kw,
                        desc = languageLabel.lowercase(),
                        kind = CompletionItemKind.Keyword,
                        commitOrSnippet = kw,
                        isSnippet = false,
                    ),
                )
            }
        }
    }

    private inline fun JSONArray.forEachObject(block: (JSONObject) -> Unit) {
        for (i in 0 until length()) {
            optJSONObject(i)?.let(block)
        }
    }

    private inline fun JSONArray.forEachString(block: (String) -> Unit) {
        for (i in 0 until length()) {
            val s = optString(i, "")
            if (s.isNotEmpty()) block(s)
        }
    }
}
