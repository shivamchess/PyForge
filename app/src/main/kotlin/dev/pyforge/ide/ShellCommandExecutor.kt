package dev.pyforge.ide

import dev.pyforge.ide.core.python.PythonEngine
import dev.pyforge.ide.core.terminal.SessionMode
import dev.pyforge.ide.core.terminal.TerminalSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/**
 * Built-in CLI shell dispatcher supporting `python script.py`, `python -c`,
 * `python -m pip`, interactive REPL, `pip`, and standard workspace filesystem
 * commands without relying on external GPL binaries.
 */
class ShellCommandExecutor(
    private val engine: PythonEngine,
    private val session: TerminalSession,
    private val scope: CoroutineScope,
    private val onWorkspaceMutated: () -> Unit,
) {
    fun execute(rawInput: String) {
        if (engine.state.value.replActive) {
            val line = rawInput
            if (line.trim() in setOf("exit()", "quit()", "exit")) {
                engine.stopRepl()
                session.setMode(SessionMode.SHELL, isRunning = false)
                session.appendSystem("Exited REPL.\n")
                return
            }
            val prompt = if (engine.state.value.replNeedsMore) "... " else ">>> "
            session.appendPromptEcho("$prompt$line\n")
            engine.submitReplLine(line)
            return
        }

        val cmdLine = rawInput.trim()
        if (cmdLine.isEmpty()) return
        session.appendPromptEcho("py$ $cmdLine\n")

        val tokens = tokenize(cmdLine)
        if (tokens.isEmpty()) return
        val cmd = tokens[0]
        val args = tokens.drop(1)

        when (cmd) {
            "help" -> showHelp()
            "clear", "cls" -> session.clear()
            "pwd" -> session.appendStdout("${session.cwd.absolutePath}\n")
            "ls" -> cmdLs(args)
            "cd" -> cmdCd(args)
            "cat" -> cmdCat(args)
            "mkdir" -> cmdMkdir(args)
            "touch" -> cmdTouch(args)
            "rm" -> cmdRm(args)
            "cp" -> cmdCp(args)
            "mv" -> cmdMv(args)
            "history" -> cmdHistory()
            "env" -> cmdEnv()
            "which" -> cmdWhich(args)
            "python", "python3" -> cmdPython(args)
            "pip", "pip3" -> cmdPip(args)
            else -> session.appendStderr("pysh: command not found: $cmd (try 'help')\n")
        }
    }

    private fun showHelp() {
        session.appendStdout(
            """
            Built-in commands:
              python [file.py] [args]   Run Python 3.13 script (or enter REPL with no args)
              python -c "code"          Execute inline Python code
              python -m pip <cmd>       Invoke two-tier pip manager
              pip install <pkg[==ver]>  Install pure-Python wheel from PyPI
              pip uninstall <pkg>       Uninstall user-installed package
              pip list                  List bundled and user-installed packages
              pip cache                 Show wheel cache size
              ls / cd / pwd / cat       Navigate and inspect workspace files
              mkdir / touch / rm / cp / mv  Manage files & folders
              env / which / history / clear
            """.trimIndent() + "\n",
        )
    }

    private fun resolvePath(arg: String): File {
        val f = File(arg)
        return if (f.isAbsolute) f.canonicalFile else File(session.cwd, arg).canonicalFile
    }

    private fun cmdLs(args: List<String>) {
        val target = if (args.isNotEmpty()) resolvePath(args[0]) else session.cwd
        if (!target.exists()) {
            session.appendStderr("ls: cannot access '${args.firstOrNull()}': No such file or directory\n")
            return
        }
        val items = if (target.isDirectory) target.listFiles().orEmpty() else arrayOf(target)
        items.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            .forEach { f ->
                if (f.isDirectory) session.appendStdout("\u001b[36m${f.name}/\u001b[0m\n")
                else session.appendStdout("${f.name}  \u001b[90m(${f.length()} B)\u001b[0m\n")
            }
    }

    private fun cmdCd(args: List<String>) {
        val dest = if (args.isEmpty()) session.cwd else resolvePath(args[0])
        if (!dest.exists() || !dest.isDirectory) {
            session.appendStderr("cd: no such directory: ${args.firstOrNull().orEmpty()}\n")
            return
        }
        session.setCwd(dest)
    }

    private fun cmdCat(args: List<String>) {
        if (args.isEmpty()) {
            session.appendStderr("usage: cat <file>\n")
            return
        }
        val f = resolvePath(args[0])
        if (!f.isFile) {
            session.appendStderr("cat: ${args[0]}: No such file\n")
            return
        }
        session.appendStdout(f.readText(Charsets.UTF_8) + if (f.length() > 0) "\n" else "")
    }

    private fun cmdMkdir(args: List<String>) {
        if (args.isEmpty()) return session.appendStderr("usage: mkdir <dir>\n")
        val d = resolvePath(args[0])
        if (d.mkdirs()) {
            onWorkspaceMutated()
        } else {
            session.appendStderr("mkdir: failed creating '${args[0]}'\n")
        }
    }

    private fun cmdTouch(args: List<String>) {
        if (args.isEmpty()) return session.appendStderr("usage: touch <file>\n")
        val f = resolvePath(args[0])
        f.parentFile?.mkdirs()
        if (!f.exists()) f.createNewFile()
        onWorkspaceMutated()
    }

    private fun cmdRm(args: List<String>) {
        if (args.isEmpty()) return session.appendStderr("usage: rm <target>\n")
        val recursive = args.contains("-r") || args.contains("-rf")
        val targetArg = args.lastOrNull { !it.startsWith("-") } ?: return
        val f = resolvePath(targetArg)
        if (!f.exists()) return session.appendStderr("rm: '$targetArg' not found\n")
        val ok = if (f.isDirectory && recursive) f.deleteRecursively() else f.delete()
        if (!ok) session.appendStderr("rm: could not remove '$targetArg'\n")
        else onWorkspaceMutated()
    }

    private fun cmdCp(args: List<String>) {
        if (args.size < 2) return session.appendStderr("usage: cp <src> <dst>\n")
        val src = resolvePath(args[0])
        val dst = resolvePath(args[1])
        if (!src.exists()) return session.appendStderr("cp: '$src' not found\n")
        if (src.isDirectory) src.copyRecursively(dst, overwrite = true)
        else src.copyTo(dst, overwrite = true)
        onWorkspaceMutated()
    }

    private fun cmdMv(args: List<String>) {
        if (args.size < 2) return session.appendStderr("usage: mv <src> <dst>\n")
        val src = resolvePath(args[0])
        val dst = resolvePath(args[1])
        if (!src.renameTo(dst)) session.appendStderr("mv: failed moving ${args[0]}\n")
        else onWorkspaceMutated()
    }

    private fun cmdHistory() {
        session.state.value.history.forEachIndexed { idx, line ->
            session.appendStdout("  ${idx + 1}  $line\n")
        }
    }

    private fun cmdEnv() {
        val info = engine.state.value.info
        session.appendStdout("PYTHON_VERSION=${info.pythonVersion}\n")
        session.appendStdout("PWD=${session.cwd.absolutePath}\n")
        session.appendStdout("USER_SITE=${info.userSite}\n")
        session.appendStdout("MPLBACKEND=Agg\n")
        session.appendStdout("TERM=xterm-256color\n")
    }

    private fun cmdWhich(args: List<String>) {
        val target = args.firstOrNull() ?: return
        when (target) {
            "python", "python3" -> session.appendStdout("chaquopy://python-${engine.state.value.info.pythonVersion}\n")
            "pip", "pip3" -> session.appendStdout("pyforge://pyforge_pip\n")
            else -> session.appendStderr("which: $target not found\n")
        }
    }

    private fun cmdPython(args: List<String>) {
        if (args.isEmpty()) {
            session.setMode(SessionMode.REPL, isRunning = false)
            engine.startRepl()
            return
        }
        when (args[0]) {
            "-V", "--version" -> session.appendStdout("Python ${engine.state.value.info.pythonVersion}\n")
            "-c" -> {
                val code = args.drop(1).joinToString(" ")
                engine.runInlineCode(code, session.cwd)
            }
            "-m" -> {
                if (args.getOrNull(1) == "pip") {
                    cmdPip(args.drop(2))
                } else {
                    val mod = args.getOrNull(1).orEmpty()
                    engine.runInlineCode("import runpy; runpy.run_module('$mod', run_name='__main__')", session.cwd)
                }
            }
            else -> {
                val script = resolvePath(args[0])
                engine.runScript(script, args.drop(1), session.cwd)
            }
        }
    }

    private fun cmdPip(args: List<String>) {
        val sub = args.firstOrNull() ?: "list"
        scope.launch(Dispatchers.IO) {
            when (sub) {
                "list" -> {
                    val list = engine.listInstalledPackages()
                    session.appendStdout("Package                 Version      Source\n")
                    session.appendStdout("----------------------- ------------ --------\n")
                    list.forEach { d ->
                        session.appendStdout(
                            "${d.name.padEnd(23)} ${d.version.padEnd(12)} ${d.source}\n",
                        )
                    }
                }
                "install" -> {
                    val spec = args.getOrNull(1)
                    if (spec.isNullOrBlank()) {
                        session.appendStderr("usage: pip install <pkg[==version]>\n")
                        return@launch
                    }
                    session.appendSystem("Installing $spec...\n")
                    val res = engine.installPackage(spec)
                    if (res.optBoolean("ok")) {
                        session.appendStdout("\u001b[32mInstalled ${res.optString("package")} ${res.optString("version")}\u001b[0m\n")
                    } else {
                        session.appendStderr("${res.optString("error")}\n")
                    }
                }
                "uninstall" -> {
                    val pkg = args.lastOrNull { !it.startsWith("-") }
                    if (pkg.isNullOrBlank() || pkg == "uninstall") {
                        session.appendStderr("usage: pip uninstall <pkg>\n")
                        return@launch
                    }
                    val res = engine.uninstallPackage(pkg)
                    if (res.optBoolean("ok")) session.appendStdout("Uninstalled $pkg\n")
                    else session.appendStderr("${res.optString("error")}\n")
                }
                "cache" -> {
                    val stats = engine.cacheStats()
                    session.appendStdout("Wheel cache: ${stats.cacheBytes} bytes (${stats.cacheFiles} files)\n")
                    session.appendStdout("User site:   ${stats.userSiteBytes} bytes (${stats.userSiteFiles} files)\n")
                }
                else -> session.appendStderr("pip: unknown subcommand '$sub' (use list|install|uninstall|cache)\n")
            }
        }
    }

    private fun tokenize(input: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        for (ch in input) {
            when {
                quote != null -> {
                    if (ch == quote) quote = null else cur.append(ch)
                }
                ch == '"' || ch == '\'' -> quote = ch
                ch.isWhitespace() -> {
                    if (cur.isNotEmpty()) {
                        out.add(cur.toString())
                        cur.setLength(0)
                    }
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }
}
