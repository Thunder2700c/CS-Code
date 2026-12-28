package dev.cscode.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import dev.cscode.core.ProjectTemplate
import java.io.File

/**
 * Direct POSIX storage provider matching CrimsonFS's `StandardStorageProvider` pattern.
 * - Uses `/storage/emulated/0/CSCodeProjects` when `All Files Access` (`MANAGE_EXTERNAL_STORAGE`)
 *   is granted so projects survive uninstalls and stay visible in CrimsonFS/other apps.
 * - Falls back automatically to app-specific POSIX storage (`getExternalFilesDir("projects")`
 *   or `filesDir/projects`) with zero forced SAF popups.
 */
object StandardStorageProvider {
    private const val SHARED_PROJECTS_FOLDER = "CSCodeProjects"

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }

    fun sharedStorageRoot(): File = Environment.getExternalStorageDirectory()

    fun isProtectedAndroidDir(path: String): Boolean {
        val norm = path.replace('\\', '/')
        return (norm.contains("/Android/data") || norm.contains("/Android/obb")) &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    }

    fun defaultProjectsRoot(context: Context): File {
        val dir = if (hasAllFilesAccess()) {
            File(sharedStorageRoot(), SHARED_PROJECTS_FOLDER)
        } else {
            context.getExternalFilesDir("projects") ?: File(context.filesDir, "projects")
        }
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun isUsingAppPrivateRoot(context: Context, uriString: String?): Boolean {
        if (hasAllFilesAccess()) return false
        val path = uriString?.let { Uri.parse(it).takeIf { u -> u.scheme == "file" }?.path } ?: return true
        val extBase = context.getExternalFilesDir(null)?.absolutePath
        val intBase = context.filesDir.absolutePath
        return (extBase != null && path.startsWith(extBase)) || path.startsWith(intBase)
    }

    fun openAllFilesAccessSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val perApp = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(perApp) }
                .onFailure {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
        }
    }

    fun listProjects(context: Context): List<File> {
        val root = defaultProjectsRoot(context)
        return root.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
    }

    /** Direct POSIX folder listing for the built-in Device Storage browser. */
    fun listDirectDirectories(path: String): Pair<List<File>, String?> {
        if (!hasAllFilesAccess() && path.startsWith(sharedStorageRoot().absolutePath)) {
            return emptyList<File>() to "Grant 'All files access' to browse shared storage directly."
        }
        val dir = File(path)
        if (!dir.exists()) return emptyList<File>() to "Folder does not exist: $path"
        val raw = dir.listFiles()
            ?: return if (isProtectedAndroidDir(path)) {
                emptyList<File>() to "Android ${Build.VERSION.RELEASE} restricts direct access here."
            } else {
                emptyList<File>() to "Cannot read folder: $path"
            }
        val dirs = raw.filter { it.isDirectory && !it.name.startsWith(".") }
            .sortedBy { it.name.lowercase() }
        return dirs to null
    }

    /**
     * Creates a project folder inside `defaultProjectsRoot` with starter template files.
     * Returns `(projectDir, starterFileOrNull, errorMessageOrNull)`.
     */
    fun createProject(
        context: Context,
        rawName: String,
        template: ProjectTemplate,
    ): Triple<File?, File?, String?> {
        val clean = rawName.trim()
        if (clean.isEmpty() || clean.contains('/') || clean.contains('\\') || clean == "." || clean == "..") {
            return Triple(null, null, "Enter a valid folder name (no slashes).")
        }
        val root = defaultProjectsRoot(context)
        val projectDir = File(root, clean)
        if (!projectDir.exists() && !projectDir.mkdirs()) {
            return Triple(null, null, "Could not create folder inside ${root.absolutePath}")
        }
        val starter: File? = when (template) {
            ProjectTemplate.BLANK -> null
            ProjectTemplate.WEB_STARTER -> {
                val html = File(projectDir, "index.html")
                val css = File(projectDir, "style.css")
                val js = File(projectDir, "app.js")
                if (!html.exists()) {
                    html.writeText(
                        """<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>$clean</title>
  <link rel="stylesheet" href="./style.css" />
</head>
<body>
  <main class="card">
    <h1>$clean</h1>
    <p>Built offline inside Crimson Studio Code.</p>
    <button id="ping">Test Console</button>
  </main>
  <script src="./app.js"></script>
</body>
</html>
""",
                        Charsets.UTF_8,
                    )
                }
                if (!css.exists()) {
                    css.writeText(
                        """body {
  margin: 0;
  min-height: 100vh;
  display: grid;
  place-items: center;
  background: #0d0d12;
  color: #f4f4f8;
  font-family: system-ui, sans-serif;
}
.card {
  padding: 24px;
  border-radius: 16px;
  border: 1px solid rgba(225, 29, 72, 0.45);
  background: rgba(24, 24, 32, 0.9);
  text-align: center;
}
button {
  margin-top: 12px;
  padding: 10px 18px;
  border: none;
  border-radius: 999px;
  background: #e11d48;
  color: #fff;
  font-weight: 600;
}
""",
                        Charsets.UTF_8,
                    )
                }
                if (!js.exists()) {
                    js.writeText(
                        """console.log("$clean ready");
document.getElementById("ping")?.addEventListener("click", () => {
  console.log("Button clicked at " + new Date().toLocaleTimeString());
});
""",
                        Charsets.UTF_8,
                    )
                }
                html
            }
            ProjectTemplate.JSON_CONFIG -> {
                val cfg = File(projectDir, "config.json")
                if (!cfg.exists()) {
                    cfg.writeText(
                        """{
  "name": "$clean",
  "version": "0.1.0",
  "enabled": true,
  "items": []
}
""",
                        Charsets.UTF_8,
                    )
                }
                cfg
            }
        }
        return Triple(projectDir, starter, null)
    }
}
