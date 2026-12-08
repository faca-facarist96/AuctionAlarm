package ch.auctionalarm.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager

/**
 * Extra wake-up every 15 minutes through AlarmManager (setAndAllowWhileIdle also fires
 * while the phone dozes), because Samsung and others hold back periodic background work
 * for apps that are not used often. Each wake-up starts the checks as expedited work.
 */
object Kicker {
    private const val INTERVAL = 15 * 60 * 1000L

    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(context, 0, Intent(context, KickReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + INTERVAL, pi)
    }

    /** Starts a check now, plus a market refresh if the last one is older than ~55 minutes. */
    fun runNow(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniqueWork("kick-check", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<CheckWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build())
        val s = Store.get(context).settings
        if (s.marketHourly && s.house != 0L && Api.now() - s.lastMarketFetch > 55 * 60) {
            wm.enqueueUniqueWork("kick-market", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<MarketWorker>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build())
        }
    }

    fun ignoresBatteryOptimization(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) ?: false
}

class KickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Kicker.runNow(context)
        Kicker.schedule(context)
    }
}

/** Re-arms everything after a reboot or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        CheckWorker.schedule(context)
        MarketWorker.schedule(context)
        Kicker.schedule(context)
    }
}
