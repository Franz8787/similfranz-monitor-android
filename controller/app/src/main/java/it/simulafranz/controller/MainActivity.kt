// Portato da src/AppDelegate.m + src/main.m (controller iPad)
// similFranz Controller — avvio dell'app e comandi di verifica via URL (simulafranz-controller://...).
// ANDROID: l'AppDelegate dell'iPad qui è l'attività unica. In più: permesso di posizione (Android 9 lo vuole per la
// ricerca Wi-Fi Direct), chiesto al primo avvio; identità del tablet (CtlIdentity).
// ANDROID (target 34, 14/12): permessi chiesti con una spiegazione breve prima della finestra di Android (CtlPermessi):
// Wi-Fi Direct (posizione fino ad Android 12, «Dispositivi nelle vicinanze» da Android 13) e, una volta sola, «Installa app
// sconosciute» per l'aggiornamento con un clic. Se gli script adb li hanno già dati (Tab Active 2) non compare niente.
package it.simulafranz.controller

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import it.simulafranz.core.SFLog
import it.simulafranz.core.SFRegistro
import it.simulafranz.uk.*
import java.net.URLDecoder
import java.util.Locale

private const val kLocationRequest = 72
private var kScreenIdleMs = 10 * 60 * 1000L   // ANDROID (consumi 29/11)

// ANDROID (registro tecnico 13/12): righe del registro diagnostico (SFLog) copiate nel registro tecnico, per prefisso
private val kRegoleRegistroCtl = listOf(
    "ricerca dei monitor" to SFRegistro.WIFI_DIRECT, "monitor trovato" to SFRegistro.WIFI_DIRECT, "la rete di" to SFRegistro.WIFI_DIRECT,
    "ricerca Wi-Fi Direct" to SFRegistro.WIFI_DIRECT, "canale Wi-Fi Direct" to SFRegistro.WIFI_DIRECT, "rete del monitor" to SFRegistro.WIFI_DIRECT,
    "non ancora nella rete" to SFRegistro.WIFI_DIRECT, "in attesa della rete" to SFRegistro.WIFI_DIRECT, "prova del monitor" to SFRegistro.WIFI_DIRECT,
    "Wi-Fi acceso" to SFRegistro.WIFI_DIRECT, "Wi-Fi spento" to SFRegistro.WIFI_DIRECT,
    "collegamento a " to SFRegistro.COLLEGAMENTO, "COLLEGATO a" to SFRegistro.COLLEGAMENTO, "collegamento con" to SFRegistro.COLLEGAMENTO,
    "il monitor non risponde" to SFRegistro.COLLEGAMENTO, "autorizzato dal monitor" to SFRegistro.COLLEGAMENTO, "associazione" to SFRegistro.COLLEGAMENTO,
    "richiesta fallita" to SFRegistro.RETE, "aggiornamento" to SFRegistro.AGGIORNAMENTO, "volkey" to SFRegistro.STATO, "consumi" to SFRegistro.STATO,
    "Storia Sim chiusa" to SFRegistro.SCHERMATA, "fine scenario" to SFRegistro.STATO, "azzeramento in sospeso" to SFRegistro.STATO)

