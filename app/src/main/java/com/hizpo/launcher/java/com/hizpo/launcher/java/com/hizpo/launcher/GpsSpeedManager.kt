package com.hizpo.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * LocationManager ile km/sa hız ve koordinat sağlar.
 * Lifecycle'a bağlıdır: onStart'ta başlar, onStop'ta dinleyicileri tamamen kaldırır.
 */
class GpsSpeedManager(private val context: Context) : DefaultLifecycleObserver {

    var onSpeed: ((Float) -> Unit)? = null
    var onLocation: ((Double, Double) -> Unit)? = null

    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private var started = false
    private var smoothed = 0f

    // GPS sinyali kesilirse hızı sıfırla
    private val staleRunnable = Runnable {
        smoothed = 0f
        onSpeed?.invoke(0f)
    }

    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) = handleGps(location)

        @Deprecated("Eski API'ler için gerekli")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    // Ağ konumu: yalnızca koordinat (hava durumu için), hız kullanılmaz
    private val coordListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            onLocation?.invoke(location.latitude, location.longitude)
        }

        @Deprecated("Eski API'ler için gerekli")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    override fun onStart(owner: LifecycleOwner) = start()
    override fun onStop(owner: LifecycleOwner) = stop()

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (started) return
        val fine = granted(Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = granted(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (!fine && !coarse) return
        try {
            if (fine && lm.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, 1000L, 0f, gpsListener, Looper.getMainLooper()
                )
            }
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER, 60_000L, 100f, coordListener, Looper.getMainLooper()
                )
            }
            started = true
        } catch (_: SecurityException) {
        } catch (_: IllegalArgumentException) {
        }
        lastKnown()?.let { onLocation?.invoke(it.latitude, it.longitude) }
    }

    fun stop() {
        if (started) {
            try {
                lm.removeUpdates(gpsListener)
                lm.removeUpdates(coordListener)
            } catch (_: SecurityException) {
            }
            started = false
        }
        handler.removeCallbacks(staleRunnable)
    }

    private fun handleGps(location: Location) {
        onLocation?.invoke(location.latitude, location.longitude)
        if (location.hasAccuracy() && location.accuracy > 50f) return // zayıf fix: hızı güncelleme

        val kmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
        smoothed = if (kmh < 1f || smoothed == 0f) kmh else smoothed * 0.4f + kmh * 0.6f
        onSpeed?.invoke(if (smoothed < 2f) 0f else smoothed)

        handler.removeCallbacks(staleRunnable)
        handler.postDelayed(staleRunnable, 6000L)
    }

    @SuppressLint("MissingPermission")
    private fun lastKnown(): Location? {
        var best: Location? = null
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
            try {
                val l = lm.getLastKnownLocation(p) ?: continue
                if (best == null || l.time > best.time) best = l
            } catch (_: Exception) {
            }
        }
        return best
    }
}
