package dev.pyforge.ide

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.LifecycleOwner
import dev.pyforge.ide.core.bridge.BridgeActivityHost
import dev.pyforge.ide.core.python.ImageOutputEvent
import dev.pyforge.ide.core.ui.PyForgeTheme
import java.io.File

class MainActivity : ComponentActivity(), BridgeActivityHost {
    private val app: PyForgeApp get() = application as PyForgeApp

    private var permissionCallback: ((Map<String, Boolean>) -> Unit)? = null
    private var bridgePickCallback: ((Uri?) -> Unit)? = null
    private var bridgeSaveCallback: ((Uri?) -> Unit)? = null
    private var pendingZipExportDir: File? = null
    private var pendingPngExportEvent: ImageOutputEvent? = null
    private var workspaceRefreshToken by mutableIntStateOf(0)

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        permissionCallback?.invoke(results)
        permissionCallback = null
    }

    private val bridgeOpenDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        bridgePickCallback?.invoke(uri)
        bridgePickCallback = null
    }

    private val bridgeCreateDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        bridgeSaveCallback?.invoke(uri)
        bridgeSaveCallback = null
    }

    private val importSafLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@registerForActivityResult
        runCatching {
            val imported = app.workspace.importFromUri(uri, app.workspace.defaultProject())
            workspaceRefreshToken++
            if (imported.isNotEmpty()) {
                val first = imported.first()
                app.tabManager.openFile(first, app.workspace.readText(first))
                Toast.makeText(this, "Imported ${imported.size} file(s)", Toast.LENGTH_SHORT).show()
            }
        }.onFailure { err ->
            Toast.makeText(this, "Import failed: ${err.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val exportZipLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        val dir = pendingZipExportDir
        pendingZipExportDir = null
        if (uri == null || dir == null) return@registerForActivityResult
        runCatching {
            val count = app.workspace.exportProjectAsZip(dir, uri)
            Toast.makeText(this, "Exported $count files to zip", Toast.LENGTH_SHORT).show()
        }.onFailure { err ->
            Toast.makeText(this, "Export failed: ${err.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val exportPngLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("image/png"),
    ) { uri ->
        val event = pendingPngExportEvent
        pendingPngExportEvent = null
        if (uri == null || event == null) return@registerForActivityResult
        runCatching {
            contentResolver.openOutputStream(uri)?.use { it.write(event.pngBytes) }
            Toast.makeText(this, "Saved PNG", Toast.LENGTH_SHORT).show()
        }.onFailure { err ->
            Toast.makeText(this, "Save failed: ${err.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app.permissions.attachActivityHost(this)

        setContent {
            PyForgeTheme {
                PyForgeIdeApp(
                    app = app,
                    workspaceRefreshToken = workspaceRefreshToken,
                    onImportSaf = {
                        importSafLauncher.launch(arrayOf("*/*"))
                    },
                    onExportZipSaf = { projectDir ->
                        pendingZipExportDir = projectDir
                        exportZipLauncher.launch("${projectDir.name}.zip")
                    },
                    onSavePlotPng = { event ->
                        pendingPngExportEvent = event
                        val clean = event.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "plot" }
                        exportPngLauncher.launch("$clean.png")
                    },
                    onSharePlotPng = { event -> sharePlot(event) },
                    onToggleForegroundService = { toggleForegroundService() },
                )
            }
        }
    }

    override fun onDestroy() {
        app.permissions.detachActivityHost(this)
        super.onDestroy()
    }

    private fun sharePlot(event: ImageOutputEvent) {
        runCatching {
            val dir = File(cacheDir, "shared_plots").apply { mkdirs() }
            val out = File(dir, "pyforge_${event.kind}_${System.currentTimeMillis()}.png")
            out.writeBytes(event.pngBytes)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", out)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share ${event.title}"))
        }.onFailure { err ->
            Toast.makeText(this, "Share failed: ${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleForegroundService() {
        if (app.foregroundActive.value) {
            PyForgeForegroundService.stop(this)
            Toast.makeText(this, "Background service stopped", Toast.LENGTH_SHORT).show()
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestPermissionsAsync(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) {
                    PyForgeForegroundService.start(this, "Keeping local servers & scripts alive")
                }
            } else {
                PyForgeForegroundService.start(this, "Keeping local servers & scripts alive")
            }
        }
    }

    // -----------------------------------------------------------------------
    // BridgeActivityHost (just-in-time permissions & SAF dialogs)
    // -----------------------------------------------------------------------
    override fun requestPermissionsAsync(permissions: Array<String>, callback: (Map<String, Boolean>) -> Unit) {
        runOnUiThread {
            permissionCallback = callback
            requestPermissionsLauncher.launch(permissions)
        }
    }

    override fun openSafPickerAsync(mimeType: String, callback: (Uri?) -> Unit) {
        runOnUiThread {
            bridgePickCallback = callback
            bridgeOpenDocumentLauncher.launch(arrayOf(mimeType))
        }
    }

    override fun createSafDocumentAsync(suggestedName: String, mimeType: String, callback: (Uri?) -> Unit) {
        runOnUiThread {
            bridgeSaveCallback = callback
            bridgeCreateDocumentLauncher.launch(suggestedName)
        }
    }

    override fun lifecycleOwner(): LifecycleOwner = this
}
