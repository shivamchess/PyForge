package dev.pyforge.ide.core.python

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

interface RuntimeOutputListener {
    fun onStdout(text: String)
    fun onStderr(text: String)
    fun requestInput(prompt: String, masked: Boolean): String?
    fun onRunStarted(label: String)
    fun onRunFinished(exitCode: Int, elapsedMs: Long, tracebacks: List<TracebackEntry>)
}

/**
 * Callback target directly invoked from pyforge_runtime.py across Chaquopy JNI.
 */
@Suppress("unused")
class PythonCallbackSink(
    private val engine: PythonEngine,
) {
    fun onStdout(text: String) = engine.dispatchStdout(text)
    fun onStderr(text: String) = engine.dispatchStderr(text)
    fun requestInput(prompt: String, masked: Boolean): String? = engine.dispatchInputRequest(prompt, masked)
    fun onRuntimeEvent(kind: String, payloadJson: String) = engine.dispatchRuntimeEvent(kind, payloadJson)
    fun onImageOutput(kind: String, title: String, pngBytes: ByteArray, width: Int, height: Int) {
        engine.dispatchImageOutput(kind, title, pngBytes, width, height)
    }
}

/**
 * Callback target directly invoked from pyforge_pip.py for live streaming install logs.
 */
@Suppress("unused")
class PipLogSink(
    private val onEntry: (PipLogEntry) -> Unit,
) {
    fun onLog(level: String, message: String) {
        onEntry(PipLogEntry(level = level, message = message))
    }
}

data class PythonEngineState(
    val initialized: Boolean = false,
    val initializing: Boolean = false,
    val initError: String? = null,
    val isRunning: Boolean = false,
    val activeScriptLabel: String? = null,
    val replActive: Boolean = false,
    val replNeedsMore: Boolean = false,
    val info: RuntimeInfoDto = RuntimeInfoDto(),
    val memoryUsedMb: Long = 0,
    val memoryMaxMb: Long = 0,
)

/**
 * Embedded Chaquopy 17.2.0 / Python 3.13 execution engine.
 * Runs all Python work off the main thread with real async KeyboardInterrupt
 * cancellation, memory guardrails, live stdout/stderr/input(), plot/pillow/turtle
 * hooks, localhost port tracking, and two-tier pip management.
 */
