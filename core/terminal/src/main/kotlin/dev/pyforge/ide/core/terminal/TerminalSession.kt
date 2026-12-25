package dev.pyforge.ide.core.terminal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import dev.pyforge.ide.core.ui.PyForgePalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

enum class TerminalStream {
    STDOUT,
    STDERR,
    SYSTEM,
    PROMPT,
}

data class TerminalLine(
    val id: Long,
    val plainText: String,
    val annotated: AnnotatedString,
    val stream: TerminalStream,
    val links: List<TracebackLink> = emptyList(),
)

data class PendingInputRequest(
    val prompt: String,
    val masked: Boolean = false,
)

enum class SessionMode {
    SHELL,
    REPL,
    RUNNING_SCRIPT,
}

data class TerminalUiState(
    val lines: List<TerminalLine> = emptyList(),
    val mode: SessionMode = SessionMode.SHELL,
    val cwdPath: String = "",
    val fontSizeSp: Float = 12.5f,
    val pendingInput: PendingInputRequest? = null,
    val isRunning: Boolean = false,
    val lastExitCode: Int? = null,
    val runElapsedMs: Long? = null,
    val history: List<String> = emptyList(),
)

private sealed interface StdinSignal {
    data class Line(val value: String) : StdinSignal
    data object Eof : StdinSignal
    data object Interrupt : StdinSignal
}

/**
 * Thread-safe interactive terminal session backing shell CLI, REPL, script
 * execution, real-time stdout/stderr ANSI streaming, stdin input(), Ctrl+C
 * interruption, history, and clickable Python traceback detection.
 */
