// ANDROID (assistente del collegamento 14/12): nessun file corrispondente sull'iPad. Richiesta dell'utente: le reti si
// sistemano da sole; quando serve un gesto della persona, il controller lo chiede con UNA frase semplice alla volta,
// controlla da solo che il passo sia riuscito e passa al successivo, fino a «Collegamento diretto pronto».
// - Diagnosi: Wi-Fi, modalità aereo, Posizione (Android 10–12), permessi, monitor trovato, finestra «Connetti» di Android,
//   errore dell'ultimo tentativo, chi comanda, ritardo delle letture, comandi senza conferma, segnale, e lo stato del
//   monitor letto da /api/v1/health («link»: gruppo, rete di casa in pausa o su un altro canale, blocco Wi-Fi).
// - Correzioni da sole (SFLink/CtlModel le fanno già: credenziali fresche, ritentativi, blocco Wi-Fi, ricerca); qui si
//   riapre la ricerca e si riprova il collegamento. Ogni passo e ogni esito nel registro tecnico (SFLog).
// - Si apre da sola SOLO quando serve un gesto (Wi-Fi spento, permesso, Posizione, «Connetti») e il controller non è
//   collegato da almeno 15 s; sempre a richiesta da «Controlla il collegamento» (schermata di scelta e Monitor ⋯).
package it.simulafranz.controller

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import it.simulafranz.core.SFLog
import it.simulafranz.uk.CACurrentMediaTime
import it.simulafranz.uk.NSTimer
import it.simulafranz.uk.SFCompat
import it.simulafranz.uk.UIAlertAction
import it.simulafranz.uk.UIAlertActionStyleDefault
import it.simulafranz.uk.Uk
import java.util.Locale

class CtlAssistente(private val activity: Activity, private val m: CtlModel, private val chiediPermessi: () -> Unit) {
    /** un passo: livello 0 verde, 1 giallo, 2 rosso; azione = tasto per il gesto (null = basta aspettare o «Riprova») */
    class Passo(val id: String, val livello: Int, val titolo: String, val frase: String, val azione: String? = null, val fai: (() -> Unit)? = null)

    private var sheet: CtlSheet? = null
    private var shownId: String? = null
    private var timer: NSTimer? = null
    private var monLink: Map<*, *>? = null
    private var monLinkAt = 0.0
    private var notConnectedSince = 0.0
    private val autoGiaMostrati = HashSet<String>()
    private var ultimoLog: String? = null

