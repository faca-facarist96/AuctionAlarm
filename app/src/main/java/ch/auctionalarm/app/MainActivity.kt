@file:OptIn(ExperimentalMaterial3Api::class)

package ch.auctionalarm.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ch.auctionalarm.app.ui.AddAlertDialog
import ch.auctionalarm.app.ui.AddWatchDialog
import ch.auctionalarm.app.ui.AnalysisScreen
import ch.auctionalarm.app.ui.AuctionTheme
import ch.auctionalarm.app.ui.Category
import ch.auctionalarm.app.ui.CompareScreen
import ch.auctionalarm.app.ui.CraftScreen
import ch.auctionalarm.app.ui.Gold
import ch.auctionalarm.app.ui.HomeScreen
import ch.auctionalarm.app.ui.ItemPickerDialog
import ch.auctionalarm.app.ui.MeineScreen
import ch.auctionalarm.app.ui.MoreMenu
import ch.auctionalarm.app.ui.MorePage
import ch.auctionalarm.app.ui.ProfitScreen
import ch.auctionalarm.app.ui.SearchScreen
import ch.auctionalarm.app.ui.SettingsScreen

private enum class Tab(val title: String, val icon: ImageVector) {
    START("Start", Icons.Default.Home),
    SEARCH("Suchen", Icons.Default.Search),
    MEINE("Meine", Icons.Default.ShoppingCart),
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
    var tab by rememberSaveable { mutableStateOf(Tab.START) }
    // a page from the gear menu shown over the tabs; null = none
    var page by rememberSaveable { mutableStateOf(if (firstStart) MorePage.SETTINGS else null) }
    var picker by rememberSaveable { mutableStateOf<String?>(null) }   // "watch" or "alert"
    var addWatch by rememberSaveable { mutableStateOf<Int?>(null) }
    var addAlert by rememberSaveable { mutableStateOf<Int?>(null) }

    BackHandler(enabled = page != null) { page = if (page == MorePage.MENU) null else MorePage.MENU }
    BackHandler(enabled = page == null && tab != Tab.START) { tab = Tab.START }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(page?.title ?: if (tab == Tab.START) "AuctionAlarm" else tab.title, fontWeight = FontWeight.SemiBold,
                        color = if (page == null && tab == Tab.START) Gold else MaterialTheme.colorScheme.onSurface)
                },
                navigationIcon = {
                    if (page != null) {
                        IconButton(onClick = { page = if (page == MorePage.MENU) null else MorePage.MENU }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück")
                        }
                    }
                },
                actions = {
                    if (page == null) {
                        IconButton(onClick = { page = MorePage.MENU }) { Icon(Icons.Default.Settings, "Einstellungen und Werkzeuge") }
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = page == null && tab == t,
                        onClick = { page = null; tab = t },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.title) },
                    )
                }
            }
        },
    ) { padding ->
        val uri = LocalUriHandler.current
        val ctx = LocalContext.current
        LaunchedEffect(Unit) { AppModel.checkUpdate(ctx) }
        var exempt by remember { mutableStateOf(Kicker.ignoresBatteryOptimization(ctx)) }
        LaunchedEffect(Unit) {
            while (true) {
                exempt = Kicker.ignoresBatteryOptimization(ctx)
                kotlinx.coroutines.delay(3000)
            }
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!exempt && page != MorePage.SETTINGS) {
                Surface(color = Gold.copy(alpha = 0.2f), modifier = Modifier.fillMaxWidth().clickable { page = MorePage.SETTINGS }) {
                    Text("⚠ Meldungen kommen evtl. zu spät – tippen zum Beheben",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                }
            }
            AppModel.updateAvailable?.let { v ->
                Surface(color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth().clickable { uri.openUri(Updater.APK_URL) }) {
                    Text("Neue Version $v – tippen zum Herunterladen. Deine Daten bleiben erhalten.",
                        color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                }
            }
            Box(Modifier.fillMaxSize()) {
                val p = page
                if (p != null) {
                    when (p) {
                        MorePage.MENU -> MoreMenu(open = { page = it }, openLeather = {
                            AppModel.marketCategory = Category.LEATHER.name
                            AppModel.searchPreset = "POPULAR"
                            page = null; tab = Tab.SEARCH
                        })
                        MorePage.SETTINGS -> SettingsScreen()
                        MorePage.ANALYSIS -> AnalysisScreen(onAddAlert = { addAlert = it }, onAddWatch = { addWatch = it })
                        MorePage.PROFIT -> ProfitScreen()
                        MorePage.CRAFT -> CraftScreen()
                        MorePage.COMPARE -> CompareScreen()
                    }
                } else {
                    when (tab) {
                        Tab.START -> HomeScreen(
                            onOpenSell = { AppModel.meineSegment = 0; tab = Tab.MEINE },
                            onOpenBuy = { AppModel.meineSegment = 1; tab = Tab.MEINE },
                            onOpenDeals = { AppModel.searchPreset = "DEALS"; AppModel.marketCategory = Category.ALL.name; tab = Tab.SEARCH },
                            onOpenProfit = { page = MorePage.PROFIT },
                            onOpenSettings = { page = MorePage.SETTINGS },
                            onAddAlert = { addAlert = it },
                            onAddWatch = { addWatch = it },
                        )
                        Tab.SEARCH -> SearchScreen(
                            onAddAlert = { addAlert = it },
                            onAddWatch = { addWatch = it },
                            onOpenSettings = { page = MorePage.SETTINGS },
                        )
                        Tab.MEINE -> MeineScreen(onAdd = { sell -> picker = if (sell) "watch" else "alert" })
                    }
                }
            }
        }
    }

    picker?.let { kind ->
        ItemPickerDialog(
            title = if (kind == "watch") "Welches Item hast du inseriert?" else "Welches Item willst du kaufen?",
            onPick = { id -> picker = null; if (kind == "watch") addWatch = id else addAlert = id },
            onDismiss = { picker = null },
        )
    }
    addWatch?.let { id ->
        AddWatchDialog(id) { added -> addWatch = null; if (added) { AppModel.meineSegment = 0; page = null; tab = Tab.MEINE } }
    }
    addAlert?.let { id ->
        AddAlertDialog(id) { added -> addAlert = null; if (added) { AppModel.meineSegment = 1; page = null; tab = Tab.MEINE } }
    }
}
