package dev.pyforge.ide.core.terminal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import dev.pyforge.ide.core.ui.PyForgePalette

data class AnsiStyleState(
    val fg: Color? = null,
    val bg: Color? = null,
    val bold: Boolean = false,
    val dim: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val inverse: Boolean = false,
) {
    fun toSpanStyle(defaultFg: Color): SpanStyle {
        val effFg = if (inverse) (bg ?: PyForgePalette.Canvas) else (fg ?: defaultFg)
        val effBg = if (inverse) (fg ?: defaultFg) else bg
        val alphaFg = if (dim) effFg.copy(alpha = 0.65f) else effFg
        val deco = when {
            underline && strike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
            underline -> TextDecoration.Underline
            strike -> TextDecoration.LineThrough
            else -> TextDecoration.None
        }
        return SpanStyle(
            color = alphaFg,
            background = effBg ?: Color.Transparent,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = deco,
        )
    }
}

sealed interface AnsiEvent {
    data class Text(val text: String, val style: AnsiStyleState) : AnsiEvent
    data object NewLine : AnsiEvent
    data object CarriageReturn : AnsiEvent
    data object ClearScreen : AnsiEvent
    data object ClearToEndOfLine : AnsiEvent
    data object CursorHome : AnsiEvent
    data class CursorUp(val count: Int) : AnsiEvent
    data object Backspace : AnsiEvent
}

/**
 * Stateful ANSI/VT100 escape sequence parser supporting:
 * - SGR 16 standard/bright colors, 256-color palette, 24-bit RGB truecolor
 * - bold, dim, italic, underline, strikethrough, inverse, reset
 * - CSI screen/line clearing, cursor home/up, \r overwrites (progress bars)
 * - OSC string skipping (e.g. window title sequences)
 */
class AnsiParser {
    private var style = AnsiStyleState()
    private val pendingEscape = StringBuilder()
    private var state = State.NORMAL

    private enum class State {
        NORMAL,
        ESC,
        CSI,
        OSC,
        OSC_ESC,
    }

    fun feed(input: String): List<AnsiEvent> {
        val events = ArrayList<AnsiEvent>()
        val textBuf = StringBuilder()

        fun flushText() {
            if (textBuf.isNotEmpty()) {
                events.add(AnsiEvent.Text(textBuf.toString(), style))
                textBuf.setLength(0)
            }
        }

        for (ch in input) {
            when (state) {
                State.NORMAL -> when (ch) {
                    '\u001b' -> {
                        flushText()
                        state = State.ESC
                    }
                    '\n' -> {
                        flushText()
                        events.add(AnsiEvent.NewLine)
                    }
                    '\r' -> {
                        flushText()
                        events.add(AnsiEvent.CarriageReturn)
                    }
                    '\b' -> {
                        flushText()
                        events.add(AnsiEvent.Backspace)
                    }
                    '\t' -> textBuf.append("    ")
                    else -> if (ch >= ' ' || ch == '\u00a0') {
                        textBuf.append(ch)
                    }
                }
                State.ESC -> when (ch) {
                    '[' -> {
                        pendingEscape.setLength(0)
                        state = State.CSI
                    }
                    ']' -> state = State.OSC
                    else -> state = State.NORMAL
                }
                State.CSI -> {
                    if (ch in '@'..'~') {
                        handleCsi(pendingEscape.toString(), ch, events)
                        pendingEscape.setLength(0)
                        state = State.NORMAL
                    } else {
                        pendingEscape.append(ch)
                    }
                }
                State.OSC -> {
                    when (ch) {
                        '\u0007' -> state = State.NORMAL
                        '\u001b' -> state = State.OSC_ESC
                    }
                }
                State.OSC_ESC -> {
                    state = if (ch == '\\') State.NORMAL else State.OSC
                }
            }
        }
        flushText()
        return events
    }

    fun reset() {
        style = AnsiStyleState()
        pendingEscape.setLength(0)
        state = State.NORMAL
    }

    private fun handleCsi(paramsRaw: String, finalChar: Char, events: MutableList<AnsiEvent>) {
        val clean = paramsRaw.trimStart('?', '>')
        when (finalChar) {
            'm' -> applySgr(clean)
            'J' -> {
                val n = clean.toIntOrNull() ?: 0
                if (n == 2 || n == 3) events.add(AnsiEvent.ClearScreen)
            }
            'K' -> events.add(AnsiEvent.ClearToEndOfLine)
            'H', 'f' -> events.add(AnsiEvent.CursorHome)
            'A' -> events.add(AnsiEvent.CursorUp(clean.toIntOrNull()?.coerceAtLeast(1) ?: 1))
        }
    }

