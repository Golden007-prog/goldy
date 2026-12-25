package `in`.goldenskaraoke.sankalp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import `in`.goldenskaraoke.sankalp.platform.AndroidBridgeHolder
import `in`.goldenskaraoke.sankalp.platform.AndroidNativeHost
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.ui.GoldenSankalpApp
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

class MainActivity : ComponentActivity(), AndroidNativeHost {

    private var pendingCameraCallback: ((String?) -> Unit)? = null
    private lateinit var bridge: PlatformBridge

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions handled gracefully inside bridge */ }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        val cb = pendingCameraCallback
        pendingCameraCallback = null
        if (bitmap == null) {
            cb?.invoke(null)
            return@registerForActivityResult
        }
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 78, stream)
        val b64 = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        cb?.invoke("data:image/jpeg;base64,$b64")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        bridge = PlatformBridge()
        AndroidBridgeHolder.host = this
        intent?.dataString?.let { AndroidBridgeHolder.onOAuthDeepLink?.invoke(it) }

        setContent {
            GoldenSankalpApp(
                bridge = bridge,
                onRequestNativeGoogleSignIn = { callback -> launchGoogleCredentialManager(callback) }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let { AndroidBridgeHolder.onOAuthDeepLink?.invoke(it) }
    }

    private fun launchGoogleCredentialManager(callback: (String?) -> Unit) {
        val webClientId = BuildConfig.GCP_WEB_CLIENT_ID
        if (webClientId.isBlank()) {
            callback(null) // Falls back gracefully to OAuth PKCE browser bounce
            return
        }
        lifecycleScope.launch {
            runCatching {
                val cm = CredentialManager.create(this@MainActivity)
                val opt = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(webClientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val req = GetCredentialRequest.Builder().addCredentialOption(opt).build()
                val result = cm.getCredential(this@MainActivity, req)
                val idToken = GoogleIdTokenCredential.createFrom(result.credential.data).idToken
                callback(idToken)
            }.onFailure {
                callback(null)
            }
        }
    }

    override fun getContext(): Context = this
    override fun isOverlayServiceRunning(): Boolean = SkydiveOverlayService.isRunning
    override fun isAccessibilityConnected(): Boolean = SankalpAccessibilityService.instance != null
    override fun getAccessibilityScreenSummary(): String =
        SankalpAccessibilityService.instance?.dumpActiveScreenSummary().orEmpty()

    override fun toggleOverlayService(active: Boolean, locale: String): Boolean {
        val intent = Intent(this, SkydiveOverlayService::class.java)
        return if (active) {
            intent.putExtra(SkydiveOverlayService.EXTRA_LOCALE, locale)
            ContextCompat.startForegroundService(this, intent)
            true
        } else {
            stopService(intent)
            false
        }
    }

    override fun updateOverlayNotification(summary: String, closedRings: Int) {
        SkydiveOverlayService.instance?.updateNotificationText(summary, closedRings)
    }

    override fun pushInkToOverlay(jsonOps: String) {
        SkydiveOverlayService.instance?.updateInkFromJson(jsonOps)
    }

    override fun requestMicAndCameraPermissions() {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        permissionsLauncher.launch(perms.toTypedArray())
    }

    override fun launchCameraCapture(onResult: (String?) -> Unit) {
        pendingCameraCallback = onResult
        runCatching { cameraLauncher.launch(null) }.onFailure {
            pendingCameraCallback = null
            onResult(null)
        }
    }

    override fun onDestroy() {
        if (AndroidBridgeHolder.host === this) AndroidBridgeHolder.host = null
        super.onDestroy()
    }
}
