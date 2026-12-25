package dev.pyforge.ide.feature.workspace

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.pyforge.ide.core.python.ImageOutputEvent
import dev.pyforge.ide.core.python.LocalServerEndpoint
import dev.pyforge.ide.core.python.TurtleCommand
import dev.pyforge.ide.core.ui.CompactIconButton
import dev.pyforge.ide.core.ui.HairlineDivider
import dev.pyforge.ide.core.ui.JetBrainsMonoFamily
import dev.pyforge.ide.core.ui.PyForgeIcons
import dev.pyforge.ide.core.ui.PyForgePalette
import dev.pyforge.ide.core.ui.StatusTag
import kotlinx.coroutines.delay

/**
 * Zoomable/pannable high-DPI Matplotlib & Pillow preview sheet with one-tap save/share.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlotViewerSheet(
    event: ImageOutputEvent,
    onSavePng: (ImageOutputEvent) -> Unit,
    onSharePng: (ImageOutputEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val bitmap = remember(event.id) {
        BitmapFactory.decodeByteArray(event.pngBytes, 0, event.pngBytes.size)
    }
    var scale by remember(event.id) { mutableFloatStateOf(1f) }
    var offset by remember(event.id) { mutableStateOf(Offset.Zero) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PyForgePalette.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(520.dp)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    StatusTag(if (event.kind == "plot") "MATPLOTLIB" else "PILLOW")
                    Text(
                        text = event.title,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = PyForgePalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactIconButton(PyForgeIcons.Refresh, "Reset zoom", {
                        scale = 1f; offset = Offset.Zero
                    }, size = 30.dp, iconSize = 15.dp)
                    CompactIconButton(PyForgeIcons.Download, "Save PNG", { onSavePng(event) }, size = 30.dp, iconSize = 15.dp, containerColor = PyForgePalette.SurfaceElevated, borderColor = PyForgePalette.Hairline)
                    CompactIconButton(PyForgeIcons.Share, "Share PNG", { onSharePng(event) }, size = 30.dp, iconSize = 15.dp, tint = PyForgePalette.Accent, containerColor = PyForgePalette.AccentSurface, borderColor = PyForgePalette.Accent.copy(alpha = 0.45f))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${event.width}x${event.height} px  |  ${"%.1f".format(event.pngBytes.size / 1024.0)} KB  |  Pinch to zoom",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.5.sp,
                color = PyForgePalette.TextTertiary,
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PyForgePalette.Canvas)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(0.6f, 6f)
                            scale = nextScale
                            offset = if (nextScale > 1f) offset + pan else Offset.Zero
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = event.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            },
                    )
                } else {
                    Text("Unable to decode image output.", color = PyForgePalette.Error)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * Native Compose Canvas viewer rendering pure-Python `turtle` commands smoothly at 120Hz.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TurtleCanvasSheet(
    commands: List<TurtleCommand>,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var visibleCount by remember(commands.size) { mutableIntStateOf(commands.size) }
    var animating by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(animating, commands.size) {
        if (animating) {
            visibleCount = 0
            while (visibleCount < commands.size && animating) {
                visibleCount = (visibleCount + 2).coerceAtMost(commands.size)
                delay(16L)
            }
            animating = false
        }
    }

    val bgHex = commands.lastOrNull { it.op == "bgcolor" }?.color ?: "#0B0D10"
    val bgColor = parseHexColor(bgHex, PyForgePalette.Canvas)
    val title = commands.lastOrNull { it.op == "title" }?.text ?: "Turtle 2D Canvas"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PyForgePalette.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(520.dp)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusTag("TURTLE 2D")
                    Text(title, fontFamily = JetBrainsMonoFamily, fontSize = 13.sp, color = PyForgePalette.TextPrimary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactIconButton(PyForgeIcons.Play, "Replay animation", { animating = true }, tint = PyForgePalette.Accent, containerColor = PyForgePalette.AccentSurface, size = 30.dp, iconSize = 14.dp)
                    CompactIconButton(PyForgeIcons.Trash, "Clear canvas", onClear, size = 30.dp, iconSize = 14.dp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgColor)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(0.4f, 5f)
                            panOffset += pan
                        }
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f + panOffset.x
                    val cy = size.height / 2f + panOffset.y
                    var lastX = 0f
                    var lastY = 0f
                    var lastHeading = 0f
                    var turtleVisible = true

                    val slice = commands.take(visibleCount)
                    slice.forEach { cmd ->
                        when (cmd.op) {
                            "line" -> {
                                drawLine(
                                    color = parseHexColor(cmd.color, PyForgePalette.Accent),
                                    start = Offset(cx + cmd.x1 * scale, cy - cmd.y1 * scale),
                                    end = Offset(cx + cmd.x2 * scale, cy - cmd.y2 * scale),
                                    strokeWidth = (cmd.width * scale).coerceAtLeast(1f),
                                    cap = StrokeCap.Round,
                                )
                            }
                            "fill" -> {
                                if (cmd.points.size >= 3) {
                                    val path = Path().apply {
                                        val first = cmd.points.first()
                                        moveTo(cx + first.first * scale, cy - first.second * scale)
                                        cmd.points.drop(1).forEach { (px, py) ->
                                            lineTo(cx + px * scale, cy - py * scale)
                                        }
                                        close()
                                    }
                                    drawPath(path, color = parseHexColor(cmd.color, PyForgePalette.AccentSurface), style = Fill)
                                }
                            }
                            "dot" -> {
                                drawCircle(
                                    color = parseHexColor(cmd.color, PyForgePalette.Accent),
                                    radius = (cmd.radius * scale).coerceAtLeast(2f),
                                    center = Offset(cx + cmd.x * scale, cy - cmd.y * scale),
                                )
                            }
                            "text" -> {
                                val paint = Paint().apply {
                                    color = android.graphics.Color.parseColor(safeHex(cmd.color))
                                    textSize = (cmd.size * scale * 2.2f).coerceAtLeast(14f)
                                    isAntiAlias = true
                                }
                                drawContext.canvas.nativeCanvas.drawText(
                                    cmd.text,
                                    cx + cmd.x * scale,
                                    cy - cmd.y * scale,
                                    paint,
                                )
                            }
                            "pose" -> {
                                lastX = cmd.x
                                lastY = cmd.y
                                lastHeading = cmd.heading
                                turtleVisible = cmd.visible
                            }
                        }
                    }

                    if (turtleVisible && slice.isNotEmpty()) {
                        val tx = cx + lastX * scale
                        val ty = cy - lastY * scale
                        rotate(degrees = -lastHeading, pivot = Offset(tx, ty)) {
                            val arrow = Path().apply {
                                moveTo(tx + 10f, ty)
                                lineTo(tx - 7f, ty - 6f)
                                lineTo(tx - 4f, ty)
                                lineTo(tx - 7f, ty + 6f)
                                close()
                            }
                            drawPath(arrow, color = PyForgePalette.Accent)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * Localhost web preview sheet for Flask / FastAPI / http.server scripts.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebPreviewSheet(
    endpoint: LocalServerEndpoint,
    onStopServer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember(endpoint.url) { mutableStateOf(endpoint.url) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PyForgePalette.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(540.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusTag("LOCALHOST", PyForgePalette.Success, PyForgePalette.SuccessSurface)
                Text(
                    text = currentUrl,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.5.sp,
                    color = PyForgePalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CompactIconButton(PyForgeIcons.Refresh, "Reload", { webViewRef?.reload() }, size = 28.dp, iconSize = 14.dp)
                CompactIconButton(PyForgeIcons.ExternalLink, "Open in browser", {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)))
                    }
                }, size = 28.dp, iconSize = 14.dp)
                CompactIconButton(PyForgeIcons.Stop, "Stop server", {
                    onStopServer()
                    onDismiss()
                }, tint = PyForgePalette.Error, containerColor = PyForgePalette.ErrorSurface, size = 28.dp, iconSize = 13.dp)
            }
            HairlineDivider()
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val next = request?.url?.toString() ?: return false
                                currentUrl = next
                                return false
                            }
                        }
                        loadUrl(endpoint.url)
                        webViewRef = this
                    }
                },
                update = { wv -> webViewRef = wv },
            )
        }
    }
}

private fun safeHex(raw: String): String = when (raw.lowercase()) {
    "cyan" -> "#22D3EE"
    "white" -> "#E8ECF2"
    "black" -> "#0B0D10"
    "red" -> "#F87171"
    "green" -> "#34D399"
    "blue" -> "#60A5FA"
    "yellow" -> "#FBBF24"
    "orange" -> "#FB923C"
    "purple" -> "#C084FC"
    else -> if (raw.startsWith("#") && (raw.length == 7 || raw.length == 9)) raw else "#22D3EE"
}

private fun parseHexColor(raw: String, fallback: Color): Color = runCatching {
    Color(android.graphics.Color.parseColor(safeHex(raw)))
}.getOrDefault(fallback)
