// Portato da src/SFLink.m (controller iPad) — stessa interfaccia, trasporto diverso.
// similFranz Controller — collegamento DIRETTO con similFranz Monitor, senza nessuna rete Wi-Fi della sala.
// ANDROID: Multipeer non esiste. Il monitor crea da solo un gruppo Wi-Fi Direct (è il "proprietario del gruppo") e lo
// annuncia con la ricerca dei servizi Wi-Fi Direct (DNS-SD, tipo _sfmonitor._tcp) con nome, codice, versione e le
// credenziali della sua rete (SSID "DIRECT-…" + password). Il controller:
//   1. cerca i monitor vicini (ricerca dei servizi Wi-Fi Direct, ripetuta ogni 12 s);
//   2. toccato un monitor, entra nella sua rete come un normale apparecchio Wi-Fi (nessuna finestra di conferma sul
//      monitor, nessuna uscita dall'app), e la ricorda per i collegamenti successivi;
//   3. parla con la stessa API JSON del monitor (HTTP sull'indirizzo del monitor nel gruppo, di solito 192.168.49.1).
// Richiesta {method, path, headers, body} -> risposta {status, body}, come il ponte SFPeerLink dell'iPad.
// ANDROID (target 34, 14/12): il punto 2 da Android 10 in su è diverso. Un'app con target recente non può più aggiungere né
// attivare reti Wi-Fi (addNetwork/enableNetwork non fanno nulla): la rete del monitor si CHIEDE ad Android con
// WifiNetworkSpecifier (SSID e password del monitor, rete solo locale senza internet). La prima volta Android mostra una
// finestra di conferma; poi, per la stessa rete, di solito la dà senza chiedere. Lasciata la richiesta (Scollega) il
// tablet torna da solo alla sua rete Wi-Fi. Su Android 9 (Tab Active 2) tutto resta come prima.
package it.simulafranz.controller

import it.simulafranz.core.SFRegistro

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.SupplicantState
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceRequest
import android.os.Looper
import it.simulafranz.core.Json
import it.simulafranz.core.SFLog
import it.simulafranz.core.SFPrefs
import it.simulafranz.uk.CACurrentMediaTime
import it.simulafranz.uk.NSTimer
import it.simulafranz.uk.SFCompat
import it.simulafranz.uk.Uk
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

// ANDROID (segnale 29/11): tacche del segnale Wi-Fi a 2,4 GHz (canale da 20 MHz), calcolate dalla sensibilità tipica dei ricevitori
// 802.11n: −64 dBm è il minimo per la velocità più alta (MCS7), −82 dBm per la più bassa (MCS0); sotto circa −80 le
// ritrasmissioni si moltiplicano e i comandi (tempo massimo 3 s) cominciano a tardare. Con 3 dB di margine:
//   4 tacche  ≥ −55 dBm  ottimo: margine largo anche col tablet coperto da una persona
//   3 tacche  ≥ −67 dBm  buono: tutto regolare, compresa la «Sala» in video (circa 1,6 Mbit/s)
//   2 tacche  ≥ −75 dBm  al limite: i comandi passano, il video può andare a scatti; non allontanarsi oltre
//   1 tacca   <  −75 dBm  debole: ritardi e possibili cadute; avvicinarsi
// Soglie calcolate, non ancora confrontate con una prova di portata nella sala vera.
fun SFSignalBars(dbm: Int): Int = if (dbm == 0) 0 else if (dbm >= -55) 4 else if (dbm >= -67) 3 else if (dbm >= -75) 2 else 1

const val SFLinkIdle = 0
const val SFLinkConnecting = 1
const val SFLinkConnected = 2

private const val kService = "_sfmonitor._tcp"          // stesso valore in SFDirect.kt (monitor)
// ANDROID (rete robusta 14/12): 3 s erano pochi. Con il monitor anche sulla rete di casa (radio a tempo diviso fra due canali)
// le risposte arrivavano in 0,1–3 s e il controller dava per persi comandi già eseguiti. Ora 6 s per collegarsi e 8 s per la
// risposta; la schermata non aspetta: il comando resta «in invio…» finché non arriva la conferma.
private const val kConnectTimeout = 6.0
private const val kRequestTimeout = 8.0
private const val kKnownKey = "sf_known_monitors"        // monitor già visti: codice -> {name, id, ver, s, p, port}

class SFLinkMonitor {
    var name: String = ""        // es. "similFranz Monitor 7F3A"
    var deviceId: String = ""    // es. "monitor-7F3A"
    var version: String = ""
    // ANDROID: in più rispetto all'iPad
    var code: String = ""        // codice del tablet (distingue due monitor con lo stesso nome)
    var ssid: String = ""        // rete Wi-Fi Direct del monitor
    var pass: String = ""
    var port: Int = 8080
    var busy: String = ""        // nome del controller che lo sta comandando ("" = libero)
    var level: Int = 0           // segnale della sua rete in dBm (0 = sconosciuto): più alto = più vicino
    internal var seenAt = 0.0
    /** tacche del segnale 0…4 (0 = sconosciuto) */
    val bars: Int get() = SFSignalBars(level)
}

class SFLink(private val ctx: Context, displayName: String, private val prefs: SFPrefs) {
    private val me: String = displayName.ifEmpty { "Controller" }
    private val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val p2p = ctx.applicationContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private val io = Executors.newFixedThreadPool(3) { r -> Thread(r, "it.simulafranz.link").apply { isDaemon = true } }
    // ANDROID (rete robusta 14/12): i comandi (POST) hanno thread loro: una lettura dello stato lenta non li fa mai aspettare
    private val cmdIo = Executors.newFixedThreadPool(2) { r -> Thread(r, "it.simulafranz.cmd").apply { isDaemon = true; priority = Thread.NORM_PRIORITY + 1 } }

