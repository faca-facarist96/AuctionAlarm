package ch.auctionalarm.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One auction the user posted and wants to hear about. Prices are copper per unit. */
class Watch(
    var id: Long,
    var item: Int,
    var name: String,
    var qty: Int,
    var unit: Double,
    var expires: Long,          // epoch seconds, 0 = unknown
    var added: Long,
    var apiId: Long = 0,
    var lastQty: Int = qty,
    var lastTimeLeft: String = "",
    var status: String = "",    // "", sold, expired, maybe, unmatched
    var finished: Long = 0,
    var buyUnit: Double = 0.0,  // what I paid per unit (flipping), 0 = unknown
    var undercut: Double = -1.0, // cheapest competing price already reported, -1 = none
) {
    val active get() = status.isEmpty()

    fun toJson() = JSONObject().apply {
        put("id", id); put("item", item); put("name", name); put("qty", qty); put("unit", unit)
        put("expires", expires); put("added", added); put("apiId", apiId); put("lastQty", lastQty)
        put("lastTimeLeft", lastTimeLeft); put("status", status); put("finished", finished)
        put("buyUnit", buyUnit); put("undercut", undercut)
    }

    companion object {
        fun from(o: JSONObject) = Watch(
            o.getLong("id"), o.getInt("item"), o.getString("name"), o.getInt("qty"), o.getDouble("unit"),
            o.optLong("expires"), o.optLong("added"), o.optLong("apiId"), o.optInt("lastQty", o.getInt("qty")),
            o.optString("lastTimeLeft"), o.optString("status"), o.optLong("finished"),
            o.optDouble("buyUnit", 0.0), o.optDouble("undercut", -1.0),
        )
    }
}

/** Notify when an item is offered at or below a price (copper per unit). */
class PriceAlert(
    var id: Long,
    var item: Int,
    var name: String,
    var maxUnit: Double,
    var lowest: Double = -1.0,
    var lowestQty: Int = 0,
    var notifiedAuction: Long = 0,
    var lastHit: Long = 0,        // when the alarm last fired
    var qtyBelow: Int = 0,        // pieces currently offered at or below maxUnit
) {
    fun toJson() = JSONObject().apply {
        put("id", id); put("item", item); put("name", name); put("maxUnit", maxUnit)
        put("lowest", lowest); put("lowestQty", lowestQty); put("notifiedAuction", notifiedAuction)
        put("lastHit", lastHit); put("qtyBelow", qtyBelow)
    }

    companion object {
        fun from(o: JSONObject) = PriceAlert(
            o.getLong("id"), o.getInt("item"), o.getString("name"), o.getDouble("maxUnit"),
            o.optDouble("lowest", -1.0), o.optInt("lowestQty"), o.optLong("notifiedAuction"),
            o.optLong("lastHit"), o.optInt("qtyBelow"),
        )
    }
}

/** A recorded sale (from "Meine Auktionen"). Prices are copper per unit. */
class Sale(val item: Int, val name: String, val qty: Int, val unit: Double, val buyUnit: Double, val time: Long, val sure: Boolean) {
    fun gross() = unit * qty
    fun net(cutPercent: Double) = gross() * (1 - cutPercent / 100.0)
    fun profit(cutPercent: Double) = net(cutPercent) - buyUnit * qty

    fun toJson() = JSONObject().apply {
        put("item", item); put("name", name); put("qty", qty); put("unit", unit); put("buyUnit", buyUnit)
        put("time", time); put("sure", sure)
    }

    companion object {
        fun from(o: JSONObject) = Sale(o.getInt("item"), o.getString("name"), o.getInt("qty"), o.getDouble("unit"),
            o.optDouble("buyUnit", 0.0), o.getLong("time"), o.optBoolean("sure", true))
    }
}

class Listing(val id: Long, val item: Int, val qty: Int, val unit: Double, val total: Double, val timeLeft: String) {
    fun toJson() = JSONArray().apply { put(id); put(item); put(qty); put(unit); put(total); put(timeLeft) }

    companion object {
        fun from(a: JSONArray) = Listing(a.getLong(0), a.getInt(1), a.getInt(2), a.getDouble(3), a.getDouble(4), a.getString(5))
    }
}

class CacheEntry(val lastModified: String?, val items: Set<Int>, val listings: List<Listing>)

class Settings {
    var clientId = ""
    var clientSecret = ""
    var region = "eu"
    var locale = "en_GB"
    var ruleset = 1
    var house = 0L              // 0 = find automatically from my auctions
    var houseName = ""
    var wifiOnly = false
    var token = ""
    var tokenExp = 0L
    var lastCheck = 0L
    var lastResult = ""
    var houses = linkedMapOf<Long, String>()
    var housesLoaded = 0L
    var compareHouse = 0L
    var cutPercent = 5.0
    var undercutAlerts = true
    var dealPercent = 30
    var widgetText = ""
    var marketHourly = true
    var marketWifiOnly = false
    var marketNotify = true
    var lastMarketFetch = 0L
}

/** All app data in one JSON file. Every access goes through synchronized(store). */
class Store private constructor(private val file: File) {
    val settings = Settings()
    val watches = mutableListOf<Watch>()
    val alerts = mutableListOf<PriceAlert>()
    val cache = mutableMapOf<String, CacheEntry>()
    val favorites = mutableSetOf<Int>()
    val sales = mutableListOf<Sale>()
    private var nextId = 1L

