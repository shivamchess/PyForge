package dev.pyforge.ide.core.python

import java.io.File

/**
 * Inspects /proc/net/tcp and /proc/net/tcp6 to discover active listening localhost
 * ports (e.g. Flask, FastAPI/Uvicorn, Python http.server) without extra permissions.
 */
object LocalPortMonitor {
    private const val TCP_LISTEN_STATE = "0A"

    fun discoverListeningPorts(): List<LocalServerEndpoint> {
        val ports = linkedSetOf<Int>()
        listOf("/proc/net/tcp", "/proc/net/tcp6").forEach { path ->
            runCatching {
                val file = File(path)
                if (!file.canRead()) return@forEach
                file.useLines { seq ->
                    seq.drop(1).forEach { line ->
                        val cols = line.trim().split(Regex("\\s+"))
                        if (cols.size >= 4 && cols[3] == TCP_LISTEN_STATE) {
                            val local = cols[1]
                            val portHex = local.substringAfter(':', "")
                            val port = portHex.toIntOrNull(16) ?: 0
                            if (port in 1024..65535) {
                                ports.add(port)
                            }
                        }
                    }
                }
            }
        }
        return ports.map { port ->
            LocalServerEndpoint(host = "127.0.0.1", port = port)
        }
    }
}