class TerminalSession(
    initialCwd: File,
    private val maxScrollbackLines: Int = 2000,
) {
    private val lock = Any()
    private val ansiParser = AnsiParser()
    private var nextLineId = 1L

    private val lineBuffer = ArrayDeque<MutableLine>()
    private var cursorLineIndex = 0
    private val stdinQueue = LinkedBlockingQueue<StdinSignal>()
    private var historyIndex = -1

    private val _state = MutableStateFlow(TerminalUiState(cwdPath = initialCwd.absolutePath))
    val state: StateFlow<TerminalUiState> = _state.asStateFlow()

    var cwd: File = initialCwd
        private set

    private class MutableLine(
        val id: Long,
        var stream: TerminalStream,
    ) {
        val text = StringBuilder()
        val spans = ArrayList<Pair<IntRange, SpanStyle>>()

        fun defaultFg(): Color = when (stream) {
            TerminalStream.STDOUT -> PyForgePalette.TextPrimary
            TerminalStream.STDERR -> PyForgePalette.Error
            TerminalStream.SYSTEM -> PyForgePalette.TextSecondary
            TerminalStream.PROMPT -> PyForgePalette.Accent
        }

        fun append(str: String, style: AnsiStyleState) {
            val start = text.length
            text.append(str)
            val end = text.length - 1
            if (end >= start && style != AnsiStyleState()) {
                spans.add((start..end) to style.toSpanStyle(defaultFg()))
            }
        }

        fun clear() {
            text.setLength(0)
            spans.clear()
        }

        fun backspace() {
            if (text.isNotEmpty()) {
                text.deleteCharAt(text.length - 1)
                val maxEnd = text.length - 1
                spans.removeAll { it.first.first > maxEnd }
            }
        }

        fun snapshot(): TerminalLine {
            val raw = text.toString()
            val (annotated, links) = buildTerminalLineAnnotated(raw, spans, defaultFg())
            return TerminalLine(
                id = id,
                plainText = raw,
                annotated = annotated,
                stream = stream,
                links = links,
            )
        }
    }

    init {
        lineBuffer.add(MutableLine(nextLineId++, TerminalStream.SYSTEM))
        appendSystem("PyForge Terminal — pure-Kotlin ANSI/VT100 host (16 KB compliant)\n")
        appendSystem("Type 'help' for commands, 'python' for REPL, or 'python script.py'.\n")
    }

    fun setCwd(dir: File) {
        if (dir.exists() && dir.isDirectory) {
            cwd = dir
            _state.update { it.copy(cwdPath = dir.absolutePath) }
        }
    }

    fun setMode(mode: SessionMode, isRunning: Boolean = mode == SessionMode.RUNNING_SCRIPT) {
        _state.update { it.copy(mode = mode, isRunning = isRunning) }
    }

    fun setRunMetrics(exitCode: Int?, elapsedMs: Long?) {
        _state.update { it.copy(lastExitCode = exitCode, runElapsedMs = elapsedMs) }
    }

    fun appendStdout(text: String) = appendText(text, TerminalStream.STDOUT)

    fun appendStderr(text: String) = appendText(text, TerminalStream.STDERR)

    fun appendSystem(text: String) = appendText(text, TerminalStream.SYSTEM)

    fun appendPromptEcho(text: String) = appendText(text, TerminalStream.PROMPT)

    fun appendText(text: String, stream: TerminalStream) {
        if (text.isEmpty()) return
        synchronized(lock) {
            val events = ansiParser.feed(text)
            for (ev in events) {
                when (ev) {
                    is AnsiEvent.Text -> {
                        val line = ensureCurrentLine(stream)
                        if (line.text.isEmpty()) line.stream = stream
                        line.append(ev.text, ev.style)
                    }
                    AnsiEvent.NewLine -> {
                        cursorLineIndex++
                        while (cursorLineIndex >= lineBuffer.size) {
                            lineBuffer.add(MutableLine(nextLineId++, stream))
                        }
                        trimOverflow()
                    }
                    AnsiEvent.CarriageReturn -> {
                        ensureCurrentLine(stream).clear()
                    }
                    AnsiEvent.ClearScreen -> {
                        lineBuffer.clear()
                        lineBuffer.add(MutableLine(nextLineId++, TerminalStream.STDOUT))
                        cursorLineIndex = 0
                    }
                    AnsiEvent.ClearToEndOfLine -> {
                        ensureCurrentLine(stream).clear()
                    }
                    AnsiEvent.CursorHome -> {
                        cursorLineIndex = 0
                    }
                    is AnsiEvent.CursorUp -> {
                        cursorLineIndex = (cursorLineIndex - ev.count).coerceAtLeast(0)
                    }
                    AnsiEvent.Backspace -> {
                        ensureCurrentLine(stream).backspace()
                    }
                }
            }
            publishSnapshot()
        }
    }

    private fun ensureCurrentLine(stream: TerminalStream): MutableLine {
        while (cursorLineIndex >= lineBuffer.size) {
            lineBuffer.add(MutableLine(nextLineId++, stream))
        }
        return lineBuffer[cursorLineIndex]
    }

    private fun trimOverflow() {
        while (lineBuffer.size > maxScrollbackLines) {
            lineBuffer.removeFirst()
            cursorLineIndex = (cursorLineIndex - 1).coerceAtLeast(0)
        }
    }

    private fun publishSnapshot() {
        val snap = lineBuffer.map { it.snapshot() }
        _state.update { it.copy(lines = snap) }
    }

    fun clear() {
        synchronized(lock) {
            ansiParser.reset()
            lineBuffer.clear()
            lineBuffer.add(MutableLine(nextLineId++, TerminalStream.STDOUT))
            cursorLineIndex = 0
            publishSnapshot()
        }
    }

    fun adjustFontSize(deltaSp: Float) {
        _state.update { it.copy(fontSizeSp = (it.fontSizeSp + deltaSp).coerceIn(10f, 24f)) }
    }

    fun setFontSize(sp: Float) {
        _state.update { it.copy(fontSizeSp = sp.coerceIn(10f, 24f)) }
    }

    fun recordHistory(command: String) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        _state.update { current ->
            val next = (current.history.filterNot { it == trimmed } + trimmed).takeLast(120)
            historyIndex = next.size
            current.copy(history = next)
        }
    }

    fun prevHistory(): String? {
        val h = _state.value.history
        if (h.isEmpty()) return null
        historyIndex = (historyIndex - 1).coerceIn(0, h.size - 1)
        return h[historyIndex]
    }

    fun nextHistory(): String {
        val h = _state.value.history
        if (h.isEmpty()) return ""
        historyIndex = (historyIndex + 1).coerceAtMost(h.size)
        return if (historyIndex >= h.size) "" else h[historyIndex]
    }

    /**
     * Called from the Python worker thread when builtins.input() or getpass() executes.
     * Blocks until user submits text, Ctrl+D (EOF), or Ctrl+C (KeyboardInterrupt).
     */
    fun awaitInputBlocking(prompt: String, masked: Boolean = false): String? {
        if (prompt.isNotEmpty()) {
            appendText(prompt, TerminalStream.STDOUT)
        }
        stdinQueue.clear()
        _state.update { it.copy(pendingInput = PendingInputRequest(prompt, masked)) }
        try {
            while (true) {
                val signal = stdinQueue.poll(250, TimeUnit.MILLISECONDS) ?: continue
                when (signal) {
                    is StdinSignal.Line -> {
                        if (!masked) {
                            appendText("${signal.value}\n", TerminalStream.PROMPT)
                        } else {
                            appendText("\n", TerminalStream.STDOUT)
                        }
                        return signal.value
                    }
                    StdinSignal.Eof -> return null // signals EOFError in Python
                    StdinSignal.Interrupt -> throw InterruptedException("KeyboardInterrupt")
                }
            }
        } finally {
            _state.update { it.copy(pendingInput = null) }
        }
    }

    fun submitInput(line: String) {
        stdinQueue.offer(StdinSignal.Line(line))
    }

    fun sendEof() {
        stdinQueue.offer(StdinSignal.Eof)
    }

    fun sendInterrupt() {
        stdinQueue.offer(StdinSignal.Interrupt)
    }

    fun plainTranscript(): String = synchronized(lock) {
        lineBuffer.joinToString("\n") { it.text.toString() }
    }
}
