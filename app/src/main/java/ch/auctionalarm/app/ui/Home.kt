package ch.auctionalarm.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.auctionalarm.app.AppModel
import ch.auctionalarm.app.ItemDb
import ch.auctionalarm.app.MarketItem
import ch.auctionalarm.app.Store

private val CardBg: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainer
private val Warn = Color(0xFFFF9F7A)

/** Start screen: what happened, what needs attention, what is worth a look. */
@Composable
fun HomeScreen(
    onOpenSell: () -> Unit,
    onOpenBuy: () -> Unit,
    onOpenDeals: () -> Unit,
    onOpenProfit: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddAlert: (Int) -> Unit,
    onAddWatch: (Int) -> Unit,
) {
    val context = LocalContext.current
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val v = AppModel.storeVersion + AppModel.itemsVersion
    val s = store.settings
    var selected by remember { mutableStateOf<MarketItem?>(null) }

    LaunchedEffect(s.house) { AppModel.loadMarket(context, force = false) }

    val cut = s.cutPercent
    val dayStart = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
    }.timeInMillis / 1000
    val (todaySales, watches, alerts) = synchronized(store) {
        Triple(store.sales.filter { it.time >= dayStart }, store.watches.filter { it.active }, store.alerts.toList())
    }
    val earned = todaySales.sumOf { it.net(cut) }
    val undercut = watches.count { it.undercut >= 0 }
    val market = AppModel.market
    val reached = alerts.count { a ->
        val m = market.firstOrNull { it.item == a.item }
        if (m != null) m.minUnit <= a.maxUnit + 0.5 else a.qtyBelow > 0
    }
    val deals = remember(market, AppModel.typical, AppModel.sales24, AppModel.itemsVersion) { AppModel.deals(store) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (s.clientId.isBlank() || s.house == 0L) {
            Card(colors = CardDefaults.cardColors(containerColor = Gold.copy(alpha = 0.15f)), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Noch nicht ganz eingerichtet", style = MaterialTheme.typography.titleMedium)
                    Text(if (s.clientId.isBlank()) "Trag deinen Blizzard-Zugang ein, damit die App Preise laden kann."
                        else "Wähle dein Auktionshaus, damit die App Preise laden kann.",
                        style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onOpenSettings) { Text("Jetzt einrichten") }
                }
            }
        }

        // earnings
        Card(
            Modifier.fillMaxWidth().clickable(onClick = onOpenProfit),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(18.dp),
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text("Heute verdient", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFCDBB98))
                MoneyText(earned, MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp))
                Text(
                    when (todaySales.size) { 0 -> "noch keine Verkäufe"; 1 -> "aus 1 Verkauf"; else -> "aus ${todaySales.size} Verkäufen" },
                    style = MaterialTheme.typography.bodyMedium, color = Color(0xFFCDBB98),
                )
            }
        }

        // what needs attention
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("Ich verkaufe", "${watches.size} ${if (watches.size == 1) "läuft" else "laufen"}",
                if (undercut > 0) "$undercut unterboten" else "alles in Ordnung",
                if (undercut > 0) Warn else Muted, Modifier.weight(1f), onOpenSell)
            Tile("Ich will kaufen", "${alerts.size} ${if (alerts.size == 1) "Alarm" else "Alarme"}",
                if (reached > 0) "$reached Preis erreicht" else "warten auf Preis",
                if (reached > 0) Positive else Muted, Modifier.weight(1f), onOpenBuy)
        }

        // opportunities
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Gute Gelegenheiten", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Gerade deutlich günstiger als sonst", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            if (deals.size > 3) TextButton(onClick = onOpenDeals) { Text("Alle ${deals.size}") }
        }
        Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(18.dp)) {
            if (deals.isEmpty()) {
                Text(
                    if (AppModel.historyHours < 3) "Die App sammelt noch Preise. Nach ein paar Stunden erscheinen hier die besten Gelegenheiten."
                    else "Gerade nichts deutlich unter dem üblichen Preis.",
                    color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(18.dp),
                )
            }
            deals.take(3).forEachIndexed { i, d ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ItemLine(d.m.item, d.m.minUnit,
                    if (d.vendor) "Händler zahlt mehr" else "%.0f %% günstiger als sonst".format(d.percent), Positive) { selected = d.m }
            }
        }

        val updated = AppModel.marketTime.takeIf { it > 0 } ?: s.lastMarketFetch
        if (updated > 0) {
            Text("Stand ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.GERMANY).format(java.util.Date(updated * 1000))} · " +
                s.houseName.ifEmpty { "Auktionshaus" },
                style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(start = 4.dp, bottom = 16.dp))
        }
    }

    selected?.let { m ->
        ItemDetailSheet(m.item, m, onDismiss = { selected = null },
            onAlert = { selected = null; onAddAlert(m.item) },
            onWatch = { selected = null; onAddWatch(m.item) })
    }
}

@Composable
private fun Tile(title: String, value: String, note: String, noteColor: Color, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = Muted)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(note, style = MaterialTheme.typography.bodySmall, color = noteColor, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** One item row: icon, name, a plain-language line, price on the right. */
@Composable
fun ItemLine(itemId: Int, price: Double?, note: String, noteColor: Color, favorite: Boolean = false, onClick: () -> Unit) {
    val info = ItemDb[itemId]
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ItemIcon(itemId, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text((if (favorite) "★ " else "") + (info?.name ?: ItemDb.name(itemId)), color = qualityColor(info?.quality),
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(note, style = MaterialTheme.typography.bodySmall, color = noteColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        if (price != null) MoneyText(price, MaterialTheme.typography.bodyLarge)
    }
}

/** Plain-language line for an item in a list. */
fun itemNote(m: MarketItem, typical: Double?, soldPerDay: Int?): Pair<String, Color> {
    if (typical != null && typical > 0) {
        val d = (m.minUnit - typical) / typical * 100
        if (d <= -10) return "%.0f %% günstiger als sonst".format(-d) to Positive
        if (d >= 15) return "%.0f %% teurer als sonst".format(d) to Color(0xFFFFB37A)
    }
    val sold = soldPerDay ?: 0
    return when {
        sold >= 100 -> "Verkauft sich sehr gut" to Muted
        sold >= 20 -> "Verkauft sich gut" to Muted
        else -> "${m.qty} Stück im Angebot" to Muted
    }
}