    fun newId() = nextId++

    @Synchronized
    fun load() {
        if (!file.exists()) return
        val o = try { JSONObject(file.readText()) } catch (e: Exception) { return }
        nextId = o.optLong("nextId", 1)
        o.optJSONObject("settings")?.let { s ->
            settings.clientId = s.optString("clientId")
            settings.clientSecret = s.optString("clientSecret")
            settings.region = s.optString("region", "eu")
            settings.locale = s.optString("locale", "en_GB")
            settings.ruleset = s.optInt("ruleset", 1)
            settings.house = s.optLong("house")
            settings.houseName = s.optString("houseName")
            settings.wifiOnly = s.optBoolean("wifiOnly")
            settings.token = s.optString("token")
            settings.tokenExp = s.optLong("tokenExp")
            settings.lastCheck = s.optLong("lastCheck")
            settings.lastResult = s.optString("lastResult")
            settings.housesLoaded = s.optLong("housesLoaded")
            settings.compareHouse = s.optLong("compareHouse")
            settings.cutPercent = s.optDouble("cutPercent", 5.0)
            settings.undercutAlerts = s.optBoolean("undercutAlerts", true)
            settings.dealPercent = s.optInt("dealPercent", 30)
            settings.widgetText = s.optString("widgetText")
            settings.marketHourly = s.optBoolean("marketHourly", true)
            settings.marketWifiOnly = s.optBoolean("marketWifiOnly", false)
            settings.marketNotify = s.optBoolean("marketNotify", true)
            settings.lastMarketFetch = s.optLong("lastMarketFetch")
            s.optJSONObject("houses")?.let { h ->
                for (k in h.keys()) settings.houses[k.toLong()] = h.getString(k)
            }
        }
        watches.clear()
        o.optJSONArray("watches")?.let { a -> for (i in 0 until a.length()) watches.add(Watch.from(a.getJSONObject(i))) }
        alerts.clear()
        o.optJSONArray("alerts")?.let { a -> for (i in 0 until a.length()) alerts.add(PriceAlert.from(a.getJSONObject(i))) }
        favorites.clear()
        o.optJSONArray("favorites")?.let { a -> for (i in 0 until a.length()) favorites.add(a.getInt(i)) }
        sales.clear()
        o.optJSONArray("sales")?.let { a -> for (i in 0 until a.length()) sales.add(Sale.from(a.getJSONObject(i))) }
        cache.clear()
        o.optJSONObject("cache")?.let { c ->
            for (k in c.keys()) {
                val e = c.getJSONObject(k)
                val items = mutableSetOf<Int>()
                e.optJSONArray("items")?.let { for (i in 0 until it.length()) items.add(it.getInt(i)) }
                val list = mutableListOf<Listing>()
                e.optJSONArray("listings")?.let { for (i in 0 until it.length()) list.add(Listing.from(it.getJSONArray(i))) }
                cache[k] = CacheEntry(if (e.has("lastModified")) e.getString("lastModified") else null, items, list)
            }
        }
    }

    @Synchronized
    fun save() {
        val o = JSONObject()
        o.put("nextId", nextId)
        o.put("settings", JSONObject().apply {
            put("clientId", settings.clientId); put("clientSecret", settings.clientSecret)
            put("region", settings.region); put("locale", settings.locale); put("ruleset", settings.ruleset)
            put("house", settings.house); put("houseName", settings.houseName); put("wifiOnly", settings.wifiOnly)
            put("token", settings.token); put("tokenExp", settings.tokenExp)
            put("lastCheck", settings.lastCheck); put("lastResult", settings.lastResult)
            put("housesLoaded", settings.housesLoaded)
            put("compareHouse", settings.compareHouse); put("cutPercent", settings.cutPercent)
            put("undercutAlerts", settings.undercutAlerts); put("dealPercent", settings.dealPercent)
            put("widgetText", settings.widgetText)
            put("marketHourly", settings.marketHourly); put("marketWifiOnly", settings.marketWifiOnly)
            put("marketNotify", settings.marketNotify); put("lastMarketFetch", settings.lastMarketFetch)
            put("houses", JSONObject().apply { settings.houses.forEach { (k, v) -> put(k.toString(), v) } })
        })
        o.put("watches", JSONArray().apply { watches.forEach { put(it.toJson()) } })
        o.put("alerts", JSONArray().apply { alerts.forEach { put(it.toJson()) } })
        o.put("favorites", JSONArray().apply { favorites.forEach { put(it) } })
        o.put("sales", JSONArray().apply { sales.takeLast(2000).forEach { put(it.toJson()) } })
        o.put("cache", JSONObject().apply {
            cache.forEach { (k, e) ->
                put(k, JSONObject().apply {
                    if (e.lastModified != null) put("lastModified", e.lastModified)
                    put("items", JSONArray().apply { e.items.forEach { put(it) } })
                    put("listings", JSONArray().apply { e.listings.forEach { put(it.toJson()) } })
                })
            }
        })
        val tmp = File(file.path + ".tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(file)
    }

    companion object {
        @Volatile private var instance: Store? = null

        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(File(context.applicationContext.filesDir, "data.json")).also {
                it.load()
                instance = it
            }
        }
    }
}
