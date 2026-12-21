package com.radarpro

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * RADAR PRO GPS foundation.
 * This screen reports device location only. Camera alerts require a verified dataset.
 */
class MainActivity : ComponentActivity(), LocationListener {

    private lateinit var locationManager: LocationManager
    private lateinit var speedText: TextView
    private lateinit var gpsText: TextView
    private lateinit var accuracyText: TextView
    private lateinit var coordinatesText: TextView
    private lateinit var movementText: TextView

    private var isTracking = false
    private var activeProvider: String? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                result[Manifest.permission.ACCESS_COARSE_LOCATION] == true

            if (granted) {
                startGpsUpdates()
            } else {
                setGpsState("GPS рухсати берилмади", Color.rgb(239, 104, 104))
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(7, 17, 31)
        window.navigationBarColor = Color.rgb(7, 17, 31)
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        buildInterface()
        requestLocationPermissionIfNeeded()
    }

    private fun buildInterface() {
        val background = Color.rgb(7, 17, 31)
        val accent = Color.rgb(39, 215, 196)
        val muted = Color.rgb(145, 168, 189)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(background)
            setPadding(dp(24), dp(28), dp(24), dp(28))
        }

        val title = TextView(this).apply {
            text = "RADAR PRO"
            textSize = 27f
            letterSpacing = 0.08f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "UZBEKISTAN EDITION"
            textSize = 11f
            letterSpacing = 0.18f
            setTextColor(muted)
            gravity = Gravity.CENTER
        }

        speedText = TextView(this).apply {
            text = "--"
            textSize = 76f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val unit = TextView(this).apply {
            text = "КМ / СОАТ"
            textSize = 14f
            letterSpacing = 0.12f
            setTextColor(accent)
            gravity = Gravity.CENTER
        }

        gpsText = makeInfoText("GPS: текширилмоқда...", accent, 16f)
        accuracyText = makeInfoText("GPS аниқлиги: --", muted)
        coordinatesText = makeInfoText("Координаталар: --", muted)
        movementText = makeInfoText("Ҳаракат: маълумот кутилмоқда", muted)

        val note = TextView(this).apply {
            text = "Камера огоҳлантиришлари тасдиқланган камералар базаси улангандан кейин ишлайди."
            textSize = 12f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(20), dp(8), 0)
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(speedText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(118)
        ))
        root.addView(unit)
        root.addView(gpsText, topMargin(dp(28)))
        root.addView(accuracyText, topMargin(dp(12)))
        root.addView(coordinatesText, topMargin(dp(12)))
        root.addView(movementText, topMargin(dp(12)))
        root.addView(note)
        setContentView(root)
    }

    private fun makeInfoText(value: String, color: Int, size: Float = 14f): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
        }
    }

    private fun topMargin(value: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = value }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun requestLocationPermissionIfNeeded() {
        if (hasLocationPermission()) {
            gpsText.text = "GPS: рухсат берилган"
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (::locationManager.isInitialized && hasLocationPermission()) {
            startGpsUpdates()
        }
    }

    override fun onPause() {
        stopGpsUpdates()
        super.onPause()
    }

    private fun startGpsUpdates() {
        if (isTracking || !hasLocationPermission()) return

        try {
            val provider = when {
                locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ->
                    LocationManager.GPS_PROVIDER
                locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ->
                    LocationManager.NETWORK_PROVIDER
                else -> null
            }

            if (provider == null) {
                setGpsState("Телефонда жойлашув хизмати ўчирилган", Color.rgb(239, 164, 59))
                return
            }

            locationManager.requestLocationUpdates(provider, 1000L, 1f, this)
            activeProvider = provider
            isTracking = true
            setGpsState(
                if (provider == LocationManager.GPS_PROVIDER) "GPS сигнали кутилмоқда" else "Тармоқ орқали жойлашув",
                Color.rgb(39, 215, 196)
            )
        } catch (_: SecurityException) {
            setGpsState("GPS рухсати керак", Color.rgb(239, 104, 104))
        } catch (_: Exception) {
            setGpsState("GPS ни ишга тушириб бўлмади", Color.rgb(239, 104, 104))
        }
    }

    private fun stopGpsUpdates() {
        if (!isTracking) return
        try {
            locationManager.removeUpdates(this)
        } catch (_: Exception) {
            // Activity is stopping.
        }
        isTracking = false
        activeProvider = null
    }

    override fun onLocationChanged(location: Location) {
        val accuracy = location.accuracy
        accuracyText.text = "GPS аниқлиги: " + accuracy.toInt() + " м"
        coordinatesText.text = String.format(
            Locale.US,
            "Координаталар: %.6f, %.6f",
            location.latitude,
            location.longitude
        )

        if (location.hasSpeed() && accuracy <= 50f) {
            val speedKmh = (location.speed * 3.6f).coerceAtLeast(0f)
            speedText.text = String.format(Locale.US, "%.0f", speedKmh)
            movementText.text = if (speedKmh >= 3f) "Ҳаракат: ҳаракатда" else "Ҳаракат: тўхтаб турибди"
        } else {
            speedText.text = "--"
            movementText.text = "Ҳаракат: тезлик аниқланмади"
        }

        setGpsState(
            if (activeProvider == LocationManager.GPS_PROVIDER) "GPS: фаол" else "Жойлашув: фаол",
            Color.rgb(39, 215, 196)
        )
    }

    override fun onProviderDisabled(provider: String) {
        if (provider == activeProvider) {
            stopGpsUpdates()
            speedText.text = "--"
            setGpsState("GPS ўчирилган", Color.rgb(239, 104, 104))
        }
    }

    override fun onProviderEnabled(provider: String) {
        if (!isTracking && hasLocationPermission()) {
            startGpsUpdates()
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    private fun setGpsState(message: String, color: Int) {
        if (::gpsText.isInitialized) {
            gpsText.text = message
            gpsText.setTextColor(color)
        }
    }
}
