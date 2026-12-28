package dev.cscode.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.cscode.core.LineEnding
import dev.cscode.core.LineSpacingPreset
import dev.cscode.core.PanelHeightPreset
import dev.cscode.core.RecentFile
import dev.cscode.core.RecentWorkspace
import dev.cscode.ui.theme.GlassIntensity
import dev.cscode.ui.theme.ThemeRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.csCodeDataStore by preferencesDataStore(name = "cscode_prefs")

data class AccessoryKeyDef(
    val id: String,
    val label: String,
    val payload: String,
    val kind: String, // "insert", "arrow", "undo", "redo"
)

val ALL_ACCESSORY_KEYS: List<AccessoryKeyDef> = listOf(
    AccessoryKeyDef("TAB", "Tab", "\t", "insert"),
    AccessoryKeyDef("BRACES", "{}", "{}", "insert"),
    AccessoryKeyDef("EQ", "=", "=", "insert"),
    AccessoryKeyDef("LEFT", "<", "LEFT", "arrow"),
    AccessoryKeyDef("RIGHT", ">", "RIGHT", "arrow"),
    AccessoryKeyDef("PARENS", "( )", "()", "insert"),
    AccessoryKeyDef("BRACKETS", "[ ]", "[]", "insert"),
    AccessoryKeyDef("SEMI", ";", ";", "insert"),
    AccessoryKeyDef("COLON", ":", ":", "insert"),
    AccessoryKeyDef("DQUOTE", "\"", "\"", "insert"),
    AccessoryKeyDef("SQUOTE", "'", "'", "insert"),
    AccessoryKeyDef("ANGLES", "< >", "<>", "insert"),
    AccessoryKeyDef("SLASH", "/", "/", "insert"),
    AccessoryKeyDef("BSLASH", "\\", "\\", "insert"),
    AccessoryKeyDef("UP", "Up", "UP", "arrow"),
    AccessoryKeyDef("DOWN", "Dn", "DOWN", "arrow"),
    AccessoryKeyDef("UNDO", "Undo", "", "undo"),
    AccessoryKeyDef("REDO", "Redo", "", "redo"),
)

val DEFAULT_ACCESSORY_KEY_IDS: List<String> = ALL_ACCESSORY_KEYS.map { it.id }

@Immutable
data class UiPreferences(
    val themeId: String = ThemeRegistry.DEFAULT_ID,
    val followSystem: Boolean = false,
    val glassIntensity: GlassIntensity = GlassIntensity.BALANCED,
    val backdropMotion: Boolean = false,
    val respectBatterySaver: Boolean = true,
    val ambientScrim: Float = 0.34f,
    val wallpaperUri: String? = null,
    val fontSizeSp: Int = 13,
    val fontFamily: String = "monospace",
    val lineSpacingPreset: LineSpacingPreset = LineSpacingPreset.NORMAL,
    val tabSize: Int = 2,
    val insertSpaces: Boolean = true,
    val wordWrap: Boolean = false,
    val showLineNumbers: Boolean = true,
    val autoSave: Boolean = false,
    val defaultLineEnding: LineEnding = LineEnding.LF,
    val formatOnSave: Boolean = false,
    val bracketHighlight: Boolean = true,
    val autoCompleteEnabled: Boolean = true,
    val showAccessoryBar: Boolean = true,
    val accessoryKeyOrder: List<String> = DEFAULT_ACCESSORY_KEY_IDS,
    val panelExpanded: Boolean = false,
    val panelHeightPreset: PanelHeightPreset = PanelHeightPreset.NORMAL,
    val showHiddenFiles: Boolean = false,
    val respectGitignore: Boolean = true,
    val confirmDelete: Boolean = true,
    val wasmExecutionEnabled: Boolean = true,
    val wasmMemoryCapMb: Int = 8,
    val wasmFuelMillions: Int = 5,
    val onboardingCompleted: Boolean = false,
    val persistedTreeUris: Set<String> = emptySet(),
    val activeTreeUri: String? = null,
    val recentWorkspaces: List<RecentWorkspace> = emptyList(),
    val recentFiles: List<RecentFile> = emptyList(),
    val lastOpenTabUris: List<String> = emptyList(),
    val lastActiveTabUri: String? = null,
)

