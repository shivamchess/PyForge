"""
PyForge Android Hardware & System Bridge (`import android_bridge`).

Every API performs just-in-time Android runtime permission checks inside the
Kotlin host (`dev.pyforge.ide.core.bridge.AndroidBridgeHost`) and returns
structured Python dicts or raises descriptive `PermissionError` / `RuntimeError`.
"""

from __future__ import annotations

import json
from typing import Any

_host = None


def _attach_host(host) -> None:
    global _host
    _host = host


def _call(method: str, params: dict[str, Any] | None = None) -> dict[str, Any]:
    if _host is None:
        raise RuntimeError(
            "android_bridge host is not attached. Run this script inside PyForge IDE."
        )
    raw = _host.invokeJson(method, json.dumps(params or {}))
    result = json.loads(str(raw))
    if not result.get("ok", False):
        err_type = result.get("errorType", "RuntimeError")
        msg = result.get("error", "Unknown bridge error")
        if err_type == "PermissionError":
            raise PermissionError(msg)
        raise RuntimeError(msg)
    return result.get("data", {})


# ---------------------------------------------------------------------------
# Camera (CameraX)
# ---------------------------------------------------------------------------
def camera_capture(lens: str = "back", save_path: str | None = None, as_numpy: bool = False) -> dict[str, Any]:
    """Capture a photo via CameraX (prompts CAMERA permission just-in-time)."""
    data = _call("camera_capture", {"lens": lens, "save_path": save_path or ""})
    if as_numpy and data.get("path"):
        try:
            import numpy as np
            from PIL import Image

            with Image.open(data["path"]) as img:
                data["array"] = np.asarray(img)
                data["shape"] = list(data["array"].shape)
        except ImportError as exc:
            raise RuntimeError("numpy and pillow are required for as_numpy=True") from exc
    return data


def camera_set_torch(enabled: bool) -> dict[str, Any]:
    """Toggle the device camera flash torch."""
    return _call("camera_torch", {"enabled": bool(enabled)})


# ---------------------------------------------------------------------------
# Location (Fused Location)
# ---------------------------------------------------------------------------
def location_get(high_accuracy: bool = True, timeout_sec: float = 10.0) -> dict[str, Any]:
    """Request a one-shot GPS/Fused Location reading."""
    return _call("location_get", {"high_accuracy": bool(high_accuracy), "timeout_sec": float(timeout_sec)})


def location_stream_start(interval_ms: int = 2000) -> dict[str, Any]:
    """Start collecting location updates in the bridge buffer."""
    return _call("location_stream_start", {"interval_ms": int(interval_ms)})


def location_stream_poll() -> list[dict[str, Any]]:
    """Return latest queued location samples."""
    return _call("location_stream_poll").get("samples", [])


def location_stream_stop() -> dict[str, Any]:
    return _call("location_stream_stop")


# ---------------------------------------------------------------------------
# Sensors (Accelerometer, Gyroscope, Magnetometer)
# ---------------------------------------------------------------------------
def sensor_read(sensor_type: str = "accelerometer", duration_ms: int = 400) -> dict[str, Any]:
    """Read a snapshot from 'accelerometer', 'gyroscope', or 'magnetometer'."""
    return _call("sensor_read", {"type": sensor_type, "duration_ms": int(duration_ms)})


def sensor_stream_start(sensor_type: str = "accelerometer") -> dict[str, Any]:
    return _call("sensor_stream_start", {"type": sensor_type})


def sensor_stream_poll(sensor_type: str = "accelerometer") -> list[dict[str, Any]]:
    return _call("sensor_stream_poll", {"type": sensor_type}).get("samples", [])


def sensor_stream_stop(sensor_type: str = "accelerometer") -> dict[str, Any]:
    return _call("sensor_stream_stop", {"type": sensor_type})


# ---------------------------------------------------------------------------
# Files & Media (Android SAF)
# ---------------------------------------------------------------------------
def file_pick(mime_type: str = "*/*") -> dict[str, Any]:
    """Open the Storage Access Framework file picker and return selected URI + metadata."""
    return _call("saf_pick", {"mime_type": mime_type})


def file_save(suggested_name: str, content: str, mime_type: str = "text/plain") -> dict[str, Any]:
    """Prompt the user to save text content via SAF CreateDocument."""
    return _call(
        "saf_save",
        {"name": suggested_name, "content": content, "mime_type": mime_type},
    )


def file_read_uri(uri: str) -> dict[str, Any]:
    """Read UTF-8 text from an approved SAF document URI."""
    return _call("saf_read_uri", {"uri": uri})


# ---------------------------------------------------------------------------
# Device Utilities
# ---------------------------------------------------------------------------
def clipboard_get() -> str:
    return str(_call("clipboard_get").get("text", ""))


def clipboard_set(text: str) -> dict[str, Any]:
    return _call("clipboard_set", {"text": str(text)})


def vibrate(duration_ms: int = 80, amplitude: int = -1) -> dict[str, Any]:
    return _call("vibrate", {"duration_ms": int(duration_ms), "amplitude": int(amplitude)})


def toast(message: str, long: bool = False) -> dict[str, Any]:
    return _call("toast", {"message": str(message), "long": bool(long)})


def notify(title: str, body: str, notification_id: int = 2001) -> dict[str, Any]:
    """Post an Android notification (prompts POST_NOTIFICATIONS on Android 13+)."""
    return _call("notify", {"title": str(title), "body": str(body), "id": int(notification_id)})


def battery_status() -> dict[str, Any]:
    return _call("battery_status")


def network_status() -> dict[str, Any]:
    return _call("network_status")


def tts_speak(text: str, rate: float = 1.0, pitch: float = 1.0) -> dict[str, Any]:
    return _call("tts_speak", {"text": str(text), "rate": float(rate), "pitch": float(pitch)})


def audio_beep(tone_ms: int = 250) -> dict[str, Any]:
    return _call("audio_beep", {"duration_ms": int(tone_ms)})


def audio_play(file_path: str) -> dict[str, Any]:
    return _call("audio_play", {"path": str(file_path)})


def device_info() -> dict[str, Any]:
    return _call("device_info")
