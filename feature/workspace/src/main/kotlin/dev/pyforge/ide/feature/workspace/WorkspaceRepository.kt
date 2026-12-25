package dev.pyforge.ide.feature.workspace

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class WorkspaceNode(
    val file: File,
    val relativePath: String,
    val isDirectory: Boolean,
    val depth: Int,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
) {
    val name: String get() = file.name
    val extension: String get() = file.extension.lowercase()
}

data class ProjectInfo(
    val name: String,
    val dir: File,
    val fileCount: Int,
    val lastModifiedMs: Long,
)

/**
 * Internal app-scoped workspace & file manager with SAF .py/.zip import & export.
 * Avoids broad legacy storage hacks entirely.
 */
class WorkspaceRepository(private val context: Context) {
    val rootDir: File = File(context.filesDir, "projects").apply { mkdirs() }
    private val defaultProjectDir: File = File(rootDir, "starter").apply { mkdirs() }

    init {
        seedStarterProjectIfEmpty()
    }

    private fun seedStarterProjectIfEmpty() {
        val existing = defaultProjectDir.listFiles().orEmpty()
        if (existing.isNotEmpty()) return

        File(defaultProjectDir, "main.py").writeText(
            """
            import sys
            import platform

            print("PyForge IDE Ready")
            print(f"Python {sys.version.split()[0]} on {sys.platform}")
            print(f"Machine: {platform.machine()}")

            user = input("Your name [dev]: ").strip() or "dev"
            print(f"Welcome, {user}. Try running plot_demo.py or turtle_demo.py.")
            """.trimIndent() + "\n",
        )

        File(defaultProjectDir, "plot_demo.py").writeText(
            """
            import numpy as np
            import matplotlib.pyplot as plt

            plt.style.use("dark_background")
            x = np.linspace(0, 4 * np.pi, 320)
            fig, ax = plt.subplots(figsize=(7, 4), facecolor="#0B0D10")
            ax.set_facecolor("#13171D")
            ax.plot(x, np.sin(x), color="#22D3EE", linewidth=2, label="sin(x)")
            ax.plot(x, np.cos(x) * 0.65, color="#34D399", linewidth=1.6, label="0.65 cos(x)")
            ax.set_title("PyForge Matplotlib Preview", color="#E8ECF2")
            ax.grid(color="#FFFFFF", alpha=0.08)
            ax.legend(facecolor="#13171D", edgecolor="#26303D")
            plt.show()
            """.trimIndent() + "\n",
        )

        File(defaultProjectDir, "turtle_demo.py").writeText(
            """
            import turtle

            screen = turtle.Screen()
            screen.bgcolor("#0B0D10")
            t = turtle.Turtle()
            t.pensize(2)
            for i in range(60):
                t.pencolor("#22D3EE" if i % 2 == 0 else "#34D399")
                t.forward(i * 3)
                t.right(91)
            turtle.done()
            """.trimIndent() + "\n",
        )

        File(defaultProjectDir, "config.json").writeText(
            """
            {
              "project": "starter",
              "python": "3.13",
              "abi": "arm64-v8a",
              "autoSave": true
            }
            """.trimIndent() + "\n",
        )

        File(defaultProjectDir, "README.md").writeText(
            """
            # PyForge Starter Workspace

            - `main.py` — Interactive `input()` console test
            - `plot_demo.py` — NumPy + Matplotlib dark plot viewer
            - `turtle_demo.py` — Pure-Python `turtle` bridge rendered via Compose Canvas
            - Open **Snippets** for Flask, Pillow, REST API, SQLite FTS5, and `android_bridge` demos.
            """.trimIndent() + "\n",
        )
    }

    fun listProjects(): List<ProjectInfo> {
        return rootDir.listFiles()
            .orEmpty()
            .filter { it.isDirectory }
            .map { dir ->
                val files = dir.walkTopDown().filter { it.isFile }.toList()
                ProjectInfo(
                    name = dir.name,
                    dir = dir,
                    fileCount = files.size,
                    lastModifiedMs = files.maxOfOrNull { it.lastModified() } ?: dir.lastModified(),
                )
            }
            .sortedByDescending { it.lastModifiedMs }
    }

    fun createProject(name: String): File {
        val safe = sanitizeSegment(name).ifEmpty { "project_${System.currentTimeMillis()}" }
        val dir = File(rootDir, safe).apply { mkdirs() }
        val main = File(dir, "main.py")
        if (!main.exists()) {
            main.writeText("print(\"Hello from $safe\")\n")
        }
        return dir
    }

