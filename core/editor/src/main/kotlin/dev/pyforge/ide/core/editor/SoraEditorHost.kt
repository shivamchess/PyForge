package dev.pyforge.ide.core.editor

import android.graphics.Typeface
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import dev.pyforge.ide.core.ui.CompactIconButton
import dev.pyforge.ide.core.ui.HairlineDivider
import dev.pyforge.ide.core.ui.JetBrainsMonoFamily
import dev.pyforge.ide.core.ui.PyForgeIcons
import dev.pyforge.ide.core.ui.PyForgePalette
import dev.pyforge.ide.core.ui.R as UiR
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticDetail
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticProvider
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticRegion
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticsContainer
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.DirectAccessProps
import io.github.rosemoe.sora.widget.EditorSearcher
import io.github.rosemoe.sora.widget.style.DiagnosticIndicatorStyle

/**
 * Holds a live CodeEditor reference so toolbar/ExtraKeyBar actions execute
 * directly without recreating AndroidView.
 */
class SoraEditorController {
    internal var editor: CodeEditor? = null
    internal var activeTabId: String? = null
    internal var applyingExternalText: Boolean = false
    internal var latestDiagnostics: List<EditorDiagnostic> = emptyList()

    fun undo() {
        editor?.undo()
    }

    fun redo() {
        editor?.redo()
    }

    fun triggerAction(action: ExtraKeyAction) {
        val ed = editor ?: return
        when (action) {
            ExtraKeyAction.Tab -> ed.insertText("    ", 4)
            is ExtraKeyAction.InsertText -> {
                ed.insertText(action.text, action.text.length - action.cursorOffsetBack)
            }
            ExtraKeyAction.ArrowLeft -> ed.moveSelection(io.github.rosemoe.sora.widget.SelectionMovement.LEFT)
            ExtraKeyAction.ArrowRight -> ed.moveSelection(io.github.rosemoe.sora.widget.SelectionMovement.RIGHT)
            ExtraKeyAction.ArrowUp -> ed.moveSelection(io.github.rosemoe.sora.widget.SelectionMovement.UP)
            ExtraKeyAction.ArrowDown -> ed.moveSelection(io.github.rosemoe.sora.widget.SelectionMovement.DOWN)
            ExtraKeyAction.Escape -> ed.searcher.stopSearch()
            ExtraKeyAction.ToggleCtrl -> Unit
        }
    }

    fun sendCtrlShortcut(ch: Char): Boolean {
        val ed = editor ?: return false
        return when (ch.lowercaseChar()) {
            'z' -> { ed.undo(); true }
            'y' -> { ed.redo(); true }
            'a' -> { ed.selectAll(); true }
            'c' -> { ed.copyText(); true }
            'v' -> { ed.pasteText(); true }
            'x' -> { ed.cutText(); true }
            else -> false
        }
    }

    fun jumpToLine(line1Based: Int, column1Based: Int = 1) {
        val ed = editor ?: return
        val content = ed.text
        if (content.lineCount == 0) return
        val lineIdx = (line1Based - 1).coerceIn(0, content.lineCount - 1)
        val colIdx = (column1Based - 1).coerceIn(0, content.getColumnCount(lineIdx))
        ed.setSelection(lineIdx, colIdx, true)
        ed.ensureSelectionVisible()
    }

    fun search(query: String, caseSensitive: Boolean, regex: Boolean): Int {
        val ed = editor ?: return 0
        if (query.isEmpty()) {
            ed.searcher.stopSearch()
            return 0
        }
        val mode = if (regex) {
            EditorSearcher.SearchOptions.TYPE_REGULAR_EXPRESSION
        } else {
            EditorSearcher.SearchOptions.TYPE_NORMAL
        }
        return runCatching {
            ed.searcher.search(query, EditorSearcher.SearchOptions(mode, !caseSensitive))
            ed.searcher.matchedPositionCount
        }.getOrDefault(0)
    }

    fun findNext() {
        runCatching { editor?.searcher?.gotoNext() }
    }

    fun findPrev() {
        runCatching { editor?.searcher?.gotoPrevious() }
    }

    fun replaceCurrent(replacement: String) {
        runCatching { editor?.searcher?.replaceCurrentMatch(replacement) }
    }

    fun replaceAll(replacement: String) {
        runCatching { editor?.searcher?.replaceAll(replacement) }
    }

    fun stopSearch() {
        runCatching { editor?.searcher?.stopSearch() }
    }
}

