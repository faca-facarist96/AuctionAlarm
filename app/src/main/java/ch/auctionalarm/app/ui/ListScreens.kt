package ch.auctionalarm.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.auctionalarm.app.AppModel
import ch.auctionalarm.app.ItemDb
import ch.auctionalarm.app.PriceAlert
import ch.auctionalarm.app.Store
import ch.auctionalarm.app.Watch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val fmt = SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY)

@Composable
private fun EmptyHint(title: String, text: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(text, color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun ItemCard(itemId: Int, onDelete: () -> Unit, dim: Boolean = false, content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            ItemIcon(itemId)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                val info = ItemDb[itemId]
                Text(info?.name ?: ItemDb.name(itemId), fontWeight = FontWeight.Medium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (dim) Muted else qualityColor(info?.quality))
                content()
            }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Entfernen", tint = Muted) }
        }
    }
}

@Composable
fun ProfitSummary(onOpen: () -> Unit) {
    val context = LocalContext.current
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val v = AppModel.storeVersion
    val cut = store.settings.cutPercent
    val now = ch.auctionalarm.app.Api.now()
    val sales = synchronized(store) { store.sales.toList() }
    val dayStart = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
    }.timeInMillis / 1000
    val today = sales.filter { it.time >= dayStart }.sumOf { it.net(cut) }
    val week = sales.filter { it.time >= now - 7 * 86400 }.sumOf { it.net(cut) }
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Heute eingenommen", style = MaterialTheme.typography.labelSmall, color = Muted)
                MoneyText(today, MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f)) {
                Text("Letzte 7 Tage", style = MaterialTheme.typography.labelSmall, color = Muted)
                MoneyText(week, MaterialTheme.typography.titleMedium)
            }
            Text("Details ›", color = Gold, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun WatchesScreen(onOpenProfit: () -> Unit) {
    val context = LocalContext.current
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val v = AppModel.storeVersion + AppModel.itemsVersion
    val watches = synchronized(store) { store.watches.sortedWith(compareBy<Watch>({ !it.active }, { -it.added })) }

    if (watches.isEmpty()) {
        Column {
            ProfitSummary(onOpenProfit)
            EmptyHint("Noch keine Auktionen",
            "Trag mit + ein, was du ins Auktionshaus gestellt hast – oder tippe im Markt auf ein Item. " +
                "Die App meldet sich, sobald es verkauft ist.")
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp)) {
        item { ProfitSummary(onOpenProfit) }
        items(watches, key = { it.id }) { w ->
            ItemCard(w.item, dim = !w.active, onDelete = {
                synchronized(store) { store.watches.remove(w); store.save() }
                AppModel.changed()
            }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${w.qty} × ", color = Muted)
                    MoneyText(w.unit, MaterialTheme.typography.bodyMedium)
                }
                val (label, color) = when (w.status) {
                    "sold" -> "✅ Verkauft ${fmt.format(Date(w.finished * 1000))}" to Positive
                    "maybe" -> "Verkauft oder abgelaufen" to Gold
                    "expired" -> "⏳ Abgelaufen" to Muted
                    "unmatched" -> "Nicht im Auktionshaus gefunden – Menge/Preis prüfen" to MaterialTheme.colorScheme.error
                    else -> if (w.apiId == 0L) "Wird gesucht … (Blizzard aktualisiert stündlich)" to Muted
                        else ("Im Auktionshaus · noch ${w.lastQty} Stück" +
                            (if (w.expires > 0) " · bis ${fmt.format(Date(w.expires * 1000))}" else "")) to Color(0xFFBFD7FF)
                }
                Text(label, color = color, style = MaterialTheme.typography.bodySmall)
                if (w.active && w.undercut >= 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("⚠ Unterboten: ab ", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        MoneyText(w.undercut, MaterialTheme.typography.bodySmall, bold = false)
                    }
                }
                if (w.buyUnit > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Gekauft für ", color = Muted, style = MaterialTheme.typography.bodySmall)
                        MoneyText(w.buyUnit, MaterialTheme.typography.bodySmall, bold = false)
                    }
                }
            }
        }
        if (watches.any { !it.active }) {
            item {
                TextButton(onClick = {
                    synchronized(store) { store.watches.removeAll { !it.active }; store.save() }
                    AppModel.changed()
                }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("Erledigte entfernen") }
            }
        }
        item {
            Text("Abgebrochene Auktionen hier löschen, sonst meldet die App sie als verkauft.",
                color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
        }
    }
}

@Composable
fun AlertsScreen() {
    val context = LocalContext.current
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val v = AppModel.storeVersion + AppModel.itemsVersion
    val alerts = synchronized(store) { store.alerts.toList() }
    val market = AppModel.market

    if (alerts.isEmpty()) {
        EmptyHint("Keine Preis-Alarme",
            "Mit + oder im Markt ein Item wählen und einen Höchstpreis festlegen. " +
                "Du bekommst eine Meldung, sobald es so günstig angeboten wird.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp)) {
        items(alerts, key = { it.id }) { a: PriceAlert ->
            ItemCard(a.item, onDelete = {
                synchronized(store) { store.alerts.remove(a); store.save() }
                AppModel.changed()
            }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Melden bei ≤ ", color = Muted)
                    MoneyText(a.maxUnit, MaterialTheme.typography.bodyMedium)
                }
                val now = market.firstOrNull { it.item == a.item }?.minUnit ?: a.lowest.takeIf { it >= 0 }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (now != null) {
                        Text("Aktuell ab ", color = Muted, style = MaterialTheme.typography.bodySmall)
                        MoneyText(now, MaterialTheme.typography.bodySmall, bold = false)
                        if (now <= a.maxUnit) Text("  ✔ im Rahmen", color = Positive, style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("Zurzeit nicht im Angebot", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
