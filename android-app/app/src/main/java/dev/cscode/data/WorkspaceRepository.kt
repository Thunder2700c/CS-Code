package dev.cscode.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import dev.cscode.core.EditorCoreDriver
import dev.cscode.core.FileClass
import dev.cscode.core.LineEnding
import dev.cscode.core.WorkspaceEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class WorkspaceRepository(
    private val context: Context,
    private val core: EditorCoreDriver,
) {
    suspend fun listChildren(
        parentUriString: String,
        includeHidden: Boolean,
        depth: Int = 0,
    ): List<WorkspaceEntry> = withContext(Dispatchers.IO) {
        val uri = Uri.parse(parentUriString)
        if (uri.scheme == "file") {
            val dir = File(uri.path ?: return@withContext emptyList())
            val files = dir.listFiles()?.toList().orEmpty()
            return@withContext files
                .filter { includeHidden || !it.name.startsWith(".") }
                .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
                .map { f ->
                    WorkspaceEntry(
                        id = f.toURI().toString(),
                        name = f.name,
                        uriString = Uri.fromFile(f).toString(),
                        isDirectory = f.isDirectory,
                        sizeBytes = if (f.isFile) f.length() else 0L,
                        isHidden = f.name.startsWith("."),
                        fileClass = if (f.isDirectory) FileClass.TEXT else core.classifyPath(f.name),
                        depth = depth,
                    )
                }
        }
        val doc = DocumentFile.fromTreeUri(context, uri)
            ?: DocumentFile.fromSingleUri(context, uri)
            ?: return@withContext emptyList()
        doc.listFiles()
            .mapNotNull { child ->
                val name = child.name ?: return@mapNotNull null
                if (!includeHidden && name.startsWith(".")) return@mapNotNull null
                WorkspaceEntry(
                    id = child.uri.toString(),
                    name = name,
                    uriString = child.uri.toString(),
                    isDirectory = child.isDirectory,
                    sizeBytes = if (child.isFile) child.length() else 0L,
                    isHidden = name.startsWith("."),
                    fileClass = if (child.isDirectory) FileClass.TEXT else core.classifyPath(name),
                    depth = depth,
                )
            }
            .sortedWith(compareByDescending<WorkspaceEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    suspend fun readBytes(uriString: String, maxBytes: Int = 4 * 1024 * 1024): ByteArray =
        withContext(Dispatchers.IO) {
            val uri = Uri.parse(uriString)
            val stream = if (uri.scheme == "file") {
                val f = File(uri.path ?: return@withContext ByteArray(0))
                if (!f.exists() || !f.isFile) return@withContext ByteArray(0)
                f.inputStream()
            } else {
                context.contentResolver.openInputStream(uri)
            } ?: return@withContext ByteArray(0)

            stream.use { ins ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var remaining = maxBytes
                while (remaining > 0) {
                    val read = ins.read(buf, 0, minOf(buf.size, remaining))
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    remaining -= read
                }
                out.toByteArray()
            }
        }

    suspend fun writeBytes(uriString: String, data: ByteArray, durable: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") {
                val path = uri.path ?: return@withContext false
                if (core.isNativeLinked) {
                    return@withContext core.atomicWrite(path, data, durable)
                }
                val target = File(path)
                val tmp = File(target.parentFile, ".${target.name}.cscode.tmp")
                return@withContext runCatching {
                    FileOutputStream(tmp).use { out ->
                        out.write(data)
                        if (durable) out.fd.sync()
                    }
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                    true
                }.onFailure { tmp.delete() }.getOrDefault(false)
            }
            runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(data)
                    out.flush()
                } != null
            }.getOrDefault(false)
        }

    suspend fun createEntry(parentUriString: String, name: String, isDir: Boolean): WorkspaceEntry? =
        withContext(Dispatchers.IO) {
            val clean = name.trim()
            if (clean.isEmpty() || clean.contains('/') || clean.contains('\\') || clean == "." || clean == "..") {
                return@withContext null
            }
            val uri = Uri.parse(parentUriString)
            if (uri.scheme == "file") {
                val target = File(uri.path ?: return@withContext null, clean)
                val ok = if (isDir) target.mkdirs() else target.createNewFile()
                if (!ok && !target.exists()) return@withContext null
                return@withContext WorkspaceEntry(
                    id = target.toURI().toString(),
                    name = target.name,
                    uriString = Uri.fromFile(target).toString(),
                    isDirectory = isDir,
                    sizeBytes = 0L,
                    isHidden = target.name.startsWith("."),
                    fileClass = if (isDir) FileClass.TEXT else core.classifyPath(target.name),
                )
            }
            val parent = DocumentFile.fromTreeUri(context, uri) ?: return@withContext null
            val created = if (isDir) {
                parent.createDirectory(clean)
            } else {
                parent.createFile("application/octet-stream", clean)
            } ?: return@withContext null
            WorkspaceEntry(
                id = created.uri.toString(),
                name = created.name ?: clean,
                uriString = created.uri.toString(),
                isDirectory = isDir,
                sizeBytes = 0L,
                isHidden = clean.startsWith("."),
                fileClass = if (isDir) FileClass.TEXT else core.classifyPath(clean),
            )
        }

    suspend fun renameEntry(uriString: String, newName: String): Boolean =
        withContext(Dispatchers.IO) {
            val clean = newName.trim()
            if (clean.isEmpty() || clean.contains('/') || clean.contains('\\')) return@withContext false
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") {
                val f = File(uri.path ?: return@withContext false)
                val dst = File(f.parentFile, clean)
                return@withContext f.renameTo(dst)
            }
            runCatching {
                DocumentsContract.renameDocument(context.contentResolver, uri, clean) != null
            }.getOrDefault(false)
        }

    suspend fun deleteEntry(uriString: String): Boolean = withContext(Dispatchers.IO) {
        val uri = Uri.parse(uriString)
        if (uri.scheme == "file") {
            val f = File(uri.path ?: return@withContext false)
            return@withContext if (f.isDirectory) f.deleteRecursively() else f.delete()
        }
        runCatching {
            val doc = DocumentFile.fromSingleUri(context, uri) ?: return@runCatching false
            doc.delete()
        }.getOrDefault(false)
    }

    suspend fun pasteEntries(
        targetDirUriString: String,
        sourceUris: List<String>,
        sourceNames: List<String>,
        move: Boolean,
    ): Int = withContext(Dispatchers.IO) {
        var count = 0
        for (i in sourceUris.indices) {
            val src = sourceUris[i]
            val name = sourceNames.getOrElse(i) { "copied_file" }
            val created = createEntry(targetDirUriString, name, isDir = false) ?: continue
            val bytes = readBytes(src)
            if (writeBytes(created.uriString, bytes, durable = false)) {
                if (move) deleteEntry(src)
                count++
            }
        }
        count
    }

    fun resolveDisplayName(uriString: String): String {
        val uri = Uri.parse(uriString)
        if (uri.scheme == "file") return File(uri.path ?: uriString).name
        return runCatching {
            DocumentFile.fromSingleUri(context, uri)?.name
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "untitled"
    }

    fun detectLineEnding(bytes: ByteArray): LineEnding {
        var sawLf = false
        var sawCrlf = false
        var i = 0
        while (i < bytes.size) {
            if (bytes[i] == 13.toByte() && i + 1 < bytes.size && bytes[i + 1] == 10.toByte()) {
                sawCrlf = true
                i += 2
            } else if (bytes[i] == 10.toByte()) {
                sawLf = true
                i += 1
            } else {
                i += 1
            }
        }
        return when {
            sawLf && sawCrlf -> LineEnding.MIXED
            sawCrlf -> LineEnding.CRLF
            else -> LineEnding.LF
        }
    }

    fun isLikelyBinary(bytes: ByteArray): Boolean {
        val lim = minOf(bytes.size, 4096)
        for (i in 0 until lim) {
            if (bytes[i] == 0.toByte()) return true
        }
        return false
    }

    fun languageLabelFor(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "html", "htm" -> "HTML"
            "css" -> "CSS"
            "js", "mjs", "cjs" -> "JS"
            "json", "jsonc" -> "JSON"
            "md", "markdown" -> "MD"
            "blood" -> "BLOOD"
            "kt", "kts" -> "KT"
            "c", "h" -> "C"
            "cpp", "hpp", "cc" -> "CPP"
            "rs" -> "RS"
            "py" -> "PY"
            "sh", "bash" -> "SH"
            "yaml", "yml" -> "YAML"
            "toml" -> "TOML"
            "xml" -> "XML"
            "ini", "cfg" -> "CFG"
            "gd" -> "GD"
            "glsl", "frag", "vert" -> "GLSL"
            "mcfunction" -> "MCFN"
            "csext" -> "CSEXT"
            else -> "TEXT"
        }
    }
}
