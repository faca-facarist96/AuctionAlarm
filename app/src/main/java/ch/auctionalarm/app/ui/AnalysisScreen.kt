package ch.auctionalarm.app.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.auctionalarm.app.Api
import ch.auctionalarm.app.AppModel
import ch.auctionalarm.app.History
import ch.auctionalarm.app.ItemDb
import ch.auctionalarm.app.MarketItem
import ch.auctionalarm.app.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class View(val label: String) {
    OVERVIEW("Übersicht"), BEST("Meistverkauft"), VOLUME("Umsatz"), FAST("Schnell weg"),
    TRENDS("Preistrends"), FLIPS("Flip-Ideen"), DEALS("Schnäppchen"), VENDOR("Unter Händlerpreis"),
}

/** One row of any analysis list: main value on the right, extra text below the name. */
private class Line(val item: Int, val sub: String, val copper: Double?, val badge: String?, val good: Boolean = true)

@Composable
fun AnalysisScreen(onAddAlert: (Int) -> Unit, onAddWatch: (Int) -> Unit) {
    val context = LocalContext.current
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val v = AppModel.storeVersion
    val house = store.settings.house
    var view by rememberSaveable { mutableStateOf(View.OVERVIEW) }
    var days by rememberSaveable { mutableStateOf(1) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var summary by remember { mutableStateOf<History.SalesSummary?>(null) }
    val cut = store.settings.cutPercent / 100.0
    val dealLimit = 1 - store.settings.dealPercent / 100.0

    LaunchedEffect(house) { AppModel.loadMarket(context, force = false) }
    LaunchedEffect(house, days, AppModel.marketTime) {
        if (house != 0L) summary = withContext(Dispatchers.IO) {
            History.get(context).sales(house, Api.now() - days * 86400L)
        }
    }

    if (house == 0L) {
        Text("Bitte zuerst unter Mehr → Einstellungen dein Auktionshaus wählen.", color = Gold, modifier = Modifier.padding(24.dp))
        return
    }

    val market = AppModel.market
    val byItem = remember(market) { market.associateBy { it.item } }
    val typical = AppModel.typical
    val itemsVersion = AppModel.itemsVersion
    val sales = summary?.items ?: emptyMap()
    val hours = summary?.hours ?: 0

    val lines: List<Line> = remember(view, market, typical, sales, itemsVersion, days) {
        when (view) {
            View.OVERVIEW -> emptyList()
            View.BEST -> sales.entries.filter { it.value.sold > 0 }.sortedByDescending { it.value.sold }.take(100).map { (item, s) ->
                Line(item, "${s.sold} verkauft · Ø ${ch.auctionalarm.app.Money.format(s.value / s.sold)}", s.value, "${s.sold}×")
            }
            View.VOLUME -> sales.entries.filter { it.value.value > 0 }.sortedByDescending { it.value.value }.take(100).map { (item, s) ->
                Line(item, "${s.sold} Stück verkauft", s.value, null)
            }
            View.FAST -> sales.entries.mapNotNull { (item, s) ->
                if (s.sold < 5) return@mapNotNull null
                val stock = byItem[item]?.qty ?: 0
                val rate = s.sold.toDouble() / (s.sold + stock)
                item to (rate to s)
            }.sortedByDescending { it.second.first }.take(100).map { (item, p) ->
                val (rate, s) = p
                Line(item, "${s.sold} verkauft · noch ${byItem[item]?.qty ?: 0} im Angebot", byItem[item]?.minUnit,
                    "%.0f %%".format(rate * 100))
            }
            View.TRENDS -> market.mapNotNull { m ->
                val t = typical[m.item] ?: return@mapNotNull null
                if (t <= 0) return@mapNotNull null
                m to (m.minUnit - t) / t * 100
            }.filter { kotlin.math.abs(it.second) >= 10 }.sortedByDescending { kotlin.math.abs(it.second) }.take(100).map { (m, d) ->
                Line(m.item, "üblich ${ch.auctionalarm.app.Money.format(typical[m.item] ?: 0.0)}", m.minUnit,
                    (if (d > 0) "▲ " else "▼ ") + "%.0f %%".format(kotlin.math.abs(d)), good = d < 0)
            }
            View.FLIPS -> market.mapNotNull { m ->
                val t = typical[m.item] ?: return@mapNotNull null
                val s = sales[m.item] ?: return@mapNotNull null
                if (s.sold < 3 || m.minUnit > t * 0.85) return@mapNotNull null
                val perDay = s.sold.toDouble() / days
                val cheapQty = m.offers.filter { it.unit <= t * 0.85 }.sumOf { it.qty }
                val qty = minOf(cheapQty.toDouble(), perDay).coerceAtLeast(1.0)
                val gain = (t * (1 - cut) - m.minUnit) * qty
                if (gain <= 0) null else Triple(m, gain, perDay)
            }.sortedByDescending { it.second }.take(100).map { (m, gain, perDay) ->
                Line(m.item, "ab ${ch.auctionalarm.app.Money.format(m.minUnit)} kaufen · üblich ${ch.auctionalarm.app.Money.format(typical[m.item] ?: 0.0)} · ~%.0f/Tag verkauft".format(perDay),
                    gain, "+")
            }
            View.DEALS -> market.mapNotNull { m ->
                val t = typical[m.item] ?: return@mapNotNull null
                if (t <= 0 || m.minUnit > t * dealLimit) return@mapNotNull null
                val profit = m.offers.filter { it.unit <= t * dealLimit }.sumOf { (t * (1 - cut) - it.unit) * it.qty }
                if (profit <= 0) null else Triple(m, t, profit)
            }.sortedByDescending { it.third }.take(100).map { (m, t, profit) ->
                Line(m.item, "${ch.auctionalarm.app.Money.format(m.minUnit)} statt ${ch.auctionalarm.app.Money.format(t)}", profit,
                    "−%.0f %%".format((t - m.minUnit) / t * 100))
            }
            View.VENDOR -> market.mapNotNull { m ->
                val sell = ItemDb[m.item]?.sell ?: return@mapNotNull null
                if (sell <= 0 || m.minUnit >= sell) return@mapNotNull null
                val profit = m.offers.filter { it.unit < sell }.sumOf { (sell - it.unit) * it.qty }
                Triple(m, sell, profit)
            }.sortedByDescending { it.third }.take(100).map { (m, sell, profit) ->
                Line(m.item, "${ch.auctionalarm.app.Money.format(m.minUnit)} · Händler zahlt ${ch.auctionalarm.app.Money.format(sell.toDouble())}",
                    profit, "+")
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                View.entries.forEach { e -> FilterChip(selected = view == e, onClick = { view = e }, label = { Text(e.label) }) }
            }
            if (view in listOf(View.OVERVIEW, View.BEST, View.VOLUME, View.FAST, View.FLIPS)) {
                Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to "24 Std", 7 to "7 Tage", 30 to "30 Tage").forEach { (d, l) ->
                        FilterChip(selected = days == d, onClick = { days = d }, label = { Text(l) })
                    }
                }
            }
            Text(explain(view, store.settings.dealPercent), color = Muted, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (hours < 2 && view != View.TRENDS && view != View.DEALS && view != View.VENDOR) {
                Text("Die Verkaufs-Schätzung braucht mindestens zwei stündliche Abrufe nacheinander. " +
                    "Lass «Ganzen Markt stündlich laden» eingeschaltet – nach ein paar Stunden füllt sich das hier.",
                    color = Gold, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
            }
        }
        if (view == View.OVERVIEW) {
            item { Overview(market, sales, summary, days, onSelect = { selected = it }) }
        } else {
            items(lines, key = { it.item }) { l ->
                LineRow(l) { selected = l.item }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 72.dp))
            }
            if (lines.isEmpty() && market.isNotEmpty()) {
                item { Text("Noch keine Einträge.", color = Muted, modifier = Modifier.padding(16.dp)) }
            }
        }
    }

    selected?.let { id ->
        ItemDetailSheet(id, byItem[id], onDismiss = { selected = null },
            onAlert = { selected = null; onAddAlert(id) },
            onWatch = { selected = null; onAddWatch(id) })
    }
}

