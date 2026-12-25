package dev.pyforge.ide.feature.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pyforge.ide.core.ui.CompactIconButton
import dev.pyforge.ide.core.ui.HairlineDivider
import dev.pyforge.ide.core.ui.JetBrainsMonoFamily
import dev.pyforge.ide.core.ui.PyForgeIcons
import dev.pyforge.ide.core.ui.PyForgePalette
import dev.pyforge.ide.core.ui.StatusTag
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceExplorerSheet(
    projectName: String,
    nodes: List<WorkspaceNode>,
    activeFilePath: String?,
    onDismiss: () -> Unit,
    onOpenFile: (File) -> Unit,
    onCreateFile: (name: String) -> Unit,
    onCreateFolder: (name: String) -> Unit,
    onRenameNode: (File, String) -> Unit,
    onDuplicateNode: (File) -> Unit,
    onDeleteNode: (File) -> Unit,
    onImportSaf: () -> Unit,
    onExportZip: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var createFileDialog by remember { mutableStateOf(false) }
    var createFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<File?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PyForgePalette.Surface,
        contentColor = PyForgePalette.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = projectName,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = PyForgePalette.TextPrimary,
                    )
                    Text(
                        text = "${nodes.count { !it.isDirectory }} files",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp,
                        color = PyForgePalette.TextTertiary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactIconButton(PyForgeIcons.Plus, "New file", { createFileDialog = true }, containerColor = PyForgePalette.SurfaceElevated, borderColor = PyForgePalette.Hairline, size = 32.dp, iconSize = 16.dp)
                    CompactIconButton(PyForgeIcons.Folder, "New folder", { createFolderDialog = true }, containerColor = PyForgePalette.SurfaceElevated, borderColor = PyForgePalette.Hairline, size = 32.dp, iconSize = 16.dp)
                    CompactIconButton(PyForgeIcons.Upload, "Import SAF", onImportSaf, containerColor = PyForgePalette.SurfaceElevated, borderColor = PyForgePalette.Hairline, size = 32.dp, iconSize = 16.dp)
                    CompactIconButton(PyForgeIcons.Download, "Export zip", onExportZip, containerColor = PyForgePalette.SurfaceElevated, borderColor = PyForgePalette.Hairline, size = 32.dp, iconSize = 16.dp)
                }
            }
            Spacer(Modifier.height(10.dp))
            HairlineDivider()
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(nodes, key = { it.file.absolutePath }) { node ->
                    val isActive = node.file.absolutePath == activeFilePath
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isActive) PyForgePalette.AccentSurface else PyForgePalette.Surface)
                            .clickable {
                                if (!node.isDirectory) {
                                    onOpenFile(node.file)
                                    onDismiss()
                                }
                            }
                            .padding(
                                start = (8 + node.depth * 16).dp,
                                end = 4.dp,
                                top = 8.dp,
                                bottom = 8.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (node.isDirectory) PyForgeIcons.Folder else PyForgeIcons.File,
                            contentDescription = null,
                            tint = when {
                                node.isDirectory -> PyForgePalette.Info
                                isActive -> PyForgePalette.Accent
                                else -> PyForgePalette.TextSecondary
                            },
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = node.name,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.5.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            color = if (isActive) PyForgePalette.Accent else PyForgePalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (!node.isDirectory && node.extension.isNotEmpty()) {
                            StatusTag(
                                node.extension,
                                color = PyForgePalette.TextTertiary,
                                backgroundColor = PyForgePalette.SurfaceElevated,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        CompactIconButton(PyForgeIcons.Edit, "Rename", { renameTarget = node.file }, size = 26.dp, iconSize = 13.dp)
                        CompactIconButton(PyForgeIcons.Copy, "Duplicate", { onDuplicateNode(node.file) }, size = 26.dp, iconSize = 13.dp)
                        CompactIconButton(PyForgeIcons.Trash, "Delete", { onDeleteNode(node.file) }, tint = PyForgePalette.Error, size = 26.dp, iconSize = 13.dp)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }

    if (createFileDialog) {
        NamePromptDialog(
            title = "New File",
            initial = "script.py",
            onDismiss = { createFileDialog = false },
            onConfirm = { name ->
                createFileDialog = false
                onCreateFile(name)
            },
        )
    }

    if (createFolderDialog) {
        NamePromptDialog(
            title = "New Folder",
            initial = "utils",
            onDismiss = { createFolderDialog = false },
            onConfirm = { name ->
                createFolderDialog = false
                onCreateFolder(name)
            },
        )
    }

    renameTarget?.let { target ->
        NamePromptDialog(
            title = "Rename ${target.name}",
            initial = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { nextName ->
                renameTarget = null
                onRenameNode(target, nextName)
            },
        )
    }
}

@Composable
fun NamePromptDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PyForgePalette.SurfaceElevated,
        titleContentColor = PyForgePalette.TextPrimary,
        title = {
            Text(title, fontFamily = JetBrainsMonoFamily, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { if (value.isNotBlank()) onConfirm(value.trim()) }) {
                Text("Confirm", color = PyForgePalette.Accent, fontFamily = JetBrainsMonoFamily)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = PyForgePalette.TextSecondary, fontFamily = JetBrainsMonoFamily)
            }
        },
    )
}
