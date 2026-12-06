@file:OptIn(ExperimentalMaterial3Api::class)

package ch.auctionalarm.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import ch.auctionalarm.app.ui.AddAlertDialog
import ch.auctionalarm.app.ui.AddWatchDialog
import ch.auctionalarm.app.ui.AlertsScreen
import ch.auctionalarm.app.ui.AuctionTheme
import ch.auctionalarm.app.ui.Gold
import ch.auctionalarm.app.ui.ItemPickerDialog
import ch.auctionalarm.app.ui.MarketScreen
import ch.auctionalarm.app.ui.SettingsScreen
import ch.auctionalarm.app.ui.WatchesScreen

private enum class Tab(val title: String, val icon: ImageVector) {
    MARKET("Markt", Icons.Default.ShoppingCart),
    WATCHES("Meine Auktionen", Icons.AutoMirrored.Filled.List),
    ALERTS("Alarme", Icons.Default.Notifications),
    SETTINGS("Einstellungen", Icons.Default.Settings),
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        ItemDb.init(this)
        Notifier.createChannels(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        CheckWorker.schedule(this)
        val firstStart = Store.get(this).settings.clientId.isBlank()
        setContent { AuctionTheme { App(if (firstStart) Tab.SETTINGS else Tab.MARKET) } }
    }

    override fun onStop() {
        super.onStop()
        ItemDb.save()
    }
}

@Composable
private fun App(start: Tab) {
    var tab by rememberSaveable { mutableStateOf(start) }
    var picker by rememberSaveable { mutableStateOf<String?>(null) }   // "watch" or "alert"
    var addWatch by rememberSaveable { mutableStateOf<Int?>(null) }
    var addAlert by rememberSaveable { mutableStateOf<Int?>(null) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (tab == Tab.MARKET) "AuctionAlarm" else tab.title, fontWeight = FontWeight.SemiBold,
                    color = if (tab == Tab.MARKET) Gold else MaterialTheme.colorScheme.onSurface) },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = t.title) },
                        label = { Text(if (t == Tab.WATCHES) "Auktionen" else t.title) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == Tab.WATCHES || tab == Tab.ALERTS) {
                FloatingActionButton(onClick = { picker = if (tab == Tab.WATCHES) "watch" else "alert" }) {
                    Icon(Icons.Default.Add, "Hinzufügen")
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                Tab.MARKET -> MarketScreen(
                    onAddAlert = { addAlert = it },
                    onAddWatch = { addWatch = it },
                    onOpenSettings = { tab = Tab.SETTINGS },
                )
                Tab.WATCHES -> WatchesScreen()
                Tab.ALERTS -> AlertsScreen()
                Tab.SETTINGS -> SettingsScreen()
            }
        }
    }

    picker?.let { kind ->
        ItemPickerDialog(
            title = if (kind == "watch") "Welches Item hast du eingestellt?" else "Preis-Alarm für …",
            onPick = { id -> picker = null; if (kind == "watch") addWatch = id else addAlert = id },
            onDismiss = { picker = null },
        )
    }
    addWatch?.let { id -> AddWatchDialog(id) { added -> addWatch = null; if (added) tab = Tab.WATCHES } }
    addAlert?.let { id -> AddAlertDialog(id) { added -> addAlert = null; if (added) tab = Tab.ALERTS } }
}
