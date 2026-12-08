package ch.auctionalarm.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class CheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo(): androidx.work.ForegroundInfo = Notifier.workInfo(applicationContext)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            Checker.run(applicationContext)
            Result.success()
        } catch (e: Exception) {
            Checker.recordError(applicationContext, e)
            Result.retry()
        }
    }

    companion object {
        private const val NAME = "auction-check"

        /** Check every 15 minutes (Android's minimum); Blizzard updates hourly. */
        fun schedule(context: Context, replace: Boolean = false) {
            val wifiOnly = Store.get(context).settings.wifiOnly
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<CheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NAME,
                if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                request)
        }
    }
}

/** Loads the whole market of the chosen house once an hour, for price history and deals. */
class MarketWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo(): androidx.work.ForegroundInfo = Notifier.workInfo(applicationContext)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val store = Store.get(applicationContext)
        val house = store.settings.house
        if (house == 0L || !store.settings.marketHourly) return@withContext Result.success()
        try {
            val (items, time) = Market.refresh(applicationContext, store, house)
            synchronized(store) { store.settings.lastMarketFetch = Api.now(); store.save() }
            val history = History.get(applicationContext)
            history.record(house, time, items.map { Triple(it.item, it.minUnit, it.qty) })
            if (Market.lastChanged && store.settings.marketNotify) {
                val typical = history.typical(house)
                val limit = 1 - store.settings.dealPercent / 100.0
                val cut = 1 - store.settings.cutPercent / 100.0
                val deals = items.count { m ->
                    val t = typical[m.item] ?: return@count false
                    m.minUnit <= t * limit && m.offers.any { it.unit <= t * limit && t * cut - it.unit > 0 }
                }
                ItemDb.init(applicationContext)
                val vendor = items.count { m -> ItemDb[m.item]?.sell?.let { it > 0 && m.minUnit < it } ?: false }
                val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.GERMANY).format(java.util.Date())
                val parts = mutableListOf("${items.size} Items im Angebot")
                if (typical.isNotEmpty()) parts.add("$deals Schnäppchen")
                if (vendor > 0) parts.add("$vendor unter Händlerpreis")
                val lastHour = history.sales(house, time - 2 * 3600L).items
                lastHour.maxByOrNull { it.value.value }?.takeIf { it.value.value > 0 }?.let { (item, s) ->
                    parts.add("Bestseller: ${ItemDb.name(item)} (${s.sold}×)")
                }
                Notifier.market(applicationContext, "Auktionshaus aktualisiert ($clock)", parts.joinToString(" · "))
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val NAME = "market-hourly"

        fun schedule(context: Context, replace: Boolean = false) {
            val s = Store.get(context).settings
            val wm = WorkManager.getInstance(context)
            if (!s.marketHourly) {
                wm.cancelUniqueWork(NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (s.marketWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<MarketWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(NAME,
                if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