class PythonEngine(private val context: Context) {
    private val tag = "PythonEngine"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val execPool = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "PyForge-PythonWorker").apply { isDaemon = true }
    }

    private val userSiteDir = File(context.filesDir, "python_user_site")
    private val homeDir = File(context.filesDir, "python_home")
    private val mplCacheDir = File(context.cacheDir, "mplconfig")
    private val wheelCacheDir = File(context.cacheDir, "wheel_cache")

    private val runningFlag = AtomicBoolean(false)
    private val stderrAccumulator = StringBuilder()

    @Volatile
    private var outputListener: RuntimeOutputListener? = null

    @Volatile
    private var workerThread: Thread? = null

    @Volatile
    private var runtimeMod: PyObject? = null

    @Volatile
    private var pipMod: PyObject? = null

    @Volatile
    private var bridgeGateway: AndroidBridgeGateway? = null

    private var portPollJob: Job? = null

    private val _state = MutableStateFlow(PythonEngineState())
    val state: StateFlow<PythonEngineState> = _state.asStateFlow()

    private val _imageOutputs = MutableSharedFlow<ImageOutputEvent>(replay = 1, extraBufferCapacity = 8)
    val imageOutputs: SharedFlow<ImageOutputEvent> = _imageOutputs.asSharedFlow()

    private val _turtleCommands = MutableSharedFlow<TurtleCommand>(extraBufferCapacity = 512)
    val turtleCommands: SharedFlow<TurtleCommand> = _turtleCommands.asSharedFlow()

    private val _localServers = MutableStateFlow<List<LocalServerEndpoint>>(emptyList())
    val localServers: StateFlow<List<LocalServerEndpoint>> = _localServers.asStateFlow()

    private val _pipLogs = MutableSharedFlow<PipLogEntry>(extraBufferCapacity = 128)
    val pipLogs: SharedFlow<PipLogEntry> = _pipLogs.asSharedFlow()

    fun setOutputListener(listener: RuntimeOutputListener) {
        outputListener = listener
    }

    fun attachBridgeGateway(gateway: AndroidBridgeGateway) {
        bridgeGateway = gateway
        if (_state.value.initialized) {
            runCatching {
                Python.getInstance().getModule("android_bridge").callAttr("_attach_host", gateway)
            }
        }
    }

    fun ensureInitialized() {
        if (_state.value.initialized || _state.value.initializing) return
        _state.update { it.copy(initializing = true, initError = null) }
        scope.launch {
            runCatching {
                userSiteDir.mkdirs()
                homeDir.mkdirs()
                mplCacheDir.mkdirs()
                wheelCacheDir.mkdirs()

                if (!Python.isStarted()) {
                    Python.start(AndroidPlatform(context.applicationContext))
                }
                val py = Python.getInstance()
                val runtime = py.getModule("pyforge_runtime")
                val pip = py.getModule("pyforge_pip")

                runtime.callAttr(
                    "configure",
                    PythonCallbackSink(this@PythonEngine),
                    userSiteDir.absolutePath,
                    homeDir.absolutePath,
                    mplCacheDir.absolutePath,
                )

                bridgeGateway?.let { gw ->
                    py.getModule("android_bridge").callAttr("_attach_host", gw)
                }

                val infoRaw = runtime.callAttr("runtime_info").toString()
                val info = runCatching {
                    json.decodeFromString(RuntimeInfoDto.serializer(), infoRaw)
                }.getOrDefault(RuntimeInfoDto())

                runtimeMod = runtime
                pipMod = pip

                _state.update {
                    it.copy(
                        initialized = true,
                        initializing = false,
                        info = info,
                    )
                }
                refreshMemoryStats()
            }.onFailure { err ->
                Log.e(tag, "Failed to initialize Chaquopy runtime", err)
                _state.update {
                    it.copy(
                        initializing = false,
                        initError = err.message ?: "Failed to initialize Python 3.13 runtime",
                    )
                }
            }
        }
    }

    fun refreshMemoryStats() {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        val maxMb = am.memoryClass.toLong()
        _state.update { it.copy(memoryUsedMb = usedMb, memoryMaxMb = maxMb) }
    }

    fun runScript(scriptFile: File, args: List<String> = emptyList(), cwd: File = scriptFile.parentFile ?: homeDir) {
        if (!ensureReadyOrWarn()) return
        if (!runningFlag.compareAndSet(false, true)) {
            outputListener?.onStderr("[pyforge] A script is already running. Stop it first.\n")
            return
        }
        stderrAccumulator.setLength(0)
        startPortMonitor()
        val startMs = System.currentTimeMillis()
        _state.update { it.copy(isRunning = true, activeScriptLabel = scriptFile.name, replActive = false) }
        outputListener?.onRunStarted(scriptFile.name)

        execPool.execute {
            workerThread = Thread.currentThread()
            var exitCode = 1
            try {
                checkMemoryGuardrail()
                val mod = runtimeMod ?: error("Runtime module unavailable")
                exitCode = mod.callAttr(
                    "run_script",
                    scriptFile.absolutePath,
                    args.toTypedArray(),
                    cwd.absolutePath,
                ).toInt()
            } catch (_: InterruptedException) {
                dispatchStderr("\nKeyboardInterrupt\n")
                exitCode = 130
            } catch (t: Throwable) {
                dispatchStderr("\n[pyforge runtime error] ${t.message}\n")
                exitCode = 1
            } finally {
                val elapsed = System.currentTimeMillis() - startMs
                val tracebacks = TracebackParser.parse(stderrAccumulator.toString())
                workerThread = null
                runningFlag.set(false)
                _state.update { it.copy(isRunning = false, activeScriptLabel = null) }
                refreshMemoryStats()
                outputListener?.onRunFinished(exitCode, elapsed, tracebacks)
            }
        }
    }

    fun runInlineCode(code: String, cwd: File = homeDir) {
        if (!ensureReadyOrWarn()) return
        if (!runningFlag.compareAndSet(false, true)) {
            outputListener?.onStderr("[pyforge] Runtime busy.\n")
            return
        }
        stderrAccumulator.setLength(0)
        val startMs = System.currentTimeMillis()
        _state.update { it.copy(isRunning = true, activeScriptLabel = "<inline>") }
        outputListener?.onRunStarted("<inline>")

        execPool.execute {
            workerThread = Thread.currentThread()
            var exitCode = 1
            try {
                val mod = runtimeMod ?: error("Runtime unavailable")
                exitCode = mod.callAttr("run_code_string", code, "<string>", cwd.absolutePath).toInt()
            } catch (t: Throwable) {
                dispatchStderr("${t.message}\n")
                exitCode = 1
            } finally {
                val elapsed = System.currentTimeMillis() - startMs
                val tracebacks = TracebackParser.parse(stderrAccumulator.toString())
                workerThread = null
                runningFlag.set(false)
                _state.update { it.copy(isRunning = false, activeScriptLabel = null) }
                outputListener?.onRunFinished(exitCode, elapsed, tracebacks)
            }
        }
    }

    fun startRepl() {
        if (!ensureReadyOrWarn()) return
        scope.launch {
            runtimeMod?.callAttr("repl_reset")
            _state.update { it.copy(replActive = true, replNeedsMore = false) }
            dispatchStdout("Python ${_state.value.info.pythonVersion} (PyForge embedded REPL)\n")
            dispatchStdout("Type 'exit()' to return to shell.\n")
        }
    }

    fun stopRepl() {
        _state.update { it.copy(replActive = false, replNeedsMore = false) }
    }

    fun submitReplLine(line: String) {
        if (!ensureReadyOrWarn()) return
        execPool.execute {
            workerThread = Thread.currentThread()
            try {
                val needsMore = runtimeMod?.callAttr("repl_push", line)?.toBoolean() ?: false
                _state.update { it.copy(replNeedsMore = needsMore) }
            } catch (t: Throwable) {
                dispatchStderr("${t.message}\n")
            } finally {
                workerThread = null
            }
        }
    }

    /**
     * Triggers real asynchronous KeyboardInterrupt inside Python (breaking even tight
     * while True loops) and interrupts blocking stdin/input() waits.
     */
    fun interrupt() {
        scope.launch {
            runCatching { runtimeMod?.callAttr("interrupt_active_thread") }
            workerThread?.interrupt()
        }
    }

    fun clearLocalServers() {
        _localServers.value = emptyList()
    }

    suspend fun checkSyntax(source: String, filename: String): List<SyntaxDiagnosticDto> =
        withContext(Dispatchers.IO) {
            val mod = runtimeMod ?: return@withContext emptyList()
            runCatching {
                val raw = mod.callAttr("check_syntax", source, filename).toString()
                json.decodeFromString<List<SyntaxDiagnosticDto>>(raw)
            }.getOrDefault(emptyList())
        }

    suspend fun completeCode(source: String, line1Based: Int, col: Int): List<CompletionItemDto> =
        withContext(Dispatchers.IO) {
            val mod = runtimeMod ?: return@withContext emptyList()
            runCatching {
                val raw = mod.callAttr("complete_code", source, line1Based, col).toString()
                json.decodeFromString<List<CompletionItemDto>>(raw)
            }.getOrDefault(emptyList())
        }

    // -----------------------------------------------------------------------
    // Two-Tier Pip Manager API
    // -----------------------------------------------------------------------
    suspend fun installPackage(spec: String): JSONObject = withContext(Dispatchers.IO) {
        val mod = pipMod ?: return@withContext JSONObject().put("ok", false).put("error", "Runtime not initialized")
        val sink = PipLogSink { entry -> _pipLogs.tryEmit(entry) }
        runCatching {
            val raw = mod.callAttr(
                "install_package",
                spec.trim(),
                userSiteDir.absolutePath,
                wheelCacheDir.absolutePath,
                sink,
            ).toString()
            JSONObject(raw)
        }.getOrElse { err ->
            val msg = err.message ?: "pip install failed"
            _pipLogs.tryEmit(PipLogEntry(level = "error", message = msg))
            JSONObject().put("ok", false).put("error", msg)
        }
    }

    suspend fun uninstallPackage(name: String): JSONObject = withContext(Dispatchers.IO) {
        val mod = pipMod ?: return@withContext JSONObject().put("ok", false).put("error", "Runtime not initialized")
        val sink = PipLogSink { entry -> _pipLogs.tryEmit(entry) }
        runCatching {
            JSONObject(mod.callAttr("uninstall_package", name, userSiteDir.absolutePath, sink).toString())
        }.getOrElse { err ->
            JSONObject().put("ok", false).put("error", err.message ?: "uninstall failed")
        }
    }

    suspend fun listInstalledPackages(): List<InstalledPackageDto> = withContext(Dispatchers.IO) {
        val mod = pipMod ?: return@withContext emptyList()
        runCatching {
            val raw = mod.callAttr("list_installed", userSiteDir.absolutePath).toString()
            json.decodeFromString<List<InstalledPackageDto>>(raw)
        }.getOrDefault(emptyList())
    }

    suspend fun searchPyPi(query: String): List<PyPiSearchResultDto> = withContext(Dispatchers.IO) {
        val mod = pipMod ?: return@withContext emptyList()
        runCatching {
            val raw = mod.callAttr("search_pypi", query).toString()
            json.decodeFromString<List<PyPiSearchResultDto>>(raw)
        }.getOrDefault(emptyList())
    }

    suspend fun cacheStats(): PipCacheStatsDto = withContext(Dispatchers.IO) {
        val mod = pipMod ?: return@withContext PipCacheStatsDto()
        runCatching {
            val raw = mod.callAttr("cache_stats", wheelCacheDir.absolutePath, userSiteDir.absolutePath).toString()
            json.decodeFromString(PipCacheStatsDto.serializer(), raw)
        }.getOrDefault(PipCacheStatsDto())
    }

    suspend fun clearWheelCache(): Long = withContext(Dispatchers.IO) {
        val mod = pipMod ?: return@withContext 0L
        runCatching { mod.callAttr("clear_cache", wheelCacheDir.absolutePath).toLong() }.getOrDefault(0L)
    }

    // -----------------------------------------------------------------------
    // Internal dispatchers called from PythonCallbackSink
    // -----------------------------------------------------------------------
    internal fun dispatchStdout(text: String) {
        outputListener?.onStdout(text)
    }

    internal fun dispatchStderr(text: String) {
        if (stderrAccumulator.length < 32_000) {
            stderrAccumulator.append(text)
        }
        outputListener?.onStderr(text)
    }

    internal fun dispatchInputRequest(prompt: String, masked: Boolean): String? =
        outputListener?.requestInput(prompt, masked)

    internal fun dispatchImageOutput(kind: String, title: String, pngBytes: ByteArray, width: Int, height: Int) {
        _imageOutputs.tryEmit(
            ImageOutputEvent(
                kind = kind,
                title = title,
                pngBytes = pngBytes,
                width = width,
                height = height,
            ),
        )
    }

    internal fun dispatchRuntimeEvent(kind: String, payloadJson: String) {
        runCatching {
            val obj = json.parseToJsonElement(payloadJson).jsonObject
            when (kind) {
                "local_port" -> {
                    val host = obj["host"]?.jsonPrimitive?.content ?: "127.0.0.1"
                    val port = obj["port"]?.jsonPrimitive?.intOrNull ?: return
                    val endpoint = LocalServerEndpoint(host = host, port = port)
                    _localServers.update { cur ->
                        (cur.filterNot { it.port == port } + endpoint).sortedBy { it.port }
                    }
                }
                "turtle_cmd" -> {
                    val op = obj["op"]?.jsonPrimitive?.content ?: return
                    val pts = obj["points"]?.jsonArray?.mapNotNull { el ->
                        val arr = el.jsonArray
                        if (arr.size >= 2) {
                            (arr[0].jsonPrimitive.floatOrNull ?: 0f) to
                                (arr[1].jsonPrimitive.floatOrNull ?: 0f)
                        } else null
                    }.orEmpty()
                    _turtleCommands.tryEmit(
                        TurtleCommand(
                            op = op,
                            x1 = obj["x1"]?.jsonPrimitive?.floatOrNull ?: 0f,
                            y1 = obj["y1"]?.jsonPrimitive?.floatOrNull ?: 0f,
                            x2 = obj["x2"]?.jsonPrimitive?.floatOrNull ?: 0f,
                            y2 = obj["y2"]?.jsonPrimitive?.floatOrNull ?: 0f,
                            x = obj["x"]?.jsonPrimitive?.floatOrNull ?: 0f,
                            y = obj["y"]?.jsonPrimitive?.floatOrNull ?: 0f,
                            radius = obj["radius"]?.jsonPrimitive?.floatOrNull ?: 0f,
                            heading = obj["heading"]?.jsonPrimitive?.floatOrNull ?: 0f,
                            width = obj["width"]?.jsonPrimitive?.floatOrNull ?: 2f,
                            size = obj["size"]?.jsonPrimitive?.floatOrNull ?: 12f,
                            color = obj["color"]?.jsonPrimitive?.content ?: "#22D3EE",
                            text = obj["text"]?.jsonPrimitive?.content ?: "",
                            visible = obj["visible"]?.jsonPrimitive?.booleanOrNull ?: true,
                            points = pts,
                        ),
                    )
                }
                "repl_exit" -> stopRepl()
            }
        }
    }

    private fun ensureReadyOrWarn(): Boolean {
        if (!_state.value.initialized) {
            ensureInitialized()
            outputListener?.onStderr("[pyforge] Initializing Python 3.13 runtime, please retry in a moment...\n")
            return false
        }
        return true
    }

    private fun checkMemoryGuardrail() {
        val rt = Runtime.getRuntime()
        val usedRatio = (rt.totalMemory() - rt.freeMemory()).toDouble() / rt.maxMemory().toDouble()
        if (usedRatio > 0.88) {
            dispatchStderr("[pyforge guardrail] High JVM memory pressure (${(usedRatio * 100).toInt()}%). Running GC...\n")
            System.gc()
        }
    }

    private fun startPortMonitor() {
        portPollJob?.cancel()
        portPollJob = scope.launch {
            repeat(12) {
                val detected = LocalPortMonitor.discoverListeningPorts()
                if (detected.isNotEmpty()) {
                    _localServers.update { cur ->
                        val merged = LinkedHashMap<Int, LocalServerEndpoint>()
                        cur.forEach { merged[it.port] = it }
                        detected.forEach { merged[it.port] = it }
                        merged.values.sortedBy { it.port }
                    }
                }
                kotlinx.coroutines.delay(1500)
            }
        }
    }
}
