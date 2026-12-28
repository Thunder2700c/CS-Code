package dev.cscode.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/**
 * Shares or opens files strictly via `FileProvider` `content://` URIs (matching CrimsonFS's
 * `ShareHelper` pattern — never exposes raw `file://` URIs).
 */
object ShareHelper {
    private fun mimeFor(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "md", "blood", "mcfunction", "cfg", "ini", "toml", "yaml", "yml", "gd", "glsl", "rs", "sh" -> "text/plain"
            "json", "jsonc" -> "application/json"
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "js", "mjs" -> "application/javascript"
            "csext" -> "application/octet-stream"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "text/plain"
        }
    }

    private fun contentUriFor(context: Context, uriString: String, displayName: String): Uri {
        val parsed = Uri.parse(uriString)
        if (parsed.scheme != "file") return parsed
        val file = File(parsed.path ?: return parsed)
        val authority = "${context.packageName}.fileprovider"
        val serveFile = try {
            FileProvider.getUriForFile(context, authority, file)
            file
        } catch (_: IllegalArgumentException) {
            val dir = File(context.cacheDir, "handoff").apply { mkdirs() }
            File(dir, displayName).also { dst ->
                file.inputStream().use { inp -> dst.outputStream().use { out -> inp.copyTo(out) } }
            }
        }
        return FileProvider.getUriForFile(context, authority, serveFile)
    }

    fun openWithOrShare(context: Context, uriString: String, displayName: String): Result<Unit> = runCatching {
        val uri = contentUriFor(context, uriString, displayName)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeFor(displayName)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Open With / Share $displayName").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
