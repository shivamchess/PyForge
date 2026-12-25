package dev.pyforge.ide

import android.app.Application
import dev.pyforge.ide.core.bridge.AndroidBridgeHost
import dev.pyforge.ide.core.bridge.PermissionCoordinator
import dev.pyforge.ide.core.editor.DiagnosticSeverity
import dev.pyforge.ide.core.editor.EditorDiagnostic
import dev.pyforge.ide.core.editor.EditorTabManager
import dev.pyforge.ide.core.python.PythonEngine
import dev.pyforge.ide.core.python.RuntimeOutputListener
import dev.pyforge.ide.core.python.TracebackEntry
import dev.pyforge.ide.core.terminal.SessionMode
import dev.pyforge.ide.core.terminal.TerminalSession
import dev.pyforge.ide.feature.workspace.WorkspaceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Application container owning long-lived IDE services so background Python
 * executions and local servers survive Activity configuration changes.
 */
class PyForgeApp : Application() {
    lateinit var workspace: WorkspaceRepository
        private set
    lateinit var permissions: PermissionCoordinator
        private set
    lateinit var bridgeHost: AndroidBridgeHost
        private set
    lateinit var pythonEngine: PythonEngine
        private set
    lateinit var terminalSession: TerminalSession
        private set
    lateinit var tabManager: EditorTabManager
        private set

    private val _foregroundActive = MutableStateFlow(false)
    val foregroundActive = _foregroundActive.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        workspace = WorkspaceRepository(this)
        permissions = PermissionCoordinator(this)
        bridgeHost = AndroidBridgeHost(this, permissions)
        pythonEngine = PythonEngine(this).apply {
            attachBridgeGateway(bridgeHost)
        }
        terminalSession = TerminalSession(workspace.defaultProject())
        tabManager = EditorTabManager()

        // Seed starter tab immediately for zero-latency launch
        val starterMain = File(workspace.defaultProject(), "main.py")
        if (starterMain.isFile) {
            tabManager.openFile(starterMain, workspace.readText(starterMain))
        }

        pythonEngine.setOutputListener(object : RuntimeOutputListener {
            override fun onStdout(text: String) {
                terminalSession.appendStdout(text)
            }

            override fun onStderr(text: String) {
                terminalSession.appendStderr(text)
            }

            override fun requestInput(prompt: String, masked: Boolean): String? =
                terminalSession.awaitInputBlocking(prompt, masked)

            override fun onRunStarted(label: String) {
                tabManager.clearDiagnostics()
                terminalSession.setMode(SessionMode.RUNNING_SCRIPT, isRunning = true)
                terminalSession.appendSystem("\u001b[36m[run]\u001b[0m $label\n")
            }

            override fun onRunFinished(exitCode: Int, elapsedMs: Long, tracebacks: List<TracebackEntry>) {
                terminalSession.setMode(SessionMode.SHELL, isRunning = false)
                terminalSession.setRunMetrics(exitCode, elapsedMs)
                val statusColor = if (exitCode == 0) "\u001b[32m" else "\u001b[31m"
                terminalSession.appendSystem(
                    "${statusColor}[exit $exitCode]\u001b[0m (${elapsedMs}ms)\n",
                )
                // Push traceback errors straight into sora-editor diagnostics
                tracebacks.groupBy { it.filePath }.forEach { (path, entries) ->
                    val file = File(path)
                    if (file.exists()) {
                        tabManager.setDiagnostics(
                            file.absolutePath,
                            entries.map { tb ->
                                EditorDiagnostic(
                                    filePath = file.absolutePath,
                                    line = tb.line,
                                    message = tb.message,
                                    severity = DiagnosticSeverity.ERROR,
                                )
                            },
                        )
                    }
                }
            }
        })

        // Boot Chaquopy Python 3.13 off the main thread immediately
        pythonEngine.ensureInitialized()
    }

    fun setForegroundServiceFlag(active: Boolean) {
        _foregroundActive.value = active
    }
}