    private fun ctx(): Context = activity
    private fun aereo(): Boolean = try { Settings.Global.getInt(ctx().contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0 } catch (e: Exception) { false }
    private fun posizioneAccesa(): Boolean = try {
        val lm = ctx().getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled else true
    } catch (e: Exception) { true }
    private fun apri(a: String) = try { activity.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}

    /** il primo passo da fare (in ordine); l'ultimo è «Collegamento diretto pronto» */
    fun passo(): Passo {
        val link = m.link
        if (!link.wifiAcceso) return Passo("wifi", 2, "Wi-Fi spento",
            if (aereo()) "Il tablet è in modalità aereo. Scorri dall'alto e tocca il Wi-Fi per riaccenderlo: la modalità aereo può restare."
            else "Accendi il Wi-Fi: scorri dall'alto e tocca il Wi-Fi.", "Apri il Wi-Fi") { SFCompat.apriPannelloWifi(ctx()) }
        if (!SFCompat.wifiDirectOk(ctx())) return Passo("permessi", 2, "Manca un permesso",
            "Per trovare i monitor Android chiede un permesso. Tocca «Continua» e poi «Consenti».", "Continua") { chiediPermessi() }
        if (Build.VERSION.SDK_INT in 29..32 && !posizioneAccesa()) return Passo("posizione", 2, "Posizione spenta",
            "Accendi la Posizione: scorri dall'alto e tocca «Posizione». Serve ad Android per trovare i monitor (non viene usata).", "Apri le impostazioni") { apri(Settings.ACTION_LOCATION_SOURCE_SETTINGS) }
        if (link.attesaConferma) return Passo("connetti", 1, "Conferma di Android",
            "Nella finestra di Android tocca «Connetti» (sotto il nome della rete DIRECT-…). Se la finestra dice «Nessun dispositivo trovato», tocca «Riprova» qui sotto.")
        if (m.stage != CtlStageReady) {
            val e = link.lastError
            if (link.state == SFLinkConnecting) return Passo("collego", 1, "Collegamento in corso", link.phase.ifEmpty { "Entro nella rete del monitor…" } + "\nAspetta qualche secondo.")
            if (link.monitors.isEmpty()) return Passo("nessuno", 2, "Nessun monitor trovato",
                "Accendi il monitor e apri l'app similFranz Monitor. Poi avvicina i due tablet (meno di 5 metri).", "Cerca di nuovo") { link.stop(); link.start() }
            if (e != null) return Passo("errore", 2, "Collegamento non riuscito", "$e\nTocca il monitor nell'elenco per riprovare.")
            return Passo("scegli", 1, "Scegli il monitor", "Tocca il monitor nell'elenco (il nome è nel menu ☰ del monitor).")
        }
        if (m.comandaUnAltro) return Passo("altro", 1, "Un altro controller sta comandando",
            "Scollega quel controller (Monitor ⋯ › Scollega), oppure qui tocca «Prendi il comando».")
        val ml = monLink
        if (ml != null) {
            if (ml["group"] == false) return Passo("gruppo", 2, "Rete del monitor non pronta", "La ricrea il monitor da solo: aspetta qualche secondo.")
            if (ml["home_paused"] == true) { /* va bene: lo dice la voce finale */ }
            // ANDROID (14/12, richiesta dell'utente): la rete di casa tenuta (regia web, aggiornamento) non è «da sistemare»
        }
        if (m.inInvio > 0) return Passo("invio", 1, "Comandi in invio", "Il monitor risponde lento: aspetta qualche secondo, i comandi partono da soli. Non ripeterli.")
        val avg = m.rttMedio; val max = m.rttMassimo
        val bars = link.signalBars()
        if (avg > 0.3 || (bars in 1..1)) return Passo("lento", 1, "Collegamento lento",
            String.format(Locale.US, "Avvicina i due tablet (risposte in %.0f ms, massimo %.0f ms).", avg * 1000, max * 1000))
        val extra = if (ml?.get("home_paused") == true) "\nIl monitor è sulla rete di casa su un altro canale: l'ho messa in pausa io, non devi fare niente." else ""
        return Passo("pronto", 0, "Collegamento diretto pronto",
            (if (avg > 0) String.format(Locale.US, "Risposte del monitor in %.0f ms (massimo %.0f ms).", avg * 1000, max * 1000) else "Il monitor risponde.") + extra)
    }

    /** stato del monitor da /api/v1/health (al più ogni 10 s, solo da collegati) */
    private fun leggiMonitor() {
        if (m.stage != CtlStageReady || CACurrentMediaTime() - monLinkAt < 10) return
        monLinkAt = CACurrentMediaTime()
        m.link.request("GET", "/api/v1/health", null, null) { st, b -> if (st == 200) monLink = b?.get("link") as? Map<*, *> }
    }

    /** a richiesta: apre la guida */
    fun apri() { SFLog.log("assistente: controllo del collegamento a richiesta"); monLinkAt = 0.0; leggiMonitor(); mostra(passo(), true) }

    /** ogni 2 s (main thread): segue la guida aperta; la apre da sola solo per i gesti e dopo 15 s senza collegamento */
    fun tick() {
        leggiMonitor()
        val p = passo()
        val now = CACurrentMediaTime()
        if (m.stage == CtlStageReady) notConnectedSince = 0.0 else if (notConnectedSince == 0.0) notConnectedSince = now
        val log = p.id + ":" + p.titolo
        if (log != ultimoLog) { SFLog.log("assistente: " + listOf("VERDE", "GIALLO", "ROSSO")[p.livello] + " · " + p.titolo); ultimoLog = log }
        val s = sheet
        if (s != null && s.isOpen) {
            if (p.id != shownId) {
                SFLog.log("assistente: passo " + (shownId ?: "?") + " riuscito, ora: " + p.id)
                mostra(p, false)
                if (p.id == "pronto") Uk.after(4.0) { if (shownId == "pronto") chiudi() }
            }
            return
        }
        if (s != null && !s.isOpen) sheet = null
        val gesto = p.id in setOf("wifi", "permessi", "posizione", "connetti")
        if (gesto && notConnectedSince > 0 && now - notConnectedSince > 15 && CtlSheet.current == null && autoGiaMostrati.add(p.id)) {
            SFLog.log("assistente: serve un gesto (" + p.id + "): guida aperta da sola")
            mostra(p, false)
        }
    }

    private fun mostra(p: Passo, aRichiesta: Boolean) {
        sheet?.let { if (it.isOpen) it.dismiss() }
        shownId = p.id
        val s = CtlSheet.confirm((if (p.livello == 0) "● " else "") + p.titolo, p.frase)
        s.idPrefix = "assistente"
        s.cancelTitle = "Chiudi"
        if (p.azione != null && p.fai != null) { val f = p.fai; s.addAction(UIAlertAction.actionWithTitle(p.azione, UIAlertActionStyleDefault) { SFLog.log("assistente: gesto «" + p.azione + "»"); f(); Uk.after(0.5) { riapri() } }) }
        if (p.id != "pronto") s.addAction(UIAlertAction.actionWithTitle("Riprova", UIAlertActionStyleDefault) { riprova() })
        s.onCancel = { sheet = null; shownId = null }
        sheet = s
        s.present()
    }
    private fun riapri() { if (sheet == null) mostra(passo(), false) }
    private fun chiudi() { sheet?.let { if (it.isOpen) it.dismiss() }; sheet = null; shownId = null }

    /** «Riprova»: riapre la ricerca o il collegamento, poi la guida segue da sola */
    private fun riprova() {
        val l = m.link
        SFLog.log("assistente: «Riprova» (" + (shownId ?: "") + ")")
        when (shownId) {
            "connetti", "errore", "nessuno" -> { if (l.state != SFLinkConnected) { l.stop(); l.start() } }
            else -> {}
        }
        monLinkAt = 0.0
        sheet = null; shownId = null
        Uk.after(1.0) { leggiMonitor(); mostra(passo(), false) }
    }

    companion object { var attuale: CtlAssistente? = null }
    fun start() { timer?.invalidate(); timer = NSTimer.scheduledTimerWithTimeInterval(2.0, true) { tick() } }
    fun stop() { timer?.invalidate(); timer = null }
}
