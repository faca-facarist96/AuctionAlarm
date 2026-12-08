package ch.auctionalarm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToLong

/** A small WoW-style coin. */
@Composable
fun Coin(color: Color, size: Dp = 14.dp) {
    Box(
        Modifier
            .size(size)
            .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f), color, color.copy(alpha = 0.75f))), CircleShape)
            .border(1.dp, Color.Black.copy(alpha = 0.35f), CircleShape),
    )
}

/**
 * Price entry with one field each for gold, silver and copper.
 * [onChange] gets the total in copper, or null when all fields are empty.
 */
@Composable
fun MoneyInput(label: String, initial: Double?, onChange: (Double?) -> Unit, modifier: Modifier = Modifier) {
    val start = initial?.roundToLong()
    var g by remember { mutableStateOf(start?.let { (it / 10000).takeIf { v -> v > 0 }?.toString() } ?: "") }
    var s by remember { mutableStateOf(start?.let { ((it % 10000) / 100).takeIf { v -> v > 0 }?.toString() } ?: "") }
    var c by remember { mutableStateOf(start?.let { (it % 100).takeIf { v -> v > 0 }?.toString() } ?: "") }

    fun emit() {
        if (g.isEmpty() && s.isEmpty() && c.isEmpty()) {
            onChange(null)
        } else {
            onChange((g.toLongOrNull() ?: 0) * 10000.0 + (s.toLongOrNull() ?: 0) * 100.0 + (c.toLongOrNull() ?: 0))
        }
    }

    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CoinField(g, Gold, "Gold", Modifier.weight(1.4f), max = 7) { g = it; emit() }
            CoinField(s, Silver, "Silber", Modifier.weight(1f), max = 2) { s = it; emit() }
            CoinField(c, Copper, "Kupfer", Modifier.weight(1f), max = 2) { c = it; emit() }
        }
    }
}

@Composable
private fun CoinField(value: String, color: Color, name: String, modifier: Modifier, max: Int, onValue: (String) -> Unit) {
    // Compact custom field: OutlinedTextField's padding and icon slot left room for only one digit.
    var focused by remember { mutableStateOf(false) }
    val border = if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Column(modifier) {
        Text(name, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1)
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .border(if (focused) 2.dp else 1.dp, border, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = value,
                onValueChange = { v -> onValue(v.filter(Char::isDigit).take(max)) },
                modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Text("0", style = MaterialTheme.typography.titleMedium, color = Muted)
                        inner()
                    }
                },
            )
            Spacer(Modifier.width(6.dp))
            Coin(color, 16.dp)
        }
    }
}