    private val found = ArrayList<SFLinkMonitor>()
    /** monitor visibili: prima l'ultimo usato, poi i più vicini (segnale più forte) */
    // ANDROID (audit 21/11): l'ultimo usato si riconosce dal CODICE del tablet, non dal nome (rinominato o due monitor con lo
    // stesso nome nell'armadio); il nome resta solo per i dati salvati da versioni vecchie, senza codice
    val monitors: List<SFLinkMonitor> get() = found.sortedWith(compareBy<SFLinkMonitor>({ if (isLastUsed(it)) 0 else 1 }, { if (it.level == 0) 1 else 0 }, { -it.level }, { it.name }))
    val lastUsed: String? get() = prefs.string("sf_monitor")
    val lastUsedCode: String? get() = prefs.string("sf_monitor_code")
    fun isLastUsed(m: SFLinkMonitor): Boolean { val c = lastUsedCode; return if (!c.isNullOrEmpty()) m.code == c else m.name == lastUsed }
    val isRunning: Boolean get() = running
    /** codice del monitor a cui si è collegati o ci si sta collegando */
    val targetCode: String? get() = target?.code
    var state: Int = SFLinkIdle; private set
    var connectedName: String? = null; private set
    var lastError: String? = null; private set
    /** ANDROID: a che punto è il collegamento, in parole semplici (per la schermata "Collegamento a …") */
    var phase: String = ""; private set
    private fun setPhase(p: String) { if (p != phase) { phase = p; changed() } }
    /** main thread: elenco o stato cambiati */
    var onChange: (() -> Unit)? = null

    private var running = false
    private var target: SFLinkMonitor? = null
    // ANDROID (audit 26/11, RETE-R12): scritti sul main thread, letti anche dai thread di rete e della Sala
    @Volatile private var network: Network? = null
    @Volatile private var host: String = "192.168.49.1"
    private var watch: NSTimer? = null
    private var joinTimer: NSTimer? = null
    private var joinStarted = 0.0
    private var probing = false
    private var session = 0                      // cambia a ogni collegamento: le risposte vecchie si ignorano
    private var fails = 0

    private fun changed() { aggiornaLock(); onChange?.invoke() }

