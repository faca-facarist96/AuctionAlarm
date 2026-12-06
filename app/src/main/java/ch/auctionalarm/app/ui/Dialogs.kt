@file:OptIn(ExperimentalMaterial3Api::class)

package ch.auctionalarm.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.key
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.auctionalarm.app.Api
import ch.auctionalarm.app.AppModel
import ch.auctionalarm.app.ItemDb
import ch.auctionalarm.app.ItemHit
import ch.auctionalarm.app.Money
import ch.auctionalarm.app.PriceAlert
import ch.auctionalarm.app.Store
import ch.auctionalarm.app.Watch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Search an item by name: first among known items, then online. */
@Composable
fun ItemPickerDialog(title: String, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var online by remember { mutableStateOf<List<ItemHit>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val itemsVersion = AppModel.itemsVersion

    val local = remember(query, itemsVersion) {
        val q = query.trim()
        if (q.length < 2) emptyList()
        else {
            val onMarket = AppModel.market.map { it.item }.toSet()
            ItemDb.all().entries
                .filter { it.value.name.contains(q, ignoreCase = true) }
                .sortedWith(compareBy({ it.key !in onMarket }, { !it.value.name.startsWith(q, true) }, { it.value.name.length }))
                .take(40)
                .map { ItemHit(it.key, it.value.name) }
        }
    }
    val typedId = query.trim().toIntOrNull()
    val results = (local + online.filter { o -> local.none { it.id == o.id } }).let { list ->
        if (typedId != null && list.none { it.id == typedId }) listOf(ItemHit(typedId, ItemDb[typedId]?.name ?: "Item-ID $typedId")) + list
        else list
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = query, onValueChange = { query = it; online = emptyList(); message = null },
                    placeholder = { Text("Name (englisch) oder Item-ID") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(results, key = { it.id }) { hit ->
                        Row(
                            Modifier.fillMaxWidth().clickable { ItemDb.add(hit.id, hit.name); onPick(hit.id) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ItemIcon(hit.id, 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(hit.name, color = qualityColor(ItemDb[hit.id]?.quality), maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                message?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(enabled = query.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val hits = withContext(Dispatchers.IO) { Api(Store.get(context)).searchItems(query) }
                        hits.forEach { ItemDb.add(it.id, it.name) }
                        online = hits
                        message = if (hits.isEmpty()) "Nichts gefunden. Tipp: Item-ID von wowhead.com eingeben." else null
                    } catch (e: Exception) {
                        message = "Online-Suche fehlgeschlagen (${e.message}). Tipp: Item-ID von wowhead.com eingeben."
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) "Suche …" else "Online suchen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun DialogTitle(itemId: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ItemIcon(itemId, 36.dp); Spacer(Modifier.width(10.dp))
        Text(ItemDb.name(itemId), color = qualityColor(ItemDb[itemId]?.quality), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun AddWatchDialog(itemId: Int, onDone: (added: Boolean) -> Unit) {
    val context = LocalContext.current
    val suggested = AppModel.market.firstOrNull { it.item == itemId }?.minUnit
    var qty by remember { mutableStateOf("1") }
    var price by remember { mutableStateOf(suggested) }
    var buy by remember { mutableStateOf<Double?>(null) }
    val hours = listOf(12, 24, 48, 0)
    val labels = listOf("12 h", "24 h", "48 h", "weiss nicht")
    var chosen by remember { mutableIntStateOf(1) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { onDone(false) },
        title = { DialogTitle(itemId) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Was hast du eingestellt? Menge und Preis müssen genau stimmen.", color = Muted,
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(qty, { qty = it.filter(Char::isDigit) }, label = { Text("Menge") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                MoneyInput("Preis pro Stück", suggested, { price = it })
                MoneyInput("Einkaufspreis pro Stück (optional, für Gewinn)", null, { buy = it })
                Text("Laufzeit", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    labels.forEachIndexed { i, l -> FilterChip(selected = chosen == i, onClick = { chosen = i }, label = { Text(l) }) }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = qty.toIntOrNull()
                val p = price
                if (n == null || n <= 0 || p == null || p <= 0) {
                    error = "Bitte Menge und Preis eintragen."
                    return@TextButton
                }
                val store = Store.get(context)
                val now = Api.now()
                synchronized(store) {
                    store.watches.add(Watch(store.newId(), itemId, ItemDb.name(itemId), n, p,
                        if (hours[chosen] > 0) now + hours[chosen] * 3600L else 0L, now, buyUnit = buy ?: 0.0))
                    store.save()
                }
                AppModel.changed()
                onDone(true)
                AppModel.scope.launch { AppModel.checkNow(context.applicationContext) }
            }) { Text("Hinzufügen") }
        },
        dismissButton = { TextButton(onClick = { onDone(false) }) { Text("Abbrechen") } },
    )
}

/** New price alarm for [itemId], or edit [existing]. */
@Composable
fun AddAlertDialog(itemId: Int, existing: PriceAlert? = null, onDone: (added: Boolean) -> Unit) {
    val context = LocalContext.current
    val m = AppModel.market.firstOrNull { it.item == itemId }
    val current = m?.minUnit
    val typical = AppModel.typical[itemId]
    val vendor = ItemDb[itemId]?.sell?.takeIf { it > 0 }?.toDouble()
    val start = existing?.maxUnit ?: current?.let { it * 0.9 }
    var price by remember { mutableStateOf(start) }
    var version by remember { mutableIntStateOf(0) }   // re-creates the input when a suggestion is tapped
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { onDone(false) },
        title = { DialogTitle(itemId) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PriceLine("Jetzt günstigstes", current, if (m != null) "${m.qty} Stück im Angebot" else "zurzeit nicht im Angebot")
                        PriceLine("Üblich (7 Tage)", typical, null)
                        if (vendor != null) PriceLine("Händler zahlt", vendor, null)
                    }
                }
                Text("Du bekommst eine Meldung, sobald jemand dieses Item für höchstens diesen Preis pro Stück einstellt.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
                key(version) { MoneyInput("Mein Wunschpreis pro Stück", price, { price = it }) }
                val base = current ?: typical
                if (base != null) {
                    Text("Schnellauswahl", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10, 20, 30, 50).forEach { pct ->
                            FilterChip(selected = false, onClick = { price = base * (100 - pct) / 100; version++ },
                                label = { Text("−$pct %") })
                        }
                        if (vendor != null) {
                            FilterChip(selected = false, onClick = { price = vendor; version++ }, label = { Text("Händlerpreis") })
                        }
                    }
                }
                price?.let { p ->
                    if (current != null && p >= current) {
                        Text("✔ Das gibt es schon jetzt zu diesem Preis – du wirst gleich benachrichtigt.",
                            color = Positive, style = MaterialTheme.typography.bodySmall)
                    } else if (current != null && current > 0) {
                        Text("Der Preis muss noch um %.0f %% fallen.".format((current - p) / current * 100),
                            color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val p = price
                if (p == null || p <= 0) {
                    error = "Bitte einen Preis eintragen."
                    return@TextButton
                }
                val store = Store.get(context)
                synchronized(store) {
                    if (existing != null) {
                        existing.maxUnit = p
                        existing.notifiedAuction = 0
                    } else {
                        store.alerts.add(PriceAlert(store.newId(), itemId, ItemDb.name(itemId), p))
                    }
                    store.save()
                }
                AppModel.changed()
                onDone(true)
                AppModel.scope.launch { AppModel.checkNow(context.applicationContext) }
            }) { Text(if (existing != null) "Speichern" else "Alarm setzen") }
        },
        dismissButton = { TextButton(onClick = { onDone(false) }) { Text("Abbrechen") } },
    )
}

@Composable
private fun PriceLine(label: String, copper: Double?, note: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Muted)
            note?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Muted) }
        }
        if (copper != null) MoneyText(copper, MaterialTheme.typography.bodyMedium) else Text("–", color = Muted)
    }
}
