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
        }
        if (!force && marketTime > Api.now() - 15 * 60 && market.isNotEmpty()) {
            loadNames(context)
            return
        }
        marketLoading = true
        marketError = null
        try {
            val (items, time) = withContext(Dispatchers.IO) { Market.refresh(context, store, house) }
            market = items; marketTime = time; marketHouse = house
        } catch (e: Exception) {
            marketError = e.message ?: e.javaClass.simpleName
        } finally {
            marketLoading = false
        }
        loadNames(context)
    }

    suspend fun loadNames(context: Context) {
        val store = Store.get(context)
        val ids = market.map { it.item } + synchronized(store) { store.watches.map { it.item } + store.alerts.map { it.item } }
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
