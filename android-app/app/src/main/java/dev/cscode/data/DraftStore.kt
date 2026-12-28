package dev.cscode.data

import android.content.Context
import dev.cscode.core.LineEnding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class SavedDraft(
    val uriString: String,
    val title: String,
    val languageLabel: String,
    val lineEnding: LineEnding,
    val isUntitled: Boolean,
    val baseLastModified: Long,
    val baseSizeBytes: Long,
    val updatedAtMs: Long,
    val content: String,
)

/**
 * Lightweight app-private draft cache (`filesDir/drafts/`) for recovering dirty buffers and
 * `Untitled-*` scratch tabs after Android process death — avoids stuffing multi-MB buffers
 * into `onSaveInstanceState` `Bundle` (which fails at ~1 MiB binder limits).
 */
class DraftStore(context: Context) {
    private val draftsDir = File(context.filesDir, "drafts").apply { mkdirs() }
    private val indexFile = File(draftsDir, "index.json")
    private val mutex = Mutex()

    suspend fun saveDraft(
        uriString: String,
        title: String,
        languageLabel: String,
        lineEnding: LineEnding,
        isUntitled: Boolean,
        baseLastModified: Long,
        baseSizeBytes: Long,
        content: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_DRAFT_BYTES) return@withContext false
        mutex.withLock {
            runCatching {
                val key = draftKey(uriString)
                val dataFile = File(draftsDir, "$key.draft")
                val tmpData = File(draftsDir, "$key.draft.tmp")
                // Respect total cache cap before writing new data
                val totalExisting = draftsDir.listFiles()
                    ?.filter { it.name.endsWith(".draft") && it.name != dataFile.name }
                    ?.sumOf { it.length() } ?: 0L
                if (totalExisting + bytes.size > MAX_TOTAL_DRAFT_BYTES) {
                    return@runCatching false
                }
                FileOutputStream(tmpData).use { out ->
                    out.write(bytes)
                    out.fd.sync()
                }
                if (!tmpData.renameTo(dataFile)) {
                    tmpData.copyTo(dataFile, overwrite = true)
                    tmpData.delete()
                }

                val entries = readIndexLocked().filterNot { it.optString("uri") == uriString }.toMutableList()
                entries += JSONObject().apply {
                    put("key", key)
                    put("uri", uriString)
                    put("title", title)
                    put("lang", languageLabel)
                    put("eol", lineEnding.name)
                    put("untitled", isUntitled)
                    put("mtime", baseLastModified)
                    put("size", baseSizeBytes)
                    put("ts", System.currentTimeMillis())
                }
                writeIndexLocked(entries)
                true
            }.getOrDefault(false)
        }
    }

    suspend fun deleteDraft(uriString: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val key = draftKey(uriString)
                File(draftsDir, "$key.draft").delete()
                File(draftsDir, "$key.draft.tmp").delete()
                val kept = readIndexLocked().filterNot { it.optString("uri") == uriString }
                writeIndexLocked(kept)
            }
        }
    }

    suspend fun loadAllDrafts(): List<SavedDraft> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val entries = readIndexLocked()
                val out = mutableListOf<SavedDraft>()
                val live = mutableListOf<JSONObject>()
                for (o in entries) {
                    val key = o.optString("key", "")
                    val uri = o.optString("uri", "")
                    val file = File(draftsDir, "$key.draft")
                    if (key.isBlank() || uri.isBlank() || !file.exists()) continue
                    val content = file.readText(Charsets.UTF_8)
                    val eol = when (o.optString("eol", "LF")) {
                        "CRLF" -> LineEnding.CRLF
                        "MIXED" -> LineEnding.MIXED
                        else -> LineEnding.LF
                    }
                    out += SavedDraft(
                        uriString = uri,
                        title = o.optString("title", "Untitled"),
                        languageLabel = o.optString("lang", "TEXT"),
                        lineEnding = eol,
                        isUntitled = o.optBoolean("untitled", uri.startsWith("untitled://")),
                        baseLastModified = o.optLong("mtime", 0L),
                        baseSizeBytes = o.optLong("size", -1L),
                        updatedAtMs = o.optLong("ts", 0L),
                        content = content,
                    )
                    live += o
                }
                if (live.size != entries.size) {
                    writeIndexLocked(live)
                }
                out
            }.getOrDefault(emptyList())
        }
    }

    private fun readIndexLocked(): List<JSONObject> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText(Charsets.UTF_8))
            List(arr.length()) { i -> arr.getJSONObject(i) }
        }.getOrDefault(emptyList())
    }

    private fun writeIndexLocked(entries: List<JSONObject>) {
        val arr = JSONArray()
        entries.forEach { arr.put(it) }
        val tmp = File(draftsDir, "index.json.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(arr.toString().toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!tmp.renameTo(indexFile)) {
            tmp.copyTo(indexFile, overwrite = true)
            tmp.delete()
        }
    }

    private fun draftKey(uriString: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(uriString.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val MAX_DRAFT_BYTES = 2 * 1024 * 1024
        private const val MAX_TOTAL_DRAFT_BYTES = 8 * 1024 * 1024
    }
}