class PreferencesStore(private val context: Context) {
    private object Keys {
        val THEME_ID = stringPreferencesKey("theme_id")
        val FOLLOW_SYSTEM = booleanPreferencesKey("follow_system")
        val GLASS_INTENSITY = stringPreferencesKey("glass_intensity")
        val BACKDROP_MOTION = booleanPreferencesKey("backdrop_motion")
        val RESPECT_BATTERY = booleanPreferencesKey("respect_battery_saver")
        val AMBIENT_SCRIM = floatPreferencesKey("ambient_scrim")
        val WALLPAPER_URI = stringPreferencesKey("wallpaper_uri")
        val FONT_SIZE = intPreferencesKey("font_size_sp")
        val FONT_FAMILY = stringPreferencesKey("font_family")
        val LINE_SPACING = stringPreferencesKey("line_spacing_preset")
        val TAB_SIZE = intPreferencesKey("tab_size")
        val INSERT_SPACES = booleanPreferencesKey("insert_spaces")
        val WORD_WRAP = booleanPreferencesKey("word_wrap")
        val LINE_NUMBERS = booleanPreferencesKey("show_line_numbers")
        val AUTO_SAVE = booleanPreferencesKey("auto_save")
        val DEFAULT_EOL = stringPreferencesKey("default_line_ending")
        val FORMAT_ON_SAVE = booleanPreferencesKey("format_on_save")
        val BRACKET_HL = booleanPreferencesKey("bracket_highlight")
        val AUTO_COMPLETE = booleanPreferencesKey("auto_complete_enabled")
        val ACCESSORY_BAR = booleanPreferencesKey("show_accessory_bar")
        val ACCESSORY_KEYS = stringPreferencesKey("accessory_key_order")
        val PANEL_EXPANDED = booleanPreferencesKey("panel_expanded")
        val PANEL_HEIGHT = stringPreferencesKey("panel_height_preset")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden_files")
        val RESPECT_GITIGNORE = booleanPreferencesKey("respect_gitignore")
        val CONFIRM_DELETE = booleanPreferencesKey("confirm_delete")
        val WASM_ENABLED = booleanPreferencesKey("wasm_enabled")
        val WASM_MEM_MB = intPreferencesKey("wasm_mem_mb")
        val WASM_FUEL_M = intPreferencesKey("wasm_fuel_millions")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val TREE_URIS = stringSetPreferencesKey("persisted_tree_uris")
        val ACTIVE_TREE = stringPreferencesKey("active_tree_uri")
        val RECENT_WORKSPACES = stringPreferencesKey("recent_workspaces_json")
        val RECENT_FILES = stringPreferencesKey("recent_files_json")
        val OPEN_TABS = stringPreferencesKey("last_open_tabs")
        val ACTIVE_TAB = stringPreferencesKey("last_active_tab")
    }

