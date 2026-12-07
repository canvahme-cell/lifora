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
    data class Fix(val place: Place, val accuracyM: Float, val at: Long, val address: String = "")

    /** A place's short name ("Road 5, Mirpur 10, Dhaka") and its full address. */
    data class Spot(val name: String, val address: String)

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
        val spot = spot(c, l.latitude, l.longitude)
        return Fix(Place(spot.name, l.latitude, l.longitude), l.accuracy, l.time, spot.address)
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

    /**
     * The exact name of the spot, as a map app shows it: the phone's geocoder first (several results, the most
     * specific wins: road, area, city). When it only knows the district, and [online] lookups are allowed,
     * OpenStreetMap is asked over HTTPS with only the coordinates (no account, nothing else sent). The nearest
     * known city when both fail.
     */
    suspend fun spot(c: Context, lat: Double, lng: Double, online: Boolean = onlineAllowed(c)): Spot = withContext(Dispatchers.IO) {
        val results = runCatching {
            @Suppress("DEPRECATION")
            Geocoder(c, java.util.Locale("bn", "BD")).getFromLocation(lat, lng, 5).orEmpty()
        }.getOrDefault(emptyList())
        val fromPhone = results.map { a ->
            val area = listOfNotNull(a.subLocality, a.featureName?.takeIf { f -> f.any { it.isLetter() } && !f.contains('+') && f != a.locality && f != a.subAdminArea })
                .firstOrNull { it.isNotBlank() }
            val road = a.thoroughfare?.takeIf { it.isNotBlank() }
            val city = (a.locality ?: a.subAdminArea)?.takeIf { it.isNotBlank() }
            val parts = listOfNotNull(road, area, city).distinct()
            Triple(parts.size, parts.joinToString(", "), runCatching { a.getAddressLine(0) }.getOrNull().orEmpty())
        }.maxByOrNull { it.first }
        if (fromPhone != null && fromPhone.first >= 2) return@withContext Spot(fromPhone.second, fromPhone.third.ifBlank { fromPhone.second })
        val osm = if (online) runCatching { osm(lat, lng) }.getOrNull() else null
        if (osm != null) return@withContext osm
        if (fromPhone != null && fromPhone.second.isNotBlank()) return@withContext Spot(fromPhone.second, fromPhone.third.ifBlank { fromPhone.second })
        val city = PrayerTimes.CITIES.minBy { (it.lat - lat) * (it.lat - lat) + (it.lng - lng) * (it.lng - lng) }.name
        Spot(city, city)
    }

    /** Whether the exact place name may be looked up on OpenStreetMap (Prayer → Location; on unless turned off). */
    fun onlineAllowed(c: Context): Boolean = c.getSharedPreferences("prayer", Context.MODE_PRIVATE).getBoolean("osm_names", true)

    fun setOnlineAllowed(c: Context, on: Boolean) = c.getSharedPreferences("prayer", Context.MODE_PRIVATE).edit().putBoolean("osm_names", on).apply()

    /** OpenStreetMap's reverse lookup (HTTPS, coordinates only): road, neighbourhood, area, city. */
    private fun osm(lat: Double, lng: Double): Spot? {
        val url = java.net.URL(
            "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=18&addressdetails=1&accept-language=bn,en&lat=" +
                "%.6f".format(java.util.Locale.ROOT, lat) + "&lon=" + "%.6f".format(java.util.Locale.ROOT, lng),
        )
        val con = (url.openConnection() as javax.net.ssl.HttpsURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            // OpenStreetMap asks apps to name themselves; nothing about the user is sent.
            setRequestProperty("User-Agent", "Lifora-Android/1.0 (prayer times)")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (con.responseCode != 200) return null
            val body = con.inputStream.bufferedReader().use { it.readText() }
            parseOsm(body)
        } finally {
            con.disconnect()
        }
    }

    /** Reads Nominatim's answer into a short name (road, neighbourhood / area, city) and the full address. */
    internal fun parseOsm(json: String): Spot? {
        val root = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject }.getOrNull() ?: return null
        fun str(o: kotlinx.serialization.json.JsonObject?, k: String) = (o?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        val a = root["address"] as? kotlinx.serialization.json.JsonObject
        val road = str(a, "road")?.let { r -> str(a, "house_number")?.let { "$it, $r" } ?: r }
        val area = listOf("neighbourhood", "quarter", "suburb", "residential", "village", "hamlet").firstNotNullOfOrNull { str(a, it) }
        val city = listOf("city_district", "city", "town", "municipality", "county", "state_district").firstNotNullOfOrNull { str(a, it) }
        val parts = listOfNotNull(road, area, city).distinct()
        if (parts.isEmpty()) return null
        val full = str(root, "display_name")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(6)?.joinToString(", ") ?: parts.joinToString(", ")
        return Spot(parts.joinToString(", "), full)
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
