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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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

private class Deal(val m: MarketItem, val reference: Double, val profit: Double, val percent: Double)

/** Items offered clearly below their usual price, or below what a vendor pays. */
@Composable
fun DealsScreen(onAddAlert: (Int) -> Unit, onAddWatch: (Int) -> Unit) {
    val context = LocalContext.current
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val v = AppModel.storeVersion
    var vendorMode by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<MarketItem?>(null) }
    val threshold = store.settings.dealPercent / 100.0
    val cut = store.settings.cutPercent / 100.0

    LaunchedEffect(store.settings.house) { AppModel.loadMarket(context, force = false) }

    val market = AppModel.market
    val typical = AppModel.typical
    val itemsVersion = AppModel.itemsVersion
    val deals = remember(market, typical, itemsVersion, vendorMode, threshold) {
        if (vendorMode) {
            market.mapNotNull { m ->
                val sell = ItemDb[m.item]?.sell ?: return@mapNotNull null
                if (sell <= 0 || m.minUnit >= sell) return@mapNotNull null
                val qtyBelow = m.offers.filter { it.unit < sell }.sumOf { it.qty }
                Deal(m, sell.toDouble(), (sell - m.minUnit) * qtyBelow.coerceAtLeast(1), (sell - m.minUnit) / sell * 100)
            }.sortedByDescending { it.profit }
        } else {
            market.mapNotNull { m ->
                val t = typical[m.item] ?: return@mapNotNull null
                if (t <= 0 || m.minUnit > t * (1 - threshold)) return@mapNotNull null
                val cheap = m.offers.filter { it.unit <= t * (1 - threshold) }
                val profit = cheap.sumOf { (t * (1 - cut) - it.unit) * it.qty }
                Deal(m, t, profit, (t - m.minUnit) / t * 100)
            }.filter { it.profit > 0 }.sortedByDescending { it.profit }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !vendorMode, onClick = { vendorMode = false }, label = { Text("Unter Marktwert") })
            FilterChip(selected = vendorMode, onClick = { vendorMode = true }, label = { Text("Unter Händlerpreis") })
        }
        Text(
            if (vendorMode) "Kaufen und direkt beim NPC-Händler verkaufen – ohne Risiko."
            else "Mindestens ${store.settings.dealPercent} % unter dem üblichen Preis der letzten 7 Tage. " +
                "Gewinn geschätzt nach ${"%.0f".format(store.settings.cutPercent)} % Auktionshaus-Gebühr.",
            color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (!vendorMode && AppModel.historyHours < 3) {
            Text("Für Schnäppchen braucht die App erst etwas Preisverlauf: Öffne den Markt ein paar Mal über den Tag verteilt " +
                "(bisher ${AppModel.historyHours} Messpunkte).",
                color = Gold, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
        }
        if (store.settings.house == 0L) {
            Text("Bitte zuerst in den Einstellungen dein Auktionshaus wählen.", color = Gold, modifier = Modifier.padding(16.dp))
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(deals, key = { it.m.item }) { d ->
                DealRow(d) { selected = d.m }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 72.dp))
            }
            if (deals.isEmpty() && market.isNotEmpty()) {
                item { Text("Gerade keine Schnäppchen.", color = Muted, modifier = Modifier.padding(16.dp)) }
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
private fun DealRow(d: Deal, onClick: () -> Unit) {
    val info = ItemDb[d.m.item]
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ItemIcon(d.m.item)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(info?.name ?: "Item ${d.m.item}", color = qualityColor(info?.quality), fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                MoneyText(d.m.minUnit, MaterialTheme.typography.bodySmall)
                Text("  statt  ", color = Muted, style = MaterialTheme.typography.bodySmall)
                MoneyText(d.reference, MaterialTheme.typography.bodySmall, bold = false)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("−%.0f %%".format(d.percent), color = Positive, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("+", color = Positive, style = MaterialTheme.typography.bodySmall)
                MoneyText(d.profit, MaterialTheme.typography.bodySmall, bold = false)
            }
        }
    }
}
