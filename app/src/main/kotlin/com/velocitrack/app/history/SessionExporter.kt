package com.velocitrack.app.history

import android.content.Context
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import com.velocitrack.app.cartella.FormatoSessione
import androidx.core.content.FileProvider
import com.velocitrack.app.data.SessionEntity
import com.velocitrack.app.data.TelemetrySampleEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ExportFormat(val extension: String, val mime: String) {
    GPX("gpx", "application/gpx+xml"),
    CSV("csv", "text/csv"),
}

/** Scrive GPX e CSV fuori dal thread principale, in una cartella temporanea dell'app. */
object SessionExporter {

    /** Uri del file, leggibile da un'altra app a cui lo si passa; null se non c'è niente da esportare. */
    suspend fun file(context: Context, session: SessionEntity, samples: List<TelemetrySampleEntity>, format: ExportFormat): Uri? =
        withContext(Dispatchers.IO) {
            val content = when (format) {
                ExportFormat.GPX -> buildGpx(session, samples) ?: return@withContext null
                ExportFormat.CSV -> buildCsv(samples)
            }
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            // Restano solo gli ultimi file: sono copie, la sessione sta nel database.
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(6)?.forEach { it.delete() }
            val file = File(dir, "ortix-moto-${FormatoSessione.id(session.startedAtMs)}.${format.extension}").apply { writeText(content) }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }

    fun share(uri: Uri, format: ExportFormat): Intent = Intent(Intent.ACTION_SEND).apply {
        type = format.mime
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** Lean/G columns are empty where they weren't recorded (below 10 km/h). */
    fun buildCsv(samples: List<TelemetrySampleEntity>): String {
        val t0 = samples.firstOrNull()?.timestampMs ?: 0L
        return buildString {
            appendLine("timestamp_ms,elapsed_s,latitude,longitude,speed_kmh,lean_deg,accel_g")
            for (s in samples) {
                append(s.timestampMs).append(',')
                append("%.1f".format(Locale.US, (s.timestampMs - t0) / 1000.0)).append(',')
                append(s.latitude ?: "").append(',')
                append(s.longitude ?: "").append(',')
                append("%.1f".format(Locale.US, s.speedKmh)).append(',')
                append(s.leanAngleDeg?.let { "%.1f".format(Locale.US, it) } ?: "").append(',')
                appendLine(s.accelG?.let { "%.3f".format(Locale.US, it) } ?: "")
            }
        }
    }

    fun buildGpx(session: SessionEntity, samples: List<TelemetrySampleEntity>): String? {
        val points = samples.filter { it.latitude != null && it.longitude != null }
        if (points.isEmpty()) return null
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val nome = SimpleDateFormat("d MMMM yyyy, HH:mm", Locale.ITALIAN)
        val trk = points.joinToString("\n") {
            "      <trkpt lat=\"${it.latitude}\" lon=\"${it.longitude}\"><time>${iso.format(it.timestampMs)}</time></trkpt>"
        }
        return """<?xml version="1.0" encoding="UTF-8"?>
<gpx version="1.1" creator="Ortix Moto" xmlns="http://www.topografix.com/GPX/1/1">
  <trk>
    <name>Giro del ${nome.format(session.startedAtMs)}</name>
    <trkseg>
$trk
    </trkseg>
  </trk>
</gpx>"""
    }
}
