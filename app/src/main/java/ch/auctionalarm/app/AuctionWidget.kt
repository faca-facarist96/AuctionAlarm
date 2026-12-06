package ch.auctionalarm.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Home-screen widget: today's sales and the prices of favourite items. */
class AuctionWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, views(context))
    }

    companion object {
        private fun views(context: Context): RemoteViews {
            val s = Store.get(context).settings
            val v = RemoteViews(context.packageName, R.layout.widget)
            v.setTextViewText(R.id.widget_text,
                s.widgetText.ifEmpty { "Noch keine Daten – App öffnen und Favoriten mit ★ markieren." })
            v.setTextViewText(R.id.widget_time,
                if (s.lastCheck > 0) "Stand " + SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(s.lastCheck * 1000)) else "")
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.widget_root, open)
            return v
        }

        fun updateAll(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, AuctionWidget::class.java))
                for (id in ids) manager.updateAppWidget(id, views(context))
            } catch (e: Exception) {
                // no widget placed
            }
        }
    }
}
