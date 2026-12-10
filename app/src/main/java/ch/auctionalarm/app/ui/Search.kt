@file:OptIn(ExperimentalMaterial3Api::class)

package ch.auctionalarm.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ch.auctionalarm.app.AppModel
import ch.auctionalarm.app.ItemDb
import ch.auctionalarm.app.MarketItem
import ch.auctionalarm.app.Store
import kotlinx.coroutines.launch

/** Market categories by WoW item class / subclass. */
enum class Category(val label: String, val test: (cls: Int, sub: Int) -> Boolean) {
    ALL("Alles", { _, _ -> true }),
    LEATHER("Leder & Felle", { c, s -> c == 7 && s == 6 }),
    CLOTH("Stoff", { c, s -> c == 7 && s == 5 }),
    HERB("Kräuter", { c, s -> c == 7 && s == 9 }),
    METAL("Erz & Barren", { c, s -> c == 7 && s == 7 }),
    ELEMENTAL("Elementar", { c, s -> c == 7 && s == 10 }),
    ENCHANT("Verzauberung", { c, s -> c == 7 && s == 12 }),
    COOKING("Fleisch & Fisch", { c, s -> c == 7 && s == 8 }),
    GEAR("Ausrüstung", { c, _ -> c == 2 || c == 4 }),
    CONSUMABLE("Tränke & Essen", { c, _ -> c == 0 }),
    RECIPE("Rezepte", { c, _ -> c == 9 }),
}

private enum class Order(val label: String) { POPULAR("Meistgehandelt"), CHEAP("Günstigste zuerst"), NAME("Name A–Z") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(onAddAlert: (Int) -> Unit, onAddWatch: (Int) -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val sv = AppModel.storeVersion
    val house = store.settings.house

    var query by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(Order.POPULAR) }
    var showFilter by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<MarketItem?>(null) }
    val preset = AppModel.searchPreset
    val category = Category.entries.firstOrNull { it.name == AppModel.marketCategory } ?: Category.ALL
    val favorites = synchronized(store) { store.favorites.toSet() }

    LaunchedEffect(house) { AppModel.loadMarket(context, force = false) }

    if (house == 0L) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Zuerst dein Auktionshaus wählen", style = MaterialTheme.typography.titleLarge)
            androidx.compose.material3.Button(onClick = onOpenSettings, modifier = Modifier.padding(top = 16.dp)) { Text("Einstellungen öffnen") }
        }
        return
    }

    val market = AppModel.market
    val typical = AppModel.typical
    val sales = AppModel.sales24
    val itemsVersion = AppModel.itemsVersion
    val list = remember(market, query, order, preset, category, favorites, typical, sales, itemsVersion) {
        val q = query.trim()
        var l: List<MarketItem> = when (preset) {
            "DEALS" -> AppModel.deals(store).map { it.m }
            "FAV" -> market.filter { it.item in favorites }
            else -> market
        }
        if (category != Category.ALL) l = l.filter { m -> ItemDb[m.item]?.let { category.test(it.cls, it.sub) } ?: false }
        if (q.isNotEmpty()) l = l.filter { ItemDb.name(it.item).contains(q, ignoreCase = true) || it.item.toString() == q }
        when {
            preset == "DEALS" && order == Order.POPULAR -> l     // already ranked
            order == Order.POPULAR -> l.sortedWith(compareByDescending<MarketItem> { sales[it.item] ?: 0 }.thenByDescending { it.count })
            order == Order.CHEAP -> l.sortedBy { it.minUnit }
            else -> l.sortedBy { ItemDb.name(it.item).lowercase() }
        }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Was suchst du? z. B. Leder") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, "Löschen") } },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = preset == "POPULAR", onClick = { AppModel.searchPreset = "POPULAR" }, label = { Text("Alle") })
            FilterChip(selected = preset == "DEALS", onClick = { AppModel.searchPreset = "DEALS" }, label = { Text("Günstiger als sonst") })
            FilterChip(selected = preset == "FAV", onClick = { AppModel.searchPreset = "FAV" }, label = { Text("★ Favoriten") })
            FilterChip(selected = category != Category.ALL || order != Order.POPULAR, onClick = { showFilter = true },
                label = { Text(if (category != Category.ALL) "Filter: ${category.label}" else "Filter") })
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    preset == "DEALS" -> "${list.size} Gelegenheiten"
                    preset == "FAV" -> "${list.size} Favoriten im Angebot"
                    order == Order.POPULAR -> "Meistgehandelt in den letzten 24 Stunden"
                    else -> "${list.size} Items"
                },
                style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.weight(1f),
            )
            if (AppModel.marketLoading) {
                CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
            } else {
                IconButton(onClick = { scope.launch { AppModel.loadMarket(context, force = true) } }) {
                    Icon(Icons.Default.Refresh, "Aktualisieren", tint = Muted)
                }
            }
        }
        AppModel.namesProgress?.let { (done, total) ->
            Column(Modifier.padding(horizontal = 20.dp)) {
                LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                Text("Itemnamen werden geladen … ($done / $total)", style = MaterialTheme.typography.labelSmall, color = Muted)
            }
        }
        AppModel.marketError?.let {
            Text("Konnte nicht laden: $it", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodySmall)
        }
        if (market.isEmpty() && AppModel.marketLoading) {
            Text("Auktionshaus wird geladen … beim ersten Mal dauert das etwas.", color = Muted, modifier = Modifier.padding(20.dp))
        } else if (list.isEmpty() && market.isNotEmpty()) {
            Text(
                when (preset) {
                    "FAV" -> "Noch keine Favoriten. Tippe ein Item an und dann auf den Stern."
                    "DEALS" -> if (AppModel.historyHours < 3) "Die App sammelt noch Preise – nach ein paar Stunden erscheinen hier Gelegenheiten."
                        else "Gerade nichts deutlich günstiger als sonst."
                    else -> "Nichts gefunden."
                },
                color = Muted, modifier = Modifier.padding(20.dp),
            )
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(list, key = { it.item }) { m ->
                val (note, color) = itemNote(m, typical[m.item], sales[m.item])
                ItemLine(m.item, m.minUnit, note, color, favorite = m.item in favorites) { selected = m }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 68.dp))
            }
        }
    }

    if (showFilter) {
        ModalBottomSheet(onDismissRequest = { showFilter = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Art", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Category.entries.forEach { c ->
                        FilterChip(selected = category == c, onClick = { AppModel.marketCategory = c.name }, label = { Text(c.label) })
                    }
                }
                Text("Reihenfolge", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Order.entries.forEach { o -> FilterChip(selected = order == o, onClick = { order = o }, label = { Text(o.label) }) }
                }
                androidx.compose.material3.Button(onClick = { showFilter = false }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp)) {
                    Text("Fertig")
                }
            }
        }
    }

    selected?.let { m ->
        ItemDetailSheet(m.item, m, onDismiss = { selected = null },
            onAlert = { selected = null; onAddAlert(m.item) },
            onWatch = { selected = null; onAddWatch(m.item) })
    }
}
