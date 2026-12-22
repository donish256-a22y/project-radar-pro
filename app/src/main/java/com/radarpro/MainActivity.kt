package com.radarpro

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebSettings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : ComponentActivity(), LocationListener, TextToSpeech.OnInitListener {
    private lateinit var locationManager: LocationManager
    private lateinit var mapView: WebView
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var mapReady = false
    private var gpsStarted = false
    private var uzbekTtsReady = false
    private var lastCameraQuery = 0L
    private var latestLocation: Location? = null

    private val permissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) startGPS()
        if (grants[Manifest.permission.RECORD_AUDIO] == true) startListening()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(7, 17, 31)
        window.navigationBarColor = android.graphics.Color.rgb(7, 17, 31)
        tts = TextToSpeech(this, this)
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { js("window.voiceStatus('Эшитяпман…')") }
                override fun onBeginningOfSpeech() { js("window.voiceStatus('Гапиринг…')") }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { js("window.voiceStatus('Жавоб тайёрланмоқда…')") }
                override fun onError(error: Int) {
                    js("window.voiceStatus('Овозни таниш хатоси: $error')")
                }
                override fun onResults(results: Bundle?) {
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (phrase.isNotBlank()) answerLocally(phrase)
                    else js("window.voiceStatus('Овоз тушунарсиз бўлди')")
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        mapView = WebView(this).apply {
            setBackgroundColor(android.graphics.Color.rgb(7, 17, 31))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.loadsImagesAutomatically = true
            settings.blockNetworkImage = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onReceivedError(view: WebView?, request: android.webkit.WebResourceRequest?, error: android.webkit.WebResourceError?) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) js("window.voiceStatus('Харита саҳифасини очишда интернет хатоси')")
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    mapReady = true
                    if (hasLocationPermission()) {
                        startGPS()
                        try { locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { onLocationChanged(it) } } catch (_: Exception) {}
                    }
                }
            }
            addJavascriptInterface(MapBridge(), "RadarBridge")
            loadUrl("file:///android_asset/map.html")
        }
        setContentView(mapView)
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        val needed = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.RECORD_AUDIO)
        if (!hasLocationPermission()) permissionRequest.launch(needed.toTypedArray())
    }

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun startGPS() {
        if (!hasLocationPermission() || gpsStarted || !::locationManager.isInitialized) return
        try {
            val provider = if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER))
                LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
            locationManager.requestLocationUpdates(provider, 1000L, 2f, this)
            gpsStarted = true
            locationManager.getLastKnownLocation(provider)?.let { onLocationChanged(it) }
        } catch (_: Exception) {
            js("window.voiceStatus('GPS ишламади. Телефон жойлашувини текширинг')")
        }
    }

    override fun onLocationChanged(location: Location) {
        latestLocation = location
        val lat = location.latitude
        val lon = location.longitude
        val speed = (location.speed * 3.6f).coerceAtLeast(0f)
        val bearing = if (location.hasBearing()) location.bearing else 0f
        val accuracy = location.accuracy
        runOnUiThread {
            if (mapReady) {
                mapView.evaluateJavascript("window.updateCar($lat,$lon,$speed,$bearing,$accuracy)", null)
                if (System.currentTimeMillis() - lastCameraQuery > 300000L) {
                    lastCameraQuery = System.currentTimeMillis()
                    fetchCameras(lat, lon)
                }
            }
        }
    }

    private fun fetchCameras(lat: Double, lon: Double) {
        thread {
            try {
                val query = "[out:json][timeout:25];(nwr(around:20000,$lat,$lon)[\"highway\"=\"speed_camera\"];nwr(around:20000,$lat,$lon)[\"enforcement\"=\"maxspeed\"];);out center;"
                val encoded = URLEncoder.encode(query, "UTF-8")
                val conn = URL("https://overpass-api.de/api/interpreter?data=$encoded").openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.setRequestProperty("User-Agent", "RADAR-PRO-Android/1.0")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val source = JSONObject(body).optJSONArray("elements") ?: JSONArray()
                val cameras = JSONArray()
                for (i in 0 until source.length()) {
                    val item = source.getJSONObject(i)
                    val center = item.optJSONObject("center")
                    val cameraLat = if (item.has("lat")) item.optDouble("lat") else center?.optDouble("lat") ?: continue
                    val cameraLon = if (item.has("lon")) item.optDouble("lon") else center?.optDouble("lon") ?: continue
                    if (cameraLat == 0.0 || cameraLon == 0.0) continue
                    cameras.put(JSONObject().put("id", item.optString("type") + item.optLong("id"))
                        .put("lat", cameraLat).put("lon", cameraLon))
                }
                runOnUiThread {
                    if (mapReady) mapView.evaluateJavascript("window.setCameras($cameras)", null)
                }
            } catch (_: Exception) {
                runOnUiThread { js("window.cameraStatus('Камералар базасига уланиб бўлмади')") }
            }
        }
    }

    private fun startListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissionRequest.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }
        val speech = recognizer ?: run {
            js("window.voiceStatus('Телефонда овозни таниш хизмати мавжуд эмас')")
            return
        }
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uz-UZ")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "uz-UZ")
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            }
            speech.startListening(intent)
        } catch (_: Exception) {
            js("window.voiceStatus('Микрофонни ишга тушириб бўлмади')")
        }
    }

    private fun answerLocally(question: String) {
        js("window.showHeard(" + JSONObject.quote(question) + ")")
        val q = question.lowercase(Locale("uz", "UZ"))
        val answer = when {
            q.contains("салом") || q.contains("ассалом") -> "Ва алайкум ассалом! Йўлда ёрдам беришга тайёрман."
            q.contains("тезлик") -> "Ҳозирги тезлигингиз хаританинг юқори қисмида кўрсатилган."
            q.contains("радар") || q.contains("камера") -> "Мен OpenStreetMap базасида белгиланган назорат камераларини қидиряпман. База тўлиқ бўлмаслиги мумкин."
            q.contains("қаер") || q.contains("жойлаш") -> "Жойлашувингиз GPS рухсати ва сигналга қараб харитада кўрсатилади."
            q.contains("ёрдам") -> "Машинангизнинг жойлашуви, тезлиги ва базага киритилган камералар бўйича ёрдам бера оламан."
            else -> "Саволингизни эшитдим, лекин ҳозир менда онлайн сунъий интеллект хизмати уланмаган. Ҳозирча радар ва йўл маълумотлари бўйича қисқа буйруқларни тушунаман."
        }
        js("window.showReply(" + JSONObject.quote(answer) + ")")
        speakUzbek(answer)
    }

    private fun speakUzbek(text: String) {
        if (uzbekTtsReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "radar-uz")
        else js("window.voiceStatus('Ўзбекча овоз телефонда ўрнатилмаган. TTS созламасидан ўзбек овозини ўрнатинг.')")
    }

    private fun js(script: String) {
        runOnUiThread { if (::mapView.isInitialized && mapReady) mapView.evaluateJavascript(script, null) }
    }

    inner class MapBridge {
        @JavascriptInterface fun listen() { runOnUiThread { startListening() } }
        @JavascriptInterface fun speak(text: String) { runOnUiThread { speakUzbek(text) } }
        @JavascriptInterface fun reloadCameras() {
            if (hasLocationPermission()) {
                try { (latestLocation ?: locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER))?.let { fetchCameras(it.latitude, it.longitude) } }
                catch (_: Exception) { js("window.cameraStatus('GPS жойлашуви ҳали аниқланмади')") }
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("uz", "UZ"))
            uzbekTtsReady = result != null && result >= TextToSpeech.LANG_AVAILABLE
            if (!uzbekTtsReady) js("window.voiceStatus('Ўзбекча TTS овози мавжуд эмас')")
        }
    }

    override fun onProviderDisabled(provider: String) {}
    override fun onProviderEnabled(provider: String) {}
    @Deprecated("Deprecated in Android")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    override fun onResume() {
        super.onResume()
        if (::locationManager.isInitialized && hasLocationPermission()) startGPS()
    }
    override fun onPause() {
        if (::locationManager.isInitialized) { locationManager.removeUpdates(this); gpsStarted = false }
        recognizer?.cancel()
        super.onPause()
    }
    override fun onDestroy() {
        if (::mapView.isInitialized) mapView.destroy()
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