    private fun applySgr(raw: String) {
        if (raw.isEmpty()) {
            style = AnsiStyleState()
            return
        }
        val codes = raw.split(';').mapNotNull { it.toIntOrNull() }
        var i = 0
        while (i < codes.size) {
            when (val c = codes[i]) {
                0 -> style = AnsiStyleState()
                1 -> style = style.copy(bold = true)
                2 -> style = style.copy(dim = true)
                3 -> style = style.copy(italic = true)
                4 -> style = style.copy(underline = true)
                7 -> style = style.copy(inverse = true)
                9 -> style = style.copy(strike = true)
                22 -> style = style.copy(bold = false, dim = false)
                23 -> style = style.copy(italic = false)
                24 -> style = style.copy(underline = false)
                27 -> style = style.copy(inverse = false)
                29 -> style = style.copy(strike = false)
                in 30..37 -> style = style.copy(fg = standardColor(c - 30, bright = false))
                39 -> style = style.copy(fg = null)
                in 40..47 -> style = style.copy(bg = standardColor(c - 40, bright = false))
                49 -> style = style.copy(bg = null)
                in 90..97 -> style = style.copy(fg = standardColor(c - 90, bright = true))
                in 100..107 -> style = style.copy(bg = standardColor(c - 100, bright = true))
                38, 48 -> {
                    val isFg = (c == 38)
                    val mode = codes.getOrNull(i + 1)
                    if (mode == 5 && i + 2 < codes.size) {
                        val color = xterm256Color(codes[i + 2].coerceIn(0, 255))
                        style = if (isFg) style.copy(fg = color) else style.copy(bg = color)
                        i += 2
                    } else if (mode == 2 && i + 4 < codes.size) {
                        val color = Color(
                            codes[i + 2].coerceIn(0, 255),
                            codes[i + 3].coerceIn(0, 255),
                            codes[i + 4].coerceIn(0, 255),
                        )
                        style = if (isFg) style.copy(fg = color) else style.copy(bg = color)
                        i += 4
                    }
                }
            }
            i++
        }
    }

    private fun standardColor(index: Int, bright: Boolean): Color = when {
        !bright -> when (index) {
            0 -> Color(0xFF1E242E)
            1 -> Color(0xFFF87171)
            2 -> Color(0xFF34D399)
            3 -> Color(0xFFFBBF24)
            4 -> Color(0xFF60A5FA)
            5 -> Color(0xFFC084FC)
            6 -> Color(0xFF22D3EE)
            else -> Color(0xFFD5DCE6)
        }
        else -> when (index) {
            0 -> Color(0xFF5D6677)
            1 -> Color(0xFFFCA5A5)
            2 -> Color(0xFF6EE7B7)
            3 -> Color(0xFFFDE68A)
            4 -> Color(0xFF93C5FD)
            5 -> Color(0xFFD8B4FE)
            6 -> Color(0xFF67E8F9)
            else -> Color(0xFFF8FAFC)
        }
    }

    private fun xterm256Color(idx: Int): Color = when {
        idx < 8 -> standardColor(idx, bright = false)
        idx < 16 -> standardColor(idx - 8, bright = true)
        idx < 232 -> {
            val n = idx - 16
            val r = (n / 36).let { if (it == 0) 0 else 55 + it * 40 }
            val g = ((n % 36) / 6).let { if (it == 0) 0 else 55 + it * 40 }
            val b = (n % 6).let { if (it == 0) 0 else 55 + it * 40 }
            Color(r, g, b)
        }
        else -> {
            val v = 8 + (idx - 232) * 10
            Color(v, v, v)
        }
    }
}

data class TracebackLink(
    val filePath: String,
    val line: Int,
    val start: Int,
    val end: Int,
)

private val TracebackPattern = Regex("""File "([^"]+)", line (\d+)""")

fun buildTerminalLineAnnotated(
    rawText: String,
    spans: List<Pair<IntRange, SpanStyle>>,
    defaultFg: Color,
): Pair<AnnotatedString, List<TracebackLink>> {
    val links = TracebackPattern.findAll(rawText).map { m ->
        TracebackLink(
            filePath = m.groupValues[1],
            line = m.groupValues[2].toIntOrNull()?.coerceAtLeast(1) ?: 1,
            start = m.range.first,
            end = m.range.last + 1,
        )
    }.toList()

    val builder = AnnotatedString.Builder(rawText)
    builder.addStyle(SpanStyle(color = defaultFg), 0, rawText.length)
    for ((range, spanStyle) in spans) {
        val s = range.first.coerceIn(0, rawText.length)
        val e = (range.last + 1).coerceIn(s, rawText.length)
        if (e > s) builder.addStyle(spanStyle, s, e)
    }
    for (link in links) {
        builder.addStyle(
            SpanStyle(
                color = PyForgePalette.Accent,
                textDecoration = TextDecoration.Underline,
                fontWeight = FontWeight.Medium,
            ),
            link.start,
            link.end,
        )
        builder.addStringAnnotation(
            tag = "traceback",
            annotation = "${link.filePath}::${link.line}",
            start = link.start,
            end = link.end,
        )
    }
    return builder.toAnnotatedString() to links
}
