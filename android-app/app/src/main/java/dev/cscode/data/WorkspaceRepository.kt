package dev.cscode.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import dev.cscode.core.ConflictPolicy
import dev.cscode.core.EditorCoreDriver
import dev.cscode.core.FileClass
import dev.cscode.core.LineEnding
import dev.cscode.core.PasteResult
import dev.cscode.core.SearchMatch
import dev.cscode.core.SearchPage
import dev.cscode.core.WorkspaceEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.regex.Pattern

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
                        childCount = -1,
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
                val out = ByteArrayOutputStream()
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

    suspend fun createEntry(parentUriString: String, rawPath: String, isDir: Boolean): WorkspaceEntry? =
        withContext(Dispatchers.IO) {
            val normalized = rawPath.trim().replace('\\', '/').trim('/')
            if (normalized.isEmpty()) return@withContext null
            val segments = normalized.split('/').filter { it.isNotEmpty() }
            if (segments.isEmpty() || segments.any { it == "." || it == ".." || it.contains('\u0000') }) {
                return@withContext null
            }
            val uri = Uri.parse(parentUriString)
            if (uri.scheme == "file") {
                val baseDir = File(uri.path ?: return@withContext null)
                val target = File(baseDir, segments.joinToString(File.separator))
                val baseCanon = runCatching { baseDir.canonicalPath }.getOrNull() ?: return@withContext null
                val tgtCanon = runCatching { target.canonicalPath }.getOrNull() ?: return@withContext null
                if (!tgtCanon.startsWith(baseCanon + File.separator)) return@withContext null
                val ok = if (isDir) {
                    target.mkdirs() || target.isDirectory
                } else {
                    target.parentFile?.mkdirs()
                    target.createNewFile() || target.isFile
                }
                if (!ok) return@withContext null
                return@withContext WorkspaceEntry(
                    id = target.toURI().toString(),
                    name = target.name,
                    uriString = Uri.fromFile(target).toString(),
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else target.length(),
                    isHidden = target.name.startsWith("."),
                    fileClass = if (isDir) FileClass.TEXT else core.classifyPath(target.name),
                    childCount = if (isDir) 0 else -1,
                )
            }
            var cur = DocumentFile.fromTreeUri(context, uri)
                ?: DocumentFile.fromSingleUri(context, uri)
                ?: return@withContext null
            for (i in 0 until segments.lastIndex) {
                val seg = segments[i]
                cur = cur.findFile(seg)?.takeIf { it.isDirectory }
                    ?: cur.createDirectory(seg)
                    ?: return@withContext null
            }
            val leaf = segments.last()
            val created = if (isDir) {
                cur.findFile(leaf)?.takeIf { it.isDirectory } ?: cur.createDirectory(leaf)
            } else {
                cur.findFile(leaf)?.takeIf { it.isFile } ?: cur.createFile("application/octet-stream", leaf)
            } ?: return@withContext null
            WorkspaceEntry(
                id = created.uri.toString(),
                name = created.name ?: leaf,
                uriString = created.uri.toString(),
                isDirectory = isDir,
                sizeBytes = 0L,
                isHidden = leaf.startsWith("."),
                fileClass = if (isDir) FileClass.TEXT else core.classifyPath(leaf),
                childCount = if (isDir) 0 else -1,
            )
        }

    suspend fun duplicateEntry(uriString: String, fallbackParentUri: String): WorkspaceEntry? =
        withContext(Dispatchers.IO) {
            val uri = Uri.parse(uriString)
            val name = resolveDisplayName(uriString)
            val dot = name.lastIndexOf('.')
            val isDir = isDirectory(uri)
            val stem = if (!isDir && dot > 0) name.substring(0, dot) else name
            val ext = if (!isDir && dot > 0) name.substring(dot) else ""
            val parentUri = if (uri.scheme == "file") {
                File(uri.path ?: return@withContext null).parentFile?.let { Uri.fromFile(it).toString() }
                    ?: fallbackParentUri
            } else {
                fallbackParentUri
            }
            val existing = listChildren(parentUri, includeHidden = true).map { it.name }.toSet()
            var candidate = "$stem copy$ext"
            var n = 2
            while (candidate in existing && n < 200) {
                candidate = "$stem copy $n$ext"
                n++
            }
            val copied = copyNodeRecursive(uriString, parentUri, candidate, ConflictPolicy.KEEP_BOTH, depth = 0)
            if (!copied.first) return@withContext null
            findChildByName(parentUri, candidate)
        }

    suspend fun findIndexHtmlUri(rootUriString: String): String? = withContext(Dispatchers.IO) {
        val children = listChildren(rootUriString, includeHidden = false)
        children.firstOrNull { !it.isDirectory && it.name.equals("index.html", ignoreCase = true) }?.uriString
            ?: children.firstOrNull { !it.isDirectory && it.name.equals("index.htm", ignoreCase = true) }?.uriString
    }

    fun parentFolderUri(rootUriString: String, currentDirUriString: String): String? {
        val root = Uri.parse(rootUriString)
        val cur = Uri.parse(currentDirUriString)
        if (root.scheme == "file" && cur.scheme == "file") {
            val rootCanon = runCatching { File(root.path ?: "").canonicalPath }.getOrNull() ?: return null
            val curFile = runCatching { File(cur.path ?: "").canonicalFile }.getOrNull() ?: return null
            if (curFile.path == rootCanon || !curFile.path.startsWith(rootCanon + File.separator)) return null
            val parent = curFile.parentFile ?: return null
            return if (parent.path == rootCanon || parent.path.startsWith(rootCanon + File.separator)) {
                Uri.fromFile(parent).toString()
            } else null
        }
        val rel = relativePathInWorkspace(rootUriString, currentDirUriString) ?: return null
        if (rel.isEmpty()) return null
        val parentRel = rel.substringBeforeLast('/', "")
        if (parentRel.isEmpty()) return rootUriString
        return resolveWorkspaceDocumentDir(rootUriString, parentRel)?.uri?.toString() ?: rootUriString
    }

    private fun resolveWorkspaceDocumentDir(rootUriString: String, rawRel: String): DocumentFile? {
        val rootUri = Uri.parse(rootUriString)
        if (rootUri.scheme == "file") return null
        var cur: DocumentFile = DocumentFile.fromTreeUri(context, rootUri) ?: return null
        for (seg in rawRel.split('/').filter { it.isNotEmpty() }) {
            if (seg == "." || seg == "..") return null
            cur = cur.findFile(seg) ?: return null
        }
        return cur.takeIf { it.isDirectory }
    }

    fun folderDisplayName(uriString: String): String {
        val uri = Uri.parse(uriString)
        if (uri.scheme == "file") {
            return File(uri.path ?: uriString).name.ifBlank { uriString }
        }
        val docName = runCatching { DocumentFile.fromTreeUri(context, uri)?.name }.getOrNull()
        if (!docName.isNullOrBlank()) return docName
        val decoded = runCatching { Uri.decode(uriString) }.getOrDefault(uriString)
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
            ?: runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
        return docId?.substringAfterLast(':')?.substringAfterLast('/')?.ifBlank { null }
            ?: decoded.substringAfterLast('/').ifBlank { "Workspace" }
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

    /** Returns names in `sourceNames` that already exist inside `targetDirUriString`. */
    suspend fun findConflicts(targetDirUriString: String, sourceNames: List<String>): List<String> =
        withContext(Dispatchers.IO) {
            val existing = listChildren(targetDirUriString, includeHidden = true).map { it.name }.toSet()
            sourceNames.filter { it in existing }
        }

    /** Blocks copying/moving a folder into itself or any of its descendants. */
    fun isSelfOrDescendant(sourceUri: String, targetDirUri: String): Boolean {
        val src = Uri.parse(sourceUri)
        val dst = Uri.parse(targetDirUri)
        if (src.scheme == "file" && dst.scheme == "file") {
            val sp = runCatching { File(src.path ?: "").canonicalPath }.getOrNull() ?: return false
            val dp = runCatching { File(dst.path ?: "").canonicalPath }.getOrNull() ?: return false
            return dp == sp || dp.startsWith("$sp/")
        }
        val sd = runCatching { DocumentsContract.getDocumentId(src) }.getOrNull()
        val dd = runCatching { DocumentsContract.getDocumentId(dst) }.getOrNull()
        if (sd != null && dd != null) {
            return dd == sd || dd.startsWith("$sd/")
        }
        return targetDirUri == sourceUri || targetDirUri.startsWith("$sourceUri/")
    }

    /**
     * Recursive folder + file Copy/Paste supporting both `file://` and SAF `DocumentFile` trees,
     * self-into-descendant protection, and explicit conflict resolution policy.
     */
    suspend fun pasteEntries(
        targetDirUriString: String,
        sourceUris: List<String>,
        sourceNames: List<String>,
        move: Boolean,
        conflictPolicy: ConflictPolicy,
    ): PasteResult = withContext(Dispatchers.IO) {
        var copied = 0
        var skipped = 0
        for (i in sourceUris.indices) {
            val srcUri = sourceUris[i]
            val baseName = sourceNames.getOrElse(i) { resolveDisplayName(srcUri) }
            if (isSelfOrDescendant(srcUri, targetDirUriString)) {
                return@withContext PasteResult(
                    copiedCount = copied,
                    skippedCount = skipped,
                    blockedReason = "Cannot paste '$baseName' into itself or a subfolder.",
                )
            }
            val result = copyNodeRecursive(srcUri, targetDirUriString, baseName, conflictPolicy, depth = 0)
            if (result.first) {
                copied++
                if (move) deleteEntry(srcUri)
            } else if (result.second) {
                skipped++
            }
        }
        PasteResult(copiedCount = copied, skippedCount = skipped)
    }

    private suspend fun copyNodeRecursive(
        srcUriString: String,
        destDirUriString: String,
        targetName: String,
        policy: ConflictPolicy,
        depth: Int,
    ): Pair<Boolean, Boolean> {
        if (depth > 16) return Pair(false, true)
        val srcUri = Uri.parse(srcUriString)
        val isDir = isDirectory(srcUri)
        val existing = findChildByName(destDirUriString, targetName)
        val finalName = if (existing != null) {
            when (policy) {
                ConflictPolicy.SKIP -> return Pair(false, true)
                ConflictPolicy.KEEP_BOTH -> uniqueName(destDirUriString, targetName)
                ConflictPolicy.OVERWRITE -> {
                    if (!isDir && !existing.isDirectory) {
                        return Pair(streamCopyUri(srcUriString, existing.uriString), false)
                    }
                    targetName
                }
            }
        } else targetName

        if (isDir) {
            val dstDir = findChildByName(destDirUriString, finalName)
                ?: createEntry(destDirUriString, finalName, isDir = true)
                ?: return Pair(false, false)
            val children = listChildren(srcUriString, includeHidden = true, depth = depth + 1)
            for (child in children) {
                copyNodeRecursive(child.uriString, dstDir.uriString, child.name, policy, depth + 1)
            }
            return Pair(true, false)
        } else {
            val dstFile = findChildByName(destDirUriString, finalName)
                ?: createEntry(destDirUriString, finalName, isDir = false)
                ?: return Pair(false, false)
            return Pair(streamCopyUri(srcUriString, dstFile.uriString), false)
        }
    }

    /** Streams bytes in 64 KiB chunks so large copy/paste operations never buffer whole files in RAM. */
    private suspend fun streamCopyUri(srcUriString: String, dstUriString: String): Boolean =
        withContext(Dispatchers.IO) {
            val srcUri = Uri.parse(srcUriString)
            val dstUri = Uri.parse(dstUriString)
            runCatching {
                val ins = if (srcUri.scheme == "file") {
                    File(srcUri.path ?: return@runCatching false).inputStream()
                } else {
                    context.contentResolver.openInputStream(srcUri) ?: return@runCatching false
                }
                ins.use { input ->
                    if (dstUri.scheme == "file") {
                        val dst = File(dstUri.path ?: return@runCatching false)
                        val tmp = File(dst.parentFile, ".${dst.name}.cscode.tmp")
                        FileOutputStream(tmp).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val r = input.read(buf)
                                if (r <= 0) break
                                out.write(buf, 0, r)
                            }
                        }
                        if (!tmp.renameTo(dst)) {
                            tmp.copyTo(dst, overwrite = true)
                            tmp.delete()
                        }
                        true
                    } else {
                        val out = context.contentResolver.openOutputStream(dstUri, "wt")
                            ?: return@runCatching false
                        out.use { output ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val r = input.read(buf)
                                if (r <= 0) break
                                output.write(buf, 0, r)
                            }
                            output.flush()
                        }
                        true
                    }
                }
            }.getOrDefault(false)
        }

    fun statFile(uriString: String): Pair<Long, Long> {
        val uri = Uri.parse(uriString)
        return runCatching {
            if (uri.scheme == "file") {
                val f = File(uri.path ?: return@runCatching 0L to -1L)
                if (!f.exists()) 0L to -1L else f.lastModified() to f.length()
            } else {
                val doc = DocumentFile.fromSingleUri(context, uri) ?: return@runCatching 0L to -1L
                doc.lastModified() to doc.length()
            }
        }.getOrDefault(0L to -1L)
    }

    fun uriExistsReadable(uriString: String): Boolean {
        if (uriString.startsWith("untitled://")) return true
        val uri = Uri.parse(uriString)
        return runCatching {
            if (uri.scheme == "file") {
                val f = File(uri.path ?: return@runCatching false)
                f.exists() && f.isFile && f.canRead()
            } else {
                DocumentFile.fromSingleUri(context, uri)?.exists() == true
            }
        }.getOrDefault(false)
    }

    private suspend fun findChildByName(dirUriString: String, name: String): WorkspaceEntry? =
        listChildren(dirUriString, includeHidden = true).firstOrNull { it.name == name }

    private suspend fun uniqueName(dirUriString: String, baseName: String): String {
        val existing = listChildren(dirUriString, includeHidden = true).map { it.name }.toSet()
        val dot = baseName.lastIndexOf('.')
        val stem = if (dot > 0) baseName.substring(0, dot) else baseName
        val ext = if (dot > 0) baseName.substring(dot) else ""
        var n = 1
        while (n < 500) {
            val candidate = "$stem ($n)$ext"
            if (candidate !in existing) return candidate
            n++
        }
        return "${stem}_copy$ext"
    }

    private fun isDirectory(uri: Uri): Boolean {
        if (uri.scheme == "file") {
            return File(uri.path ?: return false).isDirectory
        }
        return DocumentFile.fromTreeUri(context, uri)?.isDirectory == true ||
            DocumentFile.fromSingleUri(context, uri)?.isDirectory == true
    }

    /**
     * Resolves a relative path safely inside a `file://` workspace root (rejects `../` & abs paths)
     * for the sandboxed offline WebView preview handler.
     */
    fun resolveWorkspaceFile(rootUriString: String, rawRelativePath: String): File? {
        val rootUri = Uri.parse(rootUriString)
        if (rootUri.scheme != "file") return null
        val rootDir = File(rootUri.path ?: return null).canonicalFile
        val clean = rawRelativePath.trimStart('/')
        if (clean.isEmpty() || clean.contains('\u0000') || clean.contains('\\')) return null
        val parts = clean.split('/')
        if (parts.any { it == ".." || it == "." }) return null
        val candidate = File(rootDir, clean).canonicalFile
        if (candidate.path != rootDir.path && !candidate.path.startsWith(rootDir.path + File.separator)) {
            return null
        }
        return candidate.takeIf { it.exists() && it.isFile }
    }

    /** Resolves a relative path safely inside a SAF `content://` workspace tree for WebView preview. */
    fun resolveWorkspaceDocument(rootUriString: String, rawRelativePath: String): DocumentFile? {
        val rootUri = Uri.parse(rootUriString)
        if (rootUri.scheme == "file") return null
        val clean = rawRelativePath.trimStart('/')
        if (clean.isEmpty() || clean.contains('\u0000') || clean.contains('\\')) return null
        val parts = clean.split('/')
        if (parts.any { it == ".." || it == "." }) return null
        var cur: DocumentFile = DocumentFile.fromTreeUri(context, rootUri) ?: return null
        for (seg in parts) {
            cur = cur.findFile(seg) ?: return null
        }
        return cur.takeIf { it.isFile }
    }

    /**
     * Returns a workspace-relative POSIX path (e.g. `sub/page.html`) for nested HTML preview
     * asset resolution, or null if outside workspace root.
     */
    fun relativePathInWorkspace(rootUriString: String, targetUriString: String): String? {
        val rootUri = Uri.parse(rootUriString)
        val targetUri = Uri.parse(targetUriString)
        if (rootUri.scheme == "file" && targetUri.scheme == "file") {
            val rootPath = runCatching { File(rootUri.path ?: "").canonicalPath }.getOrNull() ?: return null
            val targetPath = runCatching { File(targetUri.path ?: "").canonicalPath }.getOrNull() ?: return null
            if (!targetPath.startsWith(rootPath + File.separator)) return null
            return targetPath.removePrefix(rootPath + File.separator).replace(File.separatorChar, '/')
        }
        if (rootUri.scheme != "file" && targetUri.scheme != "file") {
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(rootUri) }.getOrNull() ?: return null
            val targetDocId = runCatching { DocumentsContract.getDocumentId(targetUri) }.getOrNull() ?: return null
            if (targetDocId.startsWith("$rootDocId/")) {
                return targetDocId.removePrefix("$rootDocId/").trimStart('/')
            }
            if (rootDocId.endsWith(":") && targetDocId.startsWith(rootDocId)) {
                return targetDocId.removePrefix(rootDocId).trimStart('/')
            }
        }
        return null
    }

    /**
     * Bounded streaming Kotlin fallback search for SAF `content://` trees (since Android SAF
     * does not expose POSIX paths to Blood `cscode_search_page`). Supports literal & regex,
     * case sensitivity, hidden-file toggle, cooperative cancellation, and pagination.
     */
    suspend fun searchSafWorkspace(
        rootUriString: String,
        query: String,
        offset: Int,
        limit: Int,
        includeHidden: Boolean,
        caseSensitive: Boolean,
        isRegex: Boolean,
    ): SearchPage = withContext(Dispatchers.IO) {
        val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(rootUriString))
            ?: return@withContext SearchPage(0, emptyList(), "Could not open SAF folder tree", backend = "SAF fallback")
        val pattern: Pattern? = if (isRegex) {
            runCatching {
                Pattern.compile(query, if (caseSensitive) 0 else Pattern.CASE_INSENSITIVE)
            }.getOrElse {
                return@withContext SearchPage(0, emptyList(), "Invalid regex: ${it.message}", backend = "SAF fallback")
            }
        } else null
        val needle = if (caseSensitive) query else query.lowercase()

        val allMatches = mutableListOf<SearchMatch>()
        var filesVisited = 0
        val maxFiles = 600
        val maxMatches = 500
        val maxFileBytes = 2 * 1024 * 1024

        suspend fun walk(dir: DocumentFile, prefix: String, depth: Int) {
            if (depth > 12 || filesVisited >= maxFiles || allMatches.size >= maxMatches) return
            currentCoroutineContext().ensureActive()
            for (child in dir.listFiles()) {
                if (filesVisited >= maxFiles || allMatches.size >= maxMatches) return
                currentCoroutineContext().ensureActive()
                val name = child.name ?: continue
                if (!includeHidden && name.startsWith(".")) continue
                val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                if (child.isDirectory) {
                    walk(child, rel, depth + 1)
                } else if (child.isFile) {
                    val cls = core.classifyPath(name)
                    if (cls == FileClass.BINARY || cls == FileClass.ARCHIVE || cls == FileClass.EXTENSION_PKG) continue
                    if (child.length() > maxFileBytes) continue
                    filesVisited++
                    val bytes = runCatching {
                        context.contentResolver.openInputStream(child.uri)?.use { ins ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(16 * 1024)
                            var rem = maxFileBytes
                            while (rem > 0) {
                                val r = ins.read(buf, 0, minOf(buf.size, rem))
                                if (r <= 0) break
                                out.write(buf, 0, r)
                                rem -= r
                            }
                            out.toByteArray()
                        }
                    }.getOrNull() ?: continue
                    if (isLikelyBinary(bytes)) continue
                    val lines = bytes.toString(Charsets.UTF_8).lineSequence()
                    var lineNo = 0
                    for (lineText in lines) {
                        lineNo++
                        if (allMatches.size >= maxMatches) break
                        val colIdx = if (pattern != null) {
                            val m = pattern.matcher(lineText)
                            if (m.find()) m.start() else -1
                        } else {
                            val hay = if (caseSensitive) lineText else lineText.lowercase()
                            hay.indexOf(needle)
                        }
                        if (colIdx >= 0) {
                            allMatches += SearchMatch(
                                path = rel,
                                line = lineNo,
                                column = colIdx + 1,
                                preview = lineText.trim().take(160),
                                uriString = child.uri.toString(),
                            )
                        }
                    }
                }
            }
        }

        walk(rootDoc, "", 0)
        val safeOffset = offset.coerceIn(0, allMatches.size)
        val pageItems = allMatches.drop(safeOffset).take(limit.coerceAtLeast(1))
        SearchPage(
            totalMatches = allMatches.size,
            items = pageItems,
            backend = "SAF fallback",
        )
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
