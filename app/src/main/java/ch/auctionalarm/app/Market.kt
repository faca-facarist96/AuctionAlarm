package ch.auctionalarm.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Offer(val unit: Double, val qty: Int, val timeLeft: String)

/** Everything currently offered for one item. */
class MarketItem(val item: Int, val minUnit: Double, val qty: Int, val count: Int, val offers: List<Offer>)

/**
 * Downloads the full auction-house snapshot of the chosen house (gear and
 * commodities) and condenses it to one entry per item.
 */
object Market {
    private const val KEEP_OFFERS = 10

    private class Part(val lastModified: String?, val items: Map<Int, MarketItem>)

    private class Acc {
        var min = Double.MAX_VALUE
        var qty = 0
        var count = 0
        val offers = ArrayList<Offer>(KEEP_OFFERS + 1)

        fun add(l: Listing) {
            qty += l.qty
            count++
            if (l.unit < min) min = l.unit
            if (offers.size < KEEP_OFFERS || l.unit < offers.last().unit) {
                // merge equal prices so the list shows price steps
                val same = offers.indexOfFirst { kotlin.math.abs(it.unit - l.unit) < 0.5 }
                if (same >= 0) {
                    val o = offers[same]
                    offers[same] = Offer(o.unit, o.qty + l.qty, o.timeLeft)
                } else {
                    offers.add(Offer(l.unit, l.qty, l.timeLeft))
                    offers.sortBy { it.unit }
                    if (offers.size > KEEP_OFFERS) offers.removeAt(offers.size - 1)
                }
            }
        }
    }

    private fun file(context: Context, house: Long) = File(context.applicationContext.filesDir, "market_$house.json")

    /** Last saved snapshot, for a quick start. Returns (items, time). */
    fun cached(context: Context, house: Long): Pair<List<MarketItem>, Long> {
        val f = file(context, house)
        if (!f.exists()) return Pair(emptyList(), 0L)
        return try {
            val o = JSONObject(f.readText())
            val parts = listOf("items", "commodities").map { readPart(o.optJSONObject(it)) }
            Pair(combine(parts), o.optLong("time"))
        } catch (e: Exception) {
            Pair(emptyList(), 0L)
        }
    }

    private val refreshLock = Any()

    /** True if the last refresh got new data from Blizzard (not just "unchanged"). */
    @Volatile var lastChanged = false

    /** Downloads what changed and returns (items, time of the data). */
    fun refresh(context: Context, store: Store, house: Long): Pair<List<MarketItem>, Long> =
        synchronized(refreshLock) { doRefresh(context, store, house) }

    private fun doRefresh(context: Context, store: Store, house: Long): Pair<List<MarketItem>, Long> {
        val api = Api(store)
        val f = file(context, house)
        val old = try { if (f.exists()) JSONObject(f.readText()) else null } catch (e: Exception) { null }
        val base = "/data/wow/ruleset/${store.settings.ruleset}/auctions/$house"
        val keys = listOf("items" to base, "commodities" to "$base/commodities")
        val parts = mutableListOf<Part>()
        val out = JSONObject()
        var anyChanged = false
        for ((key, path) in keys) {
            val previous = old?.optJSONObject(key)
            val ims = previous?.optString("lastModified")?.ifEmpty { null }
            val acc = HashMap<Int, Acc>()
            val recs = ArrayList<Analysis.Rec>()
            val (changed, lastModified) = api.streamAuctions(path, ims) { l ->
                acc.getOrPut(l.item) { Acc() }.add(l)
                recs.add(Analysis.Rec(l.id, l.item, l.qty, l.unit, Analysis.timeLeftCode(l.timeLeft)))
            }
            if (changed) {
                try {
                    Analysis.process(context, house, key, recs, Api.now())
                } catch (e: Exception) {
                    // analysis is optional
                }
            }
            if (changed) anyChanged = true
            val part = if (!changed && previous != null) {
                readPart(previous)
            } else {
                Part(lastModified, acc.mapValues { (id, a) -> MarketItem(id, a.min, a.qty, a.count, a.offers.toList()) })
            }
            parts.add(part)
            out.put(key, writePart(part))
        }
        lastChanged = anyChanged
        val now = Api.now()
        out.put("time", now)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(out.toString())
        tmp.renameTo(f)
        return Pair(combine(parts), now)
    }

    private fun combine(parts: List<Part>): List<MarketItem> {
        val merged = HashMap<Int, MarketItem>()
        for (p in parts) {
            for ((id, m) in p.items) {
                val e = merged[id]
                merged[id] = if (e == null) m else MarketItem(id, minOf(e.minUnit, m.minUnit), e.qty + m.qty,
                    e.count + m.count, (e.offers + m.offers).sortedBy { it.unit }.take(KEEP_OFFERS))
            }
        }
        return merged.values.toList()
    }

    private fun writePart(p: Part) = JSONObject().apply {
        put("lastModified", p.lastModified ?: "")
        put("items", JSONArray().apply {
            for (m in p.items.values) {
                put(JSONArray().apply {
                    put(m.item); put(m.minUnit); put(m.qty); put(m.count)
                    put(JSONArray().apply { m.offers.forEach { o -> put(JSONArray().apply { put(o.unit); put(o.qty); put(o.timeLeft) }) } })
                })
            }
        })
    }

    private fun readPart(o: JSONObject?): Part {
        if (o == null) return Part(null, emptyMap())
        val map = HashMap<Int, MarketItem>()
        val arr = o.optJSONArray("items") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val a = arr.getJSONArray(i)
            val offersJson = a.getJSONArray(4)
            val offers = (0 until offersJson.length()).map {
                val x = offersJson.getJSONArray(it)
                Offer(x.getDouble(0), x.getInt(1), x.getString(2))
            }
            val id = a.getInt(0)
            map[id] = MarketItem(id, a.getDouble(1), a.getInt(2), a.getInt(3), offers)
        }
        return Part(o.optString("lastModified").ifEmpty { null }, map)
    }
}
