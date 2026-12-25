package dev.pyforge.ide.core.bridge

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

interface BridgeActivityHost {
    fun requestPermissionsAsync(permissions: Array<String>, callback: (Map<String, Boolean>) -> Unit)
    fun openSafPickerAsync(mimeType: String, callback: (Uri?) -> Unit)
    fun createSafDocumentAsync(suggestedName: String, mimeType: String, callback: (Uri?) -> Unit)
    fun lifecycleOwner(): LifecycleOwner
}

/**
 * Coordinates just-in-time runtime permissions and SAF dialogs requested from
 * background Python threads through MainActivity.
 */
class PermissionCoordinator(private val context: Context) {
    @Volatile
    private var hostRef: WeakReference<BridgeActivityHost>? = null

    fun attachActivityHost(host: BridgeActivityHost) {
        hostRef = WeakReference(host)
    }

    fun detachActivityHost(host: BridgeActivityHost) {
        if (hostRef?.get() === host) hostRef = null
    }

    fun currentLifecycleOwner(): LifecycleOwner? = hostRef?.get()?.lifecycleOwner()

    fun hasAll(permissions: Array<String>): Boolean = permissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    fun ensurePermissionsBlocking(permissions: Array<String>, timeoutSec: Long = 60): Boolean {
        if (hasAll(permissions)) return true
        val host = hostRef?.get() ?: return false
        val latch = CountDownLatch(1)
        var granted = false
        host.requestPermissionsAsync(permissions) { map ->
            granted = permissions.all { map[it] == true } || hasAll(permissions)
            latch.countDown()
        }
        latch.await(timeoutSec, TimeUnit.SECONDS)
        return granted
    }

    fun pickFileBlocking(mimeType: String, timeoutSec: Long = 120): Uri? {
        val host = hostRef?.get() ?: return null
        val latch = CountDownLatch(1)
        var result: Uri? = null
        host.openSafPickerAsync(mimeType) { uri ->
            result = uri
            latch.countDown()
        }
        latch.await(timeoutSec, TimeUnit.SECONDS)
        return result
    }

    fun createDocumentBlocking(name: String, mimeType: String, timeoutSec: Long = 120): Uri? {
        val host = hostRef?.get() ?: return null
        val latch = CountDownLatch(1)
        var result: Uri? = null
        host.createSafDocumentAsync(name, mimeType) { uri ->
            result = uri
            latch.countDown()
        }
        latch.await(timeoutSec, TimeUnit.SECONDS)
        return result
    }
}
