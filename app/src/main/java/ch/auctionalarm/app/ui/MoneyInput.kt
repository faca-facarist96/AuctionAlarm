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
import androidx.compose.material3.OutlinedTextField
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CoinField(g, Gold, "Gold", Modifier.weight(1.3f), max = 7) { g = it; emit() }
            CoinField(s, Silver, "Silber", Modifier.weight(1f), max = 2) { s = it; emit() }
            CoinField(c, Copper, "Kupfer", Modifier.weight(1f), max = 2) { c = it; emit() }
        }
    }
}

@Composable
private fun CoinField(value: String, color: Color, name: String, modifier: Modifier, max: Int, onValue: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onValue(v.filter(Char::isDigit).take(max)) },
        modifier = modifier,
        placeholder = { Text("0") },
        trailingIcon = { Coin(color, 16.dp) },
        singleLine = true,
        label = { Text(name, style = MaterialTheme.typography.labelSmall) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}
