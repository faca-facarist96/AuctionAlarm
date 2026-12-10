package ch.auctionalarm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.auctionalarm.app.AppModel
import ch.auctionalarm.app.ItemDb
import ch.auctionalarm.app.Money
import ch.auctionalarm.app.PriceAlert
import ch.auctionalarm.app.Store
import ch.auctionalarm.app.Watch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Warn = Color(0xFFFF9F7A)
private val clock = SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY)

private class Pill(val text: String, val bg: Color, val fg: Color)

/** "Meine": what I sell and what I want to buy, one switch between them. */
@Composable
fun MeineScreen(onAdd: (sell: Boolean) -> Unit) {
    val context = LocalContext.current
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val v = AppModel.storeVersion + AppModel.itemsVersion
    val segment = AppModel.meineSegment
    var editing by remember { mutableStateOf<PriceAlert?>(null) }
    var removeWatch by remember { mutableStateOf<Watch?>(null) }
    var removeAlert by remember { mutableStateOf<PriceAlert?>(null) }

    LaunchedEffect(store.settings.house) { AppModel.loadMarket(context, force = false) }

    Column(Modifier.fillMaxSize()) {
        // segmented switch
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Segment("Ich verkaufe", segment == 0, Modifier.weight(1f)) { AppModel.meineSegment = 0 }
            Segment("Ich will kaufen", segment == 1, Modifier.weight(1f)) { AppModel.meineSegment = 1 }
        }

        Box(Modifier.weight(1f)) {
            if (segment == 0) SellList(onRemove = { removeWatch = it }) else BuyList(onEdit = { editing = it }, onRemove = { removeAlert = it })
        }

        Button(
            onClick = { onAdd(segment == 0) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) { Text(if (segment == 0) "+ Auktion eintragen" else "+ Preis-Alarm setzen", fontWeight = FontWeight.SemiBold) }
    }

    editing?.let { a -> AddAlertDialog(a.item, existing = a) { editing = null } }
    removeWatch?.let { w ->
        Confirm("${w.name} entfernen?", "Die App beobachtet diese Auktion dann nicht mehr.", onYes = {
            synchronized(store) { store.watches.remove(w); store.save() }
            AppModel.changed()
        }) { removeWatch = null }
    }
    removeAlert?.let { a ->
        Confirm("Alarm für ${a.name} löschen?", null, onYes = {
            synchronized(store) { store.alerts.remove(a); store.save() }
            AppModel.changed()
        }) { removeAlert = null }
    }
}

@Composable
private fun Segment(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(10.dp))
            .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontWeight = FontWeight.SemiBold,
            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Muted)
    }
}

@Composable
private fun Confirm(title: String, text: String?, onYes: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = if (text != null) { { Text(text) } } else null,
        confirmButton = { TextButton(onClick = { onYes(); onClose() }) { Text("Entfernen") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Abbrechen") } },
    )
}

@Composable
private fun SellList(onRemove: (Watch) -> Unit) {
    val context = LocalContext.current
    val store = Store.get(context)
    val watches = synchronized(store) { store.watches.sortedWith(compareBy<Watch>({ !it.active }, { -it.added })) }
    val cut = store.settings.cutPercent / 100.0
    if (watches.isEmpty()) {
        Hint("Noch nichts eingetragen",
            "Trag ein, was du ins Auktionshaus gestellt hast. Du bekommst eine Meldung, wenn es verkauft oder unterboten wird.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Du bekommst eine Meldung, wenn etwas verkauft oder unterboten wird.",
                style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(start = 4.dp))
        }
        items(watches, key = { it.id }) { w ->
            val (pill, note) = when {
                w.status == "sold" -> Pill("Verkauft", Color(0xFF183A24), Positive) to
                    "+${Money.format(w.unit * w.lastQty * (1 - cut))} nach Gebühr · ${clock.format(Date(w.finished * 1000))}"
                w.status == "maybe" -> Pill("Verkauft?", Color(0xFF3A3018), Gold) to "verkauft oder abgelaufen"
                w.status == "expired" -> Pill("Abgelaufen", MaterialTheme.colorScheme.surfaceContainerHighest, Muted) to "nicht verkauft"
                w.status == "unmatched" -> Pill("Nicht gefunden", Color(0xFF4A2418), Warn) to "Menge oder Preis stimmt nicht ganz"
                w.apiId == 0L -> Pill("Wird gesucht", MaterialTheme.colorScheme.surfaceContainerHighest, Muted) to
                    "erscheint nach der nächsten Aktualisierung"
                w.undercut >= 0 -> Pill("Unterboten", Color(0xFF4A2418), Warn) to
                    "Jemand verkauft für ${Money.format(w.undercut)}"
                else -> Pill("Läuft", MaterialTheme.colorScheme.surfaceContainerHighest, Color(0xFFCFC4B6)) to
                    (if (w.expires > 0) "läuft bis ${clock.format(Date(w.expires * 1000))}" else "im Auktionshaus")
            }
            Row2(w.item, w.name, "${w.lastQty.takeIf { w.active } ?: w.qty} Stück · ${Money.format(w.unit)} pro Stück",
                note, pill, dim = !w.active, onClick = null, onRemove = { onRemove(w) })
        }
        if (watches.any { !it.active }) {
            item {
                TextButton(onClick = {
                    synchronized(store) { store.watches.removeAll { !it.active }; store.save() }
                    AppModel.changed()
                }) { Text("Erledigte ausblenden") }
            }
        }
    }
}

