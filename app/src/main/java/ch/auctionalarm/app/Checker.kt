package ch.auctionalarm.app

import android.content.Context
import kotlin.math.abs

/**
 * One check: download the auction snapshot of the chosen house, compare it with
 * the user's auctions and price alerts, and send notifications.
 */
object Checker {
    private const val GRACE_BEFORE_EXPIRY = 45 * 60L
    private const val UNMATCHED_GIVE_UP = 4 * 3600L
    private val lock = Any()

    class Event(val title: String, val line: String, val sale: Boolean)

    fun run(context: Context): String {
        synchronized(lock) { return check(context) }
    }

    private fun check(context: Context): String {
        val store = Store.get(context)
        ItemDb.init(context)
        val api = Api(store)
        val now = Api.now()
        val events = mutableListOf<Event>()

        val (active, alerts, house) = synchronized(store) {
            Triple(store.watches.filter { it.active }, store.alerts.toList(), store.settings.house)
        }
        val favorites = synchronized(store) { store.favorites.toSet() }
        if (active.isEmpty() && alerts.isEmpty() && (favorites.isEmpty() || house == 0L)) {
            return finish(store, "Nichts zu prüfen.", events, context)
        }

        // which houses to download
        val houses = mutableSetOf<Long>()
        if (house != 0L) {
            houses.add(house)
        } else {
            if (active.none { it.apiId == 0L }) {
                return finish(store, "Bitte in den Einstellungen dein Auktionshaus wählen.", events, context)
            }
            val all = synchronized(store) {
                if (store.settings.houses.isEmpty() || store.settings.housesLoaded < now - 86400) null
                else store.settings.houses.keys.toList()
            } ?: api.houses().also { h ->
                synchronized(store) {
                    store.settings.houses = h
                    store.settings.housesLoaded = now
                }
            }.keys.toList()
            houses.addAll(all)
        }

        val wanted = (active.map { it.item } + alerts.map { it.item } + favorites).toSet()
        val snapshots = mutableMapOf<Long, List<Listing>>()
        for (h in houses) snapshots[h] = fetchHouse(api, store, h, wanted)

        synchronized(store) {
            // ---- my auctions
            val claimed = store.watches.filter { it.active && it.apiId != 0L }.map { it.apiId }.toMutableSet()
            for (w in store.watches.filter { it.active }) {
                if (w.apiId != 0L) {
                    val snap = snapshots[house] ?: snapshots.values.flatten()
                    val cur = snap.firstOrNull { it.id == w.apiId }
                    if (cur != null) {
                        if (cur.qty < w.lastQty) {
                            val sold = w.lastQty - cur.qty
                            events.add(Event("Teilverkauf: ${w.name}", "${w.name} ×$sold – ${Money.format(w.unit * sold)}", true))
                            store.sales.add(Sale(w.item, w.name, sold, w.unit, w.buyUnit, now, true))
                        }
                        w.lastQty = cur.qty
                        w.lastTimeLeft = cur.timeLeft
                        // undercut: someone else offers the same item cheaper
                        val rival = snap.filter { it.item == w.item && it.id != w.apiId && it.unit < w.unit - 0.5 }
                            .minByOrNull { it.unit }
                        if (rival == null) {
                            w.undercut = -1.0
                        } else if (w.undercut < 0 || rival.unit < w.undercut - 0.5) {
                            w.undercut = rival.unit
                            if (store.settings.undercutAlerts) {
                                events.add(Event("Unterboten: ${w.name}",
                                    "${w.name}: jemand bietet ${rival.qty} Stück für ${Money.format(rival.unit)} an (du: ${Money.format(w.unit)})",
                                    false))
                            }
                        }
                        continue
                    }
                    w.status = verdict(w, now)
                    w.finished = now
                    if (w.status == "sold" || w.status == "maybe") {
                        store.sales.add(Sale(w.item, w.name, w.lastQty, w.unit, w.buyUnit, now, w.status == "sold"))
                    }
                    val line = "${w.name} ×${w.lastQty} – ${Money.format(w.unit * w.lastQty)}"
                    when (w.status) {
                        "sold" -> events.add(Event("Verkauft: ${w.name}", line, true))
                        "maybe" -> events.add(Event("Verkauft oder abgelaufen: ${w.name}", line, true))
                        else -> events.add(Event("Abgelaufen: ${w.name}", line, false))
                    }
                    continue
                }
                // not found yet: look for a matching listing, newest first
                var best: Pair<Long, Listing>? = null
                for ((h, snap) in snapshots) {
                    for (l in snap) {
                        if (l.id in claimed || l.item != w.item || l.qty != w.qty) continue
                        if (!priceMatches(w, l)) continue
                        if (best == null || l.id > best.second.id) best = Pair(h, l)
                    }
                }
                if (best != null) {
                    val (h, l) = best
                    w.apiId = l.id
                    w.lastQty = l.qty
                    w.lastTimeLeft = l.timeLeft
                    claimed.add(l.id)
                    if (store.settings.house == 0L) {
                        store.settings.house = h
                        store.settings.houseName = store.settings.houses[h] ?: "Auktionshaus $h"
                    }
                } else if (now - w.added > UNMATCHED_GIVE_UP || (w.expires != 0L && w.expires < now)) {
                    w.status = "unmatched"
                    w.finished = now
                }
            }

            // ---- price alerts
            val chosen = store.settings.house
            val market = if (chosen != 0L) snapshots[chosen].orEmpty() else emptyList()
            for (a in store.alerts) {
                val offers = market.filter { it.item == a.item }
                val cheapest = offers.minByOrNull { it.unit }
                if (cheapest == null) {
                    a.lowest = -1.0; a.lowestQty = 0; a.qtyBelow = 0
                    continue
                }
                a.lowest = cheapest.unit
                a.lowestQty = offers.filter { abs(it.unit - cheapest.unit) < 0.5 }.sumOf { it.qty }
                val below = offers.filter { it.unit <= a.maxUnit + 0.5 }
                a.qtyBelow = below.sumOf { it.qty }
                if (below.isNotEmpty() && cheapest.id != a.notifiedAuction) {
                    a.notifiedAuction = cheapest.id
                    a.lastHit = now
                    events.add(Event("Preis-Alarm: ${a.name}",
                        "${a.name}: ${a.qtyBelow} Stück für höchstens ${Money.format(a.maxUnit)} im Angebot – " +
                            "günstigstes ${Money.format(cheapest.unit)}", false))
                }
            }
        }

        // price history for the items fetched in the chosen house
        val chosenHouse = synchronized(store) { store.settings.house }
        snapshots[chosenHouse]?.let { snap ->
            val rows = snap.groupBy { it.item }.map { (item, ls) -> Triple(item, ls.minOf { it.unit }, ls.sumOf { it.qty }) }
            try { History.get(context).record(chosenHouse, now, rows) } catch (e: Exception) { }
            synchronized(store) { store.settings.widgetText = widgetText(store, snap, now) }
        }

        val sold = events.count { it.sale }
        val msg = if (sold > 0) "$sold Verkauf/Verkäufe gemeldet." else "Keine neuen Verkäufe."
        return finish(store, msg, events, context)
    }

