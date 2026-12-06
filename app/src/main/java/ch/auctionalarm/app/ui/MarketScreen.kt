@file:OptIn(ExperimentalMaterial3Api::class)

package ch.auctionalarm.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.auctionalarm.app.AppModel
import ch.auctionalarm.app.ItemDb
import ch.auctionalarm.app.MarketItem
import ch.auctionalarm.app.Store
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Sort(val label: String) { PRICE("Günstigste"), NAME("Name"), QTY("Menge"), OFFERS("Angebote") }

/** Market categories by WoW item class / subclass. */
enum class Category(val label: String, val test: (cls: Int, sub: Int) -> Boolean) {
    ALL("Alle", { _, _ -> true }),
    FAV("★ Favoriten", { _, _ -> true }),
    LEATHER("Leder & Felle", { c, s -> c == 7 && s == 6 }),
    HERB("Kräuter", { c, s -> c == 7 && s == 9 }),
    METAL("Erz & Stein", { c, s -> c == 7 && s == 7 }),
    CLOTH("Stoff", { c, s -> c == 7 && s == 5 }),
    ELEMENTAL("Elementar", { c, s -> c == 7 && s == 10 }),
    ENCHANT("Verzauberung", { c, s -> c == 7 && s == 12 }),
    COOKING("Fleisch & Fisch", { c, s -> c == 7 && s == 8 }),
    GEAR("Ausrüstung", { c, _ -> c == 2 || c == 4 }),
    CONSUMABLE("Verbrauchbar", { c, _ -> c == 0 }),
    RECIPE("Rezepte", { c, _ -> c == 9 }),
    OTHER("Sonstiges", { c, s -> c !in listOf(0, 2, 4, 9) && !(c == 7 && s in listOf(5, 6, 7, 8, 9, 10, 12)) }),
}

@Composable
fun MarketScreen(onAddAlert: (Int) -> Unit, onAddWatch: (Int) -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val sv = AppModel.storeVersion
    val house = store.settings.house

    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(Sort.PRICE) }
    var selected by remember { mutableStateOf<MarketItem?>(null) }
    val category = Category.entries.firstOrNull { it.name == AppModel.marketCategory } ?: Category.ALL
    val favorites = synchronized(store) { store.favorites.toSet() }

    LaunchedEffect(house) { AppModel.loadMarket(context, force = false) }

    if (house == 0L) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Kein Auktionshaus gewählt", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text("Wähle in den Einstellungen dein Auktionshaus, oder trag unter «Meine Auktionen» " +
                "eine laufende Auktion ein – die App findet es dann selbst.",
                color = Muted, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onOpenSettings) { Text("Einstellungen öffnen") }
        }
        return
    }

    val itemsVersion = AppModel.itemsVersion
    val market = AppModel.market
    val list = remember(market, query, sort, itemsVersion, category, favorites) {
        val q = query.trim()
        val inCategory = when (category) {
            Category.ALL -> market
            Category.FAV -> market.filter { it.item in favorites }
            else -> market.filter { m -> ItemDb[m.item]?.let { category.test(it.cls, it.sub) } ?: false }
        }
        val filtered = if (q.isEmpty()) inCategory else inCategory.filter {
            ItemDb.name(it.item).contains(q, ignoreCase = true) || it.item.toString() == q
        }
        when (sort) {
            Sort.PRICE -> filtered.sortedBy { it.minUnit }
            Sort.NAME -> filtered.sortedBy { ItemDb.name(it.item).lowercase() }
            Sort.QTY -> filtered.sortedByDescending { it.qty }
            Sort.OFFERS -> filtered.sortedByDescending { it.count }
        }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Item suchen …") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, "Löschen") }
            },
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
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Category.entries.forEach { c ->
                FilterChip(selected = category == c, onClick = { AppModel.marketCategory = c.name }, label = { Text(c.label) })
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Sortieren:", style = MaterialTheme.typography.labelMedium, color = Muted)
            Sort.entries.forEach { s ->
                FilterChip(selected = sort == s, onClick = { sort = s }, label = { Text(s.label) })
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val time = if (AppModel.marketTime > 0)
                SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(AppModel.marketTime * 1000)) else "–"
            Text("${list.size} von ${market.size} Items · Stand $time · ${store.settings.houseName.ifEmpty { "Haus $house" }}",
                style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (AppModel.marketLoading) {
                CircularProgressIndicator(Modifier.padding(12.dp).width(20.dp).height(20.dp), strokeWidth = 2.dp)
            } else {
                IconButton(onClick = { scope.launch { AppModel.loadMarket(context, force = true) } }) {
                    Icon(Icons.Default.Refresh, "Aktualisieren")
                }
            }
        }
        AppModel.namesProgress?.let { (done, total) ->
            Column(Modifier.padding(horizontal = 16.dp)) {
                LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                Text("Itemnamen werden geladen ($done / $total) – nur beim ersten Mal",
                    style = MaterialTheme.typography.labelSmall, color = Muted)
            }
        }
        AppModel.marketError?.let {
            Text("Fehler: $it", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodySmall)
        }
        if (market.isEmpty() && AppModel.marketLoading) {
            Text("Auktionshaus wird geladen … das kann beim ersten Mal etwas dauern.",
                color = Muted, modifier = Modifier.padding(16.dp))
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(list, key = { it.item }) { m ->
                MarketRow(m, m.item in favorites, AppModel.typical[m.item]) { selected = m }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 72.dp))
            }
        }
    }

    selected?.let { m ->
        ItemDetailSheet(m.item, m, onDismiss = { selected = null },
            onAlert = { selected = null; onAddAlert(m.item) },
            onWatch = { selected = null; onAddWatch(m.item) })
    }
}

@Composable
fun MarketRow(m: MarketItem, favorite: Boolean, typical: Double?, onClick: () -> Unit) {
    val info = ItemDb[m.item]
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ItemIcon(m.item)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text((if (favorite) "★ " else "") + (info?.name ?: "Item ${m.item}"), color = qualityColor(info?.quality),
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val trend = if (typical != null && typical > 0) {
                val d = (m.minUnit - typical) / typical * 100
                when {
                    d <= -10 -> " · ▼ %.0f %%".format(-d)
                    d >= 10 -> " · ▲ %.0f %%".format(d)
                    else -> ""
                }
            } else ""
            Text("${m.qty} Stück · ${m.count} ${if (m.count == 1) "Angebot" else "Angebote"}$trend",
                style = MaterialTheme.typography.bodySmall, color = if (trend.contains("▼")) Positive else Muted)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text("ab", style = MaterialTheme.typography.labelSmall, color = Muted)
            MoneyText(m.minUnit, MaterialTheme.typography.bodyMedium)
        }
    }
}

