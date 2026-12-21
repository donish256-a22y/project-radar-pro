
package com.radarpro

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.widget.TextView
import android.widget.LinearLayout
import android.graphics.Color
import android.view.Gravity
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity(), LocationListener {

    private lateinit var locationManager: LocationManager
    private lateinit var speedText: TextView
    private lateinit var gpsText: TextView

    private val locationPermission =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { permissions ->

            val granted =
                permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true

            if (granted) {
                startGPS()
            } else {
                gpsText.text = "GPS: рухсат берилмаган"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(7, 17, 31)
        window.navigationBarColor = Color.rgb(7, 17, 31)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(7, 17, 31))
            setPadding(24, 24, 24, 24)
        }

        val title = TextView(this).apply {
            text = "RADAR PRO"
            textSize = 30f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        speedText = TextView(this).apply {
            text = "0 km/h"
            textSize = 42f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        gpsText = TextView(this).apply {
            text = "GPS: текширилмоқда..."
            textSize = 16f
            setTextColor(Color.GREEN)
            gravity = Gravity.CENTER
        }

        layout.addView(title)
        layout.addView(speedText)
        layout.addView(gpsText)

        setContentView(layout)

        locationManager =
            getSystemService(LOCATION_SERVICE) as LocationManager

        val fineGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarseGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (fineGranted || coarseGranted) {
            startGPS()
        } else {
            locationPermission.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun startGPS() {
        try {
            if (
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                gpsText.text = "GPS: рухсат керак"
                return
            }

            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                1f,
                this
            )

            gpsText.text = "GPS: фаол"
        } catch (e: Exception) {
            gpsText.text = "GPS: хатолик"
        }
    }

    override fun onLocationChanged(location: Location) {
        val speed = location.speed * 3.6f

        speedText.text = "${speed.toInt()} km/h"

        gpsText.text =
            "GPS: аниқлик ${location.accuracy.toInt()} м"
    }

    override fun onProviderDisabled(provider: String) {
        gpsText.text = "GPS: ўчирилган"
    }

    override fun onProviderEnabled(provider: String) {
        gpsText.text = "GPS: фаол"
    }

    @Deprecated("Deprecated in Android")
    override fun onStatusChanged(
        provider: String?,
        status: Int,
        extras: Bundle?
    ) {}
    
    override fun onPause() {
        super.onPause()
        locationManager.removeUpdates(this)
    }

    override fun onResume() {
        super.onResume()

        if (::locationManager.isInitialized) {
            val fineGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            val coarseGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            if (fineGranted || coarseGranted) {
                startGPS()
            }
        }
    }
}
