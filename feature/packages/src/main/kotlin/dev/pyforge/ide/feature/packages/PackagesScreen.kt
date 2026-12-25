package dev.pyforge.ide.feature.packages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pyforge.ide.core.python.InstalledPackageDto
import dev.pyforge.ide.core.python.PipCacheStatsDto
import dev.pyforge.ide.core.python.PipLogEntry
import dev.pyforge.ide.core.python.PyPiSearchResultDto
import dev.pyforge.ide.core.python.PythonEngine
import dev.pyforge.ide.core.ui.BentoCard
import dev.pyforge.ide.core.ui.CompactIconButton
import dev.pyforge.ide.core.ui.HairlineDivider
import dev.pyforge.ide.core.ui.JetBrainsMonoFamily
import dev.pyforge.ide.core.ui.PyForgeIcons
import dev.pyforge.ide.core.ui.PyForgePalette
import dev.pyforge.ide.core.ui.SectionHeader
import dev.pyforge.ide.core.ui.StatusTag
import kotlinx.coroutines.launch

enum class CatalogTier(val label: String) {
    BUNDLED_NATIVE("Bundled Native"),
    PURE_PYTHON_PYPI("Pure Python"),
    PREBUILT_BUILDTIME("Chaquopy Wheel"),
    TOOLCHAIN_REQUIRED("Toolchain Req"),
}

data class CuratedPackage(
    val name: String,
    val spec: String,
    val summary: String,
    val tier: CatalogTier,
    val note: String,
)

private val CuratedCatalog = listOf(
    CuratedPackage("numpy", "numpy==1.26.2", "N-dimensional arrays & vectorized math", CatalogTier.BUNDLED_NATIVE, "cp313 arm64-v8a 16 KB aligned"),
    CuratedPackage("pandas", "pandas==2.1.3", "DataFrames & time-series analysis", CatalogTier.BUNDLED_NATIVE, "cp313 arm64-v8a 16 KB aligned"),
    CuratedPackage("pillow", "pillow==11.0.0", "Image editing & PNG/JPEG processing", CatalogTier.BUNDLED_NATIVE, "cp313 arm64-v8a 16 KB aligned"),
    CuratedPackage("matplotlib", "matplotlib==3.8.4", "2D plotting hooked to in-app Agg viewer", CatalogTier.BUNDLED_NATIVE, "cp313 arm64-v8a 16 KB aligned"),
    CuratedPackage("requests", "requests", "HTTP client with bundled certifi CA store", CatalogTier.BUNDLED_NATIVE, "Pure Python pre-installed"),
    CuratedPackage("beautifulsoup4", "beautifulsoup4", "HTML/XML parser & DOM scraping", CatalogTier.BUNDLED_NATIVE, "Pure Python pre-installed"),
    CuratedPackage("flask", "flask", "Lightweight WSGI web framework", CatalogTier.BUNDLED_NATIVE, "Pure Python pre-installed"),
    CuratedPackage("sqlite3", "sqlite3", "Embedded SQL database with FTS5", CatalogTier.BUNDLED_NATIVE, "Python 3.13 stdlib"),
    CuratedPackage("httpx", "httpx", "Async & sync HTTP/1.1 client", CatalogTier.PURE_PYTHON_PYPI, "Live PyPI wheel install"),
    CuratedPackage("rich", "rich", "ANSI color tables, trees, progress bars", CatalogTier.PURE_PYTHON_PYPI, "Live PyPI wheel install"),
    CuratedPackage("sympy", "sympy", "Symbolic mathematics & algebra", CatalogTier.PURE_PYTHON_PYPI, "Live PyPI wheel install"),
    CuratedPackage("jinja2", "jinja2", "Template engine", CatalogTier.PURE_PYTHON_PYPI, "Live PyPI wheel install"),
    CuratedPackage("pyyaml", "pyyaml", "YAML parser (pure-Python fallback)", CatalogTier.PURE_PYTHON_PYPI, "Live PyPI wheel install"),
    CuratedPackage("python-dotenv", "python-dotenv", "Load .env configuration files", CatalogTier.PURE_PYTHON_PYPI, "Live PyPI wheel install"),
    CuratedPackage("click", "click", "Composable CLI framework", CatalogTier.PURE_PYTHON_PYPI, "Live PyPI wheel install"),
    CuratedPackage("lxml", "lxml==5.3.0", "Fast C-backed XML/XSLT library", CatalogTier.PREBUILT_BUILDTIME, "cp313 wheel exists; bundle at build time"),
    CuratedPackage("cryptography", "cryptography==42.0.8", "OpenSSL / Rust crypto primitives", CatalogTier.PREBUILT_BUILDTIME, "cp313 wheel exists; bundle at build time"),
    CuratedPackage("scipy", "scipy", "Scientific integration & linear algebra", CatalogTier.TOOLCHAIN_REQUIRED, "No cp313 wheel on Chaquopy index yet; use Termux/PRoot"),
    CuratedPackage("pydantic-core", "pydantic-core", "Rust-compiled validation engine", CatalogTier.TOOLCHAIN_REQUIRED, "Needs Rust Android NDK toolchain (Termux/PRoot)"),
    CuratedPackage("torch", "torch", "PyTorch native CUDA/ARM runtime", CatalogTier.TOOLCHAIN_REQUIRED, "Exceeds mobile embedded wheel pipeline"),
)

