package dev.pyforge.ide.core.python

/**
 * Extracts clickable file:line locations from Python tracebacks.
 */
object TracebackParser {
    private val frameRegex = Regex("""File "([^"]+)", line (\d+)(?:, in ([^\n]+))?""")

    fun parse(stderrText: String): List<TracebackEntry> {
        val lines = stderrText.lines()
        val lastLineMessage = lines.lastOrNull { it.isNotBlank() }?.trim().orEmpty()
        return frameRegex.findAll(stderrText).mapNotNull { match ->
            val path = match.groupValues[1]
            val line = match.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            if (path.startsWith("<") && path.endsWith(">")) return@mapNotNull null
            TracebackEntry(
                filePath = path,
                line = line.coerceAtLeast(1),
                message = lastLineMessage.ifEmpty { "Runtime error at line $line" },
            )
        }.toList()
    }
}
