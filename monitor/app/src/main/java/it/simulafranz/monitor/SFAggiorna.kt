// ANDROID (aggiornamento con un clic 13/12): nessun file corrispondente sull'iPad (là SFMonitorUpdater.m).
// Il monitor legge l'ultima Release della repository della sua edizione (SFNetUpdate nel modulo uk), la propone in
// ☰ › Aggiornamenti e fa da ponte verso GitHub per il controller collegato alla sua rete, che non ha internet.
package it.simulafranz.monitor

import android.content.Context
import it.simulafranz.core.SLHTTPResponse
import it.simulafranz.core.SFLog
import it.simulafranz.uk.*

private const val kUpdateRepo = "Franz8787/similfranz-monitor-android"

object SFAggiorna {
    var updater: SFUpdater? = null; private set
    /** ANDROID (Wi-Fi con internet 13/12): lo mette MainActivity = SFDirect.letStationConnect */
    var fixNetwork: ((done: (Boolean) -> Unit) -> Unit)? = null
    private var ctx: Context? = null
    private var edition = "pubblica"

    private var provaDetta = false
    private fun source(): SFUpdateSource {
        val c = ctx!!
        // ANDROID (13/12): fonte di prova (cartella sul tablet, vedi SFFolderSource), per provare senza pubblicare una Release
        SFFolderSource.find(c)?.let { if (!provaDetta) { provaDetta = true; SFLog.log("aggiornamento: uso la FONTE DI PROVA (cartella aggiornamento-prova sul tablet)") }; return it }
        return SFGitHubSource(kUpdateRepo, if (edition == "privata") SFUpdater.token(c) else null)
    }

    // MARK: - ANDROID (aggiornamento di monitor e controller 13/12): aggiornamento COMANDATO DAL CONTROLLER
    // Il controller che comanda manda POST /api/v1/update/install: il monitor controlla l'ultima versione con la sua internet,
    // scarica, controlla (SHA-256, firma, versione) e la passa ad Android; la conferma «Installa» la dà il servizio dei tasti
    // (SFConfermaInstalla) se è attivo, altrimenti resta a chi è vicino al monitor. Il controller legge GET /api/v1/update/status
    // e poi aspetta che /api/v1/health dica la versione nuova.
    private var activity: MainActivity? = null
    @Volatile private var remoto = false
    /** il servizio che può confermare «Installa» è attivo */
    private fun confermaPossibile(): Boolean = ctx?.let { SFTastiGuardia.abilitato(it) } == true

    fun remoteInstall(): SLHTTPResponse {
        val u = updater ?: return SLHTTPResponse.status(503, mapOf("ok" to false, "error" to "updater_not_ready"))
        if (u.working || u.busy) return SLHTTPResponse.status(200, statusMap(u))
        val a = activity
        Uk.async {
            remoto = true
            SFLog.log("aggiornamento: chiesto dal controller")
            a?.openUpdatesFromController()
            u.check(true) { o -> if (o != null && remoto) u.install() }
            chiudiDopo()
        }
        return SLHTTPResponse.status(200, linkedMapOf<String, Any?>("ok" to true, "started" to true, "stage" to "checking",
            "version" to SFVersionShown(), "code" to SFNetUpdate.installedCode(ctx!!), "auto_confirm" to confermaPossibile()))
    }
    // ANDROID (aggiornamento di monitor e controller 13/12): avviso «versioni diverse» (versione del controller dalle sue richieste)
    var controllerVersion: (() -> String?)? = null
    private var myVersion = ""
    /** versione del controller collegato, se diversa da quella del monitor */
    fun altraVersione(): String? { val v = controllerVersion?.invoke() ?: return null; return if (v != myVersion) v else null }
    private var avvisata: String? = null
    /** testo dell'avviso, una volta per ogni coppia di versioni diverse */
    fun avvisoVersioni(): String? {
        val v = altraVersione() ?: run { avvisata = null; return null }
        if (avvisata == v) return null
        avvisata = v
        SFLog.log("aggiornamento: versioni diverse (controller $v, monitor $myVersion)")
        return "Versioni diverse: controller $v, monitor $myVersion · aggiorna dal controller"
    }

    /** aggiornamento comandato finito senza installare (errore o già aggiornato): la schermata «Aggiornamenti» aperta dal
     *  controller sul monitor si chiude da sola dopo 20 s (il monitor sta davanti ai partecipanti); l'esito resta sul controller */
    private fun chiudiDopo() {
        Uk.after(2.0) {
            val u = updater ?: return@after
            if (!remoto) return@after
            if (u.stage == SFUpdater.Stage.ERROR || u.stage == SFUpdater.Stage.UP_TO_DATE) {
                val st = u.stage
                Uk.after(20.0) { if (remoto && u.stage == st) { remoto = false; activity?.closeUpdatesFromController() } }
            } else chiudiDopo()
        }
    }

