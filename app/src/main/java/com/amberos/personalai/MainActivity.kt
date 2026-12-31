package com.amberos.personalai

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    @Volatile
    private var torchEnabled: Boolean = false
    private var cameraIdWithFlash: String? = null
    private var cameraManager: CameraManager? = null

    private var lastInsetTopDp = 0f
    private var lastInsetBottomDp = 0f
    private var lastInsetLeftDp = 0f
    private var lastInsetRightDp = 0f

    private val audioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* handled cleanly */ }

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            filePathCallback?.onReceiveValue(uris)
            filePathCallback = null
        }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == cameraIdWithFlash) {
                torchEnabled = enabled
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Pure OLED edge-to-edge system bars & punch-hole cutout handling (Galaxy S26 FE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        initFlashlightManager()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                allowFileAccess = true
                allowContentAccess = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                setGeolocationEnabled(true)
            }

            addJavascriptInterface(AmberNativeBridge(this@MainActivity), "AmberNative")

            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    pushInsetsToWeb()
                    handleWidgetIntent(intent)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase() ?: return false
                    return if (scheme in setOf("tel", "sms", "mailto", "geo", "spotify")) {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, uri))
                        } catch (_: Exception) {}
                        true
                    } else if (scheme in setOf("http", "https") && !uri.toString().startsWith("file://")) {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, uri))
                        } catch (_: Exception) {}
                        true
                    } else {
                        false
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    request?.grant(request.resources)
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: GeolocationPermissions.Callback?
                ) {
                    callback?.invoke(origin, true, false)
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    this@MainActivity.filePathCallback?.onReceiveValue(null)
                    this@MainActivity.filePathCallback = filePathCallback
                    val intent = fileChooserParams?.createIntent() ?: return false
                    return try {
                        fileChooserLauncher.launch(intent)
                        true
                    } catch (_: Exception) {
                        this@MainActivity.filePathCallback = null
                        false
                    }
                }
            }

            loadUrl("file:///android_asset/index.html")
        }

        setContentView(webView)

        ViewCompat.setOnApplyWindowInsetsListener(webView) { _, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val density = resources.displayMetrics.density.coerceAtLeast(1f)
            lastInsetTopDp = insets.top / density
            lastInsetBottomDp = insets.bottom / density
            lastInsetLeftDp = insets.left / density
            lastInsetRightDp = insets.right / density
            pushInsetsToWeb()
            windowInsets
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetIntent(intent)
    }

    private fun handleWidgetIntent(intent: Intent?) {
        if (intent == null) return
        val targetTab = intent.getStringExtra(EXTRA_TAB)
        val triggerVoice = intent.getBooleanExtra(EXTRA_VOICE, false)
        if (!targetTab.isNullOrBlank()) {
            val safeTab = targetTab.replace(Regex("[^a-z]"), "")
            webView.post {
                webView.evaluateJavascript("window.amberSwitchTab && window.amberSwitchTab('$safeTab');", null)
            }
            intent.removeExtra(EXTRA_TAB)
        }
        if (triggerVoice) {
            webView.postDelayed({
                webView.evaluateJavascript("window.amberTriggerVoice && window.amberTriggerVoice();", null)
            }, 350L)
            intent.removeExtra(EXTRA_VOICE)
        }
    }

    private fun pushInsetsToWeb() {
        val js = "window.applyAmberInsets && window.applyAmberInsets(" +
            "$lastInsetTopDp,$lastInsetBottomDp,$lastInsetLeftDp,$lastInsetRightDp);"
        webView.post {
            try {
                webView.evaluateJavascript(js, null)
            } catch (_: Exception) {}
        }
    }

    private fun initFlashlightManager() {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            cameraManager = cm
            cameraIdWithFlash = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facingBack = chars.get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
                hasFlash && facingBack
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            cm.registerTorchCallback(torchCallback, null)
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        try {
            cameraManager?.unregisterTorchCallback(torchCallback)
        } catch (_: Exception) {}
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TAB = "extra_tab"
        const val EXTRA_VOICE = "extra_voice"
    }

    inner class AmberNativeBridge(private val context: Context) {

        @JavascriptInterface
        fun isNative(): Boolean = true

        @JavascriptInterface
        fun getAppVersion(): String = "5.0.0"

        @JavascriptInterface
        fun getInsetsJson(): String {
            return JSONObject().apply {
                put("top", lastInsetTopDp)
                put("bottom", lastInsetBottomDp)
                put("left", lastInsetLeftDp)
                put("right", lastInsetRightDp)
            }.toString()
        }

        @JavascriptInterface
        fun isFlashlightOn(): Boolean = torchEnabled

        @JavascriptInterface
        fun toggleFlashlight(): Boolean {
            return try {
                val cm = cameraManager ?: (context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager)
                    ?: return false
                val camId = cameraIdWithFlash ?: cm.cameraIdList.firstOrNull { id ->
                    cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                } ?: return false
                val next = !torchEnabled
                cm.setTorchMode(camId, next)
                torchEnabled = next
                next
            } catch (_: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun getVolume(stream: String): Int {
            return try {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return -1
                val sType = when (stream.lowercase()) {
                    "ring" -> AudioManager.STREAM_RING
                    "alarm" -> AudioManager.STREAM_ALARM
                    else -> AudioManager.STREAM_MUSIC
                }
                val max = am.getStreamMaxVolume(sType).coerceAtLeast(1)
                val cur = am.getStreamVolume(sType)
                ((cur.toFloat() / max.toFloat()) * 100f).toInt().coerceIn(0, 100)
            } catch (_: Exception) {
                -1
            }
        }

        @JavascriptInterface
        fun setVolume(stream: String, percent: Int): Boolean {
            return try {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
                val sType = when (stream.lowercase()) {
                    "ring" -> AudioManager.STREAM_RING
                    "alarm" -> AudioManager.STREAM_ALARM
                    else -> AudioManager.STREAM_MUSIC
                }
                val max = am.getStreamMaxVolume(sType).coerceAtLeast(1)
                val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt().coerceIn(0, max)
                am.setStreamVolume(sType, target, 0)
                true
            } catch (_: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun openSettings(target: String): Boolean {
            return try {
                val intent = when (target.lowercase()) {
                    "wifi" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                    } else {
                        Intent(Settings.ACTION_WIFI_SETTINGS)
                    }
                    "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                    "sound" -> Intent(Settings.ACTION_SOUND_SETTINGS)
                    "display" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
                    "battery" -> Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
                    "dnd" -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    "app_info" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    else -> Intent(Settings.ACTION_SETTINGS)
                }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                try {
                    val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(fallback)
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }

        @JavascriptInterface
        fun launchApp(aliasOrPackage: String): Boolean {
            return try {
                val pm = context.packageManager
                val lower = aliasOrPackage.lowercase().trim()
                val intent: Intent? = when (lower) {
                    "smartthings" -> pm.getLaunchIntentForPackage("com.samsung.android.oneconnect")
                    "alexa" -> pm.getLaunchIntentForPackage("com.amazon.dee.app")
                    "spotify" -> pm.getLaunchIntentForPackage("com.spotify.music")
                        ?: Intent(Intent.ACTION_VIEW, Uri.parse("spotify:"))
                    "ytmusic" -> pm.getLaunchIntentForPackage("com.google.android.apps.youtube.music")
                    "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                    "dialer" -> Intent(Intent.ACTION_DIAL)
                    "messages" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)
                    else -> pm.getLaunchIntentForPackage(aliasOrPackage.trim())
                }
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    true
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun getInstalledApps(): String {
            return try {
                val pm = context.packageManager
                val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolved = pm.queryIntentActivities(mainIntent, 0)
                val seen = HashSet<String>()
                val list = mutableListOf<Pair<String, String>>()
                for (info in resolved) {
                    val pkg = info.activityInfo?.packageName ?: continue
                    if (pkg == context.packageName || !seen.add(pkg)) continue
                    val label = info.loadLabel(pm)?.toString() ?: pkg
                    list.add(label to pkg)
                }
                list.sortBy { it.first.lowercase() }
                val arr = JSONArray()
                for ((label, pkg) in list) {
                    arr.put(JSONObject().apply {
                        put("name", label)
                        put("packageName", pkg)
                    })
                }
                arr.toString()
            } catch (_: Exception) {
                "[]"
            }
        }

        @JavascriptInterface
        fun getBatteryInfo(): String {
            return try {
                val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                JSONObject().apply {
                    put("level", pct)
                    put("charging", charging)
                    put("status", if (charging) "charging" else "discharging")
                }.toString()
            } catch (_: Exception) {
                "{}"
            }
        }

        @JavascriptInterface
        fun getNetworkStatus(): String {
            return try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return JSONObject().put("connected", false).put("type", "Offline").toString()
                val active = cm.activeNetwork
                val caps = cm.getNetworkCapabilities(active)
                val (connected, type) = when {
                    caps == null -> false to "Offline"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> true to "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> true to "Cellular"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> true to "Ethernet"
                    else -> true to "Online"
                }
                JSONObject().apply {
                    put("connected", connected)
                    put("type", type)
                }.toString()
            } catch (_: Exception) {
                JSONObject().put("connected", false).put("type", "Offline").toString()
            }
        }

        @JavascriptInterface
        fun haptic(durationMs: Long): Boolean {
            return try {
                val dur = durationMs.coerceIn(5L, 400L)
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                vibrator?.vibrate(VibrationEffect.createOneShot(dur, VibrationEffect.DEFAULT_AMPLITUDE))
                true
            } catch (_: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun openUrl(url: String): Boolean {
            return try {
                val uri = Uri.parse(url)
                val scheme = uri.scheme?.lowercase() ?: return false
                if (scheme !in setOf("https", "http", "tel", "sms", "mailto", "geo", "spotify")) return false
                val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