    fun defaultProject(): File = defaultProjectDir

    fun listTree(projectDir: File): List<WorkspaceNode> {
        val result = ArrayList<WorkspaceNode>()
        fun walk(dir: File, depth: Int) {
            val children = dir.listFiles().orEmpty()
                .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            for (child in children) {
                val rel = child.relativeTo(projectDir).path
                result.add(
                    WorkspaceNode(
                        file = child,
                        relativePath = rel,
                        isDirectory = child.isDirectory,
                        depth = depth,
                        sizeBytes = if (child.isFile) child.length() else 0L,
                        lastModifiedMs = child.lastModified(),
                    ),
                )
                if (child.isDirectory) walk(child, depth + 1)
            }
        }
        if (projectDir.isDirectory) walk(projectDir, 0)
        return result
    }

    fun createFile(parentDir: File, fileName: String, initialContent: String = ""): File {
        val safe = sanitizeSegment(fileName)
        require(safe.isNotEmpty()) { "Invalid file name" }
        val target = File(parentDir, safe)
        target.parentFile?.mkdirs()
        if (!target.exists()) {
            target.writeText(initialContent, Charsets.UTF_8)
        }
        return target
    }

    fun createFolder(parentDir: File, folderName: String): File {
        val safe = sanitizeSegment(folderName)
        require(safe.isNotEmpty()) { "Invalid folder name" }
        return File(parentDir, safe).apply { mkdirs() }
    }

    fun rename(target: File, newName: String): File {
        val safe = sanitizeSegment(newName)
        require(safe.isNotEmpty()) { "Invalid name" }
        val dest = File(target.parentFile, safe)
        check(target.renameTo(dest)) { "Failed to rename ${target.name} to $safe" }
        return dest
    }

    fun duplicate(target: File): File {
        val base = target.nameWithoutExtension
        val ext = if (target.extension.isNotEmpty()) ".${target.extension}" else ""
        var idx = 1
        var candidate = File(target.parentFile, "${base}_copy$ext")
        while (candidate.exists()) {
            idx++
            candidate = File(target.parentFile, "${base}_copy$idx$ext")
        }
        if (target.isDirectory) target.copyRecursively(candidate, overwrite = false)
        else target.copyTo(candidate, overwrite = false)
        return candidate
    }

    fun delete(target: File): Boolean = if (target.isDirectory) {
        target.deleteRecursively()
    } else {
        target.delete()
    }

    fun saveText(file: File, text: String) {
        file.parentFile?.mkdirs()
        file.writeText(text, Charsets.UTF_8)
    }

    fun readText(file: File): String =
        if (file.isFile) file.readText(Charsets.UTF_8) else ""

    // -----------------------------------------------------------------------
    // SAF .py / .zip Import & Export
    // -----------------------------------------------------------------------
    fun importFromUri(uri: Uri, targetProjectDir: File): List<File> {
        val displayName = resolveDisplayName(uri) ?: "imported.py"
        val imported = mutableListOf<File>()
        if (displayName.lowercase().endsWith(".zip")) {
            val baseCanonical = targetProjectDir.canonicalPath + File.separator
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ZipInputStream(stream).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(targetProjectDir, entry.name)
                        // Guard against zip-slip path traversal
                        if (!outFile.canonicalPath.startsWith(baseCanonical)) {
                            entry = zis.nextEntry
                            continue
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { out -> zis.copyTo(out) }
                            imported.add(outFile)
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        } else {
            val dest = File(targetProjectDir, sanitizeSegment(displayName))
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
            if (dest.isFile) imported.add(dest)
        }
        return imported
    }

    fun exportFileToUri(file: File, destUri: Uri) {
        context.contentResolver.openOutputStream(destUri)?.use { out ->
            FileInputStream(file).use { input -> input.copyTo(out) }
        }
    }

    fun exportProjectAsZip(projectDir: File, destUri: Uri): Int {
        var count = 0
        context.contentResolver.openOutputStream(destUri)?.use { out ->
            ZipOutputStream(out).use { zos ->
                projectDir.walkTopDown().filter { it.isFile }.forEach { f ->
                    val entryName = f.relativeTo(projectDir).path
                    zos.putNextEntry(ZipEntry(entryName))
                    FileInputStream(f).use { it.copyTo(zos) }
                    zos.closeEntry()
                    count++
                }
            }
        }
        return count
    }

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun sanitizeSegment(raw: String): String =
        raw.trim().replace(Regex("""[/\\:*?"<>|]"""), "_").trim('.')
}
