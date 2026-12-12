package ch.auctionalarm.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class ItemInfo(
    val name: String,
    val quality: String,
    @Volatile var icon: String?,
    val sell: Long = -1,     // vendor pays (copper), -1 = not loaded yet
    val buy: Long = 0,       // vendor sells for (copper), 0 = not sold by vendors
    val cls: Int = -1,       // item class (7 = trade goods, 2 = weapon, 4 = armor, ...)
    val sub: Int = -1,       // item subclass
) {
    val complete get() = sell >= 0
}

/** Item names, qualities and icon URLs, cached on the phone (they never change). */
object ItemDb {
    private val items = ConcurrentHashMap<Int, ItemInfo>()
    private val iconRequests = ConcurrentHashMap<Int, Boolean>()
    private var file: File? = null
    @Volatile private var dirty = false

    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "items.json")
        file = f
        if (!f.exists()) return
        try {
            val o = JSONObject(f.readText())
            for (k in o.keys()) {
                val e = o.getJSONObject(k)
                items[k.toInt()] = ItemInfo(e.getString("n"), e.optString("q", "COMMON"),
                    if (e.has("i")) e.getString("i") else null,
                    e.optLong("s", -1), e.optLong("b", 0), e.optInt("c", -1), e.optInt("u", -1))
            }
        } catch (e: Exception) {
            // start fresh
        }
        // once: forget items cached without a name, so the new region fallback can find them
        val marker = File(context.applicationContext.filesDir, "items_v3")
        if (!marker.exists()) {
            items.entries.removeIf { it.value.name.startsWith("Item ") }
            dirty = true
            marker.writeText("1")
        }
    }

    operator fun get(id: Int): ItemInfo? = items[id]

    fun name(id: Int) = items[id]?.name ?: "Item $id"

    fun all(): Map<Int, ItemInfo> = items

    @Synchronized
    fun save() {
        val f = file ?: return
        if (!dirty) return
        val o = JSONObject()
        for ((id, info) in items) {
            o.put(id.toString(), JSONObject().apply {
                put("n", info.name); put("q", info.quality)
                info.icon?.let { put("i", it) }
                if (info.sell >= 0) { put("s", info.sell); put("b", info.buy); put("c", info.cls); put("u", info.sub) }
            })
        }
        val tmp = File(f.path + ".tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(f)
        dirty = false
    }

    /** Loads names for all [ids] that are not known yet. */
    suspend fun loadNames(api: Api, ids: Collection<Int>, onProgress: suspend (done: Int, total: Int) -> Unit) =
        withContext(Dispatchers.IO) {
            val missing = ids.distinct().filter { items[it]?.complete != true }
            if (missing.isEmpty()) return@withContext
            val gate = Semaphore(8)
            var done = 0
            missing.chunked(80).forEach { chunk ->
                coroutineScope {
                    chunk.map { id ->
                        async {
                            gate.withPermit {
                                try {
                                    api.itemInfo(id)?.let { info ->
                                        if (info.icon == null) info.icon = items[id]?.icon
                                        items[id] = info
                                        dirty = true
                                    }
                                } catch (e: Exception) {
                                    // try again next time
                                }
                            }
                        }
                    }.awaitAll()
                }
                done += chunk.size
                onProgress(done, missing.size)
                save()
            }
        }

    /** Icon URL for an item, fetched on first use. */
    suspend fun icon(api: Api, id: Int): String? = withContext(Dispatchers.IO) {
        val known = items[id]
        if (known?.icon != null) return@withContext known.icon!!.ifEmpty { null }
        if (iconRequests.putIfAbsent(id, true) != null) return@withContext null
        try {
            val url = api.itemIcon(id)
            val info = items[id]
            if (info != null) {
                info.icon = url
                dirty = true
            }
            url.ifEmpty { null }
        } catch (e: Exception) {
            null
        } finally {
            iconRequests.remove(id)
        }
    }

    fun add(id: Int, name: String) {
        if (!items.containsKey(id)) {
            items[id] = ItemInfo(name, "COMMON", null)
            dirty = true
        }
    }
}
