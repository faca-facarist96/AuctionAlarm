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

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ItemIcon(itemId, 56.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(info?.name ?: ItemDb.name(itemId), style = MaterialTheme.typography.titleLarge, color = qualityColor(info?.quality))
                Text(if (m != null) "${m.qty} Stück in ${m.count} Angeboten" else "Zurzeit nicht im Angebot",
                    style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            IconButton(onClick = { AppModel.toggleFavorite(context, itemId) }) {
                Icon(if (fav) Icons.Filled.Star else Icons.Outlined.Star, "Favorit", tint = if (fav) Gold else Muted)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Günstigstes", m?.minUnit, Modifier.weight(1f))
            Stat("Üblich (7 T.)", typical, Modifier.weight(1f))
            Stat("Händler zahlt", info?.sell?.takeIf { it > 0 }?.toDouble(), Modifier.weight(1f))
        }
        if (m != null && typical != null && typical > 0) {
            val diff = (m.minUnit - typical) / typical * 100
            Text(
                if (diff < 0) "%.0f %% unter dem üblichen Preis".format(-diff) else "%.0f %% über dem üblichen Preis".format(diff),
                color = if (diff < -10) Positive else Muted, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (m != null && info != null && info.sell > 0 && m.minUnit < info.sell) {
            Text("Unter Händlerpreis! Kaufen und beim Händler verkaufen bringt ${ch.auctionalarm.app.Money.format(info.sell - m.minUnit)} pro Stück.",
                color = Positive, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }

        Spacer(Modifier.height(16.dp))
        PriceChart(itemId)

        if (m != null && m.offers.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text("Günstigste Angebote (pro Stück)", style = MaterialTheme.typography.titleSmall, color = Muted)
            Spacer(Modifier.height(4.dp))
            m.offers.forEach { o ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    MoneyText(o.unit, MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.weight(1f))
                    Text("${o.qty} Stück", color = Muted)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onAlert, modifier = Modifier.weight(1f)) { Text("Preis-Alarm") }
            FilledTonalButton(onClick = onWatch, modifier = Modifier.weight(1f)) { Text("Meine Auktion") }
        }
        Text("Item-ID $itemId", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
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

    Text("Preisverlauf (günstigstes Angebot)", style = MaterialTheme.typography.titleSmall, color = Muted)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ranges.forEachIndexed { i, (label, _) ->
            FilterChip(selected = range == i, onClick = { range = i }, label = { Text(label) })
        }
    }
    val pts = points
    if (pts == null || pts.size < 2) {
        Text(
            "Noch zu wenig Daten. Die App merkt sich die Preise bei jeder Prüfung (Favoriten und deine Items " +
                "auch im Hintergrund, alle anderen beim Öffnen des Markts).",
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