@Composable
fun PackagesScreen(
    engine: PythonEngine,
    modifier: Modifier = Modifier,
) {
    val engineState by engine.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Catalog, 1 = Installed, 2 = Logs
    var specInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf<List<InstalledPackageDto>>(emptyList()) }
    var searchResults by remember { mutableStateOf<List<PyPiSearchResultDto>>(emptyList()) }
    var cacheStats by remember { mutableStateOf(PipCacheStatsDto()) }
    val logs = remember { mutableStateListOf<PipLogEntry>() }

    suspend fun refreshData() {
        installed = engine.listInstalledPackages()
        cacheStats = engine.cacheStats()
    }

    LaunchedEffect(engineState.initialized) {
        if (engineState.initialized) refreshData()
    }

    LaunchedEffect(Unit) {
        engine.pipLogs.collect { entry ->
            logs.add(entry)
            if (logs.size > 200) logs.removeAt(0)
        }
    }

    fun installSpec(spec: String) {
        if (spec.isBlank() || busy) return
        busy = true
        selectedTab = 2
        logs.add(PipLogEntry(level = "info", message = "$ pip install $spec"))
        scope.launch {
            engine.installPackage(spec)
            refreshData()
            busy = false
        }
    }

    fun uninstall(name: String) {
        if (busy) return
        busy = true
        selectedTab = 2
        logs.add(PipLogEntry(level = "info", message = "$ pip uninstall -y $name"))
        scope.launch {
            engine.uninstallPackage(name)
            refreshData()
            busy = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PyForgePalette.Canvas)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Packages", style = MaterialTheme.typography.headlineMedium)
                Text("Two-tier pip: live PyPI pure-Python + bundled 16 KB native wheels", style = MaterialTheme.typography.bodySmall)
            }
            StatusTag(
                label = if (busy) "BUSY" else "PY ${engineState.info.pythonVersion}",
                color = if (busy) PyForgePalette.Warning else PyForgePalette.Accent,
                backgroundColor = if (busy) PyForgePalette.WarningSurface else PyForgePalette.AccentSurface,
            )
        }
        Spacer(Modifier.height(12.dp))

        // Install / Search bar with version pinning support
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = PyForgePalette.Surface,
            border = BorderStroke(1.dp, PyForgePalette.Hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (specInput.isEmpty()) {
                        Text(
                            text = "e.g. rich or httpx==0.28.1",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = PyForgePalette.TextTertiary,
                        )
                    }
                    BasicTextField(
                        value = specInput,
                        onValueChange = { specInput = it },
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
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(enabled = !busy && specInput.isNotBlank()) {
                            scope.launch {
                                searchResults = engine.searchPyPi(specInput)
                            }
                        },
                    color = PyForgePalette.SurfaceElevated,
                    border = BorderStroke(1.dp, PyForgePalette.Hairline),
                    shape = RoundedCornerShape(7.dp),
                ) {
                    Text(
                        "Search",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = PyForgePalette.TextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(enabled = !busy && specInput.isNotBlank()) {
                            installSpec(specInput.trim())
                        },
                    color = PyForgePalette.Accent,
                    shape = RoundedCornerShape(7.dp),
                ) {
                    Text(
                        "Install",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = PyForgePalette.OnAccent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            }
        }

        if (searchResults.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            searchResults.forEach { res ->
                BentoCard(padding = PaddingValues(12.dp), highlighted = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${res.name}==${res.version}", fontFamily = JetBrainsMonoFamily, fontSize = 12.5.sp, color = PyForgePalette.TextPrimary)
                            Text(res.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusTag(
                            label = if (res.tier == "pure_python") "PURE PY" else "CHECK ABI",
                            color = if (res.tier == "pure_python") PyForgePalette.Success else PyForgePalette.Warning,
                            backgroundColor = if (res.tier == "pure_python") PyForgePalette.SuccessSurface else PyForgePalette.WarningSurface,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Cache stats strip
        BentoCard(padding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Cache ${formatBytes(cacheStats.cacheBytes)} (${cacheStats.cacheFiles} whl)  |  User-site ${formatBytes(cacheStats.userSiteBytes)}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.5.sp,
                    color = PyForgePalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "CLEAR",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    color = PyForgePalette.Accent,
                    modifier = Modifier
                        .clickable {
                            scope.launch {
                                val freed = engine.clearWheelCache()
                                refreshData()
                                Toast.makeText(context, "Freed ${formatBytes(freed)}", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .padding(start = 8.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Sub-tabs
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Catalog", "Installed (${installed.size})", "Logs (${logs.size})").forEachIndexed { idx, label ->
                val active = selectedTab == idx
                Surface(
                    modifier = Modifier.clickable { selectedTab = idx },
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) PyForgePalette.AccentSurface else PyForgePalette.Surface,
                    border = BorderStroke(
                        1.dp,
                        if (active) PyForgePalette.Accent.copy(alpha = 0.5f) else PyForgePalette.Hairline,
                    ),
                ) {
                    Text(
                        text = label,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 11.5.sp,
                        color = if (active) PyForgePalette.Accent else PyForgePalette.TextSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        when (selectedTab) {
            0 -> LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
            ) {
                items(CuratedCatalog, key = { it.name }) { pkg ->
                    val isInstalled = installed.any { it.name.equals(pkg.name, ignoreCase = true) }
                    val (badgeColor, badgeBg) = when (pkg.tier) {
                        CatalogTier.BUNDLED_NATIVE -> PyForgePalette.Success to PyForgePalette.SuccessSurface
                        CatalogTier.PURE_PYTHON_PYPI -> PyForgePalette.Accent to PyForgePalette.AccentSurface
                        CatalogTier.PREBUILT_BUILDTIME -> PyForgePalette.Info to PyForgePalette.InfoSurface
                        CatalogTier.TOOLCHAIN_REQUIRED -> PyForgePalette.Warning to PyForgePalette.WarningSurface
                    }
                    BentoCard(padding = PaddingValues(13.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = pkg.spec,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp,
                                        color = PyForgePalette.TextPrimary,
                                    )
                                    StatusTag(pkg.tier.label, badgeColor, badgeBg)
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(pkg.summary, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(2.dp))
                                Text(pkg.note, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = PyForgePalette.TextTertiary)
                            }
                            Spacer(Modifier.width(8.dp))
                            when {
                                pkg.tier == CatalogTier.BUNDLED_NATIVE || isInstalled -> {
                                    Icon(
                                        imageVector = PyForgeIcons.Check,
                                        contentDescription = "Installed",
                                        tint = PyForgePalette.Success,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                pkg.tier == CatalogTier.PURE_PYTHON_PYPI -> {
                                    Surface(
                                        modifier = Modifier.clickable(enabled = !busy) { installSpec(pkg.spec) },
                                        shape = RoundedCornerShape(7.dp),
                                        color = PyForgePalette.AccentSurface,
                                        border = BorderStroke(1.dp, PyForgePalette.Accent.copy(alpha = 0.45f)),
                                    ) {
                                        Text(
                                            "Install",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.5.sp,
                                            color = PyForgePalette.Accent,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                                else -> {
                                    CompactIconButton(
                                        icon = PyForgeIcons.Copy,
                                        contentDescription = "Copy Termux command",
                                        onClick = {
                                            val cmd = "pkg install python && pip install ${pkg.spec}"
                                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cb.setPrimaryClip(ClipData.newPlainText("Termux command", cmd))
                                            Toast.makeText(context, "Copied Termux command", Toast.LENGTH_SHORT).show()
                                        },
                                        size = 30.dp,
                                        iconSize = 15.dp,
                                        containerColor = PyForgePalette.SurfaceElevated,
                                        borderColor = PyForgePalette.Hairline,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            1 -> LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
            ) {
                items(installed, key = { "${it.source}:${it.name}" }) { dist ->
                    BentoCard(padding = PaddingValues(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "${dist.name} ${dist.version}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 12.5.sp,
                                        color = PyForgePalette.TextPrimary,
                                    )
                                    StatusTag(
                                        label = dist.source,
                                        color = if (dist.source == "user") PyForgePalette.Accent else PyForgePalette.TextSecondary,
                                        backgroundColor = if (dist.source == "user") PyForgePalette.AccentSurface else PyForgePalette.SurfaceElevated,
                                    )
                                }
                                if (dist.summary.isNotBlank()) {
                                    Text(dist.summary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (dist.source == "user") {
                                CompactIconButton(
                                    icon = PyForgeIcons.Trash,
                                    contentDescription = "Uninstall ${dist.name}",
                                    onClick = { uninstall(dist.name) },
                                    tint = PyForgePalette.Error,
                                    size = 30.dp,
                                    iconSize = 15.dp,
                                )
                            }
                        }
                    }
                }
            }

            2 -> BentoCard(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(bottom = 16.dp),
                padding = PaddingValues(10.dp),
            ) {
                SectionHeader("Live Installer Stream") {
                    Text(
                        "CLEAR",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = PyForgePalette.TextSecondary,
                        modifier = Modifier.clickable { logs.clear() },
                    )
                }
                Spacer(Modifier.height(6.dp))
                HairlineDivider()
                Spacer(Modifier.height(6.dp))
                if (logs.isEmpty()) {
                    Text(
                        "Install or uninstall a pure-Python wheel to see live PyPI logs.",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.5.sp,
                        color = PyForgePalette.TextTertiary,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        items(logs, key = { it.id }) { line ->
                            val fg = when (line.level) {
                                "error" -> PyForgePalette.Error
                                "warn" -> PyForgePalette.Warning
                                "success" -> PyForgePalette.Success
                                else -> PyForgePalette.TextPrimary
                            }
                            Text(
                                text = line.message,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = fg,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "${"%.1f".format(bytes / (1024.0 * 1024.0))} MB"
    bytes >= 1024 -> "${"%.1f".format(bytes / 1024.0)} KB"
    else -> "$bytes B"
}
