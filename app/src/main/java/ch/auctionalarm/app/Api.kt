package ch.auctionalarm.app

import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONObject
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ApiException(message: String, val code: Int = 0) : Exception(message)

class ItemHit(val id: Int, val name: String)

/** Blizzard Battle.net Game Data API for WoW Forever. Call from a background thread. */
class Api(private val store: Store) {

    private val s get() = store.settings

    private fun token(): String {
        synchronized(store) {
            if (s.token.isNotEmpty() && s.tokenExp > now() + 300) return s.token
        }
        if (s.clientId.isBlank() || s.clientSecret.isBlank()) {
            throw ApiException("Client ID und Secret fehlen (Einstellungen).")
        }
        val conn = URL("https://oauth.battle.net/token").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 20_000
        conn.readTimeout = 30_000
        val auth = Base64.encodeToString("${s.clientId.trim()}:${s.clientSecret.trim()}".toByteArray(), Base64.NO_WRAP)
        conn.setRequestProperty("Authorization", "Basic $auth")
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        conn.outputStream.use { it.write("grant_type=client_credentials".toByteArray()) }
        val code = conn.responseCode
        if (code != 200) {
            conn.disconnect()
            throw ApiException("Blizzard-Anmeldung fehlgeschlagen ($code). Client ID und Secret prüfen.", code)
        }
        val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        synchronized(store) {
            s.token = json.getString("access_token")
            s.tokenExp = now() + json.optLong("expires_in", 3600)
            store.save()
        }
        return s.token
    }

    private fun open(path: String, kind: String, query: String = "", ifModifiedSince: String? = null,
                     region: String = s.region): HttpURLConnection {
        val url = "https://$region.api.blizzard.com$path?namespace=$kind-forever-$region&locale=${s.locale}$query"
        for (attempt in 0..1) {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 20_000
            conn.readTimeout = 120_000
            conn.setRequestProperty("Authorization", "Bearer ${token()}")
            if (ifModifiedSince != null) conn.setRequestProperty("If-Modified-Since", ifModifiedSince)
            val code = conn.responseCode
            if (code == 401 && attempt == 0) {
                conn.disconnect()
                synchronized(store) { s.token = ""; s.tokenExp = 0 }
                continue
            }
            return conn
        }
        throw ApiException("Blizzard-API: Anmeldung abgelehnt")
    }

    private fun getJson(path: String, kind: String, query: String = ""): JSONObject {
        val conn = open(path, kind, query)
        val code = conn.responseCode
        if (code != 200) {
            conn.disconnect()
            throw ApiException("Blizzard-API antwortet $code für $path", code)
        }
        return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
    }

    /** Auction houses of the ruleset: id -> name. */
    fun houses(): LinkedHashMap<Long, String> {
        val o = getJson("/data/wow/ruleset/${s.ruleset}/auctions/", "dynamic")
        val out = linkedMapOf<Long, String>()
        val arr = o.optJSONArray("auctions") ?: return out
        for (i in 0 until arr.length()) {
            val h = arr.optJSONObject(i) ?: continue
            val id = h.optLong("id", -1)
            if (id < 0) continue
            val name = when (val n = h.opt("name")) {
                is String -> n
                is JSONObject -> n.optString("en_GB", n.optString("en_US", "Auktionshaus $id"))
                else -> "Auktionshaus $id"
            }
            out[id] = name
        }
        return out
    }

    /** Find items by name (or a numeric item ID). */
    fun searchItems(query: String): List<ItemHit> {
        val q = query.trim()
        q.toIntOrNull()?.let { id ->
            // Some items are missing from Blizzard's Forever item database (404) but are
            // still traded; the ID alone is enough for prices and alarms.
            val info = try { itemInfo(id) } catch (e: Exception) { null }
            return listOf(ItemHit(id, info?.name ?: "Item $id"))
        }
        val enc = URLEncoder.encode(q, "UTF-8")
        val o = getJson("/data/wow/search/item", "static", "&name.${s.locale}=$enc&orderby=id&_pageSize=50")
        val out = mutableListOf<ItemHit>()
        val results = o.optJSONArray("results") ?: return out
        for (i in 0 until results.length()) {
            val data = results.optJSONObject(i)?.optJSONObject("data") ?: continue
            val id = data.optInt("id", -1)
            if (id < 0) continue
            out.add(ItemHit(id, nameOf(data.opt("name")) ?: "Item $id"))
        }
        // exact and shorter names first
        return out.sortedWith(compareBy({ !it.name.equals(q, true) }, { !it.name.startsWith(q, true) }, { it.name.length }))
    }

