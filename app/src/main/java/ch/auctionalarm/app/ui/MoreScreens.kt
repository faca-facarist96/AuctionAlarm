package ch.auctionalarm.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.auctionalarm.app.Api
import ch.auctionalarm.app.AppModel
import ch.auctionalarm.app.ItemDb
import ch.auctionalarm.app.Profession
import ch.auctionalarm.app.Recipe
import ch.auctionalarm.app.Recipes
import ch.auctionalarm.app.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class MorePage(val title: String) {
    MENU("Mehr Werkzeuge"), SETTINGS("Einstellungen"), ANALYSIS("Marktanalyse"), PROFIT("Verdienst"),
    CRAFT("Berufe-Rechner"), COMPARE("Fraktionsvergleich")
}

@Composable
fun MoreMenu(open: (MorePage) -> Unit, openLeather: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        MenuRow(Icons.Default.Settings, "Einstellungen", "Blizzard-Zugang, Auktionshaus, Hintergrund") { open(MorePage.SETTINGS) }
        MenuRow(Icons.Default.Star, "Verdienst", "Was du verkauft und verdient hast") { open(MorePage.PROFIT) }
        MenuRow(Icons.Default.Info, "Marktanalyse", "Bestseller, Umsatz, Preistrends, Flip-Ideen") { open(MorePage.ANALYSIS) }
        MenuRow(Icons.Default.Build, "Berufe-Rechner", "Was lohnt sich zu craften?") { open(MorePage.CRAFT) }
        MenuRow(Icons.Default.Face, "Kürschnerei-Preise", "Leder, Felle und Schuppen im Markt") { openLeather() }
        MenuRow(Icons.Default.ShoppingCart, "Fraktionsvergleich", "Preise im Horde- und im neutralen Auktionshaus") { open(MorePage.COMPARE) }
        Text("Tipp: Halte auf dem Startbildschirm deines Handys gedrückt → Widgets → AuctionAlarm, um Verkäufe und " +
            "Favoriten-Preise direkt zu sehen.", color = Muted, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(20.dp))
    }
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Gold, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Text("›", color = Muted, style = MaterialTheme.typography.titleLarge)
    }
}

// ------------------------------------------------------------------------------ profit

