package dev.pyforge.ide.feature.snippets

data class SnippetTemplate(
    val id: String,
    val title: String,
    val category: String,
    val fileName: String,
    val summary: String,
    val tags: List<String>,
    val code: String,
)

object SnippetLibrary {
    val categories: List<String> = listOf(
        "All",
        "Python Basics",
        "Algorithms",
        "File I/O",
        "Matplotlib",
        "Pillow",
        "REST API",
        "Flask",
        "Turtle / 2D",
        "Android Bridge",
    )

    val all: List<SnippetTemplate> = listOf(
        SnippetTemplate(
            id = "basics_interactive",
            title = "Interactive CLI Prompt",
            category = "Python Basics",
            fileName = "interactive_cli.py",
            summary = "Demonstrates stdin input(), f-strings, and structured output.",
            tags = listOf("input", "stdlib"),
            code = """
                import sys

                print(f"Python {sys.version.split()[0]} on PyForge")
                name = input("Enter your name: ").strip() or "developer"
                count = int(input("How many iterations? [3]: ").strip() or "3")

                for idx in range(1, count + 1):
                    print(f"  [{idx}/{count}] Ready, {name}.")
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "basics_sqlite",
            title = "SQLite FTS5 Search Demo",
            category = "Python Basics",
            fileName = "sqlite_fts_demo.py",
            summary = "In-memory SQLite 3 database with FTS5 full-text indexing.",
            tags = listOf("sqlite3", "fts5"),
            code = """
                import sqlite3

                print("SQLite version:", sqlite3.sqlite_version)
                conn = sqlite3.connect(":memory:")
                conn.execute("CREATE VIRTUAL TABLE notes USING fts5(title, body)")
                conn.executemany(
                    "INSERT INTO notes VALUES (?, ?)",
                    [
                        ("Chaquopy 17", "Python 3.13 runtime with 16 KB page alignment."),
                        ("Obsidian UI", "Dark precision workspace with cyan accent."),
                        ("Sora Editor", "TextMate syntax highlighting and folding."),
                    ],
                )
                rows = conn.execute(
                    "SELECT title, body FROM notes WHERE notes MATCH 'Python OR cyan'"
                ).fetchall()
                for title, body in rows:
                    print(f"- {title}: {body}")
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "algo_dijkstra",
            title = "Dijkstra Shortest Path",
            category = "Algorithms",
            fileName = "dijkstra.py",
            summary = "Priority-queue shortest path over a weighted directed graph.",
            tags = listOf("heapq", "graphs"),
            code = """
                import heapq

                def dijkstra(graph: dict[str, list[tuple[str, int]]], start: str):
                    dist = {node: float("inf") for node in graph}
                    dist[start] = 0
                    pq = [(0, start)]
                    while pq:
                        cur_d, node = heapq.heappop(pq)
                        if cur_d > dist[node]:
                            continue
                        for nxt, w in graph[node]:
                            cand = cur_d + w
                            if cand < dist[nxt]:
                                dist[nxt] = cand
                                heapq.heappush(pq, (cand, nxt))
                    return dist

                graph = {
                    "A": [("B", 4), ("C", 2)],
                    "B": [("C", 5), ("D", 10)],
                    "C": [("E", 3)],
                    "D": [("F", 11)],
                    "E": [("D", 4)],
                    "F": [],
                }
                distances = dijkstra(graph, "A")
                for node, d in sorted(distances.items()):
                    print(f"A -> {node}: {d}")
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "algo_sieve",
            title = "Prime Sieve Benchmark",
            category = "Algorithms",
            fileName = "prime_sieve.py",
            summary = "Sieve of Eratosthenes timing benchmark up to 200,000.",
            tags = listOf("math", "perf"),
            code = """
                import time

                def sieve(limit: int) -> list[int]:
                    flags = bytearray(b"\x01") * (limit + 1)
                    flags[0:2] = b"\x00\x00"
                    p = 2
                    while p * p <= limit:
                        if flags[p]:
                            flags[p * p : limit + 1 : p] = b"\x00" * ((limit - p * p) // p + 1)
                        p += 1
                    return [i for i, ok in enumerate(flags) if ok]

                t0 = time.perf_counter()
                primes = sieve(200_000)
                dt = (time.perf_counter() - t0) * 1000
                print(f"Found {len(primes)} primes up to 200,000 in {dt:.1f} ms")
                print("Largest 5:", primes[-5:])
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "file_json_csv",
            title = "JSON & CSV Pipeline",
            category = "File I/O",
            fileName = "file_pipeline.py",
            summary = "Writes structured JSON and CSV inside app storage and summarizes.",
            tags = listOf("json", "csv"),
            code = """
                import csv
                import json
                from pathlib import Path

                out_dir = Path("output_data")
                out_dir.mkdir(exist_ok=True)

                rows = [
                    {"module": "core:ui", "lang": "kotlin", "lines": 540},
                    {"module": "core:python", "lang": "python", "lines": 780},
                    {"module": "core:terminal", "lang": "kotlin", "lines": 620},
                ]
                json_path = out_dir / "metrics.json"
                json_path.write_text(json.dumps(rows, indent=2), encoding="utf-8")

                csv_path = out_dir / "metrics.csv"
                with csv_path.open("w", newline="", encoding="utf-8") as fh:
                    writer = csv.DictWriter(fh, fieldnames=["module", "lang", "lines"])
                    writer.writeheader()
                    writer.writerows(rows)

                loaded = json.loads(json_path.read_text(encoding="utf-8"))
                print(f"Wrote {json_path} and {csv_path}")
                print("Total LOC:", sum(r["lines"] for r in loaded))
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "mpl_signal",
            title = "Damped Signal Plot",
            category = "Matplotlib",
            fileName = "signal_plot.py",
            summary = "High-DPI dark Matplotlib plot rendered in the in-app zoomable viewer.",
            tags = listOf("numpy", "matplotlib"),
            code = """
                import numpy as np
                import matplotlib.pyplot as plt

                plt.style.use("dark_background")
                t = np.linspace(0, 6, 400)
                y1 = np.exp(-0.35 * t) * np.sin(2 * np.pi * 1.2 * t)
                y2 = np.exp(-0.35 * t) * np.cos(2 * np.pi * 1.2 * t)

                fig, ax = plt.subplots(figsize=(7, 4.2), facecolor="#0B0D10")
                ax.set_facecolor("#13171D")
                ax.plot(t, y1, color="#22D3EE", linewidth=2.0, label="sin damped")
                ax.plot(t, y2, color="#34D399", linewidth=1.6, linestyle="--", label="cos damped")
                ax.set_title("Damped Harmonic Response", color="#E8ECF2")
                ax.set_xlabel("Time (s)", color="#8A94A6")
                ax.set_ylabel("Amplitude", color="#8A94A6")
                ax.grid(color="#FFFFFF", alpha=0.08)
                ax.legend(facecolor="#13171D", edgecolor="#26303D")
                plt.show()
                print("Plot dispatched to in-app viewer.")
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "pillow_gradient",
            title = "Procedural Image Filter",
            category = "Pillow",
            fileName = "pillow_demo.py",
            summary = "Generates a geometric grid graphic with Pillow and opens Image Preview.",
            tags = listOf("pillow", "image"),
            code = """
                from PIL import Image, ImageDraw

                w, h = 640, 400
                img = Image.new("RGB", (w, h), (11, 13, 16))
                draw = ImageDraw.Draw(img)

                for x in range(0, w, 32):
                    draw.line([(x, 0), (x, h)], fill=(25, 31, 39), width=1)
                for y in range(0, h, 32):
                    draw.line([(0, y), (w, y)], fill=(25, 31, 39), width=1)

                for r in range(140, 15, -20):
                    shade = int(34 + (140 - r) * 1.4)
                    draw.ellipse(
                        (w // 2 - r, h // 2 - r, w // 2 + r, h // 2 + r),
                        outline=(34, min(255, shade + 40), 238),
                        width=3,
                    )

                draw.rectangle([20, 20, 210, 56], fill=(19, 23, 29), outline=(34, 211, 238))
                draw.text((34, 32), "PYFORGE // PILLOW", fill=(232, 236, 242))
                img.show(title="Pillow Concentric Grid")
                print(f"Rendered {w}x{h} image.")
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "requests_api",
            title = "REST JSON Fetch",
            category = "REST API",
            fileName = "rest_api.py",
            summary = "Fetches JSON metadata using requests with timeout & status checks.",
            tags = listOf("requests", "http"),
            code = """
                import requests

                url = "https://pypi.org/pypi/flask/json"
                resp = requests.get(url, timeout=10)
                resp.raise_for_status()
                info = resp.json()["info"]
                print(f"Package: {info['name']} {info['version']}")
                print(f"Summary: {info['summary']}")
                print(f"Requires Python: {info.get('requires_python')}")
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "flask_server",
            title = "Flask Mini-Server",
            category = "Flask",
            fileName = "flask_app.py",
            summary = "Starts a local HTTP server on 127.0.0.1:5000 with auto Web Preview.",
            tags = listOf("flask", "server"),
            code = """
                from flask import Flask, jsonify

                app = Flask(__name__)

                HTML = '''
                <!doctype html>
                <html>
                <head>
                  <meta name="viewport" content="width=device-width,initial-scale=1">
                  <style>
                    body { background:#0B0D10; color:#E8ECF2; font-family:monospace; padding:24px; }
                    .card { background:#13171D; border:1px solid #26303D; border-radius:10px; padding:16px; }
                    h1 { color:#22D3EE; margin-top:0; font-size:20px; }
                    a { color:#22D3EE; }
                  </style>
                </head>
                <body>
                  <div class="card">
                    <h1>PyForge Flask Server</h1>
                    <p>Running natively on Android via Chaquopy Python 3.13.</p>
                    <p>JSON API: <a href="/api/status">/api/status</a></p>
                  </div>
                </body>
                </html>
                '''

                @app.get("/")
                def home():
                    return HTML

                @app.get("/api/status")
                def status():
                    return jsonify({"ok": True, "runtime": "Python 3.13", "server": "Flask"})

                if __name__ == "__main__":
                    print("Serving at http://127.0.0.1:5000 (tap Web Preview or press Stop)")
                    app.run(host="127.0.0.1", port=5000, debug=False, use_reloader=False)
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "turtle_spiral",
            title = "Cyan Vector Spiral",
            category = "Turtle / 2D",
            fileName = "turtle_spiral.py",
            summary = "Draws a geometric spiral onto PyForge's native Compose Canvas bridge.",
            tags = listOf("turtle", "canvas"),
            code = """
                import turtle

                screen = turtle.Screen()
                screen.bgcolor("#0B0D10")
                screen.title("Geometric Spiral")

                t = turtle.Turtle()
                t.pensize(2)
                colors = ["#22D3EE", "#38BDF8", "#34D399", "#94A3B8"]

                for i in range(96):
                    t.pencolor(colors[i % len(colors)])
                    t.forward(i * 2.2)
                    t.right(89)

                t.penup()
                t.goto(-60, -140)
                t.pencolor("#E8ECF2")
                t.write("PyForge 2D Canvas")
                turtle.done()
                print("Turtle drawing complete.")
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "bridge_device",
            title = "Device & Battery Telemetry",
            category = "Android Bridge",
            fileName = "bridge_device.py",
            summary = "Reads device info, battery, network status, and triggers haptic pulse.",
            tags = listOf("android_bridge", "utils"),
            code = """
                import json
                import android_bridge as bridge

                print("Device:", json.dumps(bridge.device_info(), indent=2))
                print("Battery:", json.dumps(bridge.battery_status(), indent=2))
                print("Network:", json.dumps(bridge.network_status(), indent=2))
                bridge.vibrate(60)
                bridge.toast("Telemetry complete")
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "bridge_sensors",
            title = "Accelerometer Sample",
            category = "Android Bridge",
            fileName = "bridge_sensors.py",
            summary = "Samples accelerometer readings from the hardware sensor bridge.",
            tags = listOf("android_bridge", "sensors"),
            code = """
                import time
                import android_bridge as bridge

                for i in range(5):
                    reading = bridge.sensor_read("accelerometer")
                    print(f"[{i+1}] x={reading['x']:+.2f}  y={reading['y']:+.2f}  z={reading['z']:+.2f}")
                    time.sleep(0.25)
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "bridge_camera",
            title = "CameraX Photo Capture",
            category = "Android Bridge",
            fileName = "bridge_camera.py",
            summary = "Prompts CAMERA permission just-in-time and captures a JPEG frame.",
            tags = listOf("android_bridge", "camera"),
            code = """
                import android_bridge as bridge

                try:
                    photo = bridge.camera_capture(lens="back", as_numpy=True)
                    print("Saved:", photo["path"])
                    print("Shape:", photo.get("shape"), "Bytes:", photo["sizeBytes"])
                except PermissionError as exc:
                    print("Permission denied:", exc)
            """.trimIndent() + "\n",
        ),
        SnippetTemplate(
            id = "bridge_location",
            title = "One-Shot GPS Coordinates",
            category = "Android Bridge",
            fileName = "bridge_location.py",
            summary = "Prompts Location permission just-in-time and reads Fused Location.",
            tags = listOf("android_bridge", "location"),
            code = """
                import android_bridge as bridge

                try:
                    loc = bridge.location_get(high_accuracy=True, timeout_sec=10)
                    print(f"Lat: {loc['latitude']:.6f}, Lon: {loc['longitude']:.6f}")
                    print(f"Accuracy: {loc['accuracy']:.1f} m")
                except (PermissionError, RuntimeError) as exc:
                    print("Location unavailable:", exc)
            """.trimIndent() + "\n",
        ),
    )
}
