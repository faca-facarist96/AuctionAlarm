@file:OptIn(ExperimentalMaterial3Api::class)

package ch.auctionalarm.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ch.auctionalarm.app.Api
import ch.auctionalarm.app.AppModel
import ch.auctionalarm.app.History
import ch.auctionalarm.app.ItemDb
import ch.auctionalarm.app.MarketItem
import ch.auctionalarm.app.PricePoint
import ch.auctionalarm.app.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Bottom sheet with everything about one item. [m] may be null if it is not on offer. */
@Composable
fun ItemDetailSheet(itemId: Int, m: MarketItem?, onDismiss: () -> Unit, onAlert: () -> Unit, onWatch: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        ItemDetail(itemId, m, onAlert, onWatch)
    }
}

@Composable
private fun ItemDetail(itemId: Int, m: MarketItem?, onAlert: () -> Unit, onWatch: () -> Unit) {
    val context = LocalContext.current
    val store = Store.get(context)
    @Suppress("UNUSED_VARIABLE") val v = AppModel.storeVersion + AppModel.itemsVersion
    val info = ItemDb[itemId]
    val fav = synchronized(store) { itemId in store.favorites }
    val typical = AppModel.typical[itemId]
    val soldPerDay = AppModel.sales24[itemId]
    var showOffers by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ItemIcon(itemId, 60.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(info?.name ?: ItemDb.name(itemId), style = MaterialTheme.typography.titleLarge, color = qualityColor(info?.quality))
                Text(if (m != null) "${m.qty} Stück im Angebot" else "Zurzeit nicht im Angebot",
                    style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
            IconButton(onClick = { AppModel.toggleFavorite(context, itemId) }) {
                Icon(if (fav) Icons.Filled.Star else Icons.Outlined.Star, if (fav) "Aus Favoriten entfernen" else "Als Favorit merken",
                    tint = if (fav) Gold else Muted)
            }
        }

        androidx.compose.material3.Card(colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Günstigster Preis pro Stück", style = MaterialTheme.typography.bodySmall, color = Muted)
                if (m != null) MoneyText(m.minUnit, MaterialTheme.typography.headlineMedium) else Text("–", style = MaterialTheme.typography.headlineMedium)
                val (verdict, color) = when {
                    m == null || typical == null || typical <= 0 ->
                        (if (typical == null) "Noch kein Vergleichspreis – die App sammelt Preise." else "") to Muted
                    else -> {
                        val d = (m.minUnit - typical) / typical * 100
                        when {
                            d <= -10 -> "%.0f %% günstiger als üblich".format(-d) to Positive
                            d >= 25 -> "Deutlich teurer als üblich".format(d) to Color(0xFFFFB37A)
                            d >= 10 -> "Etwas teurer als üblich" to Color(0xFFFFB37A)
                            else -> "Normaler Preis" to MaterialTheme.colorScheme.onSurface
                        }
                    }
                }
                if (verdict.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(verdict, color = color, style = MaterialTheme.typography.bodyLarge)
                        if (typical != null && m != null) {
                            Text(" (sonst ", color = Muted, style = MaterialTheme.typography.bodyLarge)
                            MoneyText(typical, MaterialTheme.typography.bodyLarge, bold = false)
                            Text(")", color = Muted, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                val salesText = when {
                    soldPerDay == null || AppModel.historyHours < 2 -> null
                    soldPerDay >= 100 -> "Verkauft sich sehr gut – rund $soldPerDay Stück pro Tag"
                    soldPerDay >= 20 -> "Verkauft sich gut – rund $soldPerDay Stück pro Tag"
                    soldPerDay > 0 -> "Verkauft sich langsam – rund $soldPerDay Stück pro Tag"
                    else -> "Verkauft sich kaum"
                }
                salesText?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Color(0xFFCFC4B6)) }
            }
        }

        PriceChart(itemId)

        val sell = info?.sell ?: 0
        if (sell > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Händler zahlt ", color = Muted, style = MaterialTheme.typography.bodyMedium)
                MoneyText(sell.toDouble(), MaterialTheme.typography.bodyMedium, bold = false)
                Text(" pro Stück", color = Muted, style = MaterialTheme.typography.bodyMedium)
            }
            if (m != null && m.minUnit < sell) {
                Text("Tipp: Unter Händlerpreis – kaufen und beim Händler verkaufen lohnt sich.", color = Positive,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (m != null && m.offers.isNotEmpty()) {
            androidx.compose.material3.TextButton(onClick = { showOffers = !showOffers }) {
                Text(if (showOffers) "Angebote ausblenden" else "Alle Preisstufen anzeigen")
            }
            if (showOffers) {
                m.offers.forEach { o ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        MoneyText(o.unit, MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.weight(1f))
                        Text("${o.qty} Stück", color = Muted)
                    }
                }
            }
        }

        Button(onClick = onAlert, modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) {
            Text("Melde mich, wenn es günstiger wird", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        }
        FilledTonalButton(onClick = onWatch, modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) {
            Text("Ich habe das inseriert", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Stat(label: String, copper: Double?, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Muted)
        if (copper != null) MoneyText(copper, MaterialTheme.typography.bodyMedium) else Text("–", color = Muted)
    }
}

@Composable
fun PriceChart(itemId: Int) {
    val context = LocalContext.current
    val store = Store.get(context)
    val house = store.settings.house
    val ranges = listOf("24 Std" to 1, "7 Tage" to 7, "30 Tage" to 30)
    var range by remember { mutableIntStateOf(1) }
    var points by remember(itemId) { mutableStateOf<List<PricePoint>?>(null) }
    LaunchedEffect(itemId, range, AppModel.marketTime) {
        points = withContext(Dispatchers.IO) {
            History.get(context).series(house, itemId, Api.now() - ranges[range].second * 86400L)
        }
    }

    Text("Preis der letzten Zeit", style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ranges.forEachIndexed { i, (label, _) ->
            FilterChip(selected = range == i, onClick = { range = i }, label = { Text(label) })
        }
    }
    val pts = points
    if (pts == null || pts.size < 2) {
        Text(
            "Noch zu wenig Daten – die App merkt sich die Preise jede Stunde, dann erscheint hier eine Kurve.",
            color = Muted, style = MaterialTheme.typography.bodySmall,
        )
        return
    }
    val min = pts.minOf { it.min }
    val max = pts.maxOf { it.min }
    val line = Gold
    val grid = MaterialTheme.colorScheme.outlineVariant
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.weight(1f).height(150.dp)) {
            Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                val t0 = pts.first().time.toFloat()
                val t1 = pts.last().time.toFloat()
                val span = (t1 - t0).coerceAtLeast(1f)
                val lo = min * 0.95
                val hi = (max * 1.05).coerceAtLeast(lo + 1)
                fun x(t: Long) = (t - t0) / span * size.width
                fun y(v: Double) = (size.height - ((v - lo) / (hi - lo) * size.height)).toFloat()
                for (k in 0..3) {
                    val gy = size.height * k / 3f
                    drawLine(grid, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                }
                val path = Path()
                val fill = Path()
                pts.forEachIndexed { i, p ->
                    val px = x(p.time); val py = y(p.min)
                    if (i == 0) { path.moveTo(px, py); fill.moveTo(px, size.height); fill.lineTo(px, py) }
                    else { path.lineTo(px, py); fill.lineTo(px, py) }
                }
                fill.lineTo(x(pts.last().time), size.height)
                fill.close()
                drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.35f), line.copy(alpha = 0f))))
                drawPath(path, line, style = Stroke(width = 3f))
                drawCircle(line, 5f, Offset(x(pts.last().time), y(pts.last().min)))
            }
        }
        Column(Modifier.height(150.dp).padding(start = 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
            MoneyText(max, MaterialTheme.typography.labelSmall, bold = false)
            MoneyText(min, MaterialTheme.typography.labelSmall, bold = false)
        }
    }
    val fmt = SimpleDateFormat(if (range == 0) "HH:mm" else "dd.MM.", Locale.GERMANY)
    Row(Modifier.fillMaxWidth()) {
        Text(fmt.format(Date(pts.first().time * 1000)), style = MaterialTheme.typography.labelSmall, color = Muted)
        Spacer(Modifier.weight(1f))
        Text(fmt.format(Date(pts.last().time * 1000)), style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}
