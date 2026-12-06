package ch.auctionalarm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.auctionalarm.app.Api
import ch.auctionalarm.app.AppModel
import ch.auctionalarm.app.ItemDb
import ch.auctionalarm.app.Store
import coil.compose.AsyncImage
import kotlin.math.roundToLong

/** Item icon with a quality-coloured frame; loads the icon URL on first use. */
@Composable
fun ItemIcon(itemId: Int, size: Dp = 42.dp) {
    val context = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val v = AppModel.itemsVersion
    val info = ItemDb[itemId]
    var url by remember(itemId) { mutableStateOf(info?.icon?.ifEmpty { null }) }
    LaunchedEffect(itemId, info != null) {
        if (url == null && info != null && info.icon == null) {
            url = ItemDb.icon(Api(Store.get(context)), itemId)
        }
    }
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .border(1.5.dp, qualityColor(info?.quality).copy(alpha = 0.8f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, modifier = Modifier.size(size))
        } else {
            Text("?", color = Muted, fontSize = 16.sp)
        }
    }
}

/** "4g 20s 5c" with gold, silver and copper coloured units. */
@Composable
fun MoneyText(copper: Double, style: TextStyle = MaterialTheme.typography.bodyLarge, bold: Boolean = true) {
    val c = copper.roundToLong()
    val g = c / 10000
    val s = (c % 10000) / 100
    val k = c % 100
    val numberColor = MaterialTheme.colorScheme.onSurface
    val text = buildAnnotatedString {
        val weight = if (bold) FontWeight.SemiBold else FontWeight.Normal
        fun part(n: Long, unit: String, color: androidx.compose.ui.graphics.Color) {
            if (length > 0) append(" ")
            withStyle(SpanStyle(fontWeight = weight, color = numberColor)) { append(n.toString()) }
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = color)) { append(unit) }
        }
        if (g > 0) part(g, "g", Gold)
        if (s > 0 || (g > 0 && k > 0)) part(s, "s", Silver)
        if (k > 0 || length == 0) part(k, "c", Copper)
    }
    Text(text, style = style)
}