@Composable
private fun BuyList(onEdit: (PriceAlert) -> Unit, onRemove: (PriceAlert) -> Unit) {
    val context = LocalContext.current
    val store = Store.get(context)
    val alerts = synchronized(store) { store.alerts.toList() }
    val market = AppModel.market
    if (alerts.isEmpty()) {
        Hint("Keine Preis-Alarme",
            "Sag der App, wie viel du für ein Item zahlen willst. Sie meldet sich, sobald es jemand so günstig anbietet.")
        return
    }
    if (store.settings.house == 0L) {
        Hint("Auktionshaus fehlt", "Preis-Alarme brauchen ein gewähltes Auktionshaus (Zahnrad → Einstellungen).")
        return
    }
    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Du bekommst eine Meldung, sobald jemand zu deinem Preis anbietet. Antippen zum Ändern.",
                style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(start = 4.dp))
        }
        val sorted = alerts.map { a ->
            val m = market.firstOrNull { it.item == a.item }
            val now = m?.minUnit ?: a.lowest.takeIf { it >= 0 }
            val qty = m?.offers?.filter { it.unit <= a.maxUnit + 0.5 }?.sumOf { it.qty } ?: a.qtyBelow
            Triple(a, now, qty)
        }.sortedByDescending { it.third > 0 }
        items(sorted, key = { it.first.id }) { (a, now, qty) ->
            val (pill, note) = when {
                qty > 0 -> Pill("Jetzt da!", Color(0xFF183A24), Positive) to "$qty Stück für ${Money.format(now ?: a.maxUnit)} im Angebot"
                now != null && now > 0 -> Pill("Wartet", MaterialTheme.colorScheme.surfaceContainerHighest, Color(0xFFCFC4B6)) to
                    "jetzt ${Money.format(now)} – noch %.0f %% zu teuer".format((now - a.maxUnit) / now * 100)
                else -> Pill("Wartet", MaterialTheme.colorScheme.surfaceContainerHighest, Color(0xFFCFC4B6)) to "zurzeit nicht im Angebot"
            }
            Row2(a.item, a.name, "Mein Preis: ${Money.format(a.maxUnit)} pro Stück", note, pill,
                dim = false, onClick = { onEdit(a) }, onRemove = { onRemove(a) })
        }
    }
}

@Composable
private fun Row2(itemId: Int, name: String, line: String, note: String, pill: Pill, dim: Boolean,
                 onClick: (() -> Unit)?, onRemove: () -> Unit) {
    val info = ItemDb[itemId]
    Card(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ItemIcon(itemId, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(info?.name ?: name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (dim) Muted else qualityColor(info?.quality))
                Text(line, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(note, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(pill.text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = pill.fg,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(pill.bg).padding(horizontal = 10.dp, vertical = 5.dp))
                IconButton(onClick = onRemove) { Icon(Icons.Default.Delete, "Entfernen", tint = Muted) }
            }
        }
    }
}

@Composable
private fun Hint(title: String, text: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(text, color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    }
}