    val preferences: Flow<UiPreferences> = context.csCodeDataStore.data.map { p ->
        val rawKeys = p[Keys.ACCESSORY_KEYS]
        val parsedKeys = if (rawKeys == null) {
            DEFAULT_ACCESSORY_KEY_IDS
        } else {
            val validIds = ALL_ACCESSORY_KEYS.map { it.id }.toSet()
            rawKeys.split(',').map { it.trim() }.filter { it in validIds }.distinct()
        }
        UiPreferences(
            themeId = p[Keys.THEME_ID] ?: ThemeRegistry.DEFAULT_ID,
            followSystem = p[Keys.FOLLOW_SYSTEM] ?: false,
            glassIntensity = runCatching {
                GlassIntensity.valueOf(p[Keys.GLASS_INTENSITY] ?: GlassIntensity.BALANCED.name)
            }.getOrDefault(GlassIntensity.BALANCED),
            backdropMotion = p[Keys.BACKDROP_MOTION] ?: false,
            respectBatterySaver = p[Keys.RESPECT_BATTERY] ?: true,
            ambientScrim = p[Keys.AMBIENT_SCRIM] ?: 0.34f,
            wallpaperUri = p[Keys.WALLPAPER_URI],
            fontSizeSp = (p[Keys.FONT_SIZE] ?: 13).coerceIn(10, 22),
            fontFamily = p[Keys.FONT_FAMILY] ?: "monospace",
            lineSpacingPreset = runCatching {
                LineSpacingPreset.valueOf(p[Keys.LINE_SPACING] ?: LineSpacingPreset.NORMAL.name)
            }.getOrDefault(LineSpacingPreset.NORMAL),
            tabSize = if ((p[Keys.TAB_SIZE] ?: 2) == 4) 4 else 2,
            insertSpaces = p[Keys.INSERT_SPACES] ?: true,
            wordWrap = p[Keys.WORD_WRAP] ?: false,
            showLineNumbers = p[Keys.LINE_NUMBERS] ?: true,
            autoSave = p[Keys.AUTO_SAVE] ?: false,
            defaultLineEnding = if (p[Keys.DEFAULT_EOL] == "CRLF") LineEnding.CRLF else LineEnding.LF,
            formatOnSave = p[Keys.FORMAT_ON_SAVE] ?: false,
            bracketHighlight = p[Keys.BRACKET_HL] ?: true,
            autoCompleteEnabled = p[Keys.AUTO_COMPLETE] ?: true,
            showAccessoryBar = p[Keys.ACCESSORY_BAR] ?: true,
            accessoryKeyOrder = parsedKeys,
            panelExpanded = p[Keys.PANEL_EXPANDED] ?: false,
            panelHeightPreset = runCatching {
                PanelHeightPreset.valueOf(p[Keys.PANEL_HEIGHT] ?: PanelHeightPreset.NORMAL.name)
            }.getOrDefault(PanelHeightPreset.NORMAL),
            showHiddenFiles = p[Keys.SHOW_HIDDEN] ?: false,
            respectGitignore = p[Keys.RESPECT_GITIGNORE] ?: true,
            confirmDelete = p[Keys.CONFIRM_DELETE] ?: true,
            wasmExecutionEnabled = p[Keys.WASM_ENABLED] ?: true,
            wasmMemoryCapMb = (p[Keys.WASM_MEM_MB] ?: 8).coerceIn(4, 64),
            wasmFuelMillions = (p[Keys.WASM_FUEL_M] ?: 5).coerceIn(1, 20),
            onboardingCompleted = p[Keys.ONBOARDING_DONE] ?: false,
            persistedTreeUris = p[Keys.TREE_URIS] ?: emptySet(),
            activeTreeUri = p[Keys.ACTIVE_TREE],
            recentWorkspaces = decodeRecents(p[Keys.RECENT_WORKSPACES]),
            recentFiles = decodeRecentFiles(p[Keys.RECENT_FILES]),
            lastOpenTabUris = p[Keys.OPEN_TABS]?.split('\n')?.filter { it.isNotBlank() } ?: emptyList(),
            lastActiveTabUri = p[Keys.ACTIVE_TAB],
        )
    }