    private fun finish(store: Store, msg: String, events: List<Event>, context: Context): String {
        synchronized(store) {
            store.settings.lastCheck = Api.now()
            store.settings.lastResult = msg
            store.save()
        }
        Notifier.send(context, events)
        AuctionWidget.updateAll(context)
        return msg
    }

    /** Text for the home-screen widget: today's sales and favourite prices. */
    private fun widgetText(store: Store, snap: List<Listing>, now: Long): String {
        val dayStart = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
        }.timeInMillis / 1000
        val today = store.sales.filter { it.time >= dayStart }
        val sb = StringBuilder()
        sb.append("Heute verkauft: ").append(Money.format(today.sumOf { it.net(store.settings.cutPercent) }))
            .append(" (").append(today.size).append(")")
        val byItem = snap.groupBy { it.item }
        for (fav in store.favorites.take(6)) {
            val min = byItem[fav]?.minOf { it.unit }
            val name = store.watches.firstOrNull { it.item == fav }?.name
                ?: store.alerts.firstOrNull { it.item == fav }?.name ?: ItemDb.name(fav)
            sb.append("\n").append(name).append(": ").append(if (min != null) Money.format(min) else "–")
        }
        return sb.toString()
    }

    fun recordError(context: Context, e: Exception) {
        val store = Store.get(context)
        synchronized(store) {
            store.settings.lastCheck = Api.now()
            store.settings.lastResult = "Fehler: ${e.message ?: e.javaClass.simpleName}"
            store.save()
        }
    }

    private fun fetchHouse(api: Api, store: Store, house: Long, wanted: Set<Int>): List<Listing> {
        val base = "/data/wow/ruleset/${store.settings.ruleset}/auctions/$house"
        val out = mutableListOf<Listing>()
        for (path in listOf(base, "$base/commodities")) {
            val cached = synchronized(store) { store.cache[path] }
            val ims = if (cached != null && cached.items.containsAll(wanted)) cached.lastModified else null
            val result = api.listings(path, wanted, ims)
            if (result == null && cached != null) {
                out.addAll(cached.listings.filter { it.item in wanted })
                continue
            }
            val (list, lastModified) = result ?: Pair(emptyList(), null)
            synchronized(store) { store.cache[path] = CacheEntry(lastModified, wanted, list) }
            out.addAll(list)
        }
        return out
    }

    private fun priceMatches(w: Watch, l: Listing): Boolean {
        if (w.unit <= 0) return true
        return abs(l.unit - w.unit) <= 1.0 || abs(l.total - w.unit * w.qty) <= 1.0 || abs(l.total - w.unit) <= 1.0
    }

    private fun verdict(w: Watch, now: Long): String {
        if (w.expires != 0L) return if (now < w.expires - GRACE_BEFORE_EXPIRY) "sold" else "expired"
        return when (w.lastTimeLeft.uppercase()) {
            "LONG", "VERY_LONG" -> "sold"
            "SHORT" -> "expired"
            else -> "maybe"
        }
    }
}
