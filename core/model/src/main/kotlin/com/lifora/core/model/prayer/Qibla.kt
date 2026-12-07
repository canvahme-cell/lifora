package com.lifora.core.model.prayer

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** The direction of the Kaaba from anywhere: degrees clockwise from true north (great-circle bearing). */
object Qibla {
    const val KAABA_LAT = 21.422487
    const val KAABA_LNG = 39.826206

    fun bearing(lat: Double, lng: Double): Double {
        val p1 = Math.toRadians(lat)
        val p2 = Math.toRadians(KAABA_LAT)
        val dl = Math.toRadians(KAABA_LNG - lng)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    /** Distance to the Kaaba in km. */
    fun km(lat: Double, lng: Double): Double = Mosques.km(lat, lng, KAABA_LAT, KAABA_LNG)

    /** The turn (-180..180) from where the phone points to the Qibla. */
    fun turn(qibla: Double, heading: Double): Double = ((qibla - heading + 540.0) % 360.0) - 180.0
}
