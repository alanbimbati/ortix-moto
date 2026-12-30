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
import com.velocitrack.app.VelociTrackApp
import com.velocitrack.app.condivisi.attivo
import java.text.SimpleDateFormat
import java.util.Locale

/** Widget «Parcheggio»: a che ora è stata lasciata la moto e la nota. Un tocco apre «Dov'è la moto». */
class ParcheggioWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = disegna(context.applicationContext, manager, ids)

    companion object {
        const val APRI = "apri"
        const val PARCHEGGIO = "parcheggio"

        /** Da chiamare quando il parcheggio cambia. */
        fun aggiorna(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, ParcheggioWidget::class.java))
            if (ids.isNotEmpty()) runCatching { disegna(context.applicationContext, manager, ids) }
        }

        private fun disegna(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val p = (context as? VelociTrackApp)?.container?.condivisi?.parcheggio?.value.attivo
            val viste = RemoteViews(context.packageName, R.layout.widget_ultimo_giro)
            viste.setTextViewText(R.id.widget_titolo, "Parcheggio")
            if (p == null) {
                viste.setTextViewText(R.id.widget_valore, "Nessuno")
                viste.setTextViewText(R.id.widget_dettagli, "Tocca per salvare dove lasci la moto")
            } else {
                viste.setTextViewText(R.id.widget_valore, SimpleDateFormat("HH:mm", Locale.ITALIAN).format(p.oraMs))
                val giorno = SimpleDateFormat("EEEE d MMMM", Locale.ITALIAN).format(p.oraMs)
                viste.setTextViewText(R.id.widget_dettagli, if (p.nota.isBlank()) "$giorno\nTocca per vedere dov'è" else "$giorno\n${p.nota}")
            }
            val apri = PendingIntent.getActivity(
                context, 1,
                Intent(context, MainActivity::class.java).putExtra(APRI, PARCHEGGIO).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            viste.setOnClickPendingIntent(R.id.widget_radice, apri)
            manager.updateAppWidget(ids, viste)
        }
    }
}