@Composable
fun ProfitScreen() {
    val context = LocalContext.current
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val v = AppModel.storeVersion + AppModel.itemsVersion
    val cut = store.settings.cutPercent
    val ranges = listOf("Heute" to 0, "7 Tage" to 7, "30 Tage" to 30, "Alles" to 100000)
    var range by rememberSaveable { mutableStateOf(1) }
    val sales = synchronized(store) { store.sales.toList() }
    val since = if (ranges[range].second == 0) {
        java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
        }.timeInMillis / 1000
    } else Api.now() - ranges[range].second * 86400L
    val list = sales.filter { it.time >= since }.sortedByDescending { it.time }
    val gross = list.sumOf { it.gross() }
    val net = list.sumOf { it.net(cut) }
    val withCost = list.filter { it.buyUnit > 0 }
    val profit = withCost.sumOf { it.profit(cut) }
    val fmt = SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY)

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ranges.forEachIndexed { i, (l, _) -> FilterChip(selected = range == i, onClick = { range = i }, label = { Text(l) }) }
            }
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SumRow("Verkäufe", null, "${list.size}")
                    SumRow("Umsatz", gross)
                    SumRow("Nach %.0f %% Gebühr".format(cut), net)
                    if (withCost.isNotEmpty()) SumRow("Gewinn (wo Einkaufspreis bekannt)", profit)
                }
            }
            if (list.isNotEmpty()) {
                Text("Top-Items", style = MaterialTheme.typography.titleSmall, color = Muted,
                    modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 4.dp))
                list.groupBy { it.item }.map { (item, ss) -> item to ss.sumOf { it.net(cut) } }
                    .sortedByDescending { it.second }.take(5).forEach { (item, sum) ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            ItemIcon(item, 32.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(ItemDb.name(item), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = qualityColor(ItemDb[item]?.quality))
                            MoneyText(sum, MaterialTheme.typography.bodyMedium)
                        }
                    }
                Text("Alle Verkäufe", style = MaterialTheme.typography.titleSmall, color = Muted,
                    modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 4.dp))
            } else {
                Text("Noch keine Verkäufe in diesem Zeitraum. Verkäufe aus «Meine Auktionen» werden automatisch verbucht.",
                    color = Muted, modifier = Modifier.padding(16.dp))
            }
        }
        items(list) { s ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${s.name} ×${s.qty}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(fmt.format(Date(s.time * 1000)) + if (s.sure) "" else " · evtl. abgelaufen",
                        color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                MoneyText(s.net(cut), MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun SumRow(label: String, copper: Double?, text: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Muted)
        if (copper != null) MoneyText(copper, MaterialTheme.typography.titleMedium) else Text(text ?: "", fontWeight = FontWeight.SemiBold)
    }
}

// ------------------------------------------------------------------------------ crafting

private class Calc(val recipe: Recipe, val cost: Double?, val revenue: Double?, val missing: List<Int>)

@Composable
fun CraftScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = Store.get(context)
    val api = remember { Api(store) }
    var professions by remember { mutableStateOf<List<Profession>>(emptyList()) }
    var prof by rememberSaveable { mutableStateOf(-1) }
    var tiers by remember { mutableStateOf<List<Profession>>(emptyList()) }
    var tier by rememberSaveable { mutableStateOf(-1) }
    var recipes by remember { mutableStateOf<List<Recipe>>(emptyList()) }
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var onlyPriced by rememberSaveable { mutableStateOf(true) }
    val cut = store.settings.cutPercent / 100.0

    LaunchedEffect(Unit) {
        Recipes.init(context)
        AppModel.loadMarket(context, force = false)
        try {
            professions = Recipes.professions(api)
            if (prof < 0) prof = professions.firstOrNull { it.name.contains("Leatherworking", true) }?.id
                ?: professions.firstOrNull()?.id ?: -1
        } catch (e: Exception) { error = e.message }
    }
    LaunchedEffect(prof) {
        if (prof < 0) return@LaunchedEffect
        try {
            tiers = Recipes.tiers(api, prof)
            if (tiers.none { it.id == tier }) tier = tiers.lastOrNull()?.id ?: -1
        } catch (e: Exception) { error = e.message }
    }
    LaunchedEffect(prof, tier) {
        if (prof < 0 || tier < 0) return@LaunchedEffect
        recipes = emptyList()
        try {
            recipes = Recipes.recipes(api, prof, tier) { d, t -> withContext(Dispatchers.Main) { progress = if (d >= t) null else d to t } }
            progress = null
            val ids = recipes.flatMap { r -> r.reagents.map { it.first } + r.output }
            ItemDb.loadNames(api, ids) { _, _ -> withContext(Dispatchers.Main) { AppModel.itemsVersion++ } }
        } catch (e: Exception) { error = e.message; progress = null }
    }

    val market = AppModel.market
    val itemsVersion = AppModel.itemsVersion
    val calcs = remember(recipes, market, itemsVersion, onlyPriced) {
        val prices = market.associate { it.item to it.minUnit }
        recipes.map { r ->
            val missing = mutableListOf<Int>()
            var cost = 0.0
            for ((item, qty) in r.reagents) {
                val p = prices[item] ?: ItemDb[item]?.buy?.takeIf { it > 0 }?.toDouble()
                if (p == null) missing.add(item) else cost += p * qty
            }
            val sell = prices[r.output]?.let { it * (1 - cut) } ?: ItemDb[r.output]?.sell?.takeIf { it > 0 }?.toDouble()
            Calc(r, if (missing.isEmpty()) cost else null, sell?.let { it * r.outputQty }, missing)
        }.filter { !onlyPriced || (it.cost != null && it.revenue != null) }
            .sortedByDescending { c -> if (c.cost != null && c.revenue != null) c.revenue - c.cost else -Double.MAX_VALUE }
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                professions.forEach { p -> FilterChip(selected = prof == p.id, onClick = { prof = p.id }, label = { Text(p.name) }) }
            }
            if (tiers.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tiers.forEach { t -> FilterChip(selected = tier == t.id, onClick = { tier = t.id }, label = { Text(t.name) }) }
                }
            }
            Row(Modifier.padding(horizontal = 12.dp)) {
                FilterChip(selected = onlyPriced, onClick = { onlyPriced = !onlyPriced }, label = { Text("Nur mit Preisen") })
            }
            Text("Kosten = günstigste Materialien im Auktionshaus (sonst Händlerpreis). Erlös = Verkaufspreis nach Gebühr.",
                color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            progress?.let { (d, t) ->
                Column(Modifier.padding(16.dp)) {
                    LinearProgressIndicator(progress = { d.toFloat() / t }, modifier = Modifier.fillMaxWidth())
                    Text("Rezepte werden geladen ($d / $t) – nur beim ersten Mal", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
            error?.let { Text("Fehler: $it", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
            if (store.settings.house == 0L) Text("Für Preise bitte ein Auktionshaus wählen.", color = Gold, modifier = Modifier.padding(16.dp))
        }
        items(calcs, key = { it.recipe.id }) { c -> CraftRow(c) }
    }
}

@Composable
private fun CraftRow(c: Calc) {
    var open by remember { mutableStateOf(false) }
    val profit = if (c.cost != null && c.revenue != null) c.revenue - c.cost else null
    Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ItemIcon(c.recipe.output, 38.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(ItemDb[c.recipe.output]?.name ?: c.recipe.name, color = qualityColor(ItemDb[c.recipe.output]?.quality),
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Kosten ", color = Muted, style = MaterialTheme.typography.bodySmall)
                    if (c.cost != null) MoneyText(c.cost, MaterialTheme.typography.bodySmall, bold = false) else Text("?", color = Muted)
                    Text("  Erlös ", color = Muted, style = MaterialTheme.typography.bodySmall)
                    if (c.revenue != null) MoneyText(c.revenue, MaterialTheme.typography.bodySmall, bold = false) else Text("?", color = Muted)
                }
            }
            if (profit != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (profit >= 0) "Gewinn" else "Verlust", style = MaterialTheme.typography.labelSmall,
                        color = if (profit >= 0) Positive else MaterialTheme.colorScheme.error)
                    MoneyText(kotlin.math.abs(profit), MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (open) {
            Spacer(Modifier.height(6.dp))
            c.recipe.reagents.forEach { (item, qty) ->
                Row(Modifier.padding(start = 50.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    ItemIcon(item, 22.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("$qty × ${ItemDb.name(item)}", style = MaterialTheme.typography.bodySmall,
                        color = if (item in c.missing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

// ------------------------------------------------------------------------------ compare

@Composable
fun CompareScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val v = AppModel.storeVersion
    val s = store.settings
    var direction by rememberSaveable { mutableStateOf(0) }   // 0 = buy there, sell here; 1 = buy here, sell there
    val other = s.compareHouse
    val houses = s.houses.toList().filter { it.first != s.house }

    LaunchedEffect(s.house) { AppModel.loadMarket(context, force = false) }
    LaunchedEffect(other) { if (other != 0L && AppModel.compareHouse != other) AppModel.loadCompare(context, other) }

    val here = AppModel.market
    val there = AppModel.compare
    val itemsVersion = AppModel.itemsVersion
    val cut = s.cutPercent / 100.0
    val rows = remember(here, there, direction, itemsVersion) {
        val hereMap = here.associateBy { it.item }
        there.mapNotNull { t ->
            val h = hereMap[t.item] ?: return@mapNotNull null
            val (buy, sell) = if (direction == 0) t.minUnit to h.minUnit else h.minUnit to t.minUnit
            val gain = sell * (1 - cut) - buy
            if (gain <= 0) null else Triple(t.item, buy to sell, gain)
        }.sortedByDescending { it.third / it.second.first }
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Text("Vergleichshaus", style = MaterialTheme.typography.titleSmall, color = Muted,
                modifier = Modifier.padding(start = 16.dp, top = 10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                houses.forEach { (id, name) ->
                    FilterChip(selected = other == id, onClick = {
                        synchronized(store) { s.compareHouse = id; store.save() }
                        AppModel.changed()
                    }, label = { Text("$name · $id") })
                }
            }
            if (houses.isEmpty()) {
                Text("Erst in den Einstellungen speichern, damit die Auktionshäuser geladen werden.", color = Gold,
                    modifier = Modifier.padding(16.dp))
            }
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = direction == 0, onClick = { direction = 0 }, label = { Text("Dort kaufen → hier verkaufen") })
                FilterChip(selected = direction == 1, onClick = { direction = 1 }, label = { Text("Hier kaufen → dort verkaufen") })
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Gewinn nach ${"%.0f".format(s.cutPercent)} % Gebühr, pro Stück. Neutrale Häuser haben oft höhere Gebühren.",
                    color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                if (other != 0L) {
                    OutlinedButton(enabled = !AppModel.compareLoading,
                        onClick = { scope.launch { AppModel.loadCompare(context, other) } }) {
                        Icon(Icons.Default.Refresh, null)
                    }
                }
            }
            if (AppModel.compareLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            AppModel.compareError?.let { Text("Fehler: $it", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
            if (s.house == 0L) Text("Bitte zuerst dein eigenes Auktionshaus wählen.", color = Gold, modifier = Modifier.padding(16.dp))
        }
        items(rows, key = { it.first }) { (item, prices, gain) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ItemIcon(item, 38.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(ItemDb.name(item), color = qualityColor(ItemDb[item]?.quality), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MoneyText(prices.first, MaterialTheme.typography.bodySmall, bold = false)
                        Text("  →  ", color = Muted)
                        MoneyText(prices.second, MaterialTheme.typography.bodySmall, bold = false)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("+%.0f %%".format(gain / prices.first * 100), color = Positive, fontWeight = FontWeight.Bold)
                    MoneyText(gain, MaterialTheme.typography.bodySmall)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 66.dp))
        }
    }
}
