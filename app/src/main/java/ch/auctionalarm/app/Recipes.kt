package ch.auctionalarm.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Recipe(val id: Int, val name: String, val output: Int, val outputQty: Double, val reagents: List<Pair<Int, Int>>)

class Profession(val id: Int, val name: String)

/** Professions and recipes from Blizzard, cached on the phone. */
object Recipes {
    private val recipes = HashMap<Int, Recipe>()
    private val tierRecipes = HashMap<String, List<Int>>()   // "prof/tier" -> recipe ids
    private var professions: List<Profession> = emptyList()
    private val tiers = HashMap<Int, List<Profession>>()
    private var file: File? = null

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "recipes.json")
        file = f
        if (!f.exists()) return
        try {
            val o = JSONObject(f.readText())
            o.optJSONObject("recipes")?.let { r ->
                for (k in r.keys()) {
                    val e = r.getJSONObject(k)
                    val reag = e.getJSONArray("r")
                    recipes[k.toInt()] = Recipe(k.toInt(), e.getString("n"), e.getInt("o"), e.getDouble("q"),
                        (0 until reag.length()).map { reag.getJSONArray(it).let { a -> a.getInt(0) to a.getInt(1) } })
                }
            }
            o.optJSONObject("tiers")?.let { t ->
                for (k in t.keys()) {
                    val a = t.getJSONArray(k)
                    tierRecipes[k] = (0 until a.length()).map { a.getInt(it) }
                }
            }
        } catch (e: Exception) {
            // rebuild
        }
    }

    @Synchronized
    private fun save() {
        val f = file ?: return
        val o = JSONObject()
        o.put("recipes", JSONObject().apply {
            for ((id, r) in recipes) put(id.toString(), JSONObject().apply {
                put("n", r.name); put("o", r.output); put("q", r.outputQty)
                put("r", JSONArray().apply { r.reagents.forEach { (i, q) -> put(JSONArray().apply { put(i); put(q) }) } })
            })
        })
        o.put("tiers", JSONObject().apply { for ((k, v) in tierRecipes) put(k, JSONArray(v)) })
        f.writeText(o.toString())
    }

    private fun named(o: JSONObject?, fallback: String): String {
        val n = o?.opt("name")
        return when (n) {
            is String -> n
            is JSONObject -> n.optString("en_GB").ifEmpty { n.optString("en_US", fallback) }
            else -> fallback
        }
    }

    suspend fun professions(api: Api): List<Profession> = withContext(Dispatchers.IO) {
        if (professions.isNotEmpty()) return@withContext professions
        val o = api.staticJson("/data/wow/profession/index")
        val arr = o.optJSONArray("professions") ?: JSONArray()
        professions = (0 until arr.length()).mapNotNull { i ->
            val p = arr.optJSONObject(i) ?: return@mapNotNull null
            Profession(p.optInt("id"), named(p, "Beruf ${p.optInt("id")}"))
        }.sortedBy { it.name }
        professions
    }

    suspend fun tiers(api: Api, profession: Int): List<Profession> = withContext(Dispatchers.IO) {
        tiers[profession]?.let { return@withContext it }
        val o = api.staticJson("/data/wow/profession/$profession")
        val arr = o.optJSONArray("skill_tiers") ?: JSONArray()
        val list = (0 until arr.length()).mapNotNull { i ->
            val t = arr.optJSONObject(i) ?: return@mapNotNull null
            Profession(t.optInt("id"), named(t, "Stufe ${t.optInt("id")}"))
        }
        tiers[profession] = list
        list
    }

    /** All recipes of a skill tier, loading details that are not cached yet. */
    suspend fun recipes(api: Api, profession: Int, tier: Int, onProgress: suspend (Int, Int) -> Unit): List<Recipe> =
        withContext(Dispatchers.IO) {
            val key = "$profession/$tier"
            val ids = tierRecipes[key] ?: run {
                val o = api.staticJson("/data/wow/profession/$profession/skill-tier/$tier")
                val cats = o.optJSONArray("categories") ?: JSONArray()
                val list = mutableListOf<Int>()
                for (i in 0 until cats.length()) {
                    val rs = cats.optJSONObject(i)?.optJSONArray("recipes") ?: continue
                    for (j in 0 until rs.length()) rs.optJSONObject(j)?.optInt("id")?.let { list.add(it) }
                }
                tierRecipes[key] = list
                list
            }
            val missing = ids.filter { it !in recipes }
            val gate = Semaphore(8)
            var done = 0
            missing.chunked(40).forEach { chunk ->
                coroutineScope {
                    chunk.map { id ->
                        async {
                            gate.withPermit {
                                try {
                                    loadRecipe(api, id)?.let { r -> synchronized(this@Recipes) { recipes[id] = r } }
                                } catch (e: Exception) {
                                    // skip
                                }
                            }
                        }
                    }.awaitAll()
                }
                done += chunk.size
                onProgress(done, missing.size)
            }
            if (missing.isNotEmpty() || ids.isNotEmpty()) save()
            ids.mapNotNull { recipes[it] }
        }

    private fun loadRecipe(api: Api, id: Int): Recipe? {
        val o = api.staticJson("/data/wow/recipe/$id")
        val crafted = o.optJSONObject("crafted_item") ?: o.optJSONObject("horde_crafted_item")
            ?: o.optJSONObject("alliance_crafted_item") ?: return null
        val qtyObj = o.optJSONObject("crafted_quantity")
        val qty = when {
            qtyObj == null -> 1.0
            qtyObj.has("value") -> qtyObj.optDouble("value", 1.0)
            else -> (qtyObj.optDouble("minimum", 1.0) + qtyObj.optDouble("maximum", 1.0)) / 2
        }
        val arr = o.optJSONArray("reagents") ?: JSONArray()
        val reagents = (0 until arr.length()).mapNotNull { i ->
            val r = arr.optJSONObject(i) ?: return@mapNotNull null
            val item = r.optJSONObject("reagent")?.optInt("id") ?: return@mapNotNull null
            item to r.optInt("quantity", 1)
        }
        return Recipe(id, named(o, "Rezept $id"), crafted.optInt("id"), qty, reagents)
    }
}
