package com.velocitrack.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.velocitrack.app.MainActivity
import com.velocitrack.app.R
import com.velocitrack.app.data.VelociTrackDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

/** Widget «Ultimo giro»: data, chilometri, durata e piega dell'ultima sessione, più i totali. Un tocco apre l'app. */
class UltimoGiroWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                disegna(context.applicationContext, manager, ids)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Da chiamare quando le sessioni cambiano. */
        fun aggiorna(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, UltimoGiroWidget::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.IO).launch { runCatching { disegna(context.applicationContext, manager, ids) } }
        }

        private suspend fun disegna(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val dao = VelociTrackDatabase.get(context).sessionDao()
            val ultimo = dao.latestSession()
            val totali = dao.totals()
            val viste = RemoteViews(context.packageName, R.layout.widget_ultimo_giro)
            if (ultimo == null) {
                viste.setTextViewText(R.id.widget_titolo, "Ortix Moto")
                viste.setTextViewText(R.id.widget_valore, "Nessun giro")
                viste.setTextViewText(R.id.widget_dettagli, "Tocca per iniziare")
            } else {
                val minuti = ultimo.durationMs / 60000
                val durata = if (minuti >= 60) "${minuti / 60} h ${minuti % 60} min" else "$minuti min"
                viste.setTextViewText(R.id.widget_titolo, "Ultimo giro · " + SimpleDateFormat("d MMM", Locale.ITALIAN).format(ultimo.startedAtMs))
                viste.setTextViewText(R.id.widget_valore, String.format(Locale.ITALIAN, "%.1f km", ultimo.distanceKm))
                viste.setTextViewText(
                    R.id.widget_dettagli,
                    run {
                        val piega = maxOf(ultimo.maxLeanRightDeg, ultimo.maxLeanLeftDeg)
                        // Un giro registrato con il solo GPS non ha piega: non si scrive uno zero.
                        val prima = if (piega >= 1f) String.format(Locale.ITALIAN, "%s · piega %.0f°", durata, piega)
                            else String.format(Locale.ITALIAN, "%s · max %.0f km/h", durata, ultimo.maxSpeedKmh)
                        val giri = if (totali.rides == 1) "1 giro" else "${totali.rides} giri"
                        String.format(Locale.ITALIAN, "%s\n%s · %.0f km in tutto", prima, giri, totali.km)
                    },
                )
            }
            val apri = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            viste.setOnClickPendingIntent(R.id.widget_radice, apri)
            manager.updateAppWidget(ids, viste)
        }
    }
}
