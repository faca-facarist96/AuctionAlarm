package ch.auctionalarm.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object Notifier {
    private const val SALES = "sales"
    private const val OTHER = "other"
    private const val MARKET = "market"
    private const val MARKET_ID = 4711

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(SALES, "Verkäufe", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(OTHER, "Preis-Alarme und abgelaufene Auktionen", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(MARKET, "Auktionshaus aktualisiert", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun send(context: Context, events: List<Checker.Event>) {
        if (events.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        createChannels(context)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val nm = NotificationManagerCompat.from(context)
        for ((sale, group) in events.groupBy { it.sale }) {
            val title = if (group.size == 1) group[0].title
                else if (sale) "${group.size} Auktionen verkauft" else "${group.size} Meldungen"
            val text = group.joinToString("\n") { it.line }
            val n = NotificationCompat.Builder(context, if (sale) SALES else OTHER)
                .setSmallIcon(R.drawable.ic_coin)
                .setContentTitle(title)
                .setContentText(group[0].line)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setPriority(if (sale) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                .build()
            try {
                nm.notify((System.currentTimeMillis() % 100000).toInt() + (if (sale) 1 else 2), n)
            } catch (e: SecurityException) {
                // notifications not allowed
            }
        }
    }

    /** One replaceable notification: "auction house updated". */
    fun market(context: Context, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        createChannels(context)
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, MARKET)
            .setSmallIcon(R.drawable.ic_coin)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(MARKET_ID, n)
        } catch (e: SecurityException) {
        }
    }

    /** Small silent notification WorkManager may need while running expedited work (Android < 12). */
    fun workInfo(context: Context): androidx.work.ForegroundInfo {
        createChannels(context)
        val n = NotificationCompat.Builder(context, OTHER)
            .setSmallIcon(R.drawable.ic_coin)
            .setContentTitle("AuctionAlarm prüft das Auktionshaus …")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .build()
        return androidx.work.ForegroundInfo(4712, n)
    }
}
