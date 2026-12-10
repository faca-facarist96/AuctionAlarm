package ch.auctionalarm.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext

/** UI state shared by all screens. */
object AppModel {
    /** Lives as long as the app process; for work that must outlive a dialog. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Bumped whenever store data (auctions, alerts, settings) changed. */
    var storeVersion by mutableIntStateOf(0)
    /** Bumped when item names arrived. */
    var itemsVersion by mutableIntStateOf(0)

    var market by mutableStateOf<List<MarketItem>>(emptyList())
    var marketHouse by mutableLongStateOf(0L)
    var marketTime by mutableLongStateOf(0L)
    var marketLoading by mutableStateOf(false)
    var marketError by mutableStateOf<String?>(null)
    var namesProgress by mutableStateOf<Pair<Int, Int>?>(null)
    var checking by mutableStateOf(false)
    /** Typical (median) price per item from the history, for deals. */
    var typical by mutableStateOf<Map<Int, Double>>(emptyMap())
    var historyHours by mutableIntStateOf(0)

    var compare by mutableStateOf<List<MarketItem>>(emptyList())
    var compareHouse by mutableLongStateOf(0L)
    var compareLoading by mutableStateOf(false)
    var compareError by mutableStateOf<String?>(null)

    /** Version name of a newer build on GitHub, or null. */
    var updateAvailable by mutableStateOf<String?>(null)

    suspend fun checkUpdate(context: Context) {
        try {
            val latest = withContext(Dispatchers.IO) { Updater.latest() } ?: return
            if (latest.first > Updater.installedVersion(context)) updateAvailable = latest.second.ifEmpty { "neu" }
        } catch (e: Exception) {
            // offline – try next time
        }
    }

    /** Estimated pieces sold per item in the last 24 hours (from the hourly snapshots). */
    var sales24 by mutableStateOf<Map<Int, Int>>(emptyMap())

    /** Search tab quick filter: "POPULAR", "DEALS" or "FAV" (set from the start screen too). */
    var searchPreset by mutableStateOf("POPULAR")

    /** "Meine" tab segment: 0 = ich verkaufe, 1 = ich will kaufen. */
    var meineSegment by mutableIntStateOf(0)

    class Deal(val m: MarketItem, val usual: Double, val percent: Double, val vendor: Boolean)

    /** Items clearly below their usual price, plus items below what a vendor pays. */
    fun deals(store: Store): List<Deal> {
        val limit = 1 - store.settings.dealPercent / 100.0
        val out = mutableListOf<Deal>()
        for (m in market) {
            val t = typical[m.item]
            if (t != null && t > 0 && m.minUnit <= t * limit) {
                out.add(Deal(m, t, (t - m.minUnit) / t * 100, false))
                continue
            }
            val sell = ItemDb[m.item]?.sell ?: 0
            if (sell > 0 && m.minUnit < sell) out.add(Deal(m, sell.toDouble(), (sell - m.minUnit) / sell * 100, true))
        }
        // most traded first, so the list is not full of junk nobody buys
        return out.sortedWith(compareByDescending<Deal> { sales24[it.m.item] ?: 0 }.thenByDescending { it.percent })
    }

    /** Market filter preset from elsewhere (e.g. "Kürschnerei"). */
    var marketCategory by mutableStateOf("ALL")

    fun changed() { storeVersion++ }

    suspend fun loadMarket(context: Context, force: Boolean) {
        val store = Store.get(context)
        val house = store.settings.house
        if (house == 0L) {
            market = emptyList(); marketHouse = 0; marketError = null
            return
        }
        if (marketLoading) return
        if (marketHouse != house || market.isEmpty()) {
            val (cached, time) = withContext(Dispatchers.IO) { Market.cached(context, house) }
            market = cached; marketTime = time; marketHouse = house
            loadTypical(context, house)
        }
        if (!force && marketTime > Api.now() - 15 * 60 && market.isNotEmpty()) {
            loadNames(context)
            return
        }
        marketLoading = true
        marketError = null
        try {
            val (items, time) = withContext(Dispatchers.IO) {
                val result = Market.refresh(context, store, house)
                synchronized(store) { store.settings.lastMarketFetch = Api.now() }
                try {
                    History.get(context).record(house, result.second,
                        result.first.map { Triple(it.item, it.minUnit, it.qty) })
                } catch (e: Exception) { }
                result
            }
            market = items; marketTime = time; marketHouse = house
            loadTypical(context, house)
        } catch (e: Exception) {
            marketError = e.message ?: e.javaClass.simpleName
        } finally {
            marketLoading = false
        }
        loadNames(context)
    }

    private suspend fun loadTypical(context: Context, house: Long) {
        try {
            val (t, h, sold) = withContext(Dispatchers.IO) {
                val hist = History.get(context)
                Triple(hist.typical(house), hist.hours(house),
                    hist.sales(house, Api.now() - 86400).items.mapValues { it.value.sold })
            }
            typical = t; historyHours = h; sales24 = sold
        } catch (e: Exception) { }
    }

    suspend fun loadCompare(context: Context, house: Long) {
        if (house == 0L || compareLoading) return
        compareLoading = true
        compareError = null
        try {
            val store = Store.get(context)
            val (items, _) = withContext(Dispatchers.IO) { Market.refresh(context, store, house) }
            compare = items; compareHouse = house
        } catch (e: Exception) {
            compareError = e.message ?: e.javaClass.simpleName
        } finally {
            compareLoading = false
        }
        loadNames(context)
    }

    fun toggleFavorite(context: Context, item: Int) {
        val store = Store.get(context)
        synchronized(store) {
            if (!store.favorites.remove(item)) store.favorites.add(item)
            store.save()
        }
        changed()
    }

    suspend fun loadNames(context: Context) {
        val store = Store.get(context)
        val ids = market.map { it.item } + compare.map { it.item } +
            synchronized(store) { store.watches.map { it.item } + store.alerts.map { it.item } + store.favorites }
        try {
            ItemDb.loadNames(Api(store), ids) { done, total ->
                withContext(Dispatchers.Main) {
                    namesProgress = if (done >= total) null else Pair(done, total)
                    itemsVersion++
                }
            }
        } catch (e: Exception) {
            // names are optional
        }
        namesProgress = null
    }

    suspend fun checkNow(context: Context): String {
        checking = true
        return try {
            withContext(Dispatchers.IO) { Checker.run(context) }
        } catch (e: Exception) {
            Checker.recordError(context, e)
            "Fehler: ${e.message ?: e.javaClass.simpleName}"
        } finally {
            checking = false
            changed()
        }
    }
}
