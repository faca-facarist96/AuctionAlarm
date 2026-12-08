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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.IconButton
import androidx.activity.compose.BackHandler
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
import ch.auctionalarm.app.ui.Category
import ch.auctionalarm.app.ui.CompareScreen
import ch.auctionalarm.app.ui.CraftScreen
import ch.auctionalarm.app.ui.AnalysisScreen
import ch.auctionalarm.app.ui.MoreMenu
import ch.auctionalarm.app.ui.MorePage
import ch.auctionalarm.app.ui.ProfitScreen
import ch.auctionalarm.app.ui.AuctionTheme
import ch.auctionalarm.app.ui.Gold
import ch.auctionalarm.app.ui.ItemPickerDialog
import ch.auctionalarm.app.ui.MarketScreen
import ch.auctionalarm.app.ui.SettingsScreen
import ch.auctionalarm.app.ui.WatchesScreen

private enum class Tab(val title: String, val icon: ImageVector) {
    MARKET("Markt", Icons.Default.ShoppingCart),
    ANALYSIS("Analyse", Icons.Default.Info),
    WATCHES("Meine Auktionen", Icons.AutoMirrored.Filled.List),
    ALERTS("Alarme", Icons.Default.Notifications),
    MORE("Mehr", Icons.Default.Menu),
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
        MarketWorker.schedule(this)
        Kicker.schedule(this)
        val firstStart = Store.get(this).settings.clientId.isBlank()
        setContent { AuctionTheme { App(firstStart) } }
    }

    override fun onStop() {
        super.onStop()
        ItemDb.save()
    }
}

@Composable
private fun App(firstStart: Boolean) {
    var tab by rememberSaveable { mutableStateOf(if (firstStart) Tab.MORE else Tab.MARKET) }
    var page by rememberSaveable { mutableStateOf(if (firstStart) MorePage.SETTINGS else MorePage.MENU) }
    BackHandler(enabled = tab == Tab.MORE && page != MorePage.MENU) { page = MorePage.MENU }
    BackHandler(enabled = tab != Tab.MARKET && !(tab == Tab.MORE && page != MorePage.MENU)) { tab = Tab.MARKET }
    val title = when {
        tab == Tab.MARKET -> "AuctionAlarm"
        tab == Tab.MORE -> page.title
        else -> tab.title
    }
    var picker by rememberSaveable { mutableStateOf<String?>(null) }   // "watch" or "alert"
    var addWatch by rememberSaveable { mutableStateOf<Int?>(null) }
    var addAlert by rememberSaveable { mutableStateOf<Int?>(null) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(title, fontWeight = FontWeight.SemiBold,
                    color = if (tab == Tab.MARKET) Gold else MaterialTheme.colorScheme.onSurface) },
                navigationIcon = {
                    if (tab == Tab.MORE && page != MorePage.MENU) {
                        IconButton(onClick = { page = MorePage.MENU }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { if (tab == t && t == Tab.MORE) page = MorePage.MENU; tab = t },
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
        val uri = androidx.compose.ui.platform.LocalUriHandler.current
        val ctx = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.LaunchedEffect(Unit) { AppModel.checkUpdate(ctx) }
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().padding(padding)) {
        var exempt by androidx.compose.runtime.remember { mutableStateOf(Kicker.ignoresBatteryOptimization(ctx)) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            while (true) {
                exempt = Kicker.ignoresBatteryOptimization(ctx)
                kotlinx.coroutines.delay(3000)
            }
        }
        if (!exempt && !(tab == Tab.MORE && page == MorePage.SETTINGS)) {
            androidx.compose.material3.Surface(
                color = Gold.copy(alpha = 0.2f),
                modifier = Modifier.fillMaxWidth().clickable { tab = Tab.MORE; page = MorePage.SETTINGS },
            ) {
                Text("⚠ Hintergrund-Prüfung wird von Android gebremst – tippen zum Beheben",
                    color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
        AppModel.updateAvailable?.let { v ->
            androidx.compose.material3.Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth().clickable { uri.openUri(Updater.APK_URL) },
            ) {
                Text("Update verfügbar (Version $v) – tippen zum Herunterladen, danach installieren. Deine Daten bleiben erhalten.",
                    color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
        Box(Modifier.fillMaxSize()) {
            when (tab) {
                Tab.MARKET -> MarketScreen(
                    onAddAlert = { addAlert = it },
                    onAddWatch = { addWatch = it },
                    onOpenSettings = { tab = Tab.MORE; page = MorePage.SETTINGS },
                )
                Tab.ANALYSIS -> AnalysisScreen(onAddAlert = { addAlert = it }, onAddWatch = { addWatch = it })
                Tab.WATCHES -> WatchesScreen(onOpenProfit = { tab = Tab.MORE; page = MorePage.PROFIT })
                Tab.ALERTS -> AlertsScreen()
                Tab.MORE -> when (page) {
                    MorePage.MENU -> MoreMenu(open = { page = it }, openLeather = {
                        AppModel.marketCategory = Category.LEATHER.name; tab = Tab.MARKET
                    })
                    MorePage.PROFIT -> ProfitScreen()
                    MorePage.CRAFT -> CraftScreen()
                    MorePage.COMPARE -> CompareScreen()
                    MorePage.SETTINGS -> SettingsScreen()
                }
            }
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
