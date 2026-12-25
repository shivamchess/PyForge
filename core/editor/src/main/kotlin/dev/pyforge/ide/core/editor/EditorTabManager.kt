package dev.pyforge.ide.core.editor

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

enum class DiagnosticSeverity {
    ERROR,
    WARNING,
    INFO,
}

data class EditorDiagnostic(
    val filePath: String,
    val line: Int,          // 1-indexed
    val column: Int = 1,    // 1-indexed
    val endColumn: Int = 0, // 0 means highlight to end of line
    val message: String,
    val severity: DiagnosticSeverity = DiagnosticSeverity.ERROR,
)

data class PendingJump(
    val filePath: String,
    val line: Int,
    val column: Int = 1,
    val token: Long = System.nanoTime(),
)

data class EditorTab(
    val id: String,
    val filePath: String,
    val displayName: String,
    val content: String,
    val savedContent: String,
    val cursorLine: Int = 0,
    val cursorColumn: Int = 0,
    val lastModifiedMs: Long = System.currentTimeMillis(),
) {
    val isDirty: Boolean get() = content != savedContent
    val extension: String get() = displayName.substringAfterLast('.', "").lowercase()
    val isPython: Boolean get() = extension == "py" || extension == "pyw"
}

data class EditorWorkspaceState(
    val tabs: List<EditorTab> = emptyList(),
    val activeTabId: String? = null,
    val diagnosticsByFile: Map<String, List<EditorDiagnostic>> = emptyMap(),
    val pendingJump: PendingJump? = null,
    val fontSizeSp: Float = 13.5f,
    val wordWrap: Boolean = false,
    val showLineNumbers: Boolean = true,
    val stickyLines: Boolean = true,
    val autoSave: Boolean = true,
    val findBarVisible: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
) {
    val activeTab: EditorTab? get() = tabs.firstOrNull { it.id == activeTabId }
}

/**
 * Multi-tab editor state coordinator with dirty tracking, external jump requests
 * (e.g., from clickable traceback lines), and per-file diagnostics.
 */
class EditorTabManager {
    private val _state = MutableStateFlow(EditorWorkspaceState())
    val state: StateFlow<EditorWorkspaceState> = _state.asStateFlow()

    fun openFile(file: File, content: String, jumpToLine: Int? = null, jumpToColumn: Int = 1) {
        val canonical = file.absolutePath
        _state.update { current ->
            val existing = current.tabs.firstOrNull { it.filePath == canonical }
            val updatedTabs = if (existing != null) {
                current.tabs
            } else {
                current.tabs + EditorTab(
                    id = canonical,
                    filePath = canonical,
                    displayName = file.name,
                    content = content,
                    savedContent = content,
                )
            }
            val targetId = existing?.id ?: canonical
            current.copy(
                tabs = updatedTabs,
                activeTabId = targetId,
                pendingJump = jumpToLine?.let {
                    PendingJump(canonical, it.coerceAtLeast(1), jumpToColumn.coerceAtLeast(1))
                } ?: current.pendingJump,
            )
        }
    }

    fun selectTab(tabId: String) {
        _state.update { current ->
            if (current.tabs.any { it.id == tabId }) current.copy(activeTabId = tabId) else current
        }
    }

    fun closeTab(tabId: String) {
        _state.update { current ->
            val idx = current.tabs.indexOfFirst { it.id == tabId }
            if (idx == -1) return@update current
            val nextTabs = current.tabs.filterNot { it.id == tabId }
            val nextActive = when {
                current.activeTabId != tabId -> current.activeTabId
                nextTabs.isEmpty() -> null
                idx < nextTabs.size -> nextTabs[idx].id
                else -> nextTabs.last().id
            }
            current.copy(tabs = nextTabs, activeTabId = nextActive)
        }
    }

    fun renameOpenFile(oldPath: String, newFile: File) {
        val newPath = newFile.absolutePath
        _state.update { current ->
            val tabs = current.tabs.map { tab ->
                if (tab.filePath == oldPath) {
                    tab.copy(id = newPath, filePath = newPath, displayName = newFile.name)
                } else {
                    tab
                }
            }
            val active = if (current.activeTabId == oldPath) newPath else current.activeTabId
            val diags = current.diagnosticsByFile.toMutableMap().apply {
                val moved = remove(oldPath)
                if (moved != null) put(newPath, moved.map { it.copy(filePath = newPath) })
            }
            current.copy(tabs = tabs, activeTabId = active, diagnosticsByFile = diags)
        }
    }

    fun closeFileIfOpen(filePath: String) {
        _state.value.tabs.firstOrNull { it.filePath == filePath }?.let { closeTab(it.id) }
    }

    fun updateContent(tabId: String, newContent: String) {
        _state.update { current ->
            current.copy(
                tabs = current.tabs.map { tab ->
                    if (tab.id == tabId && tab.content != newContent) {
                        tab.copy(content = newContent, lastModifiedMs = System.currentTimeMillis())
                    } else {
                        tab
                    }
                },
            )
        }
    }

    fun markSaved(tabId: String, savedText: String) {
        _state.update { current ->
            current.copy(
                tabs = current.tabs.map { tab ->
                    if (tab.id == tabId) tab.copy(savedContent = savedText) else tab
                },
            )
        }
    }

    fun updateCursor(tabId: String, line: Int, column: Int) {
        _state.update { current ->
            current.copy(
                tabs = current.tabs.map { tab ->
                    if (tab.id == tabId) tab.copy(cursorLine = line, cursorColumn = column) else tab
                },
            )
        }
    }

    fun updateUndoRedo(canUndo: Boolean, canRedo: Boolean) {
        _state.update { it.copy(canUndo = canUndo, canRedo = canRedo) }
    }

    fun setDiagnostics(filePath: String, diagnostics: List<EditorDiagnostic>) {
        _state.update { current ->
            val next = current.diagnosticsByFile.toMutableMap()
            if (diagnostics.isEmpty()) next.remove(filePath) else next[filePath] = diagnostics
            current.copy(diagnosticsByFile = next)
        }
    }

    fun clearDiagnostics(filePath: String? = null) {
        _state.update { current ->
            if (filePath == null) current.copy(diagnosticsByFile = emptyMap())
            else current.copy(diagnosticsByFile = current.diagnosticsByFile - filePath)
        }
    }

    fun consumePendingJump(token: Long) {
        _state.update { current ->
            if (current.pendingJump?.token == token) current.copy(pendingJump = null) else current
        }
    }

    fun toggleFindBar(visible: Boolean? = null) {
        _state.update { it.copy(findBarVisible = visible ?: !it.findBarVisible) }
    }

    fun adjustFontSize(deltaSp: Float) {
        _state.update { it.copy(fontSizeSp = (it.fontSizeSp + deltaSp).coerceIn(10f, 24f)) }
    }

    fun setWordWrap(enabled: Boolean) {
        _state.update { it.copy(wordWrap = enabled) }
    }

    fun setStickyLines(enabled: Boolean) {
        _state.update { it.copy(stickyLines = enabled) }
    }

    fun setAutoSave(enabled: Boolean) {
        _state.update { it.copy(autoSave = enabled) }
    }
}