    suspend fun setTheme(id: String) = edit { it[Keys.THEME_ID] = id }
    suspend fun setFollowSystem(v: Boolean) = edit { it[Keys.FOLLOW_SYSTEM] = v }
    suspend fun setGlassIntensity(v: GlassIntensity) = edit { it[Keys.GLASS_INTENSITY] = v.name }
    suspend fun setBackdropMotion(v: Boolean) = edit { it[Keys.BACKDROP_MOTION] = v }
    suspend fun setRespectBatterySaver(v: Boolean) = edit { it[Keys.RESPECT_BATTERY] = v }
    suspend fun setAmbientScrim(v: Float) = edit { it[Keys.AMBIENT_SCRIM] = v.coerceIn(0f, 0.7f) }
    suspend fun setWallpaperUri(uri: String?) = edit {
        if (uri == null) it.remove(Keys.WALLPAPER_URI) else it[Keys.WALLPAPER_URI] = uri
    }
    suspend fun setFontSize(sp: Int) = edit { it[Keys.FONT_SIZE] = sp.coerceIn(10, 22) }
    suspend fun setFontFamily(family: String) = edit { it[Keys.FONT_FAMILY] = family }
    suspend fun setLineSpacing(preset: LineSpacingPreset) = edit { it[Keys.LINE_SPACING] = preset.name }
    suspend fun setTabSize(size: Int) = edit { it[Keys.TAB_SIZE] = if (size == 4) 4 else 2 }
    suspend fun setInsertSpaces(v: Boolean) = edit { it[Keys.INSERT_SPACES] = v }
    suspend fun setWordWrap(v: Boolean) = edit { it[Keys.WORD_WRAP] = v }
    suspend fun setShowLineNumbers(v: Boolean) = edit { it[Keys.LINE_NUMBERS] = v }
    suspend fun setAutoSave(v: Boolean) = edit { it[Keys.AUTO_SAVE] = v }
    suspend fun setDefaultLineEnding(eol: LineEnding) = edit { it[Keys.DEFAULT_EOL] = eol.name }
    suspend fun setFormatOnSave(v: Boolean) = edit { it[Keys.FORMAT_ON_SAVE] = v }
    suspend fun setBracketHighlight(v: Boolean) = edit { it[Keys.BRACKET_HL] = v }
    suspend fun setAutoCompleteEnabled(v: Boolean) = edit { it[Keys.AUTO_COMPLETE] = v }
    suspend fun setShowAccessoryBar(v: Boolean) = edit { it[Keys.ACCESSORY_BAR] = v }
    suspend fun setAccessoryKeyOrder(ids: List<String>) = edit {
        it[Keys.ACCESSORY_KEYS] = ids.joinToString(",")
    }
    suspend fun resetAccessoryKeyOrder() = edit {
        it.remove(Keys.ACCESSORY_KEYS)
    }
    suspend fun setPanelExpanded(v: Boolean) = edit { it[Keys.PANEL_EXPANDED] = v }
    suspend fun setPanelHeightPreset(preset: PanelHeightPreset) = edit { it[Keys.PANEL_HEIGHT] = preset.name }
    suspend fun setShowHiddenFiles(v: Boolean) = edit { it[Keys.SHOW_HIDDEN] = v }
    suspend fun setRespectGitignore(v: Boolean) = edit { it[Keys.RESPECT_GITIGNORE] = v }
    suspend fun setConfirmDelete(v: Boolean) = edit { it[Keys.CONFIRM_DELETE] = v }
    suspend fun setWasmEnabled(v: Boolean) = edit { it[Keys.WASM_ENABLED] = v }
    suspend fun setWasmLimits(memMb: Int, fuelMillions: Int) = edit {
        it[Keys.WASM_MEM_MB] = memMb.coerceIn(4, 64)
        it[Keys.WASM_FUEL_M] = fuelMillions.coerceIn(1, 20)
    }
    suspend fun setOnboardingCompleted(v: Boolean) = edit { it[Keys.ONBOARDING_DONE] = v }

    suspend fun addPersistedTree(uri: String) = edit {
        val current = it[Keys.TREE_URIS] ?: emptySet()
        it[Keys.TREE_URIS] = current + uri
        it[Keys.ACTIVE_TREE] = uri
    }

    suspend fun removePersistedTree(uri: String) = edit {
        val updated = (it[Keys.TREE_URIS] ?: emptySet()) - uri
        it[Keys.TREE_URIS] = updated
        if (it[Keys.ACTIVE_TREE] == uri) {
            val next = updated.firstOrNull()
            if (next == null) it.remove(Keys.ACTIVE_TREE) else it[Keys.ACTIVE_TREE] = next
        }
    }

