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
    private var cacheLoadedForLocation = false
    private var latestLocation: Location? = null
    private val prefs by lazy { getSharedPreferences("radar_pro_settings", MODE_PRIVATE) }
    @Volatile private var aiBusy = false
    private val aiHistory = mutableListOf<Pair<String, String>>()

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
                    if (phrase.isNotBlank()) askOnlineAI(phrase)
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
            settings.mediaPlaybackRequiresUserGesture = false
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
                if (!cacheLoadedForLocation) { cacheLoadedForLocation = true; loadCachedCameras(lat, lon) }
                mapView.evaluateJavascript("window.updateCar($lat,$lon,$speed,$bearing,$accuracy)", null)
                if (System.currentTimeMillis() - lastCameraQuery > 300000L) {
                    lastCameraQuery = System.currentTimeMillis()
                    fetchCameras(lat, lon)
                }
            }
        }
    }

    private fun loadCachedCameras(lat: Double, lon: Double) {
        try {
            val raw = prefs.getString("camera_cache", "").orEmpty()
            val oldLat = prefs.getString("camera_cache_lat", "")?.toDoubleOrNull() ?: return
            val oldLon = prefs.getString("camera_cache_lon", "")?.toDoubleOrNull() ?: return
            if (raw.isBlank()) return
            val distance = FloatArray(1)
            Location.distanceBetween(lat, lon, oldLat, oldLon, distance)
            if (distance[0] <= 18000f) {
                val cached = JSONArray(raw)
                mapView.evaluateJavascript("window.setCameras($cached)", null)
                js("window.cameraStatus('Офлайн кэш: аввал юкланган камера белгилари кўрсатилмоқда')")
            }
        } catch (_: Exception) {}
    }

    private fun fetchCameras(lat: Double, lon: Double) {
        thread {
            try {
                val query = "[out:json][timeout:25];(nwr(around:20000,$lat,$lon)[\"highway\"=\"speed_camera\"];nwr(around:20000,$lat,$lon)[\"enforcement\"=\"maxspeed\"];);out center;"
                val encoded = URLEncoder.encode(query, "UTF-8")
                val endpoints = listOf("https://overpass-api.de/api/interpreter?data=$encoded", "https://overpass.kumi.systems/api/interpreter?data=$encoded")
                var body: String? = null
                var lastError: Exception? = null
                for (endpoint in endpoints) {
                    try {
                        val conn = URL(endpoint).openConnection() as HttpURLConnection
                        conn.connectTimeout = 12000
                        conn.readTimeout = 25000
                        conn.setRequestProperty("User-Agent", "RADAR-PRO-Android/1.0")
                        val code = conn.responseCode
                        if (code !in 200..299) throw Exception("HTTP $code")
                        body = conn.inputStream.bufferedReader().use { it.readText() }
                        conn.disconnect()
                        if (!body.isNullOrBlank()) break
                    } catch (e: Exception) { lastError = e }
                }
                val response = body ?: throw (lastError ?: Exception("Камералар сервери жавоб бермади"))
                val source = JSONObject(response).optJSONArray("elements") ?: JSONArray()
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
                prefs.edit().putString("camera_cache", cameras.toString())
                    .putString("camera_cache_lat", lat.toString())
                    .putString("camera_cache_lon", lon.toString()).apply()
                runOnUiThread {
                    if (mapReady) mapView.evaluateJavascript("window.setCameras($cameras)", null)
                }
            } catch (_: Exception) {
                runOnUiThread { js("window.cameraStatus('Камералар интернет орқали янгиланмади. Сақланган база бўлса, кэш ишлатилади.')") }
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
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            }
            speech.startListening(intent)
        } catch (_: Exception) {
            js("window.voiceStatus('Микрофонни ишга тушириб бўлмади')")
        }
    }

    private fun askOnlineAI(question: String) {
        js("window.showHeard(" + JSONObject.quote(question) + ")")
        val endpoint = prefs.getString("ai_endpoint", "")?.trim().orEmpty()
        if (endpoint.isBlank()) {
            val fallback = "Онлайн AI ҳали серверга уланмаган. Созламаларда Cloudflare Worker манзилини киритинг."
            js("window.showReply(" + JSONObject.quote(fallback) + ")")
            speakUzbek(fallback)
            return
        }
        if (aiBusy) {
            js("window.voiceStatus('Аввалги саволга жавоб тайёрланяпти…')")
            return
        }
        aiBusy = true
        js("window.voiceStatus('Онлайн сунъий интеллектга уланяпман…')")
        thread {
            var answer = ""
            try {
                val url = URL(endpoint)
                require(url.protocol == "https") { "Фақат HTTPS манзил қабул қилинади" }
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12000
                    readTimeout = 30000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                }
                val historyJson = JSONArray()
                synchronized(aiHistory) {
                    aiHistory.takeLast(10).forEach { pair ->
                        historyJson.put(JSONObject().put("user", pair.first).put("assistant", pair.second))
                    }
                }
                val payload = JSONObject().put("message", question)
                    .put("language", "uz-Cyrl")
                    .put("history", historyJson)
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) throw Exception("Сервер хатоси HTTP $code")
                val json = JSONObject(body)
                answer = json.optString("reply").trim()
                if (answer.isBlank()) throw Exception("AI серверидан бўш жавоб келди")
                if (answer.length > 1800) answer = answer.take(1800)
                synchronized(aiHistory) { aiHistory.add(question to answer); while (aiHistory.size > 10) aiHistory.removeAt(0) }
                conn.disconnect()
            } catch (e: Exception) {
                answer = "Онлайн AI билан боғланиб бўлмади: " + (e.message ?: "алоқа хатоси") +
                    ". Интернет ва сервер манзилини текширинг."
            } finally {
                aiBusy = false
            }
            val finalAnswer = answer
            runOnUiThread { js("window.showReply(" + JSONObject.quote(finalAnswer) + ")") }
            var audioBase64: String? = null
            try {
                if (finalAnswer.length >= 20 && endpoint.isNotBlank()) {
                    val voiceConn = (URL(endpoint.trimEnd('/') + "/tts").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 10000
                        readTimeout = 45000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    voiceConn.outputStream.use {
                        it.write(JSONObject().put("text", finalAnswer).put("voice", "male").toString().toByteArray(Charsets.UTF_8))
                    }
                    if (voiceConn.responseCode in 200..299) {
                        audioBase64 = JSONObject(voiceConn.inputStream.bufferedReader().use { it.readText() }).optString("audio").takeIf { it.isNotBlank() }
                    }
                    voiceConn.disconnect()
                }
            } catch (_: Exception) {}
            val audio = audioBase64
            runOnUiThread {
                if (audio != null && mapReady) {
                    mapView.evaluateJavascript("window.playAiAudio(" + JSONObject.quote(audio) + ")", null)
                } else speakUzbek(finalAnswer)
            }
        }
    }

    private fun setAiEndpoint(value: String) {
        val clean = value.trim().trimEnd('/')
        if (clean.isNotEmpty() && !clean.startsWith("https://")) {
            js("window.voiceStatus('Сервер манзили https:// билан бошланиши керак')")
            return
        }
        prefs.edit().putString("ai_endpoint", clean).apply()
        js("window.aiEndpointSaved(" + JSONObject.quote(clean) + ")")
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
        @JavascriptInterface fun setAiEndpoint(url: String) { this@MainActivity.setAiEndpoint(url) }
        @JavascriptInterface fun getAiEndpoint(): String = prefs.getString("ai_endpoint", "") ?: ""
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
