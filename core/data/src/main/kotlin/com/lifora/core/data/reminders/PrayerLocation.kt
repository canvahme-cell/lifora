package com.lifora.core.data.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.lifora.core.model.prayer.Place
import com.lifora.core.model.prayer.PrayerTimes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Where the phone is, for prayer times: a fresh fix from GPS / the network (not just the last one Android remembers),
 * and the area's name from the phone's geocoder (the nearest city when that is not available).
 */
object PrayerLocation {
    data class Fix(val place: Place, val accuracyM: Float, val at: Long)

    fun allowed(c: Context): Boolean =
        ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun current(c: Context): Fix? {
        if (!allowed(c)) return null
        val lm = c.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        var loc: Location? = null
        for (p in providers) {
            loc = withTimeoutOrNull(20_000) { fresh(lm, p) }
            if (loc != null) break
        }
        if (loc == null) {
            loc = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        }
        val l = loc ?: return null
        return Fix(Place(name(c, l.latitude, l.longitude), l.latitude, l.longitude), l.accuracy, l.time)
    }

    @SuppressLint("MissingPermission")
    private suspend fun fresh(lm: LocationManager, provider: String): Location? = suspendCancellableCoroutine { cont ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cancel = CancellationSignal()
            cont.invokeOnCancellation { cancel.cancel() }
            runCatching { lm.getCurrentLocation(provider, cancel, java.util.concurrent.Executors.newSingleThreadExecutor()) { cont.resume(it) } }
                .onFailure { cont.resume(null) }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                lm.requestSingleUpdate(provider, { cont.resume(it) }, android.os.Looper.getMainLooper())
            }.onFailure { cont.resume(null) }
        }
    }

    /** "Mirpur, Dhaka" from the geocoder, or the nearest known city. */
    private suspend fun name(c: Context, lat: Double, lng: Double): String = withContext(Dispatchers.IO) {
        val geo = runCatching {
            @Suppress("DEPRECATION")
            Geocoder(c, java.util.Locale("bn", "BD")).getFromLocation(lat, lng, 1)?.firstOrNull()
        }.getOrNull()
        val parts = listOfNotNull(geo?.subLocality, geo?.locality ?: geo?.subAdminArea).filter { it.isNotBlank() }.distinct()
        parts.joinToString(", ").ifBlank {
            PrayerTimes.CITIES.minBy { (it.lat - lat) * (it.lat - lat) + (it.lng - lng) * (it.lng - lng) }.name
        }
    }

    /** Kilometres between two points (good enough to know the place changed). */
    fun km(a: Place, b: Place): Double {
        val r = 6371.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = Math.sin(dLat / 2).let { it * it } + Math.cos(Math.toRadians(a.lat)) * Math.cos(Math.toRadians(b.lat)) * Math.sin(dLng / 2).let { it * it }
        return 2 * r * Math.asin(Math.sqrt(h))
    }
}