    private fun nameOf(n: Any?): String? = when (n) {
        is String -> n
        is JSONObject -> n.optString(s.locale).ifEmpty { n.optString("en_GB").ifEmpty { n.optString("en_US") } }.ifEmpty { null }
        else -> null
    }

    /**
     * Item or commodity auctions of one house, keeping only the wanted items.
     * Returns null when unchanged since [ifModifiedSince].
     */
    fun listings(path: String, wanted: Set<Int>, ifModifiedSince: String?): Pair<List<Listing>, String?>? {
        val out = mutableListOf<Listing>()
        val (changed, lastModified) = streamAuctions(path, ifModifiedSince) { l ->
            if (l.item in wanted) out.add(l)
        }
        return if (changed) Pair(out, lastModified) else null
    }

    /**
     * Streams every auction of [path] to [onAuction] without keeping the whole
     * response in memory. Returns (false, ...) when unchanged since [ifModifiedSince].
     */
    fun streamAuctions(path: String, ifModifiedSince: String?, onAuction: (Listing) -> Unit): Pair<Boolean, String?> {
        val conn = open(path, "dynamic", "", ifModifiedSince)
        val code = conn.responseCode
        if (code == 304) {
            conn.disconnect()
            return Pair(false, ifModifiedSince)
        }
        if (code == 404) {
            conn.disconnect()
            return Pair(true, null)
        }
        if (code != 200) {
            conn.disconnect()
            throw ApiException("Blizzard-API antwortet $code", code)
        }
        val lastModified = conn.getHeaderField("Last-Modified")
        JsonReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { r ->
            r.beginObject()
            while (r.hasNext()) {
                if (r.nextName() == "auctions" && r.peek() == JsonToken.BEGIN_ARRAY) {
                    r.beginArray()
                    while (r.hasNext()) readAuction(r)?.let(onAuction)
                    r.endArray()
                } else {
                    r.skipValue()
                }
            }
            r.endObject()
        }
        return Pair(true, lastModified)
    }

    /**
     * Name, quality, vendor prices and class of an item. Blizzard's Forever item
     * database is incomplete in some regions, so this falls back to the other
     * region and then to the item search before giving up.
     */
    fun itemInfo(id: Int): ItemInfo? {
        val regions = listOf(s.region) + listOf("eu", "us").filter { it != s.region }
        for (region in regions) {
            val conn = open("/data/wow/item/$id", "static", region = region)
            val code = conn.responseCode
            if (code == 200) {
                val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                return parseItem(id, o)
            }
            conn.disconnect()
            if (code != 404) throw ApiException("Blizzard-API antwortet $code", code)
        }
        // last try: the search index sometimes knows items the item endpoint does not
        try {
            val o = getJson("/data/wow/search/item", "static", "&id=$id")
            val data = o.optJSONArray("results")?.optJSONObject(0)?.optJSONObject("data")
            if (data != null) return parseItem(id, data)
        } catch (e: Exception) {
            // ignore
        }
        // many Forever items are hidden by Blizzard; Wowhead's tooltip data knows them once a player saw one
        wowheadInfo(id)?.let { return it }
        // unknown everywhere: keep the ID, prices still work from the auction house
        return ItemInfo("Item $id", "COMMON", null, 0, 0, -1, -1)
    }

