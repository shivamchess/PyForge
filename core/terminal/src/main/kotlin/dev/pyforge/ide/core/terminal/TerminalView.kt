package dev.pyforge.ide.core.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pyforge.ide.core.ui.CompactIconButton
import dev.pyforge.ide.core.ui.HairlineDivider
import dev.pyforge.ide.core.ui.JetBrainsMonoFamily
import dev.pyforge.ide.core.ui.PyForgeIcons
import dev.pyforge.ide.core.ui.PyForgePalette
import dev.pyforge.ide.core.ui.StatusTag

@Suppress("DEPRECATION")
@Composable
fun TerminalView(
    session: TerminalSession,
    onCommandSubmit: (String) -> Unit,
    onInterrupt: () -> Unit,
    onTracebackClick: (filePath: String, line: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by session.state.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val listState = rememberLazyListState()
    var inputText by remember { mutableStateOf("") }

    LaunchedEffect(state.lines.size, state.lines.lastOrNull()?.plainText?.length) {
        if (state.lines.isNotEmpty()) {
            listState.scrollToItem(state.lines.lastIndex)
        }
    }

    val submitCurrent: () -> Unit = {
        val text = inputText
        inputText = ""
        if (state.pendingInput != null) {
            session.submitInput(text)
        } else {
            if (text.isNotBlank()) session.recordHistory(text)
            onCommandSubmit(text)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PyForgePalette.Canvas),
    ) {
        // Status & action header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(PyForgePalette.Surface)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                val (badge, color, bg) = when {
                    state.pendingInput != null -> Triple("INPUT", PyForgePalette.Warning, PyForgePalette.WarningSurface)
                    state.mode == SessionMode.RUNNING_SCRIPT -> Triple("RUN", PyForgePalette.Accent, PyForgePalette.AccentSurface)
                    state.mode == SessionMode.REPL -> Triple("REPL", PyForgePalette.Success, PyForgePalette.SuccessSurface)
                    else -> Triple("IDLE", PyForgePalette.TextSecondary, PyForgePalette.SurfaceElevated)
                }
                StatusTag(badge, color, bg)
                Text(
                    text = state.cwdPath.substringAfterLast('/').ifEmpty { "/" },
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = PyForgePalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                state.runElapsedMs?.let { ms ->
                    Text(
                        text = if (ms >= 1000) "${"%.2f".format(ms / 1000.0)}s" else "${ms}ms",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp,
                        color = if (state.lastExitCode == 0) PyForgePalette.Success else PyForgePalette.Error,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "${state.fontSizeSp.toInt()}sp",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = PyForgePalette.TextTertiary,
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .padding(end = 2.dp),
                )
                CompactIconButton(
                    icon = PyForgeIcons.Copy,
                    contentDescription = "Copy output",
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("PyForge Terminal", session.plainTranscript()))
                        Toast.makeText(context, "Terminal output copied", Toast.LENGTH_SHORT).show()
                    },
                    size = 28.dp,
                    iconSize = 14.dp,
                )
                CompactIconButton(
                    icon = PyForgeIcons.Trash,
                    contentDescription = "Clear terminal",
                    onClick = { session.clear() },
                    size = 28.dp,
                    iconSize = 14.dp,
                )
                if (state.isRunning || state.pendingInput != null) {
                    CompactIconButton(
                        icon = PyForgeIcons.Stop,
                        contentDescription = "Interrupt script",
                        onClick = onInterrupt,
                        tint = PyForgePalette.Error,
                        containerColor = PyForgePalette.ErrorSurface,
                        borderColor = PyForgePalette.Error.copy(alpha = 0.45f),
                        size = 28.dp,
                        iconSize = 13.dp,
                    )
                }
            }
        }
        HairlineDivider()

        // Scrollback output with pinch-to-zoom and selectable text
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (kotlin.math.abs(zoom - 1f) > 0.01f) {
                            session.setFontSize(state.fontSizeSp * zoom)
                        }
                    }
                },
        ) {
            SelectionContainer {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    items(state.lines, key = { it.id }) { line ->
                        if (line.links.isNotEmpty()) {
                            ClickableText(
                                text = line.annotated,
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = state.fontSizeSp.sp,
                                    lineHeight = (state.fontSizeSp * 1.42f).sp,
                                ),
                                onClick = { offset ->
                                    line.annotated.getStringAnnotations("traceback", offset, offset)
                                        .firstOrNull()
                                        ?.let { ann ->
                                            val parts = ann.item.split("::")
                                            if (parts.size == 2) {
                                                val ln = parts[1].toIntOrNull() ?: 1
                                                onTracebackClick(parts[0], ln)
                                            }
                                        }
                                },
                            )
                        } else {
                            Text(
                                text = line.annotated,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = state.fontSizeSp.sp,
                                lineHeight = (state.fontSizeSp * 1.42f).sp,
                            )
                        }
                    }
                }
            }
        }

        // Quick terminal control bar (Ctrl+C, Ctrl+D, Ctrl+L, History arrows, Tab)
        HairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(PyForgePalette.FrostedBar)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TerminalKeyChip("Ctrl+C", danger = true) {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onInterrupt()
            }
            TerminalKeyChip("Ctrl+D") {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                session.sendEof()
            }
            TerminalKeyChip("Ctrl+L") {
                session.clear()
            }
            TerminalKeyChip("TAB") {
                inputText += "    "
            }
            TerminalKeyChip("↑") {
                session.prevHistory()?.let { inputText = it }
            }
            TerminalKeyChip("↓") {
                inputText = session.nextHistory()
            }
            TerminalKeyChip("REPL") {
                if (state.mode == SessionMode.SHELL) onCommandSubmit("python")
                else if (state.mode == SessionMode.REPL) onCommandSubmit("exit()")
            }
        }

        // Interactive prompt bar
        HairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PyForgePalette.Surface)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val promptSymbol = when {
                state.pendingInput != null -> if (state.pendingInput!!.masked) "pw>" else "in>"
                state.mode == SessionMode.REPL -> ">>>"
                state.mode == SessionMode.RUNNING_SCRIPT -> "..."
                else -> "py$"
            }
            Text(
                text = promptSymbol,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                color = if (state.pendingInput != null) PyForgePalette.Warning else PyForgePalette.Accent,
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (inputText.isEmpty()) {
                    Text(
                        text = when {
                            state.pendingInput != null -> "Type input and press Enter..."
                            state.mode == SessionMode.REPL -> "Enter Python expression..."
                            state.mode == SessionMode.RUNNING_SCRIPT -> "Script running (Ctrl+C to interrupt)"
                            else -> "python main.py | pip list | help"
                        },
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 12.5.sp,
                        color = PyForgePalette.TextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    singleLine = true,
                    visualTransformation = if (state.pendingInput?.masked == true) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 12.5.sp,
                        color = PyForgePalette.TextPrimary,
                    ),
                    cursorBrush = SolidColor(PyForgePalette.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitCurrent() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown) {
                                when {
                                    ev.isCtrlPressed && ev.key == Key.C -> {
                                        onInterrupt(); true
                                    }
                                    ev.isCtrlPressed && ev.key == Key.D -> {
                                        session.sendEof(); true
                                    }
                                    ev.isCtrlPressed && ev.key == Key.L -> {
                                        session.clear(); true
                                    }
                                    ev.key == Key.DirectionUp -> {
                                        session.prevHistory()?.let { inputText = it }; true
                                    }
                                    ev.key == Key.DirectionDown -> {
                                        inputText = session.nextHistory(); true
                                    }
                                    else -> false
                                }
                            } else {
                                false
                            }
                        },
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { submitCurrent() },
                shape = RoundedCornerShape(6.dp),
                color = PyForgePalette.AccentSurface,
                border = BorderStroke(1.dp, PyForgePalette.Accent.copy(alpha = 0.45f)),
            ) {
                Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "RET",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        color = PyForgePalette.Accent,
                    )
                }
            }
        }
    }
}

@Composable
private fun TerminalKeyChip(
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = if (danger) PyForgePalette.ErrorSurface else PyForgePalette.SurfaceElevated
    val fg = if (danger) PyForgePalette.Error else PyForgePalette.TextSecondary
    val border = if (danger) PyForgePalette.Error.copy(alpha = 0.4f) else PyForgePalette.Hairline
    Surface(
        modifier = Modifier
            .height(24.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(5.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
    ) {
        Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 10.5.sp,
                color = fg,
            )
        }
    }
}