    // ANDROID (bassa latenza 14/12): col solo collegamento diretto il ping dal monitor dava 4–5 ms con una punta di 70–110 ms
    // ogni secondo circa: è il risparmio energetico Wi-Fi di QUESTO tablet (i pacchetti aspettano il beacon successivo, ogni
    // 102 ms). Mentre la regia è a schermo e collegata a un monitor si tiene un blocco Wi-Fi che lo toglie: «bassa latenza» da
    // Android 10, «alte prestazioni» su Android 9. Si rilascia fuori schermo (onPause) e allo scollegamento.
    private var lock: WifiManager.WifiLock? = null
    // ANDROID (Lenovo 14/12): sul Lenovo TB-X306X (Android 10, MT8768) la «bassa latenza» non è supportata dal driver
    // (low_latency_active_time 0) e il ping restava a punte di 100+ ms: si tiene SEMPRE anche il blocco «alte prestazioni»
    private var lockHp: WifiManager.WifiLock? = null
    private var visibile = false
    fun aSchermo(v: Boolean) { visibile = v; aggiornaLock() }
    @Suppress("DEPRECATION")
    private fun aggiornaLock() {
        val serve = visibile && state == SFLinkConnected
        try {
            if (serve) {
                if (lock == null) {
                    val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    lock = wifi.createWifiLock(mode, "similFranz:controller").apply { setReferenceCounted(false) }
                }
                if (Build.VERSION.SDK_INT >= 29 && lockHp == null) lockHp = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "similFranz:controller-hp").apply { setReferenceCounted(false) }
                if (lockHp?.isHeld == false) lockHp?.acquire()
                if (lock?.isHeld == false) { lock?.acquire(); SFLog.log(if (Build.VERSION.SDK_INT >= 29) "wifi: blocco a bassa latenza + alte prestazioni attivo" else "wifi: blocco ad alte prestazioni attivo") }
            } else if (lock?.isHeld == true) { lock?.release(); if (lockHp?.isHeld == true) lockHp?.release(); SFLog.log("wifi: blocco rilasciato") }
        } catch (e: Exception) { SFLog.log("wifi: blocco non disponibile: $e") }
    }
    // diagnosi del collegamento: lo stesso messaggio una volta sola di fila (il controllo gira ogni mezzo secondo)
    private var lastDiag: String? = null
    private fun diag(s: String) { if (s != lastDiag) { lastDiag = s; SFLog.log(s) } }

    // MARK: - Avvio

    fun start() {
        if (running) return
        running = true
        if (!wifi.isWifiEnabled) {
            @Suppress("DEPRECATION") val ok = SFCompat.wifiDaApp && try { wifi.setWifiEnabled(true) } catch (e: Exception) { false }
            SFLog.log(if (ok) "Wi-Fi acceso dall'app" else "Wi-Fi spento e non riattivabile dall'app")
            // ANDROID (target 34, 14/12): da Android 10 l'app non accende il Wi-Fi: si apre il pannello del Wi-Fi e lo si dice
            if (!ok && !SFCompat.wifiDaApp) { lastError = "Wi-Fi spento: accendilo dal pannello che si è aperto (o dalle impostazioni rapide)"; SFCompat.apriPannelloWifi(ctx) }
        }
        if (p2p != null && channel == null) channel = p2p.initialize(ctx.applicationContext, Looper.getMainLooper()) { channel = null; SFLog.log("canale Wi-Fi Direct perso") }
        setupDiscovery()
        SFLog.log(String.format(Locale.US, "ricerca dei monitor avviata (io sono \"%s\")", me))
        watch?.invalidate()
        watch = NSTimer.scheduledTimerWithTimeInterval(12.0, true) { tick() }
        tick()
        cm.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), netCb)
    }

    fun stop() {
        if (!running) return
        running = false
        watch?.invalidate(); watch = null
        try { cm.unregisterNetworkCallback(netCb) } catch (e: Exception) {}
        stopDiscovery()
        dropSession(null)
        // ANDROID (reti «strane» 14/12): Android 10+: la richiesta della rete del monitor NON si lascia qui (app in secondo
        // piano): al ritorno la si riusa senza chiederla di nuovo, quindi senza finestra. Si lascia con «Scollega» (leave).
        aggiornaLock()
        found.clear()
        changed()
    }

    // MARK: - Ricerca

    private fun setupDiscovery() {
        val p = p2p ?: return; val ch = channel ?: return
        p.setDnsSdResponseListeners(ch, { _, _, _ -> }, { domain, txt, dev ->
            if (!domain.lowercase(Locale.ROOT).contains(kService)) return@setDnsSdResponseListeners
            if (txt["type"] != "monitor") return@setDnsSdResponseListeners
            val code = txt["code"] ?: dev.deviceAddress
            var m = found.firstOrNull { it.code == code }
            if (m == null) { m = SFLinkMonitor(); m.code = code; found.add(m); SFLog.log(String.format(Locale.US, "monitor trovato: \"%s\" (%s, v%s)", txt["name"] ?: "?", txt["id"] ?: "", txt["ver"] ?: "")) }
            m.name = txt["name"] ?: dev.deviceName ?: code
            m.deviceId = txt["id"] ?: ""; m.version = txt["ver"] ?: ""
            val oldSsid = m.ssid
            m.ssid = txt["s"] ?: ""; m.pass = txt["p"] ?: ""
            m.port = txt["port"]?.toIntOrNull() ?: 8080
            m.busy = txt["busy"] ?: ""
            m.seenAt = CACurrentMediaTime()
            readLevels()
            remember(m)
            // ANDROID (collegamento 29/11): la rete Wi-Fi Direct del monitor cambia nome quando il monitor la ricrea (riavvio del
            // tablet: DIRECT-vt… → DIRECT-lV… → DIRECT-E4… in tre giorni). Se ci si sta collegando proprio a quel monitor con le
            // credenziali ricordate, si passa subito alla rete nuova (prima: 25 s a vuoto per tentativo, anche più di un minuto).
            val t = target
            if (t != null && state == SFLinkConnecting && t.code == code && m.ssid.isNotEmpty() && (t.ssid != m.ssid || t.pass != m.pass || (oldSsid.isNotEmpty() && oldSsid != m.ssid))) {
                val was = if (t.ssid != m.ssid) t.ssid else oldSsid
                SFLog.log(String.format(Locale.US, "la rete di \"%s\" ha cambiato nome (%s → %s): entro in quella nuova", m.name, was, m.ssid))
                if (was.isNotEmpty() && was != m.ssid) forgetNet(was)
                t.ssid = m.ssid; t.pass = m.pass; t.port = m.port; t.name = m.name; connectedName = m.name
                joinStarted = CACurrentMediaTime(); lastRefresh = joinStarted
                join(t)
            }
            // ANDROID (ricollegamento 30/11): annuncio sentito = il monitor è di nuovo acceso con la sua rete (nome invariato):
            // si rientra subito, senza aspettare la prossima scansione del sistema
            else if (t != null && state == SFLinkConnecting && t.code == code && m.ssid.isNotEmpty()) rejoin(t, 3.0)
            changed()
        })
    }

    private fun stopDiscovery() {
        val p = p2p ?: return; val ch = channel ?: return
        try { p.clearServiceRequests(ch, null); p.stopPeerDiscovery(ch, null) } catch (e: Exception) {}
    }

    /** ogni 12 s: nuova ricerca (se non si è collegati), toglie i monitor non più visti da 45 s */
    private var idleTicks = 0; private var emptySince = 0.0
    private fun tick() {
        if (!running) return
        val now = CACurrentMediaTime()
        val before = found.size
        found.removeAll { now - it.seenAt > 45 && !(state != SFLinkIdle && it.name == connectedName) }
        if (found.size != before) changed()
        // ANDROID (audit 21/11): niente ricerca anche mentre ci si COLLEGA (prima solo da collegati): la ricerca Wi-Fi Direct fa
        // saltare la radio fra i canali e rallenta proprio l'ingresso nella rete del monitor durante un ricollegamento
        // ANDROID (elenco dei monitor 30/11): da collegati il conto «nessun monitor da 2 minuti» si azzera. Prima restava quello
        // dell'avvio (elenco vuoto al primo giro, poi collegamento con le credenziali ricordate): dopo «Scollega e scegli un altro
        // monitor» la ricerca partiva già rallentata, una al minuto, e l'elenco restava vuoto per oltre un minuto.
        if (state != SFLinkIdle) { emptySince = 0.0; idleTicks = 0; return }
        // ANDROID (audit 21/11, ANALISI_ESPERTO B9): nessun monitor da 2 minuti: una ricerca al minuto invece che ogni 12 s
        if (found.isEmpty()) { if (emptySince == 0.0) emptySince = now } else emptySince = 0.0
        if (emptySince > 0 && now - emptySince > 120 && (idleTicks++ % 5) != 0) return
        readLevels()
        @Suppress("DEPRECATION") try { wifi.startScan() } catch (e: Exception) {}     // segnale delle reti dei monitor: chi è più vicino
        // ANDROID (reti «strane» 14/12): Wi-Fi spento e riacceso, modalità aereo: se il canale Wi-Fi Direct è andato perso lo si
        // riapre qui (prima restava perso fino al riavvio dell'app: nessun monitor in elenco)
        if (p2p != null && channel == null && wifi.isWifiEnabled) {
            channel = p2p.initialize(ctx.applicationContext, Looper.getMainLooper()) { channel = null; SFLog.log("canale Wi-Fi Direct perso") }
            SFLog.log("canale Wi-Fi Direct riaperto"); setupDiscovery()
        }
        val p = p2p ?: return; val ch = channel ?: return
        try {
            p.clearServiceRequests(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { addRequest() }
                override fun onFailure(reason: Int) { addRequest() }
            })
        } catch (e: SecurityException) { lastError = "manca il permesso di posizione (serve ad Android per Wi-Fi Direct)"; changed() }
    }
    // ANDROID (collegamento 29/11): durante il collegamento, se dopo 6 s non si è ancora nella rete del monitor (la rete con
    // quel nome forse non esiste più), una ricerca ogni 10 s per rileggere le credenziali. Non rallenta nulla: non si è in nessuna rete.
    private var lastRefresh = 0.0
    private fun refreshWhileJoining() {
        val now = CACurrentMediaTime()
        if (now - joinStarted < 6 || now - lastRefresh < 10) return
        lastRefresh = now
        diag("la rete del monitor non si trova: rileggo l'annuncio del monitor")
        val p = p2p ?: return; val ch = channel ?: return
        try {
            p.clearServiceRequests(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { addRequest() }
                override fun onFailure(reason: Int) { addRequest() }
            })
        } catch (e: SecurityException) {}
    }
    // toglie dal tablet una rete del monitor che non esiste più (le reti salvate dall'app si possono togliere dall'app)
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun forgetNet(ssid: String) {
        if (nuovo) { if (specSsid == ssid) releaseSpec(); return }      // ANDROID (target 34, 14/12): l'app non salva reti
        try { val q = "\"" + ssid + "\""; for (c in wifi.configuredNetworks ?: emptyList()) if (c.SSID == q) wifi.removeNetwork(c.networkId) } catch (e: Exception) {}
    }
    private fun addRequest() {
        val p = p2p ?: return; val ch = channel ?: return
        try {
            p.addServiceRequest(ch, WifiP2pDnsSdServiceRequest.newInstance(), null)
            // i Samsung rispondono alla ricerca dei servizi solo con la ricerca dei dispositivi attiva
            p.discoverPeers(ch, null)
            p.discoverServices(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {}
                override fun onFailure(reason: Int) { if (state == SFLinkIdle) SFLog.log("ricerca Wi-Fi Direct non avviata (codice $reason)") }
            })
        } catch (e: SecurityException) { lastError = "manca il permesso di posizione (serve ad Android per Wi-Fi Direct)"; changed() }
    }

    // segnale delle reti "DIRECT-…" dei monitor dall'ultima scansione Wi-Fi (serve il permesso di posizione)
    private fun readLevels() {
        val res = try { wifi.scanResults } catch (e: SecurityException) { null } ?: return
        var ch = false
        for (m in found) {
            val r = res.firstOrNull { it.SSID == m.ssid } ?: continue
            if (r.level != m.level) { m.level = r.level; ch = true }
        }
        if (ch) changed()
    }

    // monitor già visti: si ricordano le credenziali, così il ricollegamento funziona anche se la ricerca tace
    private fun remember(m: SFLinkMonitor) {
        @Suppress("UNCHECKED_CAST") val all = LinkedHashMap((prefs.json(kKnownKey) as? Map<String, Any?>) ?: emptyMap())
        val d = linkedMapOf<String, Any?>("name" to m.name, "id" to m.deviceId, "ver" to m.version, "s" to m.ssid, "p" to m.pass, "port" to m.port.toLong())
        if (all[m.code] != d) { all[m.code] = d; prefs.setJson(kKnownKey, all) }
    }
    /** monitor ricordato con quel nome (anche se ora non è nell'elenco) */
    fun known(name: String?): SFLinkMonitor? = knownWhere { code, d -> d["name"] == name && name != null }
    /** ANDROID (audit 21/11): monitor ricordato con quel CODICE (identità del tablet, non cambia rinominandolo) */
    fun knownCode(code: String?): SFLinkMonitor? = knownWhere { c, _ -> code != null && c == code }
    private fun knownWhere(match: (String, Map<*, *>) -> Boolean): SFLinkMonitor? {
        @Suppress("UNCHECKED_CAST") val all = (prefs.json(kKnownKey) as? Map<String, Any?>) ?: return null
        for ((code, v) in all) {
            val d = v as? Map<*, *> ?: continue
            if (!match(code, d)) continue
            val m = SFLinkMonitor(); m.code = code; m.name = d["name"] as? String ?: code
            m.deviceId = d["id"] as? String ?: ""; m.version = d["ver"] as? String ?: ""
            m.ssid = d["s"] as? String ?: ""; m.pass = d["p"] as? String ?: ""; m.port = (d["port"] as? Number)?.toInt() ?: 8080
            return m
        }
        return null
    }

    // MARK: - Collegamento

    fun connectTo(monitor: SFLinkMonitor) {
        // ANDROID (audit 21/11): mai collegarsi a ricerca ferma (app in secondo piano): stop() avvisa del cambio di stato e il
        // modello provava subito a ricollegarsi, lasciando un tentativo di collegamento attivo con l'app chiusa
        if (!running) return
        if (monitor.ssid.isEmpty()) { lastError = "il monitor non ha ancora la sua rete Wi-Fi Direct"; changed(); return }
        teardown()
        target = monitor; connectedName = monitor.name; state = SFLinkConnecting; lastError = null; phase = "1 di 2 · Entro nella rete del monitor…"
        specRifiuti = 0
        session++
        SFLog.log(String.format(Locale.US, "collegamento a \"%s\" (rete %s)", monitor.name, monitor.ssid))
        join(monitor)
        changed()
        joinStarted = CACurrentMediaTime(); lastRefresh = 0.0
        joinTimer?.invalidate()
        joinTimer = NSTimer.scheduledTimerWithTimeInterval(0.5, true) { checkJoin() }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun join(m: SFLinkMonitor) {
        lastJoinAt = CACurrentMediaTime()
        if (nuovo) {          // ANDROID (target 34, 14/12): Android 10+
            // ANDROID (finestre di sistema 14/12): la rete si chiede ad Android SOLO con nome e password dell'ultimo annuncio
            // sentito (meno di 60 s fa). Con quelli ricordati, se il monitor ha ricreato la rete con un altro nome, Android cerca
            // una rete che non c'è più e mostra «Nessun dispositivo trovato». Senza annuncio fresco si aspetta l'annuncio
            // (la ricerca resta accesa mentre ci si collega): appena arriva, si entra con le credenziali nuove.
            val f = found.firstOrNull { it.code == m.code && it.ssid.isNotEmpty() && CACurrentMediaTime() - it.seenAt < 60 }
            if (f == null) { if (specCb == null) diag("aspetto l'annuncio del monitor prima di chiedere la rete ad Android"); refreshWhileJoining(); return }
            if (f.ssid != m.ssid || f.pass != m.pass) { SFLog.log(String.format(Locale.US, "credenziali aggiornate dall'ultimo annuncio (%s → %s)", m.ssid, f.ssid)); m.ssid = f.ssid; m.pass = f.pass; m.port = f.port }
            joinSpec(m); return
        }
        if (!wifi.isWifiEnabled) try { wifi.setWifiEnabled(true) } catch (e: Exception) {}
        val q = "\"" + m.ssid + "\""
        val cur = wifi.connectionInfo
        if (cur != null && cur.ssid == q && cur.ipAddress != 0) return              // già nella rete giusta
        var id = -1
        try { for (c in wifi.configuredNetworks ?: emptyList()) if (c.SSID == q) { id = c.networkId; break } } catch (e: SecurityException) {}
        val conf = WifiConfiguration()
        conf.SSID = q; conf.preSharedKey = "\"" + m.pass + "\""
        conf.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK)
        if (id >= 0) { conf.networkId = id; val u = wifi.updateNetwork(conf); if (u >= 0) id = u }
        else id = wifi.addNetwork(conf)
        if (id < 0) { SFLog.log("rete del monitor non aggiunta"); return }
        wifi.enableNetwork(id, true)
        wifi.reconnect()
    }

    // ANDROID (ricollegamento 30/11): mentre ci si collega e non si è ancora nella rete del monitor, l'ingresso si richiede di
    // nuovo ogni 8 s (e subito quando si sente l'annuncio del monitor). Prima si chiedeva UNA volta sola per tentativo (25 s): se in
    // quel momento la rete non c'era ancora (app del monitor appena riavviata) il tablet rientrava solo alla scansione successiva
    // del sistema (ogni 20 s e oltre) o al tentativo dopo: «Ricollegamento…» per più di 30 s con il monitor già pronto.
    // Mai durante un'associazione già in corso (la si farebbe ripartire da capo).
    private var lastJoinAt = 0.0
    @Suppress("DEPRECATION")
    private fun rejoin(m: SFLinkMonitor, minGap: Double) {
        if (CACurrentMediaTime() - lastJoinAt < minGap) return
        // ANDROID (target 34, 14/12): Android 10+: la richiesta resta attiva finché non la si lascia; se ne fa una nuova solo
        // se non c'è (rifarla farebbe ricomparire la finestra di conferma di Android)
        if (nuovo) { if (specCb == null) { SFLog.log("non ancora nella rete del monitor: richiedo di nuovo l'ingresso"); join(m) }; return }
        val ci = try { wifi.connectionInfo } catch (e: Exception) { null }
        when (ci?.supplicantState) {
            SupplicantState.AUTHENTICATING, SupplicantState.ASSOCIATING, SupplicantState.ASSOCIATED,
            SupplicantState.FOUR_WAY_HANDSHAKE, SupplicantState.GROUP_HANDSHAKE -> return
            SupplicantState.COMPLETED -> if (ci.ssid == "\"" + m.ssid + "\"") return      // già dentro: manca solo l'indirizzo
            else -> {}
        }
        SFLog.log("non ancora nella rete del monitor: richiedo di nuovo l'ingresso")
        join(m)
    }

    private fun gateway(): String? {
        if (nuovo) return specGateway()            // ANDROID (target 34, 14/12)
        @Suppress("DEPRECATION") val ci = wifi.connectionInfo ?: return null
        if (ci.ipAddress == 0) return null
        @Suppress("DEPRECATION") val g = wifi.dhcpInfo?.gateway ?: 0
        if (g == 0) return null
        return String.format(Locale.US, "%d.%d.%d.%d", g and 0xff, (g shr 8) and 0xff, (g shr 16) and 0xff, (g shr 24) and 0xff)
    }
    // la rete Android che ha DAVVERO un indirizzo nella rete del monitor (192.168.49.x): Android tiene in elenco anche
    // reti Wi-Fi di tentativi precedenti già chiuse, e legarsi a una di quelle fallisce ("Machine is not on the network")
    private fun wifiNetwork(): Network? {
        if (nuovo) { val n = specNet ?: return null; return if (cm.getLinkProperties(n)?.linkAddresses?.any { it.address is Inet4Address } == true) n else null }
        @Suppress("DEPRECATION") for (n in cm.allNetworks) {
            val c = cm.getNetworkCapabilities(n) ?: continue
            if (!c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
            val lp = cm.getLinkProperties(n) ?: continue
            if (lp.linkAddresses.any { it.address.hostAddress?.startsWith("192.168.49.") == true }) return n
        }
        return null
    }

    // mentre ci si collega: rete del monitor raggiunta? allora si chiede /api/v1/health (libero, non conta come PIN errato)
    private fun checkJoin() {
        val m = target
        if (state != SFLinkConnecting || m == null) { joinTimer?.invalidate(); joinTimer = null; return }
        // ANDROID (target 34, 14/12): su Android 10+ c'è il tempo di toccare la conferma di Android (60 s), poi 15 s per il monitor
        val limite = if (!nuovo) 25.0 else if (specNet == null) 60.0 else maxOf(25.0, specAt - joinStarted + 15)
        if (CACurrentMediaTime() - joinStarted > limite) { joinTimer?.invalidate(); joinTimer = null; dropSession("il monitor non ha risposto"); return }
        if (probing) return
        val gw = gateway()
        val net = wifiNetwork()
        val el = CACurrentMediaTime() - joinStarted
        if (gw == null || net == null) {
            diag("in attesa della rete del monitor (gateway=$gw, rete=${net != null})")
            refreshWhileJoining()
            rejoin(m, 8.0)          // ANDROID (ricollegamento 30/11)
            setPhase(if (nuovo && el < 30) "1 di 2 · Entro nella rete del monitor… Se Android chiede conferma, tocca «Connetti»."
                     else if (el < 8) "1 di 2 · Entro nella rete del monitor…" else "1 di 2 · La rete del monitor non risponde: il monitor è acceso e vicino?")
            return
        }
        setPhase(if (el < 6) "2 di 2 · Rete del monitor raggiunta, lo chiamo…" else "2 di 2 · Il monitor non risponde: sul monitor l'app similFranz Monitor deve essere aperta.")
        probing = true
        val s = session
        io.execute {
            val r = http(net, gw, m.port, "GET", "/api/v1/health", null, null)
            Uk.async {
                probing = false
                if (s != session || state != SFLinkConnecting) return@async
                val b = r.second
                diag("prova del monitor su $gw:${m.port} -> ${r.first} ${b?.get("device_id") ?: ""}")
                if (r.first == 200 && b?.get("service") == "SimulaFranz_Monitor" && (m.deviceId.isEmpty() || b["device_id"] == m.deviceId)) {
                    joinTimer?.invalidate(); joinTimer = null
                    network = net; host = gw
                    state = SFLinkConnected; lastError = null; fails = 0
                    SFRegistro.nascondi("monitor", m.name, "‹nome del monitor›")      // ANDROID (registro tecnico 13/12)
                    SFLog.log(String.format(Locale.US, "COLLEGATO a \"%s\" (%s:%d)", m.name, gw, m.port))
                    stopDiscovery()
                    changed()
                }
            }
        }
    }

    fun disconnect() {
        val m = target
        // ANDROID (elenco dei monitor 30/11): il monitor appena lasciato è acceso (ci si parlava fino a un attimo fa) ma l'ultimo
        // annuncio sentito è di prima del collegamento: senza questo il giro successivo lo toglieva dall'elenco come «non più
        // visto da 45 s» e l'elenco tornava vuoto. Resta in elenco mentre la ricerca, che riparte subito (prima: fino a 12 s
        // dopo), lo ritrova.
        if (m != null && state == SFLinkConnected && m.code.isNotEmpty()) {
            val f = found.firstOrNull { it.code == m.code } ?: m.also { found.add(it) }      // collegato con le credenziali ricordate, mai sentito
            f.seenAt = CACurrentMediaTime()
        }
        dropSession(null)
        // il controller lascia la rete del monitor (scollegato a mano: non ci si deve ricollegare da soli)
        if (m != null) leave(m)
        emptySince = 0.0; idleTicks = 0
        Uk.after(1.0) { if (running && state == SFLinkIdle) tick() }
    }
    @Suppress("DEPRECATION")
    private fun leave(m: SFLinkMonitor) {
        if (nuovo) { releaseSpec(); return }      // ANDROID (target 34, 14/12): il tablet torna da solo alla sua rete Wi-Fi
        try {
            val q = "\"" + m.ssid + "\""
            for (c in wifi.configuredNetworks ?: emptyList()) if (c.SSID == q) wifi.disableNetwork(c.networkId)
            if (wifi.connectionInfo?.ssid == q) wifi.disconnect()
            // le altre reti salvate tornano disponibili (enableNetwork(…, true) le aveva disattivate)
            for (c in wifi.configuredNetworks ?: emptyList()) if (c.SSID != q) wifi.enableNetwork(c.networkId, false)
        } catch (e: SecurityException) {}
    }

    /** Il collegamento sembra vivo ma il monitor non risponde più: lo si chiude e si riparte da una ricerca pulita. */
    fun resetAfterSilence() {
        if (state != SFLinkIdle) { SFLog.log("il monitor non risponde: collegamento chiuso e ricerca riavviata"); dropSession("il monitor non rispondeva più") }
    }

    // chiude senza avvisare nessuno (chi chiama decide quando notificare il cambiamento)
    private fun teardown() {
        joinTimer?.invalidate(); joinTimer = null
        session++
        target = null; network = null; state = SFLinkIdle; connectedName = null; probing = false
    }
    private fun dropSession(error: String?) {
        teardown()
        if (error != null) {
            lastError = error
            fails++
            // si riparte con una ricerca pulita dopo una breve pausa (il monitor ricompare quando è raggiungibile)
            Uk.after(2.5) { if (running && state == SFLinkIdle) tick() }
        }
        changed()
    }

    // la rete Wi-Fi è caduta mentre si era collegati
    private val netCb = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(n: Network) {
            Uk.async { if (state == SFLinkConnected && n == network) { SFLog.log(String.format(Locale.US, "collegamento con \"%s\" chiuso", connectedName)); dropSession("collegamento interrotto") } }
        }
    }

    // MARK: - ANDROID (target 34, 14/12): rete del monitor chiesta ad Android (Android 10+)

    private val nuovo = Build.VERSION.SDK_INT >= 29
    private var specCb: ConnectivityManager.NetworkCallback? = null
    private var specSsid: String? = null
    private var specPass: String? = null
    @Volatile private var specNet: Network? = null
    @Volatile private var specRssi = 0
    @Volatile private var specFreq = 0
    private var specAt = 0.0                     // quando Android ha dato la rete
    private var specRifiuti = 0
    /** ANDROID (assistente del collegamento 14/12): Android 10+, rete del monitor chiesta e non ancora data: c'è (o ci sarà) la finestra «Connetti» */
    val attesaConferma: Boolean get() = nuovo && state == SFLinkConnecting && specCb != null && specNet == null
    val wifiAcceso: Boolean get() = try { wifi.isWifiEnabled } catch (e: Exception) { true }                  // finestre di Android finite male in questo tentativo di collegamento

    private fun joinSpec(m: SFLinkMonitor) {
        if (Build.VERSION.SDK_INT < 29) return
        if (specCb != null && specSsid == m.ssid && specPass == m.pass) return        // richiesta già fatta: si aspetta Android
        releaseSpec()
        // ANDROID (finestre di sistema 14/12): Android ricorda la conferma «Connetti» solo per una rete precisa (nome E indirizzo
        // BSSID): senza indirizzo la finestra compare a ogni richiesta. L'indirizzo si prende dall'ultima scansione (Android 10–12,
        // con la posizione); se non si trova (Android 13+ senza posizione) si chiede solo per nome.
        val b = WifiNetworkSpecifier.Builder().setSsid(m.ssid).setWpa2Passphrase(m.pass)
        val bssid = try { @SuppressLint("MissingPermission") val l = wifi.scanResults; l?.filter { it.SSID == m.ssid }?.maxByOrNull { it.level }?.BSSID } catch (e: Exception) { null }
        if (bssid != null) try { b.setBssid(android.net.MacAddress.fromString(bssid)) } catch (e: Exception) {}
        val spec = b.build()
        val req = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(spec).build()
        val ssid = m.ssid
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) { val me = this; Uk.async { if (specCb === me) { specNet = n; specAt = CACurrentMediaTime(); SFLog.log("rete del monitor data da Android ($ssid)") } } }
            override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) {
                if (Build.VERSION.SDK_INT < 29) return
                val r = (c.transportInfo as? WifiInfo)?.rssi ?: return
                if (r < 0 && r > -120) specRssi = r
                val f = (c.transportInfo as? WifiInfo)?.frequency ?: 0
                if (f > 0) specFreq = f
            }
            override fun onLost(n: Network) { val me = this; Uk.async { if (specCb === me && specNet == n) { specNet = null; specRssi = 0; SFLog.log("rete del monitor persa ($ssid)")
                if (state == SFLinkConnected && network == n) dropSession("collegamento interrotto") } } }
            override fun onUnavailable() {
                val me = this
                Uk.async {
                    if (specCb !== me) return@async
                    specCb = null; specSsid = null; specPass = null; specNet = null; specRssi = 0
                    SFLog.log("rete del monitor non data da Android (conferma annullata o rete non trovata)")
                    // ANDROID (finestre di sistema 14/12): la prima volta si riprova da capo con la ricerca (annuncio nuovo, credenziali
                    // aggiornate: il caso tipico è la rete del monitor ricreata con un altro nome); la seconda ci si ferma
                    if (state == SFLinkConnecting) {
                        val t = target
                        if (t != null && specRifiuti++ == 0) {
                            found.firstOrNull { it.code == t.code }?.seenAt = 0.0       // l'annuncio vecchio non vale più
                            joinStarted = CACurrentMediaTime(); lastRefresh = 0.0; lastJoinAt = 0.0
                            setPhase("1 di 2 · Cerco di nuovo il monitor…")
                            refreshWhileJoining()
                        } else dropSession("Android non è entrato nella rete del monitor: riprova e, se Android chiede conferma, tocca «Connetti»")
                    }
                }
            }
        }
        specCb = cb; specSsid = ssid; specPass = m.pass; specNet = null; specRssi = 0
        try { cm.requestNetwork(req, cb); SFLog.log("rete del monitor chiesta ad Android ($ssid" + (if (bssid != null) ", indirizzo noto" else "") + ")") }
        catch (e: Exception) { specCb = null; specSsid = null; specPass = null; SFLog.log("rete del monitor non aggiunta: $e") }
    }
    private fun releaseSpec() {
        val cb = specCb ?: return
        specCb = null; specSsid = null; specPass = null; specNet = null; specRssi = 0
        try { cm.unregisterNetworkCallback(cb) } catch (e: Exception) {}
    }
    /** indirizzo del monitor nella sua rete: il router dato dal monitor (di solito 192.168.49.1) */
    private fun specGateway(): String? {
        val n = specNet ?: return null
        val lp = cm.getLinkProperties(n) ?: return null
        if (lp.linkAddresses.none { it.address is Inet4Address }) return null
        val g = lp.routes.firstOrNull { val a = it.gateway; a is Inet4Address && !a.isAnyLocalAddress }?.gateway?.hostAddress
        return g ?: (if (Build.VERSION.SDK_INT >= 30) (lp.dhcpServerAddress as? Inet4Address)?.hostAddress else null) ?: "192.168.49.1"
    }

    // MARK: - Richieste

    /** status 0 = nessuna risposta (collegamento caduto o tempo scaduto). Completion sul main thread. */
    fun request(method: String, path: String, headers: Map<String, String>?, body: Map<String, Any?>?, completion: ((Int, Map<String, Any?>?) -> Unit)?) {
        val net = network; val m = target
        if (state != SFLinkConnected || net == null || m == null) { completion?.invoke(0, null); return }
        val s = session; val h = host
        (if (method == "GET") io else cmdIo).execute {
            val t0 = android.os.SystemClock.elapsedRealtime()
            val r = http(net, h, m.port, method, path, headers, body)
            traccia(method, path, body, r, android.os.SystemClock.elapsedRealtime() - t0)
            Uk.async { if (s != session) completion?.invoke(0, null) else completion?.invoke(r.first, r.second) }
        }
    }
    /** ANDROID (registro tecnico 13/12): ogni comando inviato (POST) con l'esito; delle letture (GET) solo quelle fallite */
    private fun traccia(method: String, path: String, body: Map<String, Any?>?, r: Pair<Int, Map<String, Any?>?>, ms: Long) {
        try {
            val st = r.first
            if (method == "GET" && st in 1..399) return
            val p = path.substringBefore('?')
            val cosa = when {
                body == null -> ""
                p == "/api/v1/command" -> ((body["command"] as? String)?.takeIf { Regex("^[a-z0-9_]{1,40}$").matches(it) } ?: "?") + " " + SFRegistro.sintesi(body.filterKeys { it != "command" })
                p == "/api/v1/archive" -> if (body.containsKey("delete")) "elimina una simulazione salvata" else "salva una simulazione"
                else -> SFRegistro.sintesi(body)
            }.trim()
            val err = (r.second?.get("error") as? String)?.take(60)
            val esito = when { st == 0 -> "nessuna risposta"; st < 400 -> "ok"; else -> "RIFIUTATO $st" + (err?.let { " $it" } ?: "") }
            val riga = (if (st >= 400) "rifiutato " else if (st == 0) "senza risposta " else "inviato ") + method + " " + p + (if (cosa.isNotEmpty()) " $cosa" else "") + " -> " + esito + " ($ms ms)"
            SFRegistro.scrivi(if (st == 0 && method == "GET") SFRegistro.RETE else SFRegistro.COMANDO, riga)
        } catch (e: Exception) {}
    }

    // ANDROID (sala 22/11): flusso in diretta della «Sala» (MJPEG / audio) su una connessione tutta sua, fuori dal gruppo di
    // thread dei comandi (che restano sempre liberi). Da chiamare FUORI dal main thread. null = non collegati o errore;
    // il chiamante legge c.inputStream e chiude con c.disconnect(). Con il collegamento cambiato liveSession() cambia.
    fun openStream(path: String, headers: Map<String, String>, readTimeoutMs: Int): HttpURLConnection? {
        val net = network; val m = target
        if (state != SFLinkConnected || net == null || m == null) return null
        return try {
            val c = net.openConnection(URL("http://$host:${m.port}$path")) as HttpURLConnection
            c.connectTimeout = 3000; c.readTimeout = readTimeoutMs; c.useCaches = false
            for ((k, v) in headers) c.setRequestProperty(k, v)
            c.connect(); c
        } catch (e: Exception) { SFLog.log("sala: flusso non aperto: $e"); null }
    }
    fun liveSession(): Int = if (state == SFLinkConnected) session else -1

    /** ANDROID (segnale 29/11): forza del collegamento col monitor in dBm (0 = non collegati o sconosciuta); il sistema la aggiorna ogni pochi secondi */
    @Suppress("DEPRECATION")
    fun signal(): Int {
        if (state != SFLinkConnected) return 0
        // ANDROID (target 34, 14/12): Android 12+ dà il segnale della rete del monitor con la rete stessa (specRssi);
        // su Android 9–11 la rete del monitor è quella principale del tablet: connectionInfo come prima
        val r = if (nuovo && specRssi != 0) specRssi else try { wifi.connectionInfo?.rssi ?: 0 } catch (e: Exception) { 0 }
        return if (r >= 0 || r <= -120) 0 else r
    }
    /** tacche 0…4 (0 = sconosciuto). Il valore è la media mobile delle ultime letture: il segnale oscilla di qualche dB da una
     *  lettura all'altra e senza media le tacche lampeggerebbero sul confine fra due livelli. */
    private var sigAvg = 0.0
    fun signalBars(): Int {
        val l = signal()
        if (l == 0) { sigAvg = 0.0; return 0 }
        sigAvg = if (sigAvg == 0.0) l.toDouble() else sigAvg * 0.6 + l * 0.4
        return SFSignalBars(Math.round(sigAvg).toInt())
    }

    private fun http(net: Network, h: String, port: Int, method: String, path: String, headers: Map<String, String>?, body: Map<String, Any?>?): Pair<Int, Map<String, Any?>?> {
        var c: HttpURLConnection? = null
        return try {
            c = net.openConnection(URL("http://$h:$port$path")) as HttpURLConnection
            val ms = (kRequestTimeout * 1000).toInt()
            c.connectTimeout = (kConnectTimeout * 1000).toInt(); c.readTimeout = ms
            // ANDROID (canale unico 14/12): frequenza della rete del monitor, per il monitor 1.0.3 su Android 9 (che non sa
            // su che canale sta il suo gruppo): così sa se la rete di casa è su un canale diverso. I monitor vecchi la ignorano.
            freqMHz().takeIf { it > 0 }?.let { c.setRequestProperty("X-SimulaFranz-Freq", it.toString()) }
            c.requestMethod = method; c.useCaches = false
            c.setRequestProperty("Accept", "application/json")
            if (headers != null) for ((k, v) in headers) c.setRequestProperty(k, v)
            if (body != null) {
                val d = Json.stringify(body).toByteArray(Charsets.UTF_8)
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setFixedLengthStreamingMode(d.size)
                c.outputStream.use { it.write(d) }
            }
            val st = c.responseCode
            val stream = if (st >= 400) c.errorStream else c.inputStream
            val txt = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            @Suppress("UNCHECKED_CAST") val j = Json.parseOrNull(txt) as? Map<String, Any?>
            Pair(st, j ?: emptyMap())
        } catch (e: Exception) {
            if (path == "/api/v1/health") Uk.async { diag("richiesta fallita: $e") }
            // ANDROID (rete robusta 14/12): solo dopo un errore la connessione si chiude a forza. A richiesta riuscita no: se il
            // monitor la tiene aperta (keep-alive, monitor 1.0.3) la prossima richiesta la riusa senza una nuova stretta di mano
            try { c?.disconnect() } catch (x: Exception) {}
            Pair(0, null)
        }
    }
    /** frequenza della rete del monitor in MHz (0 = non si sa) */
    @Suppress("DEPRECATION")
    private fun freqMHz(): Int = if (nuovo) specFreq else try { wifi.connectionInfo?.frequency ?: 0 } catch (e: Exception) { 0 }
}
