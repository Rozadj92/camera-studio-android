package hu.camerastudio.phone

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.net.http.SslError
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var tvStatus: TextView
    private lateinit var tvOverlayTitle: TextView
    private lateinit var tvOverlaySubtitle: TextView
    private lateinit var connectingOverlay: LinearLayout
    private lateinit var topStatusBar: LinearLayout

    private var hudVisible = true
    private var reconnectJob: Job? = null
    private var currentHost: String = AppConfig.DEFAULT_SERVER_HOST
    private var currentPort: Int = AppConfig.DEFAULT_SERVER_PORT

    private val prefs by lazy { getSharedPreferences("camera_studio_prefs", MODE_PRIVATE) }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val camOk = grants[Manifest.permission.CAMERA] == true
        if (camOk && AppConfig.AUTO_CONNECT) {
            startAutoConnect()
        } else if (!camOk) {
            showConnectingState(
                "Kamera engedély szükséges",
                "Engedélyezd a kamerát a teljes képernyős közvetítéshez."
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        if (AppConfig.KEEP_SCREEN_ON) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        applyFullscreenImmersive()

        currentHost = prefs.getString("server_host", AppConfig.DEFAULT_SERVER_HOST)
            ?: AppConfig.DEFAULT_SERVER_HOST
        currentPort = prefs.getInt("server_port", AppConfig.DEFAULT_SERVER_PORT)

        webView = findViewById(R.id.cameraWebView)
        tvStatus = findViewById(R.id.tvConnectionStatus)
        tvOverlayTitle = findViewById(R.id.tvOverlayTitle)
        tvOverlaySubtitle = findViewById(R.id.tvOverlaySubtitle)
        connectingOverlay = findViewById(R.id.connectingOverlay)
        topStatusBar = findViewById(R.id.topStatusBar)

        configureWebView()
        bindControls()
        ensurePermissionsAndStart()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && AppConfig.FULLSCREEN_IMMERSIVE) {
            applyFullscreenImmersive()
        }
    }

    private fun applyFullscreenImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (AppConfig.FULLSCREEN_IMMERSIVE) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun bindControls() {
        findViewById<MaterialButton>(R.id.btnRetryNow).setOnClickListener {
            startAutoConnect()
        }
        findViewById<MaterialButton>(R.id.btnEditServer).setOnClickListener {
            showServerConfigDialog()
        }
        findViewById<MaterialButton>(R.id.btnServerSettings).setOnClickListener {
            showServerConfigDialog()
        }
        findViewById<MaterialButton>(R.id.btnToggleOverlay).setOnClickListener {
            hudVisible = !hudVisible
            webView.evaluateJavascript("window.__setCameraStudioHudVisible && window.__setCameraStudioHudVisible($hudVisible);", null)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            useWideViewPort = true
            loadWithOverviewMode = true
        }

        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun onCameraStarted() {
                runOnUiThread {
                    connectingOverlay.visibility = View.GONE
                    tvStatus.text = "Csatlakozva · $currentHost:$currentPort"
                }
            }
        }, "AndroidBridge")

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    request.grant(request.resources)
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                val js = FullscreenBridgeScript.buildInjectionJs(
                    autoStartCamera = AppConfig.AUTO_START_CAMERA,
                    whiteButtons = AppConfig.WHITE_BUTTON_TEXT
                )
                view.evaluateJavascript(js, null)
                connectingOverlay.visibility = View.GONE
                tvStatus.text = "Kamera aktív · $currentHost:$currentPort"
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    scheduleReconnect("A szerver nem érhető el ($currentHost:$currentPort)")
                }
            }

            @SuppressLint("WebViewClientOnReceivedSslError")
            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError
            ) {
                val host = android.net.Uri.parse(error.url).host ?: ""
                if (AppConfig.TRUST_SELF_SIGNED_LAN && AppConfig.isPrivateLanHost(host)) {
                    handler.proceed()
                } else {
                    handler.cancel()
                }
            }
        }
    }

    private fun ensurePermissionsAndStart() {
        val needed = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            if (AppConfig.AUTO_CONNECT) {
                startAutoConnect()
            }
        } else {
            permissionLauncher.launch(needed)
        }
    }

    private fun startAutoConnect() {
        reconnectJob?.cancel()
        showConnectingState(
            "Automatikus csatlakozás...",
            "Camera Studio keresése: $currentHost:$currentPort"
        )

        lifecycleScope.launch {
            val resolvedHost = LanServerDiscovery.discoverOnLocalSubnet(
                context = applicationContext,
                port = currentPort,
                preferredHost = currentHost
            )
            if (resolvedHost != null) {
                currentHost = resolvedHost
                prefs.edit()
                    .putString("server_host", currentHost)
                    .putInt("server_port", currentPort)
                    .apply()
                val targetUrl = AppConfig.buildPhoneUrl(currentHost, currentPort)
                tvStatus.text = "Betöltés · $currentHost:$currentPort"
                webView.loadUrl(targetUrl)
            } else {
                scheduleReconnect("Nem található Camera Studio szerver a helyi Wi-Fi hálózaton.")
            }
        }
    }

    private fun scheduleReconnect(reason: String) {
        showConnectingState(reason, "Újrapróbálás ${AppConfig.RECONNECT_INTERVAL_MS / 1000} mp múlva...")
        reconnectJob?.cancel()
        reconnectJob = lifecycleScope.launch {
            delay(AppConfig.RECONNECT_INTERVAL_MS)
            startAutoConnect()
        }
    }

    private fun showConnectingState(title: String, subtitle: String) {
        runOnUiThread {
            connectingOverlay.visibility = View.VISIBLE
            tvOverlayTitle.text = title
            tvOverlaySubtitle.text = subtitle
            tvStatus.text = title
        }
    }

    private fun showServerConfigDialog() {
        val input = EditText(this).apply {
            setText("$currentHost:$currentPort")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0x88FFFFFF.toInt())
            hint = "pl. 192.168.1.66:3443"
            setPadding(48, 32, 48, 32)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Camera Studio Szerver")
            .setMessage("Add meg a PC helyi Wi-Fi IP-címét és portját:")
            .setView(input)
            .setPositiveButton("Mentés és csatlakozás") { _, _ ->
                val raw = input.text.toString().trim()
                val hostPart = raw.removePrefix("https://").removePrefix("http://").substringBefore(":").substringBefore("/")
                val portPart = raw.substringAfter(":", "").substringBefore("/").toIntOrNull()
                if (hostPart.isNotBlank()) {
                    currentHost = hostPart
                    if (portPart != null && portPart in 1..65535) {
                        currentPort = portPart
                    }
                    prefs.edit()
                        .putString("server_host", currentHost)
                        .putInt("server_port", currentPort)
                        .apply()
                    startAutoConnect()
                }
            }
            .setNeutralButton("LAN keresés") { _, _ ->
                currentHost = ""
                startAutoConnect()
            }
            .setNegativeButton("Mégse", null)
            .create()

        dialog.show()
        dialog.window?.decorView?.setBackgroundColor(0xFF11141A.toInt())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(0xFFFFFFFF.toInt())
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(0xFFFFFFFF.toInt())
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(0xFFFFFFFF.toInt())
    }

    override fun onDestroy() {
        reconnectJob?.cancel()
        webView.destroy()
        super.onDestroy()
    }
}
