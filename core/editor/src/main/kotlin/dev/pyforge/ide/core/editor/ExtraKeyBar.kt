package dev.pyforge.ide.core.editor

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pyforge.ide.core.ui.HairlineDivider
import dev.pyforge.ide.core.ui.JetBrainsMonoFamily
import dev.pyforge.ide.core.ui.PyForgePalette

sealed interface ExtraKeyAction {
    data class InsertText(val text: String, val cursorOffsetBack: Int = 0) : ExtraKeyAction
    data object Tab : ExtraKeyAction
    data object ToggleCtrl : ExtraKeyAction
    data object Escape : ExtraKeyAction
    data object ArrowLeft : ExtraKeyAction
    data object ArrowUp : ExtraKeyAction
    data object ArrowDown : ExtraKeyAction
    data object ArrowRight : ExtraKeyAction
}

private data class ExtraKeySpec(
    val label: String,
    val action: ExtraKeyAction,
    val accent: Boolean = false,
)

private val DefaultExtraKeys = listOf(
    ExtraKeySpec("TAB", ExtraKeyAction.Tab, accent = true),
    ExtraKeySpec(":", ExtraKeyAction.InsertText(":")),
    ExtraKeySpec("()", ExtraKeyAction.InsertText("()", cursorOffsetBack = 1)),
    ExtraKeySpec("[]", ExtraKeyAction.InsertText("[]", cursorOffsetBack = 1)),
    ExtraKeySpec("{}", ExtraKeyAction.InsertText("{}", cursorOffsetBack = 1)),
    ExtraKeySpec("\"", ExtraKeyAction.InsertText("\"\"", cursorOffsetBack = 1)),
    ExtraKeySpec("'", ExtraKeyAction.InsertText("''", cursorOffsetBack = 1)),
    ExtraKeySpec("=", ExtraKeyAction.InsertText("=")),
    ExtraKeySpec("==", ExtraKeyAction.InsertText("==")),
    ExtraKeySpec("->", ExtraKeyAction.InsertText("->")),
    ExtraKeySpec("#", ExtraKeyAction.InsertText("# ")),
    ExtraKeySpec("_", ExtraKeyAction.InsertText("_")),
    ExtraKeySpec("CTRL", ExtraKeyAction.ToggleCtrl),
    ExtraKeySpec("ESC", ExtraKeyAction.Escape),
    ExtraKeySpec("<-", ExtraKeyAction.ArrowLeft),
    ExtraKeySpec("^", ExtraKeyAction.ArrowUp),
    ExtraKeySpec("v", ExtraKeyAction.ArrowDown),
    ExtraKeySpec("->", ExtraKeyAction.ArrowRight),
)

@Composable
fun ExtraKeyBar(
    ctrlActive: Boolean,
    onAction: (ExtraKeyAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val scrollState = rememberScrollState()

    androidx.compose.foundation.layout.Column(
        modifier = modifier
            .fillMaxWidth()
            .background(PyForgePalette.FrostedBar),
    ) {
        HairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .horizontalScroll(scrollState)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DefaultExtraKeys.forEach { spec ->
                val isLatchedCtrl = spec.action == ExtraKeyAction.ToggleCtrl && ctrlActive
                val bg = when {
                    isLatchedCtrl -> PyForgePalette.Accent
                    spec.accent -> PyForgePalette.AccentSurface
                    else -> PyForgePalette.SurfaceElevated
                }
                val fg = when {
                    isLatchedCtrl -> PyForgePalette.OnAccent
                    spec.accent -> PyForgePalette.Accent
                    else -> PyForgePalette.TextPrimary
                }
                val border = when {
                    isLatchedCtrl -> PyForgePalette.Accent
                    spec.accent -> PyForgePalette.Accent.copy(alpha = 0.35f)
                    else -> PyForgePalette.Hairline
                }

                Surface(
                    modifier = Modifier
                        .height(30.dp)
                        .widthIn(min = 36.dp)
                        .clickable {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            onAction(spec.action)
                        },
                    shape = RoundedCornerShape(6.dp),
                    color = bg,
                    border = BorderStroke(1.dp, border),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = spec.label,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = if (isLatchedCtrl || spec.accent) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = fg,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