@Composable
fun EditorTabStrip(
    tabs: List<EditorTab>,
    activeTabId: String?,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onNewFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(PyForgePalette.Canvas)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEach { tab ->
            val selected = tab.id == activeTabId
            Surface(
                modifier = Modifier
                    .height(30.dp)
                    .clickable { onSelect(tab.id) },
                shape = RoundedCornerShape(7.dp),
                color = if (selected) PyForgePalette.Surface else PyForgePalette.Canvas,
                border = if (selected) {
                    BorderStroke(1.dp, PyForgePalette.Accent.copy(alpha = 0.45f))
                } else {
                    BorderStroke(1.dp, PyForgePalette.HairlineSubtle)
                },
            ) {
                Row(
                    modifier = Modifier.padding(start = 9.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (tab.isDirty) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(PyForgePalette.Accent),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = tab.displayName,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        color = if (selected) PyForgePalette.TextPrimary else PyForgePalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onClose(tab.id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = PyForgeIcons.Close,
                            contentDescription = "Close ${tab.displayName}",
                            tint = PyForgePalette.TextTertiary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        }
        CompactIconButton(
            icon = PyForgeIcons.Plus,
            contentDescription = "New file",
            onClick = onNewFile,
            size = 28.dp,
            iconSize = 15.dp,
            containerColor = PyForgePalette.Surface,
            borderColor = PyForgePalette.Hairline,
        )
    }
    HairlineDivider()
}

@Composable
fun FindReplaceBar(
    controller: SoraEditorController,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    var regex by remember { mutableStateOf(false) }
    var showReplace by remember { mutableStateOf(false) }
    var matchCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(query, caseSensitive, regex) {
        matchCount = controller.search(query, caseSensitive, regex)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(PyForgePalette.Surface)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(PyForgePalette.Canvas)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                if (query.isEmpty()) {
                    Text(
                        "Find...",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 12.sp,
                        color = PyForgePalette.TextTertiary,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 12.sp,
                        color = PyForgePalette.TextPrimary,
                    ),
                    cursorBrush = SolidColor(PyForgePalette.Accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                text = if (query.isEmpty()) "0" else "$matchCount",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = PyForgePalette.TextSecondary,
            )
            ToggleChip("Aa", caseSensitive) { caseSensitive = !caseSensitive }
            ToggleChip(".*", regex) { regex = !regex }
            CompactIconButton(PyForgeIcons.ArrowUp, "Previous match", { controller.findPrev() }, size = 28.dp, iconSize = 15.dp)
            CompactIconButton(PyForgeIcons.ArrowDown, "Next match", { controller.findNext() }, size = 28.dp, iconSize = 15.dp)
            CompactIconButton(PyForgeIcons.Replace, "Toggle replace", { showReplace = !showReplace }, size = 28.dp, iconSize = 15.dp, tint = if (showReplace) PyForgePalette.Accent else PyForgePalette.TextSecondary)
            CompactIconButton(PyForgeIcons.Close, "Close search", {
                controller.stopSearch()
                onClose()
            }, size = 28.dp, iconSize = 15.dp)
        }
        AnimatedVisibility(
            visible = showReplace,
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(PyForgePalette.Canvas)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    if (replacement.isEmpty()) {
                        Text(
                            "Replace with...",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = PyForgePalette.TextTertiary,
                        )
                    }
                    BasicTextField(
                        value = replacement,
                        onValueChange = { replacement = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = PyForgePalette.TextPrimary,
                        ),
                        cursorBrush = SolidColor(PyForgePalette.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButtonChip("One") { controller.replaceCurrent(replacement) }
                TextButtonChip("All") { controller.replaceAll(replacement) }
            }
        }
    }
    HairlineDivider()
}

@Composable
private fun ToggleChip(label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .height(26.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(5.dp),
        color = if (active) PyForgePalette.AccentSurface else PyForgePalette.SurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (active) PyForgePalette.Accent.copy(alpha = 0.55f) else PyForgePalette.Hairline,
        ),
    ) {
        Box(modifier = Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (active) PyForgePalette.Accent else PyForgePalette.TextSecondary,
            )
        }
    }
}

@Composable
private fun TextButtonChip(label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .height(26.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(5.dp),
        color = PyForgePalette.AccentSurface,
        border = BorderStroke(1.dp, PyForgePalette.Accent.copy(alpha = 0.45f)),
    ) {
        Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = PyForgePalette.Accent,
            )
        }
    }
}

