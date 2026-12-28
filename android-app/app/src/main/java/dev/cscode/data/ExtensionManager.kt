package dev.cscode.data

import android.content.Context
import dev.cscode.core.EditorCoreDriver
import dev.cscode.core.ExtCommandSpec
import dev.cscode.core.ExtensionCallResult
import dev.cscode.core.InstalledExtension
import dev.cscode.core.WamrRuntimeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * Manages installed `.csext` extensions in app-private storage (`filesDir/extensions/<id>/`).
 * - Validates every archive via Blood `cscode_validate_csext_file` BEFORE extraction.
 * - Transactional swap: validates & parses `manifest.json` in `.staging` first, moves any
 *   existing install to `.bak`, swaps atomically, writes `installed.json` atomically, and
 *   rolls back from `.bak` on any failure. Cleans orphan `.staging` / `.bak` on startup.
 * - Newly installed extensions stay disabled until the user explicitly approves permissions.
 */
class ExtensionManager(
    private val context: Context,
    private val core: EditorCoreDriver,
) {
    private val rootDir = File(context.filesDir, "extensions").apply { mkdirs() }
    private val indexFile = File(rootDir, "installed.json")

    fun hasBundledDemoAsset(): Boolean = runCatching {
        context.assets.open(DEMO_ASSET_PATH).use { true }
    }.getOrDefault(false)

    private fun cleanupOrphans() {
        rootDir.listFiles()?.forEach { child ->
            if (child.isDirectory && (child.name.endsWith(".staging") || child.name.endsWith(".bak"))) {
                runCatching { child.deleteRecursively() }
            }
        }
        val staleTmp = File(rootDir, "installed.json.tmp")
        if (staleTmp.exists()) runCatching { staleTmp.delete() }
    }

    suspend fun loadInstalled(): List<InstalledExtension> = withContext(Dispatchers.IO) {
        cleanupOrphans()
        if (!indexFile.exists()) return@withContext emptyList()
        runCatching {
            val arr = JSONArray(indexFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.getString("id")
                    val dir = File(rootDir, id)
                    val manifestFile = File(dir, "manifest.json")
                    if (!manifestFile.exists()) continue
                    val raw = manifestFile.readText(Charsets.UTF_8)
                    val parsed = parseManifestObject(raw, dir) ?: continue
                    add(
                        parsed.copy(
                            enabled = obj.optBoolean("enabled", false),
                            permissionsApproved = obj.optBoolean("permissionsApproved", false),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun installFromBytes(bytes: ByteArray): Pair<InstalledExtension?, String> =
        withContext(Dispatchers.IO) {
            if (bytes.isEmpty() || bytes.size > MAX_PKG_BYTES) {
                return@withContext null to "Package size invalid (must be 1B..16 MiB)"
            }
            val tmpFile = File.createTempFile("cscode_ext_", ".csext", context.cacheDir)
            try {
                FileOutputStream(tmpFile).use { it.write(bytes) }
                val summary = core.validateCsextFile(tmpFile.absolutePath)
                if (!summary.ok) {
                    return@withContext null to "Rejected by cscode-core: ${summary.errorMessage}"
                }

                val staging = File(rootDir, "${summary.id}.staging")
                val backup = File(rootDir, "${summary.id}.bak")
                val targetDir = File(rootDir, summary.id)
                if (staging.exists()) staging.deleteRecursively()
                staging.mkdirs()

                val extractErr = safeExtractZip(bytes, staging)
                if (extractErr != null) {
                    staging.deleteRecursively()
                    return@withContext null to "Extraction blocked: $extractErr"
                }

                // Validate & parse manifest strictly inside staging BEFORE touching targetDir!
                val manifestFile = File(staging, "manifest.json")
                if (!manifestFile.exists()) {
                    staging.deleteRecursively()
                    return@withContext null to "Missing manifest.json after extraction"
                }
                val rawManifest = runCatching { manifestFile.readText(Charsets.UTF_8) }.getOrElse {
                    staging.deleteRecursively()
                    return@withContext null to "Unreadable manifest.json: ${it.message}"
                }
                val stagedParsed = parseManifestObject(rawManifest, staging)
                if (stagedParsed == null) {
                    staging.deleteRecursively()
                    return@withContext null to "Failed to parse validated manifest.json"
                }

                val prevList = loadInstalled()
                WamrRuntimeBridge.evict(summary.id)

                if (backup.exists()) backup.deleteRecursively()
                val hadExisting = targetDir.exists()
                if (hadExisting && !targetDir.renameTo(backup)) {
                    staging.deleteRecursively()
                    return@withContext null to "Could not back up existing extension before swap"
                }

                val swapped = runCatching {
                    if (staging.renameTo(targetDir)) {
                        true
                    } else {
                        staging.copyRecursively(targetDir, overwrite = true)
                        staging.deleteRecursively()
                        true
                    }
                }.getOrDefault(false)

                if (!swapped) {
                    rollbackSwap(targetDir, backup, hadExisting)
                    staging.deleteRecursively()
                    return@withContext null to "Atomic install swap failed (previous extension restored)"
                }

                // Never auto-enable newly installed extensions.
                val fresh = stagedParsed.copy(
                    installDirPath = targetDir.absolutePath,
                    enabled = false,
                    permissionsApproved = false,
                )
                val nextIndex = prevList.filterNot { it.id == fresh.id } + fresh
                val indexSaved = runCatching { saveIndex(nextIndex) }.isSuccess
                if (!indexSaved) {
                    rollbackSwap(targetDir, backup, hadExisting)
                    return@withContext null to "Failed updating extension index (previous extension restored)"
                }
                if (backup.exists()) runCatching { backup.deleteRecursively() }
                fresh to "Installed ${fresh.name} v${fresh.version} — review permissions to enable"
            } finally {
                tmpFile.delete()
            }
        }

    private fun rollbackSwap(targetDir: File, backup: File, hadExisting: Boolean) {
        runCatching {
            if (targetDir.exists()) targetDir.deleteRecursively()
            if (hadExisting && backup.exists()) {
                if (!backup.renameTo(targetDir)) {
                    backup.copyRecursively(targetDir, overwrite = true)
                    backup.deleteRecursively()
                }
            }
        }
    }

    suspend fun installBundledDemo(): Pair<InstalledExtension?, String> = withContext(Dispatchers.IO) {
        val bytes = runCatching {
            context.assets.open(DEMO_ASSET_PATH).use { it.readBytes() }
        }.getOrNull() ?: return@withContext null to "Demo asset not bundled in this build"
        installFromBytes(bytes)
    }

    suspend fun setEnabled(extId: String, enabled: Boolean, approved: Boolean? = null): List<InstalledExtension> =
        withContext(Dispatchers.IO) {
            if (!enabled) WamrRuntimeBridge.evict(extId)
            val updated = loadInstalled().map { item ->
                if (item.id == extId) {
                    item.copy(
                        enabled = enabled,
                        permissionsApproved = approved ?: item.permissionsApproved,
                        lastError = if (enabled) null else item.lastError,
                    )
                } else item
            }
            saveIndex(updated)
            updated
        }

    suspend fun reloadExtension(extId: String): Pair<List<InstalledExtension>, String> =
        withContext(Dispatchers.IO) {
            WamrRuntimeBridge.evict(extId)
            val list = loadInstalled()
            val target = list.firstOrNull { it.id == extId }
                ?: return@withContext list to "Extension not found"
            val dir = File(target.installDirPath)
            val manifestFile = File(dir, "manifest.json")
            if (!manifestFile.exists()) {
                return@withContext list to "manifest.json missing on disk"
            }
            val manifestBytes = manifestFile.readBytes()
            val check = core.validateManifest(manifestBytes)
            if (!check.ok) {
                val updated = list.map { if (it.id == extId) it.copy(enabled = false, lastError = check.errorMessage) else it }
                saveIndex(updated)
                return@withContext updated to "Reload failed: ${check.errorMessage}"
            }
            val parsed = parseManifestObject(manifestBytes.toString(Charsets.UTF_8), dir)
                ?: return@withContext list to "Reload manifest parse failed"
            val updated = list.map {
                if (it.id == extId) parsed.copy(enabled = it.enabled, permissionsApproved = it.permissionsApproved, lastError = null) else it
            }
            saveIndex(updated)
            updated to "Reloaded ${target.name} (WAMR cache cleared)"
        }

    suspend fun uninstall(extId: String): List<InstalledExtension> = withContext(Dispatchers.IO) {
        WamrRuntimeBridge.evict(extId)
        val dir = File(rootDir, extId)
        if (dir.exists()) dir.deleteRecursively()
        val updated = loadInstalled().filterNot { it.id == extId }
        saveIndex(updated)
        updated
    }

    suspend fun probeApiVersion(
        ext: InstalledExtension,
        wasmEnabled: Boolean,
        memoryCapMb: Int,
        fuelMillions: Int,
    ): ExtensionCallResult = withContext(Dispatchers.IO) {
        if (!wasmEnabled) return@withContext ExtensionCallResult(ok = false, errorLabel = "Disabled", error = "WASM extensions disabled in Settings")
        if (!ext.enabled || !ext.permissionsApproved) return@withContext ExtensionCallResult(ok = false, errorLabel = "Consent required", error = "Extension is disabled or awaiting consent")
        val wasmFile = resolveWasmFile(ext) ?: return@withContext ExtensionCallResult(ok = false, errorLabel = "Missing WASM", error = "No .wasm entry in extension")
        WamrRuntimeBridge.callApiVersion(ext.id, wasmFile.readBytes(), memoryCapMb, fuelMillions)
    }

    suspend fun executeDocHandler(
        ext: InstalledExtension,
        handlerName: String,
        inputUtf8: ByteArray,
        wasmEnabled: Boolean,
        memoryCapMb: Int,
        fuelMillions: Int,
    ): ExtensionCallResult = withContext(Dispatchers.IO) {
        if (!wasmEnabled) return@withContext ExtensionCallResult(ok = false, errorLabel = "Disabled", error = "WASM extensions disabled in Settings")
        if (!ext.enabled || !ext.permissionsApproved) return@withContext ExtensionCallResult(ok = false, errorLabel = "Consent required", error = "Extension is disabled or awaiting consent")
        val wasmFile = resolveWasmFile(ext) ?: return@withContext ExtensionCallResult(ok = false, errorLabel = "Missing WASM", error = "No .wasm entry in extension")
        WamrRuntimeBridge.callDocumentFn(
            extId = ext.id,
            wasmBytes = wasmFile.readBytes(),
            handlerName = handlerName,
            inputUtf8 = inputUtf8,
            memoryCapMb = memoryCapMb,
            fuelMillions = fuelMillions,
        )
    }

    fun findFormatterForFile(
        extensions: List<InstalledExtension>,
        fileName: String,
    ): Pair<InstalledExtension, ExtCommandSpec>? {
        val extSuffix = "." + fileName.substringAfterLast('.', "").lowercase()
        if (extSuffix == ".") return null
        for (ext in extensions) {
            if (!ext.enabled || !ext.permissionsApproved) continue
            if ("document:format" !in ext.permissions) continue
            if (ext.wasmEntry.isBlank()) continue
            if (ext.fileAssociations.none { it.lowercase() == extSuffix }) continue
            val fmtCmd = ext.commands.firstOrNull {
                it.handler.contains("format", ignoreCase = true) || it.id.contains("format", ignoreCase = true)
            } ?: continue
            return ext to fmtCmd
        }
        return null
    }

    private fun resolveWasmFile(ext: InstalledExtension): File? {
        if (ext.wasmEntry.isBlank()) return null
        val dir = File(ext.installDirPath).canonicalFile
        val wasm = File(dir, ext.wasmEntry).canonicalFile
        if (!wasm.path.startsWith(dir.path + File.separator)) return null
        return wasm.takeIf { it.exists() && it.isFile }
    }

    private fun safeExtractZip(zipBytes: ByteArray, destDir: File): String? {
        val destCanon = destDir.canonicalFile
        var entryCount = 0
        var totalBytes = 0L
        val seen = mutableSetOf<String>()
        ZipInputStream(zipBytes.inputStream()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > 256) return "too many entries (>256)"
                val name = entry.name
                if (name.isEmpty() || name.startsWith("/") || name.contains("\\") || name.contains('\u0000')) {
                    return "unsafe entry path: $name"
                }
                val segs = name.split('/')
                if (segs.any { it == ".." || it == "." }) return "traversal segment in: $name"
                val lower = name.lowercase()
                if (!seen.add(lower)) return "duplicate entry: $name"
                val target = File(destCanon, name).canonicalFile
                if (!target.path.startsWith(destCanon.path + File.separator)) {
                    return "escaped archive root: $name"
                }
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { out ->
                        val buf = ByteArray(16 * 1024)
                        var entryBytes = 0L
                        while (true) {
                            val r = zis.read(buf)
                            if (r <= 0) break
                            entryBytes += r
                            totalBytes += r
                            if (entryBytes > MAX_PKG_BYTES || totalBytes > MAX_TOTAL_BYTES) {
                                return "extracted size limit exceeded"
                            }
                            out.write(buf, 0, r)
                        }
                    }
                }
                zis.closeEntry()
            }
        }
        return null
    }

    private fun parseManifestObject(rawJson: String, dir: File): InstalledExtension? = runCatching {
        val obj = JSONObject(rawJson)
        val wasmEntry = obj.optString("wasm", "")
        val wasmSize = if (wasmEntry.isNotBlank()) {
            val wf = File(dir, wasmEntry)
            if (wf.exists()) wf.length() else 0L
        } else 0L
        val perms = obj.optJSONArray("permissions").toStringList()
        val assocs = obj.optJSONArray("fileAssociations").toStringList()
        val cmds = buildList {
            val arr = obj.optJSONArray("commands") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val c = arr.getJSONObject(i)
                add(
                    ExtCommandSpec(
                        id = c.getString("id"),
                        title = c.getString("title"),
                        handler = c.optString("handler", ""),
                    ),
                )
            }
        }
        InstalledExtension(
            id = obj.getString("id"),
            name = obj.getString("name"),
            version = obj.getString("version"),
            description = obj.optString("description", ""),
            author = obj.optString("author", ""),
            wasmEntry = wasmEntry,
            wasmSizeBytes = wasmSize,
            permissions = perms,
            fileAssociations = assocs,
            commands = cmds,
            enabled = false,
            permissionsApproved = false,
            installDirPath = dir.absolutePath,
            manifestRawJson = rawJson,
        )
    }.getOrNull()

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return List(length()) { i -> optString(i, "") }.filter { it.isNotBlank() }
    }

    private fun saveIndex(items: List<InstalledExtension>) {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("enabled", item.enabled)
                    put("permissionsApproved", item.permissionsApproved)
                },
            )
        }
        val tmp = File(rootDir, "installed.json.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(arr.toString(2).toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!tmp.renameTo(indexFile)) {
            tmp.copyTo(indexFile, overwrite = true)
            tmp.delete()
        }
    }

    companion object {
        private const val DEMO_ASSET_PATH = "examples/json-tools-ext.csext"
        private const val MAX_PKG_BYTES = 16 * 1024 * 1024
        private const val MAX_TOTAL_BYTES = 32 * 1024 * 1024
    }
}
