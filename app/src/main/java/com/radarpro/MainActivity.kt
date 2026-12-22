package com.radarpro

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : ComponentActivity(), LocationListener, TextToSpeech.OnInitListener {
    private lateinit var locationManager: LocationManager
    private lateinit var mapView: WebView
    private var tts: TextToSpeech? = null
    private var mapReady = false
    private var gpsStarted = false
    private var lastAlertText = ""
    private var lastAlertAt = 0L

    private val locationPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true) startGPS()
        else Toast.makeText(this, "Харита учун жойлашув рухсати керак", Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(7, 17, 31)
        window.navigationBarColor = android.graphics.Color.rgb(7, 17, 31)
        tts = TextToSpeech(this, this)
        mapView = WebView(this).apply {
            setBackgroundColor(android.graphics.Color.rgb(7, 17, 31))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.allowFileAccess = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) { mapReady = true }
            }
            addJavascriptInterface(MapBridge(), "RadarBridge")
            loadUrl("file:///android_asset/map.html")
        }
        setContentView(mapView)
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        if (hasLocationPermission()) startGPS() else locationPermission.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun startGPS() {
        if (!hasLocationPermission() || gpsStarted) return
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 2f, this)
                gpsStarted = true
                locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { onLocationChanged(it) }
            } else {
                Toast.makeText(this, "Телефонда GPS ни ёқинг", Toast.LENGTH_LONG).show()
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 5f, this)
                gpsStarted = true
            }
        } catch (_: SecurityException) {
            Toast.makeText(this, "GPS рухсати берилмаган", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "GPS ишга тушмади", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onLocationChanged(location: Location) {
        val lat = location.latitude
        val lon = location.longitude
        val speed = (location.speed * 3.6f).coerceAtLeast(0f)
        val bearing = if (location.hasBearing()) location.bearing else 0f
        val accuracy = location.accuracy
        runOnUiThread {
            if (mapReady) mapView.evaluateJavascript("window.updateCar($lat,$lon,$speed,$bearing,$accuracy)", null)
        }
    }

    inner class MapBridge {
        @JavascriptInterface fun speakAlert(message: String) {
            runOnUiThread {
                val now = System.currentTimeMillis()
                if (message == lastAlertText && now - lastAlertAt < 15000L) return@runOnUiThread
                lastAlertText = message
                lastAlertAt = now
                tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "radar-alert")
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val uz = tts?.setLanguage(Locale("uz", "UZ"))
            if (uz == TextToSpeech.LANG_MISSING_DATA || uz == TextToSpeech.LANG_NOT_SUPPORTED)
                tts?.language = Locale("ru", "RU")
        }
    }

    override fun onProviderDisabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER)
            Toast.makeText(this, "GPS ўчирилган", Toast.LENGTH_SHORT).show()
    }
    override fun onProviderEnabled(provider: String) {}
    @Deprecated("Deprecated in Android")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    override fun onResume() {
        super.onResume()
        if (::locationManager.isInitialized && hasLocationPermission()) startGPS()
    }
    override fun onPause() {
        if (::locationManager.isInitialized) {
            locationManager.removeUpdates(this)
            gpsStarted = false
        }
        super.onPause()
    }
    override fun onDestroy() {
        mapView.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
