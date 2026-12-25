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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pyforge.ide.core.python.PythonEngineState
import dev.pyforge.ide.core.python.UnbundledGraphicsBackends
import dev.pyforge.ide.core.ui.BentoCard
import dev.pyforge.ide.core.ui.HairlineDivider
import dev.pyforge.ide.core.ui.JetBrainsMonoFamily
import dev.pyforge.ide.core.ui.PyForgeIcons
import dev.pyforge.ide.core.ui.PyForgePalette
import dev.pyforge.ide.core.ui.SectionHeader
import dev.pyforge.ide.core.ui.StatusTag
import dev.pyforge.ide.feature.snippets.SnippetLibrary
import dev.pyforge.ide.feature.snippets.SnippetTemplate

@Composable
fun DashboardScreen(
    engineState: PythonEngineState,
    projects: List<ProjectInfo>,
    activeProjectName: String,
    installedPackageCount: Int,
    foregroundServiceActive: Boolean,
    onOpenProject: (ProjectInfo) -> Unit,
    onNewProject: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenPackages: () -> Unit,
    onOpenSnippets: () -> Unit,
    onRunSnippet: (SnippetTemplate) -> Unit,
    onToggleForegroundService: () -> Unit,
    onImportSaf: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PyForgePalette.Canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("PyForge", style = MaterialTheme.typography.headlineMedium)
                Text("Offline-first native Python IDE", style = MaterialTheme.typography.bodySmall)
            }
            StatusTag(
                label = when {
                    engineState.isRunning -> "RUNNING"
                    engineState.initialized -> "PY ${engineState.info.pythonVersion}"
                    engineState.initializing -> "BOOTING"
                    else -> "STANDBY"
                },
                color = when {
                    engineState.isRunning -> PyForgePalette.Accent
                    engineState.initialized -> PyForgePalette.Success
                    engineState.initError != null -> PyForgePalette.Error
                    else -> PyForgePalette.Warning
                },
                backgroundColor = when {
                    engineState.isRunning -> PyForgePalette.AccentSurface
                    engineState.initialized -> PyForgePalette.SuccessSurface
                    engineState.initError != null -> PyForgePalette.ErrorSurface
                    else -> PyForgePalette.WarningSurface
                },
            )
        }

        // Bento Row 1: Runtime Status (full width, prominent precision card)
        BentoCard(highlighted = engineState.isRunning) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = PyForgeIcons.Cpu,
                        contentDescription = null,
                        tint = PyForgePalette.Accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text("Runtime Status", style = MaterialTheme.typography.titleMedium)
                }
                StatusTag("16 KB CORE", PyForgePalette.Success, PyForgePalette.SuccessSurface)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetricCell(
                    label = "ENGINE",
                    value = "CPython ${engineState.info.pythonVersion}",
                    modifier = Modifier.weight(1f),
                )
                MetricCell(
                    label = "MEMORY",
                    value = if (engineState.memoryMaxMb > 0) "${engineState.memoryUsedMb}/${engineState.memoryMaxMb} MB" else "--",
                    modifier = Modifier.weight(1f),
                )
                MetricCell(
                    label = "SQLITE",
                    value = engineState.info.sqliteVersion.ifEmpty { "FTS5" },
                    modifier = Modifier.weight(1f),
                )
            }
            engineState.initError?.let { err ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = err,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = PyForgePalette.Error,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickActionTile("Editor", PyForgeIcons.Code, onOpenEditor, Modifier.weight(1f))
                QuickActionTile("Terminal", PyForgeIcons.Terminal, onOpenTerminal, Modifier.weight(1f))
                QuickActionTile(
                    label = if (foregroundServiceActive) "BG On" else "BG Off",
                    icon = PyForgeIcons.Shield,
                    onClick = onToggleForegroundService,
                    modifier = Modifier.weight(1f),
                    active = foregroundServiceActive,
                )
            }
        }

        // Bento Row 2: Two-column Package Manager & Import
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BentoCard(
                onClick = onOpenPackages,
                modifier = Modifier.weight(1f),
                padding = PaddingValues(14.dp),
            ) {
                Icon(PyForgeIcons.PackageBox, null, tint = PyForgePalette.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.height(8.dp))
                Text("Package Manager", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (installedPackageCount > 0) "$installedPackageCount dists ready" else "Two-tier pip",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = PyForgePalette.TextSecondary,
                )
            }

            BentoCard(
                onClick = onImportSaf,
                modifier = Modifier.weight(1f),
                padding = PaddingValues(14.dp),
            ) {
                Icon(PyForgeIcons.Upload, null, tint = PyForgePalette.Info, modifier = Modifier.size(18.dp))
                Spacer(Modifier.height(8.dp))
                Text("Import .py / .zip", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Via Android SAF",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = PyForgePalette.TextSecondary,
                )
            }
        }

        // Recent Projects
        SectionHeader("Recent Projects") {
            Text(
                text = "+ NEW",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = PyForgePalette.Accent,
                modifier = Modifier.clickable(onClick = onNewProject),
            )
        }
        BentoCard(padding = PaddingValues(vertical = 4.dp)) {
            projects.forEachIndexed { idx, project ->
                val isCurrent = project.name == activeProjectName
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenProject(project) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = PyForgeIcons.Folder,
                            contentDescription = null,
                            tint = if (isCurrent) PyForgePalette.Accent else PyForgePalette.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column {
                            Text(
                                text = project.name,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp,
                                color = PyForgePalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${project.fileCount} files",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.5.sp,
                                color = PyForgePalette.TextTertiary,
                            )
                        }
                    }
                    if (isCurrent) {
                        StatusTag("ACTIVE")
                    } else {
                        Icon(PyForgeIcons.ChevronRight, null, tint = PyForgePalette.TextTertiary, modifier = Modifier.size(16.dp))
                    }
                }
                if (idx < projects.lastIndex) {
                    HairlineDivider(modifier = Modifier.padding(horizontal = 14.dp))
                }
            }
        }

        // Quick Snippets
        SectionHeader("Quick Snippets") {
            Text(
                text = "VIEW ALL",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = PyForgePalette.Accent,
                modifier = Modifier.clickable(onClick = onOpenSnippets),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SnippetLibrary.all.filter {
                it.id in setOf("mpl_signal", "flask_server", "turtle_spiral", "basics_sqlite")
            }.forEach { snippet ->
                BentoCard(
                    onClick = { onRunSnippet(snippet) },
                    padding = PaddingValues(13.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(snippet.title, style = MaterialTheme.typography.titleSmall)
                            Text(snippet.summary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(PyForgeIcons.Play, "Run ${snippet.title}", tint = PyForgePalette.Accent, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Honest Optional Backends Matrix
        SectionHeader("Graphics Backends")
        BentoCard(padding = PaddingValues(12.dp)) {
            BackendStatusRow("Matplotlib (Agg) / Pillow", "ACTIVE", true)
            HairlineDivider(modifier = Modifier.padding(vertical = 7.dp))
            BackendStatusRow("Turtle / 2D Compose Canvas", "ACTIVE", true)
            UnbundledGraphicsBackends.all.forEach { b ->
                HairlineDivider(modifier = Modifier.padding(vertical = 7.dp))
                BackendStatusRow(b.displayName, "UNBUNDLED", false)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun MetricCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(PyForgePalette.Canvas)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.5.sp,
            color = PyForgePalette.TextTertiary,
            letterSpacing = 0.6.sp,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            color = PyForgePalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(9.dp),
        color = if (active) PyForgePalette.AccentSurface else PyForgePalette.SurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (active) PyForgePalette.Accent.copy(alpha = 0.5f) else PyForgePalette.Hairline,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, label, tint = if (active) PyForgePalette.Accent else PyForgePalette.TextPrimary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (active) PyForgePalette.Accent else PyForgePalette.TextPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BackendStatusRow(name: String, badge: String, active: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, fontFamily = JetBrainsMonoFamily, fontSize = 11.5.sp, color = if (active) PyForgePalette.TextPrimary else PyForgePalette.TextSecondary)
        StatusTag(
            label = badge,
            color = if (active) PyForgePalette.Success else PyForgePalette.TextTertiary,
            backgroundColor = if (active) PyForgePalette.SuccessSurface else PyForgePalette.SurfaceElevated,
        )
    }
}
