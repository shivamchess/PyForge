package dev.pyforge.ide

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pyforge.ide.core.editor.DiagnosticSeverity
import dev.pyforge.ide.core.editor.EditorDiagnostic
import dev.pyforge.ide.core.editor.EditorTabStrip
import dev.pyforge.ide.core.editor.ExtraKeyAction
import dev.pyforge.ide.core.editor.ExtraKeyBar
import dev.pyforge.ide.core.editor.FindReplaceBar
import dev.pyforge.ide.core.editor.SoraEditorController
import dev.pyforge.ide.core.editor.SoraEditorHost
import dev.pyforge.ide.core.python.ImageOutputEvent
import dev.pyforge.ide.core.python.LocalServerEndpoint
import dev.pyforge.ide.core.python.TurtleCommand
import dev.pyforge.ide.core.terminal.TerminalView
import dev.pyforge.ide.core.ui.AccentActionPill
import dev.pyforge.ide.core.ui.CompactIconButton
import dev.pyforge.ide.core.ui.GlassBar
import dev.pyforge.ide.core.ui.HairlineDivider
import dev.pyforge.ide.core.ui.JetBrainsMonoFamily
import dev.pyforge.ide.core.ui.PyForgeIcons
import dev.pyforge.ide.core.ui.PyForgePalette
import dev.pyforge.ide.core.ui.StatusTag
import dev.pyforge.ide.feature.packages.PackagesScreen
import dev.pyforge.ide.feature.snippets.SnippetTemplate
import dev.pyforge.ide.feature.snippets.SnippetsScreen
import dev.pyforge.ide.feature.workspace.DashboardScreen
import dev.pyforge.ide.feature.workspace.NamePromptDialog
import dev.pyforge.ide.feature.workspace.PlotViewerSheet
import dev.pyforge.ide.feature.workspace.TurtleCanvasSheet
import dev.pyforge.ide.feature.workspace.WebPreviewSheet
import dev.pyforge.ide.feature.workspace.WorkspaceExplorerSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private enum class IdeRoute(val label: String, val icon: ImageVector) {
    HOME("Home", PyForgeIcons.Home),
    EDITOR("Code", PyForgeIcons.Code),
    TERMINAL("Term", PyForgeIcons.Terminal),
    PACKAGES("Pip", PyForgeIcons.PackageBox),
    SNIPPETS("Snips", PyForgeIcons.Snippet),
}

