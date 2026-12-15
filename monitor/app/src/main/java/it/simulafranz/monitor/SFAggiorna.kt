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

    private var autoCheck: (() -> Unit)? = null
    private var staleCheck: (() -> Unit)? = null
    private var autoPending = false
    private var stalePending = false
    private var staleScheduled = false
    /** ANDROID (canale unico 14/12): monitor libero da controller: parte quel che era in sospeso (al più uno al giorno lo decide SFUpdater) */
    fun controlloAutomatico() {
        if (ponteOkRelease == null) preparaPonte("monitor libero")
        if (autoPending) autoCheck?.invoke()
        else if (stalePending && !staleScheduled) { staleScheduled = true; Uk.after(25.0) { staleScheduled = false; if (stalePending) staleCheck?.invoke() } }    // dopo il controllo, come all'avvio
    }

    fun remoteInstall(): SLHTTPResponse {
        val u = updater ?: return SLHTTPResponse.status(503, mapOf("ok" to false, "error" to "updater_not_ready"))
        if (u.working || u.busy) return SLHTTPResponse.status(200, statusMap(u))
        val a = activity
        Uk.async {
            remoto = true
            SFLog.log("aggiornamento: chiesto dal controller")
            SFCanale.riprendi("aggiornamento chiesto dal controller")          // ANDROID (canale unico 14/12)
            a?.openUpdatesFromController()
            // 15/12: prima di installare (il monitor qui ha internet) mette nella scorta il controller della stessa versione:
            // dopo il riavvio il controller si aggiorna dalla scorta, senza più bisogno di internet
            u.check(true) { o -> if (o != null && remoto) Uk.background { preparaPonteOra("aggiornamento chiesto dal controller"); Uk.async { if (remoto) u.install() } } }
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
    fun manuale() { remoto = false; ctx?.let { SFConfermaInstalla.disarma(it) }; preparaPonte("☰ › Aggiornamenti", forza = true) }      // 15/12: anche con il controller collegato (qui il monitor cerca internet comunque)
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
        // ANDROID (canale unico 14/12): con la rete di casa in pausa (controller collegato) niente controllo: lo si fa appena torna
        // ANDROID (canale unico 14/12, regola dell'utente): controllo del giorno e avviso dei 30 giorni solo SENZA controller
        // collegato (all'avvio prima che se ne colleghi uno, o dopo un minuto senza); altrimenti restano in sospeso e partono
        // appena il monitor è libero (SFCanale.onLibero, ogni 5 s)
        autoCheck = {
            if (SFCanale.inPausa || !SFCanale.liberoDaController()) autoPending = true
            else { autoPending = false; preparaPonte("controllo automatico"); u.check(false) { o -> if (o != null) { SFLog.log("aggiornamento: disponibile la versione ${o.version}"); activity.updateToast("Aggiornamento disponibile (${o.version}): ☰ › Aggiornamenti", 8.0) } } }
        }
        staleCheck = {
            if (SFCanale.inPausa || !SFCanale.liberoDaController()) stalePending = true
            else { stalePending = false; u.staleNotice()?.let { activity.updateToast("$it (☰ › Aggiornamenti)", 10.0) } }
        }
        fun auto() {
            autoCheck?.invoke()
            Uk.after(6 * 3600.0) { auto() }
        }
        Uk.after(25.0) { auto() }
        // scorta per il controller: poco dopo l'avvio (anche subito dopo un aggiornamento) e poi ogni 2 minuti finché non è pronta
        fun scorta() { if (ponteOkRelease == null) { preparaPonte("avvio"); Uk.after(120.0) { scorta() } } }
        Uk.after(8.0) { scorta() }
        // avviso dei 30 giorni (richiesta dell'utente 13/12): i tablet stanno di rado su un Wi-Fi con internet; dopo l'avvio,
        // se il controllo qui sopra non è riuscito e l'ultimo buono è vecchio di 30 giorni o più, lo si ricorda in alto
        Uk.after(50.0) { staleCheck?.invoke() }
    }

    /** ANDROID (ponte e rete di casa 14/12): fino a quando il ponte serve internet (la rete di casa non va in pausa) */
    @Volatile var ponteFinoA = 0.0
    /** ANDROID (ponte e rete di casa 14/12): con il controller collegato la rete di casa può essere in pausa (SFCanale):
     *  prima di leggere GitHub per il controller la si riaggancia e si aspetta internet (al più 25 s; senza chiudere il
     *  gruppo, che porterebbe via il controller). Per 3 minuti dall'ultima richiesta del ponte la pausa non riparte. */
    private fun internetPerPonte() {
        ponteFinoA = CACurrentMediaTime() + 180.0
        val l = java.util.concurrent.CountDownLatch(1)
        Uk.async { SFCanale.perPonte { l.countDown() } }
        try { l.await(25, java.util.concurrent.TimeUnit.SECONDS) } catch (e: InterruptedException) {}
    }

    // MARK: - ANDROID (scorta per il controller 14/12, decisione dell'utente: niente rimbalzi della rete di casa)
    // Quando il monitor ha internet (rete di casa, nessun controller) scarica da GitHub anche l'APK del controller, lo controlla
    // (SHA-256 del latest.json) e lo tiene in files/ponte/ con il latest.json. Il controller collegato si aggiorna da questa scorta:
    // il monitor NON riaggancia la rete di casa mentre il controller è collegato. Senza scorta si prova ancora la via di prima.
    private fun ponteDir(): java.io.File = java.io.File(ctx!!.filesDir, "ponte").also { it.mkdirs() }
    @Volatile private var preparando = false
    private val ponteLock = Any()
    /** 15/12: scorta in scaricamento o aggiornamento chiesto dal controller: la rete di casa non va messa in pausa */
    val occupato: Boolean get() = preparando || remoto
    private var ponteOkRelease: String? = null
    /** scarica nella scorta l'ultimo controller pubblicato (in background; non fa nulla senza internet o con la rete in pausa) */
    fun preparaPonte(perche: String, forza: Boolean = false) {
        if (ctx == null) return
        if (preparando || (!forza && (SFCanale.inPausa || !SFCanale.liberoDaController()))) return
        Uk.background { preparaPonteOra(perche) }
    }
    /** come preparaPonte ma subito e su questo thread (mai sul principale): la chiama anche l'aggiornamento chiesto dal controller */
    private fun preparaPonteOra(perche: String): String? {
        // 15/12: un solo scaricamento alla volta (controllo e presa insieme); chi arriva mentre è in corso aspetta al più 60 s
        val mio = synchronized(ponteLock) { if (preparando) false else { preparando = true; true } }
        if (!mio) { var n = 0; while (preparando && n < 240) { try { Thread.sleep(250) } catch (e: InterruptedException) {}; n++ }; return if (preparando) "Il monitor sta ancora scaricando: riprova tra un minuto." else null }
        var errore: String? = null
        run {
            try {
                val src = source()
                val text = src.manifestText()
                val j = org.json.JSONObject(text)
                val rel = j.optString("release")
                val ce = j.optJSONObject("apps")?.optJSONObject("controller") ?: throw Exception("manca il controller nel latest.json")
                val name = ce.getString("file"); val sha = ce.getString("sha256").lowercase()
                if (!Regex("^[A-Za-z0-9._-]{1,120}\\.apk$").matches(name)) throw Exception("nome non valido")
                val dir = ponteDir()
                val dest = java.io.File(dir, name)
                if (!(dest.exists() && shaFile(dest) == sha)) {
                    val tmp = java.io.File(dir, "$name.part")
                    src.open(name).use { inp -> tmp.outputStream().use { out -> inp.copyTo(out, 32768) } }
                    if (shaFile(tmp) != sha) { tmp.delete(); throw Exception("SHA-256 diverso") }
                    dir.listFiles()?.forEach { if (it.name.endsWith(".apk") && it.name != name) it.delete() }
                    if (!tmp.renameTo(dest)) throw Exception("rinomina non riuscita")
                }
                java.io.File(dir, "latest.json").writeText(text, Charsets.UTF_8)
                if (ponteOkRelease != rel) SFLog.log("aggiornamento: scorta per il controller pronta (release $rel, $name) · $perche")
                ponteOkRelease = rel
            } catch (e: Throwable) {
                errore = SFNetUpdate.describe(e)
                SFLog.log("aggiornamento: scorta per il controller non preparata (" + errore + ") · $perche")
            } finally { preparando = false }
        }
        return errore
    }
    private fun shaFile(f: java.io.File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(32768); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
    /** latest.json della scorta, solo se il controller lì dentro è almeno alla versione di questo monitor (altrimenti è vecchia) */
    private fun scortaManifest(): String? = try {
        val t = java.io.File(ponteDir(), "latest.json").takeIf { it.exists() }?.readText(Charsets.UTF_8)
        val code = t?.let { org.json.JSONObject(it).optJSONObject("apps")?.optJSONObject("controller")?.optInt("version_code") } ?: 0
        if (t != null && code >= SFNetUpdate.installedCode(ctx!!)) t else null
    } catch (e: Exception) { null }
    private fun scortaFile(name: String): java.io.File? = java.io.File(ponteDir(), name).takeIf { it.exists() && it.length() > 0 }

    /** ponte per il controller: le risposte partono subito e i dati arrivano in diretta, fuori dal lucchetto dei comandi */
    fun relay(what: String, query: String): SLHTTPResponse {
        val r = SLHTTPResponse()
        r.status = 200
        if (what == "status") { val u = updater ?: return SLHTTPResponse.status(503, mapOf("ok" to false, "error" to "updater_not_ready")); return SLHTTPResponse.status(200, statusMap(u)) }
        if (what == "manifest") {
            r.contentType = "application/json; charset=utf-8"
            r.stream = stream@{ out ->
                val scorta = scortaManifest()
                // 15/12: controllo chiesto a mano dal controller (fresh=1): se la scorta non ha nulla di più nuovo di chi chiede, si
                // guarda prima internet (altrimenti una versione appena pubblicata non si vedrebbe mai con il controller collegato);
                // se internet non c'è resta la scorta. I controlli automatici (senza fresh) restano sulla scorta: niente rimbalzi.
                val fresh = Regex("(?:^|&)fresh=1(?:&|$)").containsMatchIn(query)
                val chi = Regex("(?:^|&)code=(\\d{1,9})(?:&|$)").find(query)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val scortaCode = scorta?.let { try { org.json.JSONObject(it).optJSONObject("apps")?.optJSONObject("controller")?.optInt("version_code") } catch (e: Exception) { null } } ?: 0
                if (scorta != null && (!fresh || scortaCode > chi)) { SFLog.log("aggiornamento: ponte per il controller dalla scorta (niente internet)"); out.write(scorta.toByteArray(Charsets.UTF_8)); out.flush(); return@stream }
                // 15/12: mai più file passati in diretta da internet al controller (arrivavano troncati quando la rete di casa
                // rimbalzava: «SHA-256 diverso»): il monitor scarica PRIMA tutto nella scorta, controlla, e poi risponde da lì
                internetPerPonte()
                val err = preparaPonteOra("ponte per il controller")
                val text = scortaManifest() ?: scorta ?: org.json.JSONObject().put("error", err ?: "Nessun collegamento a internet").toString()
                out.write(text.toByteArray(Charsets.UTF_8)); out.flush()
            }
            return r
        }
        val name = Regex("(?:^|&)name=([A-Za-z0-9._-]{1,120}\\.apk)(?:&|$)").find(query)?.groupValues?.get(1)
        if (what != "file" || name == null) return SLHTTPResponse.status(404, mapOf("ok" to false, "error" to "not found"))
        r.contentType = "application/vnd.android.package-archive"
        r.stream = stream@{ out ->
            try {
                var f = scortaFile(name)
                if (f == null) { internetPerPonte(); preparaPonteOra("ponte per il controller"); f = scortaFile(name) }      // 15/12: prima nella scorta, poi al controller
                if (f != null) { f.inputStream().use { it.copyTo(out, 32768) }; out.flush(); return@stream }
                SFLog.log("aggiornamento: ponte per il controller senza file ($name non in scorta e internet non raggiungibile)")
            } catch (e: Throwable) { SFLog.log("aggiornamento: ponte per il controller interrotto (" + SFNetUpdate.describe(e) + ")") }
        }
        return r
    }
}
