package dev.pyforge.ide.core.bridge

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import dev.pyforge.ide.core.python.AndroidBridgeGateway
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Full Kotlin implementation of `import android_bridge` with just-in-time runtime
 * permissions, structured JSON responses, and explicit PermissionError/RuntimeError reporting.
 */
class AndroidBridgeHost(
    private val context: Context,
    val permissions: PermissionCoordinator,
) : AndroidBridgeGateway {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val fusedLocation = LocationServices.getFusedLocationProviderClient(context)

    private val sensorQueues = ConcurrentHashMap<String, ConcurrentLinkedQueue<JSONObject>>()
    private val sensorListeners = ConcurrentHashMap<String, SensorEventListener>()

    private val locationQueue = ConcurrentLinkedQueue<JSONObject>()
    private var locationCallback: LocationCallback? = null

    private var activeCamera: Camera? = null
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null

    init {
        ensureNotificationChannel()
    }

    override fun invokeJson(method: String, paramsJson: String): String {
        val params = runCatching { JSONObject(paramsJson) }.getOrDefault(JSONObject())
        return try {
            val data = when (method) {
                "camera_capture" -> handleCameraCapture(params)
                "camera_torch" -> handleTorch(params)
                "location_get" -> handleLocationGet(params)
                "location_stream_start" -> handleLocationStreamStart(params)
                "location_stream_poll" -> JSONObject().put("samples", drainQueue(locationQueue))
                "location_stream_stop" -> handleLocationStreamStop()
                "sensor_read" -> handleSensorRead(params)
                "sensor_stream_start" -> handleSensorStreamStart(params)
                "sensor_stream_poll" -> JSONObject().put(
                    "samples",
                    drainQueue(sensorQueues.getOrPut(params.optString("type", "accelerometer")) { ConcurrentLinkedQueue() }),
                )
                "sensor_stream_stop" -> handleSensorStreamStop(params)
                "saf_pick" -> handleSafPick(params)
                "saf_save" -> handleSafSave(params)
                "saf_read_uri" -> handleSafReadUri(params)
                "clipboard_get" -> handleClipboardGet()
                "clipboard_set" -> handleClipboardSet(params)
                "vibrate" -> handleVibrate(params)
                "toast" -> handleToast(params)
                "notify" -> handleNotify(params)
                "battery_status" -> handleBatteryStatus()
                "network_status" -> handleNetworkStatus()
                "tts_speak" -> handleTtsSpeak(params)
                "audio_beep" -> handleAudioBeep(params)
                "audio_play" -> handleAudioPlay(params)
                "device_info" -> handleDeviceInfo()
                else -> throw IllegalArgumentException("Unknown android_bridge method: $method")
            }
            JSONObject().put("ok", true).put("data", data).toString()
        } catch (sec: SecurityException) {
            errorJson("PermissionError", sec.message ?: "Android permission denied for $method")
        } catch (t: Throwable) {
            errorJson("RuntimeError", t.message ?: "Bridge call '$method' failed")
        }
    }

    private fun errorJson(type: String, message: String): String =
        JSONObject()
            .put("ok", false)
            .put("errorType", type)
            .put("error", message)
            .toString()

    // -----------------------------------------------------------------------
    // CameraX
    // -----------------------------------------------------------------------
    private fun handleCameraCapture(params: JSONObject): JSONObject {
        if (!permissions.ensurePermissionsBlocking(arrayOf(Manifest.permission.CAMERA))) {
            throw SecurityException("CAMERA permission denied by user.")
        }
        val lifecycle = permissions.currentLifecycleOwner()
            ?: throw IllegalStateException("Camera capture requires the app to be in the foreground.")
        val lens = params.optString("lens", "back")
        val savePath = params.optString("save_path", "")
        val outFile = if (savePath.isNotBlank()) {
            File(savePath).apply { parentFile?.mkdirs() }
        } else {
            File(context.cacheDir, "captures/capture_${System.currentTimeMillis()}.jpg").apply {
                parentFile?.mkdirs()
            }
        }

        val latch = CountDownLatch(1)
        var capturedError: Throwable? = null

        mainHandler.post {
            val providerFuture = ProcessCameraProvider.getInstance(context)
            providerFuture.addListener({
                try {
                    val provider = providerFuture.get()
                    val selector = if (lens.equals("front", ignoreCase = true)) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    provider.unbindAll()
                    activeCamera = provider.bindToLifecycle(lifecycle, selector, capture)
                    val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
                    capture.takePicture(
                        outputOptions,
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(res: ImageCapture.OutputFileResults) {
                                latch.countDown()
                            }

                            override fun onError(exc: ImageCaptureException) {
                                capturedError = exc
                                latch.countDown()
                            }
                        },
                    )
                } catch (t: Throwable) {
                    capturedError = t
                    latch.countDown()
                }
            }, ContextCompat.getMainExecutor(context))
        }

        if (!latch.await(25, TimeUnit.SECONDS)) {
            throw RuntimeException("Timed out waiting for CameraX photo capture.")
        }
        capturedError?.let { throw it }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(outFile.absolutePath, bounds)
        return JSONObject()
            .put("path", outFile.absolutePath)
            .put("sizeBytes", outFile.length())
            .put("width", bounds.outWidth)
            .put("height", bounds.outHeight)
            .put("lens", lens)
    }

    private fun handleTorch(params: JSONObject): JSONObject {
        if (!permissions.ensurePermissionsBlocking(arrayOf(Manifest.permission.CAMERA))) {
            throw SecurityException("CAMERA permission denied.")
        }
        val enabled = params.optBoolean("enabled", false)
        val latch = CountDownLatch(1)
        var err: Throwable? = null
        mainHandler.post {
            try {
                val cam = activeCamera
                if (cam == null) {
                    val lifecycle = permissions.currentLifecycleOwner()
                        ?: throw IllegalStateException("Foreground Activity required for torch.")
                    val future = ProcessCameraProvider.getInstance(context)
                    future.addListener({
                        try {
                            val provider = future.get()
                            provider.unbindAll()
                            val bound = provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA)
                            activeCamera = bound
                            bound.cameraControl.enableTorch(enabled)
                        } catch (t: Throwable) {
                            err = t
                        } finally {
                            latch.countDown()
                        }
                    }, ContextCompat.getMainExecutor(context))
                } else {
                    cam.cameraControl.enableTorch(enabled)
                    latch.countDown()
                }
            } catch (t: Throwable) {
                err = t
                latch.countDown()
            }
        }
        latch.await(8, TimeUnit.SECONDS)
        err?.let { throw it }
        return JSONObject().put("torch", enabled)
    }

    // -----------------------------------------------------------------------
    // Fused Location
    // -----------------------------------------------------------------------
    @SuppressLint("MissingPermission")
    private fun handleLocationGet(params: JSONObject): JSONObject {
        val perms = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (!permissions.hasAll(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)) &&
            !permissions.ensurePermissionsBlocking(perms)
        ) {
            throw SecurityException("Location permission denied by user.")
        }
        val highAcc = params.optBoolean("high_accuracy", true)
        val timeoutSec = params.optDouble("timeout_sec", 10.0).toLong().coerceIn(3L, 30L)
        val cts = CancellationTokenSource()
        val latch = CountDownLatch(1)
        var location: Location? = null
        var err: Throwable? = null

        val priority = if (highAcc) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY
        fusedLocation.getCurrentLocation(priority, cts.token)
            .addOnSuccessListener { loc ->
                location = loc
                latch.countDown()
            }
            .addOnFailureListener { exc ->
                err = exc
                latch.countDown()
            }

        latch.await(timeoutSec, TimeUnit.SECONDS)
        cts.cancel()
        err?.let { throw it }
        val loc = location ?: throw RuntimeException("Location unavailable (GPS disabled or no fix).")
        return locationToJson(loc)
    }

    @SuppressLint("MissingPermission")
    private fun handleLocationStreamStart(params: JSONObject): JSONObject {
        val perms = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (!permissions.hasAll(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)) &&
            !permissions.ensurePermissionsBlocking(perms)
        ) {
            throw SecurityException("Location permission denied.")
        }
        handleLocationStreamStop()
        val intervalMs = params.optLong("interval_ms", 2000L).coerceAtLeast(500L)
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs).build()
        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { loc ->
                    if (locationQueue.size > 100) locationQueue.poll()
                    locationQueue.offer(locationToJson(loc))
                }
            }
        }
        locationCallback = cb
        mainHandler.post {
            fusedLocation.requestLocationUpdates(req, cb, Looper.getMainLooper())
        }
        return JSONObject().put("streaming", true).put("intervalMs", intervalMs)
    }

    private fun handleLocationStreamStop(): JSONObject {
        locationCallback?.let { cb ->
            mainHandler.post { fusedLocation.removeLocationUpdates(cb) }
        }
        locationCallback = null
        return JSONObject().put("streaming", false)
    }

    private fun locationToJson(loc: Location): JSONObject = JSONObject()
        .put("latitude", loc.latitude)
        .put("longitude", loc.longitude)
        .put("altitude", loc.altitude)
        .put("accuracy", loc.accuracy.toDouble())
        .put("speed", loc.speed.toDouble())
        .put("timestampMs", loc.time)

    // -----------------------------------------------------------------------
    // Hardware Sensors
    // -----------------------------------------------------------------------
    private fun resolveSensor(type: String): Sensor {
        val id = when (type.lowercase(Locale.ROOT)) {
            "accelerometer", "accel" -> Sensor.TYPE_ACCELEROMETER
            "gyroscope", "gyro" -> Sensor.TYPE_GYROSCOPE
            "magnetometer", "mag", "compass" -> Sensor.TYPE_MAGNETIC_FIELD
            else -> throw IllegalArgumentException("Unsupported sensor type: $type")
        }
        return sensorManager.getDefaultSensor(id)
            ?: throw RuntimeException("Sensor '$type' is not present on this device.")
    }

    private fun handleSensorRead(params: JSONObject): JSONObject {
        val type = params.optString("type", "accelerometer")
        val sensor = resolveSensor(type)
        val latch = CountDownLatch(1)
        var values: FloatArray? = null
        var ts = 0L

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                values = event.values.clone()
                ts = event.timestamp
                sensorManager.unregisterListener(this)
                latch.countDown()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, mainHandler)
        latch.await(params.optLong("duration_ms", 800L).coerceIn(200L, 4000L), TimeUnit.MILLISECONDS)
        sensorManager.unregisterListener(listener)

        val arr = values ?: throw RuntimeException("No sensor sample received for '$type'.")
        return JSONObject()
            .put("type", type)
            .put("x", arr.getOrNull(0)?.toDouble() ?: 0.0)
            .put("y", arr.getOrNull(1)?.toDouble() ?: 0.0)
            .put("z", arr.getOrNull(2)?.toDouble() ?: 0.0)
            .put("timestampNs", ts)
    }

    private fun handleSensorStreamStart(params: JSONObject): JSONObject {
        val type = params.optString("type", "accelerometer")
        val sensor = resolveSensor(type)
        handleSensorStreamStop(params)
        val q = sensorQueues.getOrPut(type) { ConcurrentLinkedQueue() }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (q.size > 120) q.poll()
                q.offer(
                    JSONObject()
                        .put("x", event.values.getOrNull(0)?.toDouble() ?: 0.0)
                        .put("y", event.values.getOrNull(1)?.toDouble() ?: 0.0)
                        .put("z", event.values.getOrNull(2)?.toDouble() ?: 0.0)
                        .put("timestampNs", event.timestamp),
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensorListeners[type] = listener
        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI, mainHandler)
        return JSONObject().put("streaming", true).put("type", type)
    }

    private fun handleSensorStreamStop(params: JSONObject): JSONObject {
        val type = params.optString("type", "accelerometer")
        sensorListeners.remove(type)?.let { sensorManager.unregisterListener(it) }
        return JSONObject().put("streaming", false).put("type", type)
    }

    // -----------------------------------------------------------------------
    // SAF File Picker / Saver
    // -----------------------------------------------------------------------
    private fun handleSafPick(params: JSONObject): JSONObject {
        val mime = params.optString("mime_type", "*/*")
        val uri = permissions.pickFileBlocking(mime)
            ?: throw RuntimeException("File picker cancelled or unavailable.")
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        return JSONObject()
            .put("uri", uri.toString())
            .put("preview", text?.take(2048) ?: "")
            .put("length", text?.length ?: 0)
    }

    private fun handleSafSave(params: JSONObject): JSONObject {
        val name = params.optString("name", "output.txt")
        val content = params.optString("content", "")
        val mime = params.optString("mime_type", "text/plain")
        val uri = permissions.createDocumentBlocking(name, mime)
            ?: throw RuntimeException("Save dialog cancelled or unavailable.")
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        } ?: throw RuntimeException("Unable to open SAF output stream.")
        return JSONObject().put("uri", uri.toString()).put("bytes", content.toByteArray(Charsets.UTF_8).size)
    }

    private fun handleSafReadUri(params: JSONObject): JSONObject {
        val uriStr = params.optString("uri", "")
        if (uriStr.isBlank()) throw IllegalArgumentException("URI is required.")
        val uri = Uri.parse(uriStr)
        val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw RuntimeException("Unable to read URI: $uriStr")
        return JSONObject().put("uri", uriStr).put("content", content)
    }

    // -----------------------------------------------------------------------
    // Device Utilities
    // -----------------------------------------------------------------------
    private fun handleClipboardGet(): JSONObject {
        var text = ""
        val latch = CountDownLatch(1)
        mainHandler.post {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            latch.countDown()
        }
        latch.await(3, TimeUnit.SECONDS)
        return JSONObject().put("text", text)
    }

    private fun handleClipboardSet(params: JSONObject): JSONObject {
        val text = params.optString("text", "")
        mainHandler.post {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("PyForge", text))
        }
        return JSONObject().put("copied", true)
    }

    private fun handleVibrate(params: JSONObject): JSONObject {
        val ms = params.optLong("duration_ms", 80L).coerceIn(10L, 2000L)
        val amp = params.optInt("amplitude", VibrationEffect.DEFAULT_AMPLITUDE)
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator.vibrate(VibrationEffect.createOneShot(ms, amp))
        return JSONObject().put("vibratedMs", ms)
    }

    private fun handleToast(params: JSONObject): JSONObject {
        val msg = params.optString("message", "")
        val dur = if (params.optBoolean("long", false)) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
        mainHandler.post { Toast.makeText(context, msg, dur).show() }
        return JSONObject().put("shown", true)
    }

    private fun handleNotify(params: JSONObject): JSONObject {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!permissions.ensurePermissionsBlocking(arrayOf(Manifest.permission.POST_NOTIFICATIONS))) {
                throw SecurityException("POST_NOTIFICATIONS permission denied.")
            }
        }
        val title = params.optString("title", "PyForge")
        val body = params.optString("body", "")
        val id = params.optInt("id", 2001)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = NotificationCompat.Builder(context, BRIDGE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        nm.notify(id, n)
        return JSONObject().put("notificationId", id)
    }

    private fun handleBatteryStatus(): JSONObject {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100.0 / scale) else -1.0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        return JSONObject()
            .put("percent", pct)
            .put("charging", charging)
            .put("temperatureC", tempTenths / 10.0)
    }

    private fun handleNetworkStatus(): JSONObject {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork
        val caps = active?.let { cm.getNetworkCapabilities(it) }
        val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val type = when {
            caps == null -> "none"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "other"
        }
        return JSONObject().put("connected", connected).put("transport", type)
    }

    private fun handleTtsSpeak(params: JSONObject): JSONObject {
        val text = params.optString("text", "")
        val rate = params.optDouble("rate", 1.0).toFloat()
        val pitch = params.optDouble("pitch", 1.0).toFloat()
        mainHandler.post {
            val engine = tts
            if (engine != null) {
                engine.setSpeechRate(rate)
                engine.setPitch(pitch)
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pyforge_tts")
            } else {
                tts = TextToSpeech(context.applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        tts?.setSpeechRate(rate)
                        tts?.setPitch(pitch)
                        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pyforge_tts")
                    }
                }
            }
        }
        return JSONObject().put("queued", true).put("text", text)
    }

    private fun handleAudioBeep(params: JSONObject): JSONObject {
        val ms = params.optInt("duration_ms", 250).coerceIn(40, 2000)
        ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_BEEP, ms)
        return JSONObject().put("playedMs", ms)
    }

    private fun handleAudioPlay(params: JSONObject): JSONObject {
        val path = params.optString("path", "")
        val file = File(path)
        if (!file.isFile) throw RuntimeException("Audio file not found: $path")
        mediaPlayer?.release()
        mediaPlayer = MediaPlayer().apply {
            setDataSource(file.absolutePath)
            prepare()
            start()
        }
        return JSONObject().put("playing", true).put("path", path)
    }

    private fun handleDeviceInfo(): JSONObject = JSONObject()
        .put("manufacturer", Build.MANUFACTURER)
        .put("model", Build.MODEL)
        .put("androidVersion", Build.VERSION.RELEASE)
        .put("sdkInt", Build.VERSION.SDK_INT)
        .put("abis", JSONArray(Build.SUPPORTED_ABIS.toList()))

    private fun drainQueue(q: ConcurrentLinkedQueue<JSONObject>): JSONArray {
        val arr = JSONArray()
        while (true) {
            val item = q.poll() ?: break
            arr.put(item)
        }
        return arr
    }

    private fun ensureNotificationChannel() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(BRIDGE_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    BRIDGE_CHANNEL_ID,
                    "Python Bridge Notifications",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }
    }

    companion object {
        const val BRIDGE_CHANNEL_ID = "pyforge_bridge_notifications"
    }
}