@Composable
fun PyForgeIdeApp(
    app: PyForgeApp,
    onImportSaf: () -> Unit,
    onExportZipSaf: (File) -> Unit,
    onSavePlotPng: (ImageOutputEvent) -> Unit,
    onSharePlotPng: (ImageOutputEvent) -> Unit,
    onToggleForegroundService: () -> Unit,
    workspaceRefreshToken: Int,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val editorState by app.tabManager.state.collectAsState()
    val engineState by app.pythonEngine.state.collectAsState()
    val localServers by app.pythonEngine.localServers.collectAsState()
    val fgActive by app.foregroundActive.collectAsState()

    val editorController = remember { SoraEditorController() }
    var currentRoute by remember { mutableStateOf(IdeRoute.HOME) }
    var activeProjectDir by remember { mutableStateOf(app.workspace.defaultProject()) }
    var refreshCounter by remember { mutableIntStateOf(0) }
    var installedPkgCount by remember { mutableIntStateOf(0) }

    var showExplorer by remember { mutableStateOf(false) }
    var showNewProjectDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var ctrlActive by remember { mutableStateOf(false) }

    var latestImageEvent by remember { mutableStateOf<ImageOutputEvent?>(null) }
    var showPlotSheet by remember { mutableStateOf(false) }
    val turtleCommands = remember { mutableStateListOf<TurtleCommand>() }
    var showTurtleSheet by remember { mutableStateOf(false) }
    var activeWebEndpoint by remember { mutableStateOf<LocalServerEndpoint?>(null) }

    val shellExecutor = remember {
        ShellCommandExecutor(
            engine = app.pythonEngine,
            session = app.terminalSession,
            scope = scope,
            onWorkspaceMutated = { refreshCounter++ },
        )
    }

    val projects = remember(refreshCounter, workspaceRefreshToken) { app.workspace.listProjects() }
    val fileTree = remember(activeProjectDir, refreshCounter, workspaceRefreshToken) {
        app.workspace.listTree(activeProjectDir)
    }

    // Fetch installed count once Python initializes
    LaunchedEffect(engineState.initialized) {
        if (engineState.initialized) {
            installedPkgCount = app.pythonEngine.listInstalledPackages().size
        }
    }

    // Auto-open Matplotlib / Pillow preview sheets on plt.show() / Image.show()
    LaunchedEffect(Unit) {
        app.pythonEngine.imageOutputs.collect { ev ->
            latestImageEvent = ev
            showPlotSheet = true
        }
    }

    // Collect Turtle vector commands & open native Compose Canvas
    LaunchedEffect(Unit) {
        app.pythonEngine.turtleCommands.collect { cmd ->
            if (cmd.op == "clear") {
                turtleCommands.clear()
            } else {
                turtleCommands.add(cmd)
                if (cmd.op == "init" || cmd.op == "done" || turtleCommands.size == 1) {
                    showTurtleSheet = true
                }
            }
        }
    }

    // Debounced auto-save + live AST syntax check for active Python tab
    val activeTab = editorState.activeTab
    LaunchedEffect(activeTab?.id, activeTab?.content) {
        val tab = activeTab ?: return@LaunchedEffect
        delay(650L)
        if (editorState.autoSave && tab.isDirty) {
            app.workspace.saveText(File(tab.filePath), tab.content)
            app.tabManager.markSaved(tab.id, tab.content)
        }
        if (tab.isPython && engineState.initialized) {
            val syntax = app.pythonEngine.checkSyntax(tab.content, tab.displayName)
            app.tabManager.setDiagnostics(
                tab.filePath,
                syntax.map { dto ->
                    EditorDiagnostic(
                        filePath = tab.filePath,
                        line = dto.line,
                        column = dto.column,
                        endColumn = dto.endColumn,
                        message = dto.message,
                        severity = DiagnosticSeverity.ERROR,
                    )
                },
            )
        }
    }

    fun openFileInEditor(file: File, jumpLine: Int? = null) {
        if (!file.isFile) return
        app.tabManager.openFile(file, app.workspace.readText(file), jumpToLine = jumpLine)
        currentRoute = IdeRoute.EDITOR
    }

    fun saveActiveTab() {
        val tab = app.tabManager.state.value.activeTab ?: return
        app.workspace.saveText(File(tab.filePath), tab.content)
        app.tabManager.markSaved(tab.id, tab.content)
    }

    fun runActiveOrInterrupt() {
        if (engineState.isRunning) {
            app.pythonEngine.interrupt()
            app.terminalSession.sendInterrupt()
            return
        }
        val tab = app.tabManager.state.value.activeTab ?: return
        saveActiveTab()
        app.pythonEngine.clearLocalServers()
        currentRoute = IdeRoute.TERMINAL
        app.pythonEngine.runScript(File(tab.filePath), cwd = activeProjectDir)
    }

    fun openSnippet(snippet: SnippetTemplate, runNow: Boolean) {
        val target = app.workspace.createFile(activeProjectDir, snippet.fileName, snippet.code)
        app.workspace.saveText(target, snippet.code)
        refreshCounter++
        app.tabManager.closeFileIfOpen(target.absolutePath)
        app.tabManager.openFile(target, snippet.code)
        if (runNow) {
            app.pythonEngine.clearLocalServers()
            currentRoute = IdeRoute.TERMINAL
            app.pythonEngine.runScript(target, cwd = activeProjectDir)
        } else {
            currentRoute = IdeRoute.EDITOR
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PyForgePalette.Canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Frosted Top Workspace Bar
        GlassBar {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    CompactIconButton(
                        icon = PyForgeIcons.Folder,
                        contentDescription = "Open file explorer",
                        onClick = { showExplorer = true },
                        size = 32.dp,
                        iconSize = 17.dp,
                        containerColor = PyForgePalette.SurfaceElevated,
                        borderColor = PyForgePalette.Hairline,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (currentRoute == IdeRoute.EDITOR && activeTab != null) {
                                activeTab.displayName
                            } else {
                                activeProjectDir.name
                            },
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = PyForgePalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                engineState.isRunning -> "Running ${engineState.activeScriptLabel.orEmpty()}"
                                engineState.initialized -> "Python ${engineState.info.pythonVersion} | arm64-v8a"
                                else -> "Initializing runtime..."
                            },
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.5.sp,
                            color = if (engineState.isRunning) PyForgePalette.Accent else PyForgePalette.TextTertiary,
                            maxLines = 1,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (currentRoute == IdeRoute.EDITOR) {
                        CompactIconButton(PyForgeIcons.Undo, "Undo", { editorController.undo() }, enabled = editorState.canUndo, size = 30.dp, iconSize = 16.dp)
                        CompactIconButton(PyForgeIcons.Redo, "Redo", { editorController.redo() }, enabled = editorState.canRedo, size = 30.dp, iconSize = 16.dp)
                        CompactIconButton(PyForgeIcons.Search, "Find and replace", { app.tabManager.toggleFindBar() }, size = 30.dp, iconSize = 16.dp, tint = if (editorState.findBarVisible) PyForgePalette.Accent else PyForgePalette.TextSecondary)
                        CompactIconButton(PyForgeIcons.Save, "Save file", { saveActiveTab() }, size = 30.dp, iconSize = 16.dp)
                    }
                    CompactIconButton(PyForgeIcons.Settings, "Settings & Licenses", { showSettingsDialog = true }, size = 30.dp, iconSize = 16.dp)
                    Spacer(Modifier.width(2.dp))
                    AccentActionPill(
                        label = if (engineState.isRunning) "Stop" else "Run",
                        icon = if (engineState.isRunning) PyForgeIcons.Stop else PyForgeIcons.Play,
                        containerColor = if (engineState.isRunning) PyForgePalette.Error else PyForgePalette.Accent,
                        contentColor = if (engineState.isRunning) PyForgePalette.Canvas else PyForgePalette.OnAccent,
                        enabled = engineState.isRunning || activeTab != null,
                        onClick = { runActiveOrInterrupt() },
                    )
                }
            }
        }

        // Dynamic live preview banner for localhost servers, plots, or Turtle canvas
        AnimatedVisibility(
            visible = localServers.isNotEmpty() || latestImageEvent != null || turtleCommands.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PyForgePalette.Surface)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                localServers.firstOrNull()?.let { ep ->
                    Surface(
                        modifier = Modifier.clickable { activeWebEndpoint = ep },
                        shape = RoundedCornerShape(6.dp),
                        color = PyForgePalette.SuccessSurface,
                        border = BorderStroke(1.dp, PyForgePalette.Success.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(PyForgeIcons.Globe, null, tint = PyForgePalette.Success, modifier = Modifier.size(13.dp))
                            Text("Preview :${ep.port}", fontFamily = JetBrainsMonoFamily, fontSize = 10.5.sp, color = PyForgePalette.Success)
                        }
                    }
                }
                latestImageEvent?.let {
                    Surface(
                        modifier = Modifier.clickable { showPlotSheet = true },
                        shape = RoundedCornerShape(6.dp),
                        color = PyForgePalette.AccentSurface,
                        border = BorderStroke(1.dp, PyForgePalette.Accent.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(PyForgeIcons.Plot, null, tint = PyForgePalette.Accent, modifier = Modifier.size(13.dp))
                            Text("Plot Viewer", fontFamily = JetBrainsMonoFamily, fontSize = 10.5.sp, color = PyForgePalette.Accent)
                        }
                    }
                }
                if (turtleCommands.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.clickable { showTurtleSheet = true },
                        shape = RoundedCornerShape(6.dp),
                        color = PyForgePalette.InfoSurface,
                        border = BorderStroke(1.dp, PyForgePalette.Info.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(PyForgeIcons.Turtle, null, tint = PyForgePalette.Info, modifier = Modifier.size(13.dp))
                            Text("Turtle Canvas", fontFamily = JetBrainsMonoFamily, fontSize = 10.5.sp, color = PyForgePalette.Info)
                        }
                    }
                }
            }
            HairlineDivider()
        }

        // Main Screen Content
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (currentRoute) {
                IdeRoute.HOME -> DashboardScreen(
                    engineState = engineState,
                    projects = projects,
                    activeProjectName = activeProjectDir.name,
                    installedPackageCount = installedPkgCount,
                    foregroundServiceActive = fgActive,
                    onOpenProject = { proj ->
                        activeProjectDir = proj.dir
                        app.terminalSession.setCwd(proj.dir)
                        val main = File(proj.dir, "main.py").takeIf { it.isFile }
                            ?: proj.dir.listFiles().orEmpty().firstOrNull { it.isFile }
                        if (main != null) openFileInEditor(main) else showExplorer = true
                    },
                    onNewProject = { showNewProjectDialog = true },
                    onOpenEditor = { currentRoute = IdeRoute.EDITOR },
                    onOpenTerminal = { currentRoute = IdeRoute.TERMINAL },
                    onOpenPackages = { currentRoute = IdeRoute.PACKAGES },
                    onOpenSnippets = { currentRoute = IdeRoute.SNIPPETS },
                    onRunSnippet = { openSnippet(it, runNow = true) },
                    onToggleForegroundService = onToggleForegroundService,
                    onImportSaf = onImportSaf,
                )

                IdeRoute.EDITOR -> Column(modifier = Modifier.fillMaxSize()) {
                    EditorTabStrip(
                        tabs = editorState.tabs,
                        activeTabId = editorState.activeTabId,
                        onSelect = { app.tabManager.selectTab(it) },
                        onClose = { id ->
                            editorState.tabs.firstOrNull { it.id == id }?.let { tab ->
                                if (tab.isDirty) app.workspace.saveText(File(tab.filePath), tab.content)
                            }
                            app.tabManager.closeTab(id)
                        },
                        onNewFile = { showNewFileDialog = true },
                    )
                    if (editorState.findBarVisible) {
                        FindReplaceBar(
                            controller = editorController,
                            onClose = { app.tabManager.toggleFindBar(false) },
                        )
                    }
                    if (activeTab != null) {
                        SoraEditorHost(
                            tab = activeTab,
                            state = editorState,
                            controller = editorController,
                            onContentChanged = { id, text -> app.tabManager.updateContent(id, text) },
                            onCursorChanged = { id, ln, col -> app.tabManager.updateCursor(id, ln, col) },
                            onUndoRedoChanged = { u, r -> app.tabManager.updateUndoRedo(u, r) },
                            onPendingJumpConsumed = { tok -> app.tabManager.consumePendingJump(tok) },
                            modifier = Modifier.weight(1f),
                        )
                        // Diagnostic status bar
                        val diags = editorState.diagnosticsByFile[activeTab.filePath].orEmpty()
                        if (diags.isNotEmpty()) {
                            val first = diags.first()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(PyForgePalette.ErrorSurface)
                                    .clickable { editorController.jumpToLine(first.line, first.column) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(PyForgeIcons.Warning, null, tint = PyForgePalette.Error, modifier = Modifier.size(13.dp))
                                Text(
                                    text = "L${first.line}: ${first.message}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.5.sp,
                                    color = PyForgePalette.Error,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        ExtraKeyBar(
                            ctrlActive = ctrlActive,
                            onAction = { action ->
                                when {
                                    action == ExtraKeyAction.ToggleCtrl -> ctrlActive = !ctrlActive
                                    ctrlActive && action is ExtraKeyAction.InsertText && action.text.length == 1 -> {
                                        editorController.sendCtrlShortcut(action.text[0])
                                        ctrlActive = false
                                    }
                                    else -> {
                                        editorController.triggerAction(action)
                                        ctrlActive = false
                                    }
                                }
                            },
                        )
                    } else {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("No file open", fontFamily = JetBrainsMonoFamily, color = PyForgePalette.TextSecondary)
                                AccentActionPill("New script.py", PyForgeIcons.Plus, { showNewFileDialog = true })
                            }
                        }
                    }
                }

                IdeRoute.TERMINAL -> TerminalView(
                    session = app.terminalSession,
                    onCommandSubmit = { cmd -> shellExecutor.execute(cmd) },
                    onInterrupt = {
                        app.pythonEngine.interrupt()
                        app.terminalSession.sendInterrupt()
                    },
                    onTracebackClick = { path, line ->
                        val f = File(path)
                        if (f.isFile) openFileInEditor(f, jumpLine = line)
                    },
                )

                IdeRoute.PACKAGES -> PackagesScreen(engine = app.pythonEngine)

                IdeRoute.SNIPPETS -> SnippetsScreen(
                    onOpenSnippet = { snip, runNow -> openSnippet(snip, runNow) },
                )
            }
        }

        // Frosted Bottom Navigation Bar
        GlassBar(topBorder = true, bottomBorder = false) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IdeRoute.entries.forEach { route ->
                    val active = currentRoute == route
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { currentRoute = route }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = route.icon,
                            contentDescription = route.label,
                            tint = if (active) PyForgePalette.Accent else PyForgePalette.TextSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                        Text(
                            text = route.label,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 10.sp,
                            color = if (active) PyForgePalette.Accent else PyForgePalette.TextTertiary,
                        )
                    }
                }
            }
        }
    }

    // Sheets & Dialogs
    if (showExplorer) {
        WorkspaceExplorerSheet(
            projectName = activeProjectDir.name,
            nodes = fileTree,
            activeFilePath = activeTab?.filePath,
            onDismiss = { showExplorer = false },
            onOpenFile = { f -> openFileInEditor(f) },
            onCreateFile = { name ->
                val f = app.workspace.createFile(activeProjectDir, name, "")
                refreshCounter++
                openFileInEditor(f)
            },
            onCreateFolder = { name ->
                app.workspace.createFolder(activeProjectDir, name)
                refreshCounter++
            },
            onRenameNode = { file, newName ->
                runCatching {
                    val renamed = app.workspace.rename(file, newName)
                    app.tabManager.renameOpenFile(file.absolutePath, renamed)
                    refreshCounter++
                }
            },
            onDuplicateNode = { file ->
                runCatching {
                    app.workspace.duplicate(file)
                    refreshCounter++
                }
            },
            onDeleteNode = { file ->
                app.tabManager.closeFileIfOpen(file.absolutePath)
                app.workspace.delete(file)
                refreshCounter++
            },
            onImportSaf = onImportSaf,
            onExportZip = { onExportZipSaf(activeProjectDir) },
        )
    }

    if (showNewProjectDialog) {
        NamePromptDialog(
            title = "New Project",
            initial = "my_app",
            onDismiss = { showNewProjectDialog = false },
            onConfirm = { name ->
                showNewProjectDialog = false
                val dir = app.workspace.createProject(name)
                activeProjectDir = dir
                app.terminalSession.setCwd(dir)
                refreshCounter++
                openFileInEditor(File(dir, "main.py"))
            },
        )
    }

    if (showNewFileDialog) {
        NamePromptDialog(
            title = "New File",
            initial = "script.py",
            onDismiss = { showNewFileDialog = false },
            onConfirm = { name ->
                showNewFileDialog = false
                val f = app.workspace.createFile(activeProjectDir, name, "")
                refreshCounter++
                openFileInEditor(f)
            },
        )
    }

    if (showPlotSheet && latestImageEvent != null) {
        PlotViewerSheet(
            event = latestImageEvent!!,
            onSavePng = onSavePlotPng,
            onSharePng = onSharePlotPng,
            onDismiss = { showPlotSheet = false },
        )
    }

    if (showTurtleSheet) {
        TurtleCanvasSheet(
            commands = turtleCommands.toList(),
            onClear = { turtleCommands.clear() },
            onDismiss = { showTurtleSheet = false },
        )
    }

    activeWebEndpoint?.let { ep ->
        WebPreviewSheet(
            endpoint = ep,
            onStopServer = {
                app.pythonEngine.interrupt()
                app.pythonEngine.clearLocalServers()
            },
            onDismiss = { activeWebEndpoint = null },
        )
    }

    if (showSettingsDialog) {
        SettingsAndLicensesDialog(
            stickyLines = editorState.stickyLines,
            wordWrap = editorState.wordWrap,
            autoSave = editorState.autoSave,
            fontSizeSp = editorState.fontSizeSp,
            fgActive = fgActive,
            onToggleSticky = { app.tabManager.setStickyLines(it) },
            onToggleWrap = { app.tabManager.setWordWrap(it) },
            onToggleAutoSave = { app.tabManager.setAutoSave(it) },
            onAdjustFont = { app.tabManager.adjustFontSize(it) },
            onToggleFg = onToggleForegroundService,
            onDismiss = { showSettingsDialog = false },
        )
    }
}

