package com.velocitrack.app.avvisi

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Conti sulla sfera, abbastanza precisi per distanze di pochi chilometri. */
object Geo {
    private const val RAGGIO_M = 6_371_000.0

    fun distanzaM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val f1 = Math.toRadians(lat1); val f2 = Math.toRadians(lat2)
        val df = f2 - f1; val dl = Math.toRadians(lon2 - lon1)
        val a = sin(df / 2) * sin(df / 2) + cos(f1) * cos(f2) * sin(dl / 2) * sin(dl / 2)
        return 2 * RAGGIO_M * atan2(sqrt(a), sqrt(1 - a))
    }

    /** Direzione da 1 a 2 in gradi, 0 = nord, 90 = est. */
    fun rottaGradi(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val f1 = Math.toRadians(lat1); val f2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(f2)
        val x = cos(f1) * sin(f2) - sin(f1) * cos(f2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    /** Di quanti gradi differiscono due direzioni, da 0 a 180. */
    fun scarto(a: Double, b: Double): Double = abs((a - b + 540.0) % 360.0 - 180.0)

    private val VENTI = listOf("nord", "nord-est", "est", "sud-est", "sud", "sud-ovest", "ovest", "nord-ovest")

    fun cardinale(gradi: Double): String = VENTI[(((gradi % 360.0 + 360.0) % 360.0) / 45.0).roundToInt() % 8]

    /** «320 m», «1,4 km», «12 km». */
    fun distanzaAParole(metri: Double): String = when {
        metri < 15 -> "pochi metri"
        metri < 1000 -> "${(metri / 10).roundToInt() * 10} m"
        metri < 10_000 -> String.format(java.util.Locale.ITALIAN, "%.1f km", metri / 1000)
        else -> "${(metri / 1000).roundToInt()} km"
    }
}
