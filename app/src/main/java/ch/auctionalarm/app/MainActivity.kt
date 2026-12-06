package ch.auctionalarm.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var store: Store
    private lateinit var root: LinearLayout
    private val timeFmt = SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store.get(this)
        Notifier.createChannels(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        CheckWorker.schedule(this)

        val scroll = ScrollView(this)
        scroll.fitsSystemWindows = true
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }
        scroll.addView(root)
        setContentView(scroll)
        render()
        if (store.settings.clientId.isBlank()) showSettings()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    // ------------------------------------------------------------------ layout helpers

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(s: String, size: Float = 15f, bold: Boolean = false, color: Int = Color.BLACK) =
        TextView(this).apply {
            this.text = s
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun row(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        views.forEach { addView(it) }
    }

    private fun header(title: String) = text(title, 19f, true).apply { setPadding(0, dp(20), 0, dp(6)) }

    private fun input(hint: String, type: Int = InputType.TYPE_CLASS_TEXT, value: String = "") =
        EditText(this).apply {
            this.hint = hint
            inputType = type
            setText(value)
        }

    private fun form(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(8), dp(20), 0)
        views.forEach { addView(it) }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun background(work: () -> String, done: (String) -> Unit = { toast(it) }) {
        thread {
            val msg = try {
                work()
            } catch (e: Exception) {
                "Fehler: ${e.message ?: e.javaClass.simpleName}"
            }
            runOnUiThread { done(msg); render() }
        }
    }

    // ------------------------------------------------------------------ main screen

    private fun render() {
        if (!::root.isInitialized) return
        root.removeAllViews()
        val s = store.settings
        val grey = Color.rgb(110, 110, 110)

        synchronized(store) {
            val house = if (s.house != 0L) s.houseName.ifEmpty { "Auktionshaus ${s.house}" } else "automatisch (über deine Auktionen)"
            root.addView(text("Auktionshaus: $house", 14f, color = grey))
            val last = if (s.lastCheck > 0) "Letzte Prüfung: ${timeFmt.format(Date(s.lastCheck * 1000))} – ${s.lastResult}" else "Noch nicht geprüft."
            root.addView(text(last, 14f, color = grey))
        }
        root.addView(row(
            button("Jetzt prüfen") { background({ Checker.run(this) }) },
            button("Einstellungen") { showSettings() },
        ))

        // my auctions
        root.addView(row(header("Meine Auktionen"), View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) },
            button("+ Auktion") { pickItem { item -> addWatch(item) } }))
        val watches = synchronized(store) { store.watches.sortedWith(compareBy({ !it.active }, { -it.added })) }
        if (watches.isEmpty()) {
            root.addView(text("Trag hier ein, was du ins Auktionshaus gestellt hast. Die App meldet sich, sobald es verkauft ist.", 14f, color = grey))
        }
        for (w in watches) {
            val status = when (w.status) {
                "sold" -> "✅ verkauft ${timeFmt.format(Date(w.finished * 1000))}"
                "maybe" -> "verkauft oder abgelaufen"
                "expired" -> "⏳ abgelaufen"
                "unmatched" -> "nicht im Auktionshaus gefunden (Menge/Preis prüfen)"
                else -> if (w.apiId == 0L) "wird gesucht … (Blizzard aktualisiert stündlich)"
                        else "im Auktionshaus, noch ${w.lastQty} Stück" +
                            (if (w.expires > 0) ", läuft bis ${timeFmt.format(Date(w.expires * 1000))}" else "")
            }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(text("${w.name} ×${w.qty} à ${Money.format(w.unit)}", 16f, w.active,
                    if (w.active) Color.BLACK else grey))
                addView(text(status, 13f, color = grey))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            root.addView(row(box, button("✕") {
                synchronized(store) { store.watches.remove(w); store.save() }
                render()
            }).apply { setPadding(0, dp(6), 0, dp(6)) })
        }
        if (watches.any { !it.active }) {
            root.addView(button("Erledigte entfernen") {
                synchronized(store) { store.watches.removeAll { !it.active }; store.save() }
                render()
            })
        }

        // price alerts
        root.addView(row(header("Preis-Alarme"), View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) },
            button("+ Alarm") { pickItem { item -> addAlert(item) } }))
        val alerts = synchronized(store) { store.alerts.toList() }
        if (alerts.isEmpty()) {
            root.addView(text("Benachrichtigung, sobald ein Item zu deinem Wunschpreis oder günstiger angeboten wird.", 14f, color = grey))
        }
        for (a in alerts) {
            val now = if (a.lowest >= 0) "aktuell ab ${Money.format(a.lowest)} (${a.lowestQty} Stück)" else "noch keine Daten / nicht im Angebot"
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(text("${a.name} ≤ ${Money.format(a.maxUnit)}", 16f, true))
                addView(text(now, 13f, color = grey))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            root.addView(row(box, button("✕") {
                synchronized(store) { store.alerts.remove(a); store.save() }
                render()
            }).apply { setPadding(0, dp(6), 0, dp(6)) })
        }

        root.addView(text("\nPreise sind pro Stück. Abgebrochene Auktionen hier löschen, sonst meldet die App sie als verkauft.", 12f, color = grey))
    }

    // ------------------------------------------------------------------ dialogs

    private fun showSettings() {
        val s = store.settings
        val id = input("Client ID", value = s.clientId)
        val secret = input("Client Secret", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, s.clientSecret)
        val wifi = CheckBox(this).apply { text = "Nur im WLAN prüfen (spart mobile Daten)"; isChecked = s.wifiOnly }
        val info = text("API-Zugang: develop.battle.net → API Access → Create Client.", 13f, color = Color.GRAY)
        AlertDialog.Builder(this)
            .setTitle("Einstellungen")
            .setView(form(info, id, secret, wifi))
            .setPositiveButton("Speichern") { _, _ ->
                val changed = id.text.toString().trim() != s.clientId || secret.text.toString().trim() != s.clientSecret
                synchronized(store) {
                    s.clientId = id.text.toString().trim()
                    s.clientSecret = secret.text.toString().trim()
                    s.wifiOnly = wifi.isChecked
                    if (changed) { s.token = ""; s.tokenExp = 0 }
                    store.save()
                }
                CheckWorker.schedule(this, replace = true)
                chooseHouse()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun chooseHouse() {
        background({
            val houses = Api(store).houses()
            synchronized(store) {
                store.settings.houses = houses
                store.settings.housesLoaded = Api.now()
                store.save()
            }
            "ok"
        }) { msg ->
            if (msg != "ok") { toast(msg); return@background }
            val houses = synchronized(store) { store.settings.houses.toList() }
            val labels = listOf("Automatisch (über meine erste Auktion finden)") + houses.map { "${it.second} (ID ${it.first})" }
            AlertDialog.Builder(this)
                .setTitle("Dein Auktionshaus")
                .setItems(labels.toTypedArray()) { _, which ->
                    synchronized(store) {
                        if (which == 0) {
                            store.settings.house = 0; store.settings.houseName = ""
                        } else {
                            store.settings.house = houses[which - 1].first
                            store.settings.houseName = houses[which - 1].second
                        }
                        store.save()
                    }
                    render()
                }
                .show()
        }
    }

    private fun pickItem(then: (ItemHit) -> Unit) {
        val q = input("Item-Name (englisch) oder Item-ID")
        AlertDialog.Builder(this)
            .setTitle("Item suchen")
            .setView(form(q))
            .setPositiveButton("Suchen") { _, _ ->
                val query = q.text.toString()
                if (query.isBlank()) return@setPositiveButton
                var hits: List<ItemHit> = emptyList()
                background({
                    hits = Api(store).searchItems(query)
                    "ok"
                }) { msg ->
                    when {
                        msg != "ok" -> toast("$msg\nTipp: Item-ID von wowhead.com eingeben.")
                        hits.isEmpty() -> toast("Nichts gefunden. Tipp: Item-ID von wowhead.com eingeben.")
                        hits.size == 1 -> then(hits[0])
                        else -> AlertDialog.Builder(this)
                            .setTitle("Welches Item?")
                            .setItems(hits.map { "${it.name}  (${it.id})" }.toTypedArray()) { _, i -> then(hits[i]) }
                            .show()
                    }
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun addWatch(item: ItemHit) {
        val qty = input("Menge", InputType.TYPE_CLASS_NUMBER, "1")
        val price = input("Preis pro Stück, z. B. 21s oder 1g 50s")
        val hours = listOf(12, 24, 48, 0)
        val labels = listOf("12 Std", "24 Std", "48 Std", "weiss nicht")
        var chosen = 3
        val dur = Button(this).apply {
            isAllCaps = false
            text = "Laufzeit: ${labels[chosen]}"
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity).setItems(labels.toTypedArray()) { _, i ->
                    chosen = i; text = "Laufzeit: ${labels[i]}"
                }.show()
            }
        }
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setView(form(qty, price, dur))
            .setPositiveButton("Hinzufügen") { _, _ ->
                val n = qty.text.toString().toIntOrNull()
                val p = Money.parse(price.text.toString())
                if (n == null || n <= 0 || p == null) {
                    toast("Menge oder Preis ungültig (z. B. 20 und 21s).")
                    return@setPositiveButton
                }
                val now = Api.now()
                synchronized(store) {
                    store.watches.add(Watch(store.newId(), item.id, item.name, n, p,
                        if (hours[chosen] > 0) now + hours[chosen] * 3600L else 0L, now))
                    store.save()
                }
                render()
                background({ Checker.run(this) })
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun addAlert(item: ItemHit) {
        val price = input("Höchstpreis pro Stück, z. B. 18s")
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setView(form(price))
            .setPositiveButton("Hinzufügen") { _, _ ->
                val p = Money.parse(price.text.toString())
                if (p == null) {
                    toast("Preis ungültig (z. B. 18s oder 1g 20s).")
                    return@setPositiveButton
                }
                synchronized(store) {
                    store.alerts.add(PriceAlert(store.newId(), item.id, item.name, p))
                    store.save()
                }
                render()
                if (store.settings.house == 0L) toast("Für Preis-Alarme bitte in den Einstellungen dein Auktionshaus wählen.")
                background({ Checker.run(this) })
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }
}
