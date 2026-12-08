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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ch.auctionalarm.app.Api
import ch.auctionalarm.app.AppModel
import ch.auctionalarm.app.CheckWorker
import ch.auctionalarm.app.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val store = Store.get(context)
    val s = store.settings
    @Suppress("UNUSED_VARIABLE") val v = AppModel.storeVersion

    var clientId by remember { mutableStateOf(s.clientId) }
    var secret by remember { mutableStateOf(s.clientSecret) }
    var wifi by remember { mutableStateOf(s.wifiOnly) }
    var cut by remember { mutableStateOf("%.1f".format(s.cutPercent).removeSuffix(".0").removeSuffix(",0")) }
    var deal by remember { mutableStateOf(s.dealPercent.toString()) }
    var undercut by remember { mutableStateOf(s.undercutAlerts) }
    var hourly by remember { mutableStateOf(s.marketHourly) }
    var hourlyWifi by remember { mutableStateOf(s.marketWifiOnly) }
    var hourlyNotify by remember { mutableStateOf(s.marketNotify) }
    var houses by remember { mutableStateOf(s.houses.toList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun loadHouses() {
        busy = true
        message = null
        scope.launch {
            try {
                val h = withContext(Dispatchers.IO) { Api(store).houses() }
                synchronized(store) { s.houses = h; s.housesLoaded = Api.now(); store.save() }
                houses = h.toList()
                message = "Verbindung zu Blizzard ok."
            } catch (e: Exception) {
                message = "Fehler: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Blizzard-API-Zugang", style = MaterialTheme.typography.titleMedium)
                Text("develop.battle.net → API Access → Create Client", color = Gold,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.clickable { uri.openUri("https://develop.battle.net/access/clients") })
                OutlinedTextField(clientId, { clientId = it.trim() }, label = { Text("Client ID") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(secret, { secret = it.trim() }, label = { Text("Client Secret") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Verkaufs-Prüfung nur im WLAN", modifier = Modifier.weight(1f))
                    Switch(checked = wifi, onCheckedChange = { wifi = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ganzen Markt stündlich laden")
                        Text("Für Preisverlauf und Deals, auch wenn die App zu ist", color = Muted,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = hourly, onCheckedChange = { hourly = it })
                }
                if (hourly) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Markt nur im WLAN laden", modifier = Modifier.weight(1f))
                        Switch(checked = hourlyWifi, onCheckedChange = { hourlyWifi = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Melden, wenn das Auktionshaus aktualisiert wurde", modifier = Modifier.weight(1f))
                        Switch(checked = hourlyNotify, onCheckedChange = { hourlyNotify = it })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Melden, wenn ich unterboten werde", modifier = Modifier.weight(1f))
                    Switch(checked = undercut, onCheckedChange = { undercut = it })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(cut, { cut = it }, label = { Text("AH-Gebühr %") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(deal, { deal = it.filter(Char::isDigit) }, label = { Text("Schnäppchen ab %") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(enabled = !busy, onClick = {
                        val changed = clientId != s.clientId || secret != s.clientSecret
                        synchronized(store) {
                            s.clientId = clientId; s.clientSecret = secret; s.wifiOnly = wifi
                            s.cutPercent = cut.replace(",", ".").toDoubleOrNull()?.coerceIn(0.0, 50.0) ?: s.cutPercent
                            s.dealPercent = deal.toIntOrNull()?.coerceIn(5, 90) ?: s.dealPercent
                            s.undercutAlerts = undercut
                            s.marketHourly = hourly
                            s.marketWifiOnly = hourlyWifi
                            s.marketNotify = hourlyNotify
                            if (changed) { s.token = ""; s.tokenExp = 0 }
                            store.save()
                        }
                        CheckWorker.schedule(context, replace = true)
                        ch.auctionalarm.app.MarketWorker.schedule(context, replace = true)
                        AppModel.changed()
                        loadHouses()
                    }) { Text("Speichern") }
                    if (busy) CircularProgressIndicator(Modifier.height(24.dp))
                }
                message?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(16.dp)) {
                Text("Auktionshaus", style = MaterialTheme.typography.titleMedium)
                Text("Unsicher? «Automatisch» wählen und eine laufende Auktion eintragen.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                HouseOption("Automatisch (über meine Auktionen)", s.house == 0L) {
                    synchronized(store) { s.house = 0; s.houseName = ""; store.save() }
                    AppModel.changed()
                }
                houses.forEach { (id, name) ->
                    HouseOption("$name  ·  ID $id", s.house == id) {
                        synchronized(store) { s.house = id; s.houseName = name; store.save() }
                        AppModel.changed()
                    }
                }
                if (houses.isEmpty()) {
                    OutlinedButton(enabled = !busy, onClick = { loadHouses() }) { Text("Auktionshäuser laden") }
                }
            }
        }

        BackgroundCard()

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hintergrund-Prüfung", style = MaterialTheme.typography.titleMedium)
                val last = if (s.lastCheck > 0)
                    "Zuletzt: ${SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY).format(Date(s.lastCheck * 1000))} – ${s.lastResult}"
                    else "Noch nicht geprüft."
                Text(last, color = Muted, style = MaterialTheme.typography.bodySmall)
                Text("Läuft etwa alle 15 Minuten; Blizzard aktualisiert die Daten stündlich.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = !AppModel.checking, onClick = {
                    scope.launch { message = AppModel.checkNow(context) }
                }) { Text(if (AppModel.checking) "Prüfe …" else "Jetzt prüfen") }
            }
        }
    }
}

@Composable
private fun HouseOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, onClick = onSelect).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(label)
    }
}

/** Battery optimisation status and the Samsung "never sleeping apps" hint. */
@Composable
fun BackgroundCard() {
    val context = LocalContext.current
    var exempt by remember { mutableStateOf(ch.auctionalarm.app.Kicker.ignoresBatteryOptimization(context)) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            exempt = ch.auctionalarm.app.Kicker.ignoresBatteryOptimization(context)
            kotlinx.coroutines.delay(1500)
        }
    }
    Card(colors = CardDefaults.cardColors(
        containerColor = if (exempt) MaterialTheme.colorScheme.surfaceContainer else Gold.copy(alpha = 0.15f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Im Hintergrund zuverlässig laufen", style = MaterialTheme.typography.titleMedium)
            if (exempt) {
                Text("✔ Akku-Einschränkung ist aufgehoben.", color = Positive, style = MaterialTheme.typography.bodySmall)
            } else {
                Text("Android bremst die App im Hintergrund aus. Dann kommen Meldungen erst, wenn du sie öffnest.",
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = {
                    try {
                        context.startActivity(android.content.Intent(
                            android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            android.net.Uri.parse("package:" + context.packageName)))
                    } catch (e: Exception) {
                        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }
                }) { Text("Akku-Einschränkung aufheben") }
            }
            Text("Samsung zusätzlich: Einstellungen → Akku → Hintergrund-Nutzungslimits → «Nie schlafende Apps» → + → AuctionAlarm.",
                color = Muted, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = {
                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + context.packageName)))
            }) { Text("App-Einstellungen öffnen") }
        }
    }
}
