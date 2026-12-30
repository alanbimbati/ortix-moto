package com.velocitrack.app.mappe

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import java.util.Locale

/**
 * Le mappe sono quelle di Ortix Mappe: quest'app non ne contiene. Le si passa un file GPX o un punto,
 * e lei li mostra sulle sue mappe, anche quelle scaricate per l'uso senza rete.
 */
object OrtixMappe {
    const val PACCHETTO = "it.ortix.mappe"

    fun installata(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACCHETTO, 0); true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun versione(context: Context): String? = try {
        context.packageManager.getPackageInfo(PACCHETTO, 0).versionName
    } catch (e: Exception) {
        null
    }

    /** Apre Ortix Mappe e basta: serve anche a svegliarla quando il telefono la tiene ferma. */
    fun apri(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(PACCHETTO) ?: return false
        return avvia(context, intent)
    }

    /** [gpx] è un Uri del nostro FileProvider. Falso se Ortix Mappe non lo apre. */
    fun apriTraccia(context: Context, gpx: Uri): Boolean = avvia(
        context,
        Intent(Intent.ACTION_VIEW).setDataAndType(gpx, "application/gpx+xml").setPackage(PACCHETTO)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", gpx) },
    )

    fun apriPosizione(context: Context, lat: Double, lon: Double, etichetta: String): Boolean {
        val punto = String.format(Locale.US, "%.6f,%.6f", lat, lon)
        return avvia(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:$punto?q=$punto(${Uri.encode(etichetta)})")).setPackage(PACCHETTO))
    }

    private fun avvia(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: Exception) {
        false
    }
}