    suspend fun setActiveTree(uri: String?) = edit {
        if (uri == null) it.remove(Keys.ACTIVE_TREE) else it[Keys.ACTIVE_TREE] = uri
    }

    suspend fun upsertRecentWorkspace(item: RecentWorkspace) = edit {
        val current = decodeRecents(it[Keys.RECENT_WORKSPACES]).toMutableList()
        val existingIdx = current.indexOfFirst { r -> r.uriString == item.uriString }
        val keptPin = if (existingIdx >= 0) current[existingIdx].isPinned else item.isPinned
        if (existingIdx >= 0) current.removeAt(existingIdx)
        current.add(0, item.copy(isPinned = keptPin))
        val sorted = current.sortedByDescending { r -> r.isPinned }.take(15)
        it[Keys.RECENT_WORKSPACES] = encodeRecents(sorted)
    }

    suspend fun togglePinRecent(uriString: String) = edit {
        val updated = decodeRecents(it[Keys.RECENT_WORKSPACES])
            .map { r -> if (r.uriString == uriString) r.copy(isPinned = !r.isPinned) else r }
            .sortedByDescending { r -> r.isPinned }
        it[Keys.RECENT_WORKSPACES] = encodeRecents(updated)
    }

    suspend fun removeRecent(uriString: String) = edit {
        val updated = decodeRecents(it[Keys.RECENT_WORKSPACES]).filterNot { r -> r.uriString == uriString }
        it[Keys.RECENT_WORKSPACES] = encodeRecents(updated)
    }

    suspend fun upsertRecentFile(item: RecentFile) = edit {
        if (item.uriString.startsWith("untitled://")) return@edit
        val current = decodeRecentFiles(it[Keys.RECENT_FILES])
            .filterNot { f -> f.uriString == item.uriString }
        val next = (listOf(item) + current).take(15)
        it[Keys.RECENT_FILES] = encodeRecentFiles(next)
    }

    suspend fun setRecentFiles(items: List<RecentFile>) = edit {
        it[Keys.RECENT_FILES] = encodeRecentFiles(items.take(15))
    }

    suspend fun removeRecentFile(uriString: String) = edit {
        val updated = decodeRecentFiles(it[Keys.RECENT_FILES]).filterNot { f -> f.uriString == uriString }
        it[Keys.RECENT_FILES] = encodeRecentFiles(updated)
    }

    private fun decodeRecents(raw: String?): List<RecentWorkspace> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                RecentWorkspace(
                    uriString = o.getString("uri"),
                    displayName = o.getString("name"),
                    isPinned = o.optBoolean("pin", false),
                    isPosix = o.optBoolean("posix", true),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeRecents(items: List<RecentWorkspace>): String {
        val arr = JSONArray()
        items.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("uri", r.uriString)
                    put("name", r.displayName)
                    put("pin", r.isPinned)
                    put("posix", r.isPosix)
                },
            )
        }
        return arr.toString()
    }

    private fun decodeRecentFiles(raw: String?): List<RecentFile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                RecentFile(
                    uriString = o.getString("uri"),
                    displayName = o.getString("name"),
                    languageLabel = o.optString("lang", "TEXT"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeRecentFiles(items: List<RecentFile>): String {
        val arr = JSONArray()
        items.forEach { f ->
            arr.put(
                JSONObject().apply {
                    put("uri", f.uriString)
                    put("name", f.displayName)
                    put("lang", f.languageLabel)
                },
            )
        }
        return arr.toString()
    }

    suspend fun saveSession(tabUris: List<String>, activeUri: String?) = edit {
        it[Keys.OPEN_TABS] = tabUris.joinToString("\n")
        if (activeUri == null) it.remove(Keys.ACTIVE_TAB) else it[Keys.ACTIVE_TAB] = activeUri
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.csCodeDataStore.edit(block)
    }
}