class MainActivity : Activity() {
    private lateinit var model: CtlModel
    private lateinit var vc: CtlViewController
    private var started = false
    // ANDROID (consumi 29/11, scelta dell'utente): lo schermo restava acceso PER SEMPRE anche sulla schermata di ricerca, senza nessun
    // monitor collegato. Ora, se da 10 minuti non si è collegati a un monitor e nessuno tocca lo schermo, lo schermo è libero
    // di spegnersi con il tempo impostato sul tablet (e l'app si sospende: ricerca ferma). Collegati a un monitor resta sempre acceso.
    private var lastBusyAt = android.os.SystemClock.elapsedRealtime()
    private var screenTimer: NSTimer? = null
    private var screenFree = false
    private fun screenCheck() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (model.link.state == SFLinkConnected) lastBusyAt = now
        val free = now - lastBusyAt >= kScreenIdleMs
        if (free == screenFree) return
        screenFree = free
        if (free) { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); SFLog.log("consumi: nessun monitor collegato da 10 minuti, lo schermo può spegnersi") }
        else { window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); SFLog.log("consumi: lo schermo resta di nuovo acceso") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        SFCompat.togliSplashDiSistema(this)          // ANDROID (target 34, 14/12): Android 12+, niente doppia schermata iniziale
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)      // lo schermo resta acceso durante lo scenario
        Uk.ctx = this
        SFLog.sink = { line -> Log.i("SimilFranzCtl", line) }
        SFLog.prefix = "[similFranz Controller] "
        SFLog.fileName = "SimulaFranz_Controller.log"
        SFLog.directory = cacheDir
        val prefs = CtlAndroidPrefs(this)
        CtlIdentity.ensure(prefs)
        // ANDROID (registro tecnico 13/12): registro tecnico locale in Documenti › similFranz › log › controller (SFRegistro);
        // dal registro diagnostico passano solo le righe con questi prefissi (testi tecnici del codice, nomi fra «» o "" tolti)
        SFRegistroAndroid.avvia(this, "controller", version(), "edizione " + (if (CTL_EDITION_TAG.isEmpty()) "pubblica" else "privata") + " · codice " + CtlIdentity.code())
        SFRegistro.nascondi("controller", CtlIdentity.controllerName(), "‹nome del controller›")
        SFLog.tap = { line -> SFRegistro.daDiagnostico(line, kRegoleRegistroCtl) }
        SFLog.log(String.format(Locale.US, "avvio similFranz Controller %s (codice %s, «%s»)", version(), CtlIdentity.code(), CtlIdentity.controllerName()))

        val dm = DisplayMetrics()
        @Suppress("DEPRECATION") windowManager.defaultDisplay.getRealMetrics(dm)
        // ANDROID (BugFixController 3): tela larga quanto lo schermo, altezza 768 punti come l'iPad. Larghezza = schermo / scala
        // (1280×800 → 1228×768): stessa grandezza di testi e tasti, nessuna fascia nera. Mai meno dei 1024 dell'iPad.
        val sw = maxOf(dm.widthPixels, dm.heightPixels); val sh = minOf(dm.widthPixels, dm.heightPixels)
        CTL_W = maxOf(1024.0, Math.floor(CTL_H * sw / sh))
        UkRootView.prepare(sw, sh, CTL_W, CTL_H)
        CtlThemeLoad(prefs)                  // ANDROID (tema chiaro 14/12): aspetto scelto (di serie scuro), prima di costruire le viste
        val rv = UkRootView(CTL_W, CTL_H)
        rv.root.backgroundColor = CTL_BG                                     // eventuale avanzo di un punto: stesso colore della pagina
        UIViewController.designWidth = CTL_W; UIViewController.designHeight = CTL_H      // schermate modali (editor, debriefing)
        UIViewController.host = rv.canvas
        model = CtlModel(this, prefs)
        vc = CtlViewController(model)
        CtlTastiVolume.install(model, this)      // ANDROID (tasti del volume 13/12): collegati, + e − chiedono a quale dispositivo vanno
        setContentView(rv)
        rv.canvas.addSubview(vc.view)
        // ANDROID (tema chiaro 14/12): cambio di tema dal menu del monitor: si salva la scelta e la regia si ricostruisce subito con
        // i colori nuovi (nessun riavvio). Lo stato del paziente sta nel modello (che resta); la nuova regia eredita dalla vecchia
        // pannello aperto e modifiche in attesa (come AppDelegate applyTheme: dell'iPad)
        CtlThemeSet = { light ->
            if (light != CtlLight) {
                CtlLight = light
                prefs.setString("sf_theme", if (light) "light" else "dark")
                val old = vc
                old.retire()
                rv.root.backgroundColor = CTL_BG
                vc = CtlViewController(model, old)
                rv.canvas.addSubview(vc.view)
                CtlTastiVolume.themeChanged()
                SFLog.log("tema " + (if (light) "chiaro" else "scuro"))
            }
        }
        hideBars()

        // ANDROID (target 34, 14/12): spiegazione breve nel tema, poi la finestra di Android (prima: subito la finestra)
        CtlPermessi.primoAvvio(this, kLocationRequest)
        // ANDROID (assistente del collegamento 14/12)
        CtlAssistente.attuale = CtlAssistente(this, model) { try { requestPermissions(SFCompat.permessiWifiDirect(), kLocationRequest) } catch (e: Exception) {} }
        handleIntent(intent)
        CtlStoria.viewerGone = { if (!started && CtlStoria.viewerOpen == 0) { SFLog.log("Storia Sim chiusa senza tornare alla regia: controller sospeso"); model.suspend() } }
    }

    private fun version(): String = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "?" } catch (e: Exception) { "?" }

    // ANDROID (target 34, 14/12): stesse bandierine di prima su Android 9–10, WindowInsetsController da Android 11 (SFCompat)
    private fun hideBars() = SFCompat.nascondiBarre(window)
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) hideBars() }
    // ANDROID (pannello RCP 22/11): istante vero dell'ultimo dito appoggiato (ev.eventTime, sulla scala di CACurrentMediaTime):
    // «Batti il tempo» misura gli intervalli fra i tocchi da qui, non dal momento (a volte ritardato) in cui l'evento arriva alla vista
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) { lastBusyAt = android.os.SystemClock.elapsedRealtime(); if (screenFree) screenCheck() }
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN)
            CtlTouchDownAt = CACurrentMediaTime() - (android.os.SystemClock.uptimeMillis() - ev.eventTime) / 1000.0
        return super.dispatchTouchEvent(ev)
    }

    // ANDROID (tasti del volume 13/12, come l'iPad del 05/12): collegati a un monitor i tasti fisici + e − li gestisce
    // CtlTastiVolume (pannello «Di quale dispositivo…», indicatore); scollegati passano al sistema come sempre
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (::model.isInitialized && CtlTastiVolume.handleKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        // ANDROID (storia sim 22/11): permesso di scrittura per i PDF della Storia Sim
        if (requestCode == kStoragePermRequest) { CtlStoria.permissionResult(grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED); return }
        if (requestCode != kLocationRequest) return
        // ANDROID (target 34, 14/12): posizione (Android 9–12) o «Dispositivi nelle vicinanze» (Android 13+)
        val ok = SFCompat.wifiDirectOk(this)
        SFLog.log(if (ok) "permesso di posizione concesso (ricerca Wi-Fi Direct)" else "permesso di posizione NEGATO: la ricerca dei monitor non funzionerà")
        if (ok && started) { model.link.stop(); model.link.start() }
        CtlPermessi.dopoWifi(this)
    }

    // applicationDidBecomeActive / applicationDidEnterBackground
    override fun onResume() {
        super.onResume(); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); started = true; model.start()
        screenFree = false; lastBusyAt = android.os.SystemClock.elapsedRealtime()      // ANDROID (consumi 29/11)
        screenTimer?.invalidate(); screenTimer = NSTimer.scheduledTimerWithTimeInterval(30.0, true) { screenCheck() }
        model.link.aSchermo(true)                                        // ANDROID (bassa latenza 14/12)
        CtlAssistente.attuale?.start()                                   // ANDROID (assistente del collegamento 14/12)
    }
    override fun onPause() { model.link.aSchermo(false); CtlAssistente.attuale?.stop(); screenTimer?.invalidate(); screenTimer = null; super.onPause() }
    // ANDROID (fix analisi 22/11, BUG-05): se a coprire la regia è il visore/cartella di Storia Sim (attività nostra) il controller NON
    // si sospende (prima: comando rilasciato sul monitor, collegamento chiuso, ri-autorizzazione fantasma). Si sospende quando il
    // visore se ne va senza tornare alla regia (tasto Home, schermo spento): viewerGone.
    override fun onStop() {
        super.onStop(); started = false
        if (CtlStoria.viewerOpen > 0) { SFLog.log("regia coperta da Storia Sim: il controller resta collegato"); return }
        model.suspend()
    }

    // ANDROID (menu layout a tema 22/11): Indietro chiude il pannello CtlSheet aperto (come faceva l'AlertDialog di sistema)
    @Deprecated("Activity.onBackPressed") override fun onBackPressed() { if (CtlSheet.handleBack()) return; if (::vc.isInitialized && vc.handleBack()) return; super.onBackPressed() }
    override fun onNewIntent(intent: Intent?) { super.onNewIntent(intent); setIntent(intent); handleIntent(intent) }

    // application:openURL: — simulafranz-controller://<comando>?a=b
    private fun handleIntent(i: Intent?) {
        val u = i?.data ?: return
        if (u.scheme != "simulafranz-controller") return
        // ANDROID (audit 26/11, PUL-F1): i comandi via URL solo nelle build di prova (debuggable); in quella distribuita nulla
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) { SFLog.log("openURL ignorato: solo nelle build di prova"); return }
        val q = HashMap<String, String>()
        for (kv in (u.encodedQuery ?: "").split("&")) {
            val r = kv.indexOf('=')
            if (r >= 0) q[kv.substring(0, r)] = try { URLDecoder.decode(kv.substring(r + 1), "UTF-8") } catch (e: Exception) { "" }
        }
        val host = u.host ?: return
        // ANDROID (consumi 29/11): solo per le prove, attesa accorciata: simulafranz-controller://consumi?schermo=60 (secondi)
        if (host == "consumi") { q["schermo"]?.toLongOrNull()?.let { kScreenIdleMs = it * 1000 }; SFLog.log("consumi di prova: schermo " + kScreenIdleMs / 1000 + " s"); return }
        if (host.isNotEmpty()) Uk.after(0.2) { vc.debug(host, q) }
    }
}
