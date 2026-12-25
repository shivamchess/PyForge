package dev.pyforge.ide.core.python

import kotlinx.serialization.Serializable

data class ImageOutputEvent(
    val id: Long = System.nanoTime(),
    val kind: String, // "plot" or "image"
    val title: String,
    val pngBytes: ByteArray,
    val width: Int,
    val height: Int,
    val timestampMs: Long = System.currentTimeMillis(),
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is ImageOutputEvent && id == other.id)

    override fun hashCode(): Int = id.hashCode()
}

data class LocalServerEndpoint(
    val host: String,
    val port: Int,
    val url: String = "http://$host:$port",
    val detectedAtMs: Long = System.currentTimeMillis(),
)

data class TurtleCommand(
    val op: String,
    val x1: Float = 0f,
    val y1: Float = 0f,
    val x2: Float = 0f,
    val y2: Float = 0f,
    val x: Float = 0f,
    val y: Float = 0f,
    val radius: Float = 0f,
    val heading: Float = 0f,
    val width: Float = 2f,
    val size: Float = 12f,
    val color: String = "#22D3EE",
    val text: String = "",
    val visible: Boolean = true,
    val points: List<Pair<Float, Float>> = emptyList(),
)

data class TracebackEntry(
    val filePath: String,
    val line: Int,
    val message: String,
)

@Serializable
data class SyntaxDiagnosticDto(
    val line: Int = 1,
    val column: Int = 1,
    val endColumn: Int = 0,
    val message: String = "",
    val severity: String = "error",
)

@Serializable
data class CompletionItemDto(
    val label: String = "",
    val kind: String = "symbol",
    val detail: String = "",
)

@Serializable
data class InstalledPackageDto(
    val name: String = "",
    val version: String = "",
    val summary: String = "",
    val source: String = "bundled", // "bundled" or "user"
)

@Serializable
data class PipCacheStatsDto(
    val cacheBytes: Long = 0,
    val cacheFiles: Int = 0,
    val userSiteBytes: Long = 0,
    val userSiteFiles: Int = 0,
)

@Serializable
data class PyPiSearchResultDto(
    val name: String = "",
    val version: String = "",
    val summary: String = "",
    val tier: String = "pure_python", // "pure_python" or "native_check"
)

@Serializable
data class RuntimeInfoDto(
    val pythonVersion: String = "3.13",
    val fullVersion: String = "",
    val implementation: String = "cpython",
    val platform: String = "android",
    val sqliteVersion: String = "",
    val userSite: String = "",
)

data class PipLogEntry(
    val id: Long = System.nanoTime(),
    val level: String, // "info", "warn", "error", "success"
    val message: String,
)

/**
 * Callback implemented by :core:bridge so android_bridge.py stays decoupled from Android framework APIs.
 */
interface AndroidBridgeGateway {
    fun invokeJson(method: String, paramsJson: String): String
}

/**
 * Cleanly isolated optional graphics backends for future toolchain plugins.
 * Explicitly reports unavailable when not bundled — never fakes active state.
 */
interface OptionalGraphicsBackend {
    val id: String
    val displayName: String
    val isBundled: Boolean
    val statusNote: String
}

object UnbundledGraphicsBackends {
    val all: List<OptionalGraphicsBackend> = listOf(
        object : OptionalGraphicsBackend {
            override val id = "pygame_sdl2"
            override val displayName = "Pygame / SDL2"
            override val isBundled = false
            override val statusNote = "Not bundled in base APK. Requires SDL2 native AAR plugin."
        },
        object : OptionalGraphicsBackend {
            override val id = "kivy"
            override val displayName = "Kivy"
            override val isBundled = false
            override val statusNote = "Not bundled. Requires python-for-android / SDL2 OpenGL pipeline."
        },
        object : OptionalGraphicsBackend {
            override val id = "qt_pyside6"
            override val displayName = "Qt / PySide6"
            override val isBundled = false
            override val statusNote = "Not bundled. Requires Qt Android native libraries (~120 MB+)."
        },
    )
}