@Composable
private fun SettingsAndLicensesDialog(
    stickyLines: Boolean,
    wordWrap: Boolean,
    autoSave: Boolean,
    fontSizeSp: Float,
    fgActive: Boolean,
    onToggleSticky: (Boolean) -> Unit,
    onToggleWrap: (Boolean) -> Unit,
    onToggleAutoSave: (Boolean) -> Unit,
    onAdjustFont: (Float) -> Unit,
    onToggleFg: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PyForgePalette.SurfaceElevated,
        titleContentColor = PyForgePalette.TextPrimary,
        title = {
            Text("Settings & Open Source", fontFamily = JetBrainsMonoFamily, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingSwitchRow("Auto-save files", autoSave, onToggleAutoSave)
                SettingSwitchRow("Sticky scroll lines", stickyLines, onToggleSticky)
                SettingSwitchRow("Word wrap", wordWrap, onToggleWrap)
                SettingSwitchRow("Background service", fgActive) { onToggleFg() }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Editor font (${fontSizeSp.toInt()}sp)", fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = PyForgePalette.TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("A-", fontFamily = JetBrainsMonoFamily, color = PyForgePalette.Accent, modifier = Modifier.clickable { onAdjustFont(-1f) }.padding(6.dp))
                        Text("A+", fontFamily = JetBrainsMonoFamily, color = PyForgePalette.Accent, modifier = Modifier.clickable { onAdjustFont(1f) }.padding(6.dp))
                    }
                }
                HairlineDivider()
                Text("Third-Party Notices", fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = PyForgePalette.Accent)
                Text(
                    "• Rosemoe/sora-editor 0.24.7 — LGPL-2.1\n" +
                        "• Chaquopy 17.2.0 — MIT License\n" +
                        "• CPython 3.13 — PSF License\n" +
                        "• VS Code TextMate Grammars — MIT License\n" +
                        "• JetBrains Mono — SIL OFL 1.1\n" +
                        "• Terminal Host — Custom pure-Kotlin ANSI/VT100 (16 KB aligned; avoids Termux terminal-emulator 0.118.0's 4 KB libtermux.so).",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = PyForgePalette.TextSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", fontFamily = JetBrainsMonoFamily, color = PyForgePalette.Accent)
            }
        },
    )
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = PyForgePalette.TextPrimary)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