private fun explain(view: View, dealPercent: Int) = when (view) {
    View.OVERVIEW -> "Geschätzt aus den stündlichen Abbildern: verschwundene Angebote mit langer Restlaufzeit gelten als verkauft (abgebrochene Auktionen zählen leider mit)."
    View.BEST -> "Items mit den meisten verkauften Stück."
    View.VOLUME -> "Items, mit denen am meisten Gold umgesetzt wurde."
    View.FAST -> "Anteil der Ware, die verkauft wurde, statt liegen zu bleiben – hohe Werte = verkauft sich schnell."
    View.TRENDS -> "Günstigster Preis jetzt gegenüber dem üblichen Preis der letzten 7 Tage."
    View.FLIPS -> "Jetzt mindestens 15 % unter dem üblichen Preis und verkauft sich regelmässig. Gewinn geschätzt nach Gebühr für die Menge, die sich etwa an einem Tag verkauft."
    View.DEALS -> "Mindestens $dealPercent % unter dem üblichen Preis; Gewinn geschätzt nach Gebühr."
    View.VENDOR -> "Kaufen und direkt beim NPC-Händler verkaufen – ohne Risiko."
}

@Composable
private fun LineRow(l: Line, onClick: () -> Unit) {
    val info = ItemDb[l.item]
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ItemIcon(l.item)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(info?.name ?: "Item ${l.item}", color = qualityColor(info?.quality), fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(l.sub, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            l.badge?.let {
                Text(it, color = if (l.good) Positive else MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium)
            }
            l.copper?.let { MoneyText(it, MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun Overview(
    market: List<MarketItem>,
    sales: Map<Int, ch.auctionalarm.app.Analysis.ItemSales>,
    summary: History.SalesSummary?,
    days: Int,
    onSelect: (Int) -> Unit,
) {
    val soldValue = sales.values.sumOf { it.value }
    val soldQty = sales.values.sumOf { it.sold }
    val listed = sales.values.sumOf { it.listed }
    val offerQty = market.sumOf { it.qty }
    val offerValue = market.sumOf { m -> m.offers.sumOf { it.unit * it.qty } }

    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Umsatz ${if (days == 1) "24 Std" else "$days Tage"}", Modifier.weight(1f)) { MoneyText(soldValue, MaterialTheme.typography.titleMedium) }
            StatCard("Verkaufte Stück", Modifier.weight(1f)) { Text("$soldQty", style = MaterialTheme.typography.titleMedium) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Items im Angebot", Modifier.weight(1f)) { Text("${market.size} · $offerQty Stück", style = MaterialTheme.typography.titleMedium) }
            StatCard("Neu eingestellt", Modifier.weight(1f)) { Text("$listed Stück", style = MaterialTheme.typography.titleMedium) }
        }
        StatCard("Wert der günstigsten Angebote (Top 10 je Item)", Modifier.fillMaxWidth()) {
            MoneyText(offerValue, MaterialTheme.typography.titleMedium)
        }

        val perHour = summary?.perHour.orEmpty()
        if (perHour.size >= 2) {
            Text("Umsatz pro Stunde", style = MaterialTheme.typography.titleSmall, color = Muted)
            val gold = Gold
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                val max = perHour.maxOf { it.second }.coerceAtLeast(1.0)
                val w = size.width / perHour.size
                perHour.forEachIndexed { i, (_, value) ->
                    val h = (value / max * size.height).toFloat()
                    drawRoundRect(gold.copy(alpha = 0.85f), Offset(i * w + w * 0.15f, size.height - h),
                        Size(w * 0.7f, h), CornerRadius(3f, 3f))
                }
            }
        }

        Text("Top 5 nach Umsatz", style = MaterialTheme.typography.titleSmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
        sales.entries.sortedByDescending { it.value.value }.take(5).forEach { (item, s) ->
            Row(Modifier.fillMaxWidth().clickable { onSelect(item) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                ItemIcon(item, 34.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(ItemDb.name(item), color = qualityColor(ItemDb[item]?.quality), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${s.sold} verkauft", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                MoneyText(s.value, MaterialTheme.typography.bodyMedium)
            }
        }
        Text("Top 5 nach Stück", style = MaterialTheme.typography.titleSmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
        sales.entries.sortedByDescending { it.value.sold }.take(5).forEach { (item, s) ->
            Row(Modifier.fillMaxWidth().clickable { onSelect(item) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                ItemIcon(item, 34.dp)
                Spacer(Modifier.width(10.dp))
                Text(ItemDb.name(item), Modifier.weight(1f), color = qualityColor(ItemDb[item]?.quality),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${s.sold}×", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StatCard(label: String, modifier: Modifier, content: @Composable () -> Unit) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Muted)
            content()
        }
    }
}