@Composable
fun SoraEditorHost(
    tab: EditorTab,
    state: EditorWorkspaceState,
    controller: SoraEditorController,
    onContentChanged: (tabId: String, newText: String) -> Unit,
    onCursorChanged: (tabId: String, line: Int, column: Int) -> Unit,
    onUndoRedoChanged: (canUndo: Boolean, canRedo: Boolean) -> Unit,
    onPendingJumpConsumed: (token: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val monoTypeface = remember(context) {
        runCatching {
            ResourcesCompat.getFont(context, UiR.font.jetbrainsmono_regular)
        }.getOrNull() ?: Typeface.MONOSPACE
    }

    val diagnostics = state.diagnosticsByFile[tab.filePath].orEmpty()
    val diagnosticProvider = remember {
        DiagnosticProvider { container: DiagnosticsContainer ->
            val ed = controller.editor ?: return@DiagnosticProvider
            val content = ed.text
            val lineCount = content.lineCount
            val regions = controller.latestDiagnostics.mapNotNull { diag ->
                val lineIdx = (diag.line - 1).coerceIn(0, (lineCount - 1).coerceAtLeast(0))
                if (lineCount == 0) return@mapNotNull null
                val lineLen = content.getColumnCount(lineIdx)
                val startCol = (diag.column - 1).coerceIn(0, lineLen)
                val endCol = if (diag.endColumn <= 0 || diag.endColumn > lineLen) {
                    lineLen.coerceAtLeast(startCol + 1).coerceAtMost(lineLen)
                } else {
                    diag.endColumn
                }
                val startIdx = content.getCharIndex(lineIdx, startCol)
                val endIdx = content.getCharIndex(lineIdx, endCol).coerceAtLeast(startIdx + 1)
                    .coerceAtMost(content.length)
                val sev = when (diag.severity) {
                    DiagnosticSeverity.ERROR -> DiagnosticRegion.SEVERITY_ERROR
                    DiagnosticSeverity.WARNING -> DiagnosticRegion.SEVERITY_WARNING
                    DiagnosticSeverity.INFO -> DiagnosticRegion.SEVERITY_TYPO
                }
                DiagnosticRegion(
                    startIdx,
                    endIdx,
                    sev,
                    0L,
                    DiagnosticDetail(diag.message, diag.message, emptyList(), null),
                )
            }
            container.setDiagnostics(regions)
        }
    }

    var editorRef by remember { mutableStateOf<CodeEditor?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            editorRef?.let {
                it.unregisterDiagnosticProvider(diagnosticProvider)
                it.release()
            }
            controller.editor = null
            editorRef = null
        }
    }

    LaunchedEffect(tab.id, diagnostics) {
        controller.latestDiagnostics = diagnostics
        editorRef?.invalidateDiagnostics()
    }

    LaunchedEffect(state.pendingJump?.token, tab.id) {
        val jump = state.pendingJump ?: return@LaunchedEffect
        if (jump.filePath == tab.filePath && editorRef != null) {
            controller.jumpToLine(jump.line, jump.column)
            onPendingJumpConsumed(jump.token)
        }
    }

    Box(modifier = modifier.fillMaxSize().background(PyForgePalette.Canvas)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                CodeEditor(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    colorScheme = PyForgeTextMateRegistry.createColorScheme(ctx)
                    typefaceText = monoTypeface
                    typefaceLineNumber = monoTypeface
                    setTextSize(state.fontSizeSp)
                    tabWidth = 4
                    isLineNumberEnabled = state.showLineNumbers
                    isWordwrap = state.wordWrap
                    setHighlightBracketPair(true)
                    setHighlightCurrentLine(true)
                    setHighlightCurrentBlock(true)
                    setBlockLineEnabled(true)
                    setUndoEnabled(true)
                    diagnosticIndicatorStyle = DiagnosticIndicatorStyle.WAVY_LINE
                    props.autoIndent = true
                    props.symbolPairAutoCompletion = true
                    props.stickyScroll = state.stickyLines
                    props.stickyScrollMaxLines = 3
                    props.stickyLineIndicator = DirectAccessProps.STICKY_LINE_INDICATOR_LINE
                    props.scrollFling = true
                    props.overScrollEnabled = true
                    nonPrintablePaintingFlags = CodeEditor.FLAG_DRAW_WHITESPACE_IN_SELECTION

                    registerDiagnosticProvider(diagnosticProvider)

                    subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                        if (!controller.applyingExternalText) {
                            controller.activeTabId?.let { id ->
                                onContentChanged(id, text.toString())
                                onUndoRedoChanged(canUndo(), canRedo())
                            }
                        }
                    }

                    subscribeEvent(SelectionChangeEvent::class.java) { event, _ ->
                        controller.activeTabId?.let { id ->
                            onCursorChanged(id, event.left.line, event.left.column)
                        }
                    }

                    setOnKeyListener { _, keyCode, event ->
                        if (event.action == KeyEvent.ACTION_DOWN && event.isCtrlPressed && keyCode == KeyEvent.KEYCODE_F) {
                            true
                        } else {
                            false
                        }
                    }

                    editorRef = this
                    controller.editor = this
                }
            },
            update = { ed ->
                controller.editor = ed
                ed.setTextSize(state.fontSizeSp)
                ed.isWordwrap = state.wordWrap
                ed.isLineNumberEnabled = state.showLineNumbers
                ed.props.stickyScroll = state.stickyLines

                if (controller.activeTabId != tab.id) {
                    controller.activeTabId = tab.id
                    controller.applyingExternalText = true
                    try {
                        ed.setEditorLanguage(
                            PyForgeTextMateRegistry.createLanguageForExtension(context, tab.extension),
                        )
                        val nextContent = Content(tab.content)
                        ed.setText(nextContent)
                        val lineIdx = tab.cursorLine.coerceIn(0, (ed.text.lineCount - 1).coerceAtLeast(0))
                        val colIdx = tab.cursorColumn.coerceIn(0, ed.text.getColumnCount(lineIdx))
                        ed.setSelection(lineIdx, colIdx)
                        onUndoRedoChanged(ed.canUndo(), ed.canRedo())
                        controller.latestDiagnostics = diagnostics
                        ed.invalidateDiagnostics()
                    } finally {
                        controller.applyingExternalText = false
                    }
                }
            },
        )
    }
}