    /** aggiornamento aperto a mano dal menu ☰: niente conferma automatica */
    fun manuale() { remoto = false; ctx?.let { SFConfermaInstalla.disarma(it) } }
    private fun statusMap(u: SFUpdater): Map<String, Any?> = linkedMapOf("ok" to true, "stage" to u.stage.name.lowercase(),
        "message" to u.message, "fraction" to u.fraction, "offer" to u.offer?.version, "offer_code" to (u.offer?.code ?: 0),
        "version" to SFVersionShown(), "code" to SFNetUpdate.installedCode(ctx!!), "auto_confirm" to confermaPossibile(), "remote" to remoto)

    fun start(activity: MainActivity, edition: String, version: String, scenarioRunning: () -> Boolean) {
        val c = activity.applicationContext
        ctx = c; this.edition = edition
        SFUpdater.token(c)                                    // carica subito la chiave se il computer l'ha lasciata nel file
        val u = SFUpdater(c, "monitor", edition, { source() }, scenarioRunning)
        updater = u
        this.activity = activity
        myVersion = version
        // aggiornamento comandato dal controller: la conferma «Installa» si arma solo adesso (pacchetto già controllato)
        u.beforeInstall = { o -> if (remoto && confermaPossibile()) { SFConfermaInstalla.arma(c, o.code); SFLog.log("aggiornamento: conferma automatica di «Installa» armata per il codice ${o.code}") } }
        u.fixNetwork = { done -> val f = fixNetwork; if (f != null) f(done) else done(false) }
        if (SFUpdater.takeJustUpdated(c)) Uk.after(6.0) { SFLog.log("aggiornamento: installata la versione $version"); activity.updateToast("Monitor aggiornato alla versione $version", 6.0) }
        // controllo da solo: poco dopo l'avvio e poi ogni 6 ore (SFUpdater ne fa al massimo uno al giorno, mai a scenario avviato)
        fun auto() {
            u.check(false) { o -> if (o != null) { SFLog.log("aggiornamento: disponibile la versione ${o.version}"); activity.updateToast("Aggiornamento disponibile (${o.version}): ☰ › Aggiornamenti", 8.0) } }
            Uk.after(6 * 3600.0) { auto() }
        }
        Uk.after(25.0) { auto() }
        // avviso dei 30 giorni (richiesta dell'utente 13/12): i tablet stanno di rado su un Wi-Fi con internet; dopo l'avvio,
        // se il controllo qui sopra non è riuscito e l'ultimo buono è vecchio di 30 giorni o più, lo si ricorda in alto
        Uk.after(50.0) { u.staleNotice()?.let { activity.updateToast("$it (☰ › Aggiornamenti)", 10.0) } }
    }

    /** ponte per il controller: le risposte partono subito e i dati arrivano in diretta, fuori dal lucchetto dei comandi */
    fun relay(what: String, query: String): SLHTTPResponse {
        val r = SLHTTPResponse()
        r.status = 200
        if (what == "status") { val u = updater ?: return SLHTTPResponse.status(503, mapOf("ok" to false, "error" to "updater_not_ready")); return SLHTTPResponse.status(200, statusMap(u)) }
        if (what == "manifest") {
            r.contentType = "application/json; charset=utf-8"
            r.stream = { out ->
                val text = try { source().manifestText() } catch (e: Throwable) {
                    org.json.JSONObject().put("error", SFNetUpdate.describe(e)).toString()
                }
                out.write(text.toByteArray(Charsets.UTF_8)); out.flush()
            }
            return r
        }
        val name = Regex("(?:^|&)name=([A-Za-z0-9._-]{1,120}\\.apk)(?:&|$)").find(query)?.groupValues?.get(1)
        if (what != "file" || name == null) return SLHTTPResponse.status(404, mapOf("ok" to false, "error" to "not found"))
        r.contentType = "application/vnd.android.package-archive"
        r.stream = { out ->
            try {
                source().open(name).use { input ->
                    val buf = ByteArray(32768)
                    while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n) }
                    out.flush()
                }
            } catch (e: Throwable) { SFLog.log("aggiornamento: ponte per il controller interrotto (" + SFNetUpdate.describe(e) + ")") }
        }
        return r
    }
}
