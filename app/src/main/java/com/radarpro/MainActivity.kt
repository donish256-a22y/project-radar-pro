package com.radarpro

import android.webkit.JavascriptInterface
import android.speech.tts.TextToSpeech
import java.util.Locale

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Bundle
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private lateinit var assetLoader: WebViewAssetLoader
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { loadApp() }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(7, 17, 31)
        window.navigationBarColor = android.graphics.Color.rgb(7, 17, 31)

        assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = textToSpeech
                val uz = engine?.setLanguage(Locale("uz", "UZ"))
                val selectedLocale = if (uz == TextToSpeech.LANG_MISSING_DATA || uz == TextToSpeech.LANG_NOT_SUPPORTED) {
                    val ru = engine?.setLanguage(Locale("ru", "RU"))
                    Locale("ru", "RU")
                } else Locale("uz", "UZ")
                val femaleVoice = engine?.voices?.filter { it.locale.language == selectedLocale.language }
                    ?.firstOrNull { voice ->
                        val n = voice.name.lowercase(Locale.ROOT)
                        n.contains("female") || n.contains("woman") || n.contains("zira") || n.contains("elena") || n.contains("irina")
                    }
                if (femaleVoice != null) engine?.voice = femaleVoice
                engine?.setSpeechRate(0.94f)
                engine?.setPitch(1.08f)
                ttsReady = true
                pendingSpeech?.let { speakNative(it); pendingSpeech = null }
            }
        }

        webView = WebView(this)
        webView.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
        webView.setBackgroundColor(android.graphics.Color.rgb(7, 17, 31))
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            setGeolocationEnabled(true)
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        webView.webViewClient = object : WebViewClientCompat() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: android.webkit.WebResourceRequest
            ): android.webkit.WebResourceResponse? {
                return assetLoader.shouldInterceptRequest(request.url)
            }
        }
        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun speak(message: String?) {
                runOnUiThread { if (!message.isNullOrBlank()) speakNative(message) }
            }
        }, "RadarVoice")
        webView.webChromeClient = object : WebChromeClient() {
            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback
            ) {
                val fine = ContextCompat.checkSelfPermission(
                    this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val coarse = ContextCompat.checkSelfPermission(
                    this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                callback.invoke(origin, fine || coarse, false)
            }
        }
        setContentView(webView)

        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine != PackageManager.PERMISSION_GRANTED && coarse != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ))
        } else loadApp()
    }

    private fun speakNative(message: String) {
        val engine = textToSpeech
        if (!ttsReady || engine == null) {
            pendingSpeech = message
            return
        }
        engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, "radar-pro-alert")
    }

    private fun loadApp() {
        if (::webView.isInitialized) {
            webView.loadUrl("https://appassets.androidplatform.net/assets/index.html")
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack()
        else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        super.onDestroy()
    }
}