    /** Name, quality and icon from Wowhead's public tooltip data for WoW Forever. */
    private fun wowheadInfo(id: Int): ItemInfo? {
        val urls = listOf(
            "https://nether.wowhead.com/forever/tooltip/item/$id?locale=0",
            "https://nether.wowhead.com/tooltip/item/$id?dataEnv=forever&locale=0",
        )
        for (u in urls) {
            try {
                val conn = URL(u).openConnection() as HttpURLConnection
                conn.connectTimeout = 10_000
                conn.readTimeout = 10_000
                conn.setRequestProperty("User-Agent", "AuctionAlarm/1.0 (Android)")
                if (conn.responseCode != 200) { conn.disconnect(); continue }
                val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val name = o.optString("name")
                if (name.isBlank() || o.has("error")) continue
                val quality = when (o.optInt("quality", 1)) {
                    0 -> "POOR"; 2 -> "UNCOMMON"; 3 -> "RARE"; 4 -> "EPIC"; 5 -> "LEGENDARY"; 6 -> "ARTIFACT"; 7 -> "HEIRLOOM"
                    else -> "COMMON"
                }
                val icon = o.optString("icon").takeIf { it.isNotBlank() }
                    ?.let { "https://wow.zamimg.com/images/wow/icons/large/${it.lowercase()}.jpg" } ?: ""
                return ItemInfo(name, quality, icon, 0, 0, -1, -1)
            } catch (e: Exception) {
                // try the next form
            }
        }
        return null
    }

    private fun parseItem(id: Int, o: JSONObject): ItemInfo {
        val quality = o.optJSONObject("quality")?.optString("type") ?: "COMMON"
        val sell = o.optLong("sell_price",
            o.optJSONObject("preview_item")?.optJSONObject("sell_price")?.optLong("value", 0) ?: 0)
        return ItemInfo(
            nameOf(o.opt("name")) ?: "Item $id", quality, null,
            sell = maxOf(sell, 0),
            buy = maxOf(o.optLong("purchase_price", 0), 0),
            cls = o.optJSONObject("item_class")?.optInt("id", -1) ?: -1,
            sub = o.optJSONObject("item_subclass")?.optInt("id", -1) ?: -1,
        )
    }

    /** Generic GET for small JSON documents (static namespace). */
    fun staticJson(path: String): JSONObject = getJson(path, "static")

    /** Icon URL of an item, or "" if it has none. */
    fun itemIcon(id: Int): String {
        var conn = open("/data/wow/media/item/$id", "static")
        var code = conn.responseCode
        if (code == 404) {
            conn.disconnect()
            conn = open("/data/wow/media/item/$id", "static", region = if (s.region == "us") "eu" else "us")
            code = conn.responseCode
        }
        if (code != 200) {
            conn.disconnect()
            if (code == 404) return ""
            throw ApiException("Blizzard-API antwortet $code", code)
        }
        val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        val assets = o.optJSONArray("assets") ?: return ""
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            if (a.optString("key") == "icon") return a.optString("value")
        }
        return ""
    }

    private fun readAuction(r: JsonReader): Listing? {
        var id = 0L
        var item = 0
        var qty = 1
        var unit: Double? = null
        var buyout: Double? = null
        var bid: Double? = null
        var timeLeft = ""
        if (r.peek() != JsonToken.BEGIN_OBJECT) {
            r.skipValue(); return null
        }
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            if (r.peek() == JsonToken.NULL) {
                r.nextNull(); continue
            }
            when (name) {
                "id" -> id = r.nextLong()
                "item" -> {
                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                        r.beginObject()
                        while (r.hasNext()) {
                            if (r.nextName() == "id" && r.peek() == JsonToken.NUMBER) item = r.nextInt() else r.skipValue()
                        }
                        r.endObject()
                    } else if (r.peek() == JsonToken.NUMBER) {
                        item = r.nextInt()
                    } else r.skipValue()
                }
                "quantity" -> qty = r.nextInt()
                "unit_price" -> unit = r.nextDouble()
                "buyout" -> buyout = r.nextDouble()
                "bid" -> bid = r.nextDouble()
                "time_left" -> timeLeft = r.nextString()
                else -> r.skipValue()
            }
        }
        r.endObject()
        if (item == 0) return null
        val total = buyout ?: unit?.let { it * qty } ?: bid ?: 0.0
        val u = unit ?: if (qty > 0) total / qty else total
        return Listing(id, item, qty, u, total, timeLeft)
    }

    companion object {
        fun now() = System.currentTimeMillis() / 1000
    }
}
