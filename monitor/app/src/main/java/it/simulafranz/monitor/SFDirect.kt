// ANDROID: al posto di src/SFPeerLink.m (Multipeer, monitor iPad). Collegamento DIRETTO con le app controller, senza
// nessuna rete Wi-Fi della sala e senza uscire dall'app:
//   - all'avvio il monitor crea da solo un gruppo Wi-Fi Direct (ne è il "proprietario": una piccola rete "DIRECT-…"
//     con password, sempre la stessa da un avvio all'altro);
//   - lo annuncia con la ricerca dei servizi Wi-Fi Direct (DNS-SD, tipo _sfmonitor._tcp): nome, codice, versione e le
//     credenziali della rete. Il controller le legge, entra nella rete come un normale apparecchio Wi-Fi (nessuna
//     finestra di conferma qui) e parla con la stessa API del server HTTP (stessa porta, indirizzo 192.168.49.1);
//   - le richieste che arrivano dalla rete Wi-Fi Direct (192.168.49.x) contano come "collegamento diretto"
//     (indirizzo "peer:…" per l'APIController, come quelle del ponte Multipeer sull'iPad).
// La rete Wi-Fi normale del tablet (regia web dal computer) resta disponibile in parallelo.
// La password viaggia in chiaro nell'annuncio: la protezione resta il PIN, come sull'iPad (Multipeer senza cifratura).
package it.simulafranz.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo
import android.os.Looper
import it.simulafranz.core.SFLog
import it.simulafranz.uk.CACurrentMediaTime
import it.simulafranz.uk.NSTimer
import it.simulafranz.uk.Uk
import it.simulafranz.uk.SFCompat
import java.util.Locale

private const val kService = "_sfmonitor._tcp"           // stesso valore in SFLink.kt (controller)

class SFDirect(private val ctx: Context) {
    private val p2p = ctx.applicationContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var channel: WifiP2pManager.Channel? = null
    private var running = false
    private var service: WifiP2pDnsSdServiceInfo? = null
    private var timer: NSTimer? = null
    private var creating = false

    /** dati dell'annuncio, chiesti ogni volta (il nome può cambiare): name, id, ver, code, port */
    var announce: (() -> Map<String, String>)? = null
    var ssid: String? = null; private set
    var passphrase: String? = null; private set
    var lastError: String? = null; private set
    val isOn: Boolean get() = ssid != null && lastError == null
    /** stato cambiato (main thread): il pannello (i) si aggiorna */
    var onChange: (() -> Unit)? = null

    // controller collegati in diretto: nome -> ultima richiesta (li mostra il pannello come "Collegato: …")
    private val seen = LinkedHashMap<String, Double>()
    // ANDROID (audit 21/11, ANALISI_ESPERTO B3): con un controller collegato in diretto NIENTE ricerca Wi-Fi Direct. Una ricerca
    // (discoverPeers) dura fino a 2 minuti e fa saltare la radio da un canale all'altro: il controller perdeva letture e ogni
    // minuto circa il collegamento cadeva («il monitor non risponde»). Al primo controller la ricerca si ferma; riparte (al
    // giro del timer) solo quando da 6 s non arriva più nessuna richiesta, cioè quando serve di nuovo farsi trovare.
    @Synchronized fun noteClient(name: String) {
        val now = CACurrentMediaTime()
        val first = seen.values.none { now - it <= 6 }
        seen[name] = now; everClient = true
        if (first) Uk.async { quiet() }
    }
    @Synchronized fun peers(): List<String> { val now = CACurrentMediaTime(); seen.entries.removeAll { now - it.value > 6 }; return seen.keys.toList() }
    @Synchronized private fun hasClient(): Boolean { val now = CACurrentMediaTime(); return seen.values.any { now - it <= 6 } }
    /** ANDROID (canale unico 14/12): un controller nativo collegato in diretto (richiesta negli ultimi 6 s), per SFCanale */
    fun hasClientNow(): Boolean = hasClient()
    /** ANDROID (assistente del collegamento 14/12): controlla subito il gruppo (lo crea se manca) */
    fun controlla() { if (running && !sleeping) ensureGroup() }
    /** ANDROID (canale unico 14/12): frequenza del gruppo in MHz (solo da Android 10: WifiP2pGroup.frequency; 0 = non si sa) */
    @Volatile var groupFreq = 0; private set
    /** ANDROID (canale unico 14/12): chiude e ricrea il gruppo (mai con un controller): con la rete di casa già collegata il
     *  framework lo rimette sul suo canale, se permesso (vedi SFCanale) */
    fun ricreaGruppo() {
        val p = p2p ?: return; val ch = channel ?: return
        if (!running || sleeping || yielding || creating || hasClient()) return
        try { p.clearLocalServices(ch, null); p.stopPeerDiscovery(ch, null); p.removeGroup(ch, null) } catch (e: Exception) {}
        searching = false; service = null; groupFreq = 0
        Uk.after(2.0) { ensureGroup() }
    }
    private var searching = false
    // ANDROID (consumi 29/11): «a riposo» = app non a schermo e nessun controller da 10 minuti (lo decide MainActivity). La rete
    // Wi-Fi Direct viene chiusa: da proprietario del gruppo il tablet trasmette di continuo anche a schermo spento e la radio
    // non dorme mai (batteria scarica dopo una notte nell'armadio). Al ritorno a schermo, o alla prima richiesta dalla rete
    // Wi-Fi normale, la rete si ricrea e l'annuncio riparte; il nome della rete può cambiare (il controller lo rilegge).
    private var sleeping = false
    val isSleeping: Boolean get() = sleeping
    fun sleep() {
        if (!running || sleeping) return
        sleeping = true
        timer?.invalidate(); timer = null
        val p = p2p; val ch = channel
        if (p != null && ch != null) try { p.clearLocalServices(ch, null); p.stopPeerDiscovery(ch, null); p.removeGroup(ch, null) } catch (e: Exception) {}
        searching = false; service = null; ssid = null; passphrase = null
        SFLog.log("collegamento diretto: a riposo, rete Wi-Fi Direct chiusa")
        onChange?.invoke()
    }
    fun wake() {
        if (!running || !sleeping) return
        sleeping = false
        SFLog.log("collegamento diretto: fine del riposo, la rete Wi-Fi Direct riparte")
        ensureGroup()
        timer?.invalidate()
        timer = NSTimer.scheduledTimerWithTimeInterval(20.0, true) { ensureGroup(); listen() }
    }
    private fun quiet() {
        val p = p2p ?: return; val ch = channel ?: return
        if (!running || !searching) return
        searching = false
        try { p.stopPeerDiscovery(ch, null) } catch (e: Exception) {}
        SFLog.log("collegamento diretto: controller collegato, ricerca Wi-Fi Direct ferma")
    }

    fun start() {
        if (running) return
        running = true
        if (p2p == null) { lastError = "questo tablet non ha Wi-Fi Direct"; onChange?.invoke(); return }
        if (!wifi.isWifiEnabled) {
            @Suppress("DEPRECATION") val ok = SFCompat.wifiDaApp && try { wifi.setWifiEnabled(true) } catch (e: Exception) { false }      // ANDROID (target 34, 14/12): Android 10+ non lo permette
            SFLog.log(if (ok) "Wi-Fi acceso dall'app (serve al collegamento diretto)" else "Wi-Fi spento: collegamento diretto non disponibile")
        }
        if (channel == null) channel = p2p.initialize(ctx.applicationContext, Looper.getMainLooper()) { channel = null; SFLog.log("canale Wi-Fi Direct perso"); if (running) Uk.after(2.0) { restart() } }
        try { SFCompat.registra(ctx.applicationContext, rx, IntentFilter(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION).apply { addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION) }) } catch (e: Exception) {}
        ensureGroup()
        // ogni 20 s: il gruppo c'è ancora? e una breve ricerca, senza la quale i Samsung non rispondono alle ricerche dei controller
        timer?.invalidate()
        timer = NSTimer.scheduledTimerWithTimeInterval(20.0, true) { ensureGroup(); listen() }     // listen() salta se c'è un controller
    }

    fun stop() {
        if (!running) return
        running = false; sleeping = false
        timer?.invalidate(); timer = null
        try { ctx.applicationContext.unregisterReceiver(rx) } catch (e: Exception) {}
        val p = p2p; val ch = channel
        if (p != null && ch != null) {
            try { p.clearLocalServices(ch, null); p.stopPeerDiscovery(ch, null) } catch (e: Exception) {}
            searching = false
            // il gruppo resta: chiuderlo ogni volta che l'app va in secondo piano farebbe cadere i controller.
        }
        service = null
    }

    private fun restart() { if (!running) return; running = false; start() }

    /** nome cambiato dal pannello: l'annuncio riparte con il nome nuovo */
    fun republish() { service = null; publish() }

    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (running) Uk.after(0.5) { ensureGroup() } }
    }

    // ANDROID (consumi 29/11): UN solo nuovo tentativo in attesa. Prima ogni tentativo fallito ne prenotava un altro e il timer
    // dei 20 s ne aggiungeva di nuovi: a Wi-Fi spento i tentativi si moltiplicavano (misurato: 2073 in 10 minuti, 24 al secondo
    // e in crescita), con la CPU sempre al lavoro e il file di log che si gonfiava. A Wi-Fi spento ora non si prova nemmeno:
    // ci ripassa il timer dei 20 s. Lo stesso errore si scrive nel log una volta sola.
    private var retryPending = false
    private var lastFailure = -1
    private fun retryGroup(after: Double) {
        if (retryPending) return
        retryPending = true
        Uk.after(after) { retryPending = false; if (running) ensureGroup() }
    }
    // ANDROID (Wi-Fi con internet 13/12): su questo tablet, se la rete Wi-Fi Direct esiste PRIMA che il Wi-Fi normale si
    // colleghi, il Wi-Fi normale non si collega più (provato: rete diretta sul canale 6, rete di casa a 5 GHz, nessun
    // tentativo di collegamento); se si collega prima lui, le due reti convivono. Senza Wi-Fi normale niente aggiornamenti
    // né regia web. Quindi: (1) prima di creare la rete diretta si aspetta qualche secondo che il Wi-Fi normale si colleghi,
    // ma solo se una rete salvata è a portata; (2) letStationConnect() chiude un momento la rete diretta per lasciarlo
    // collegare (mai con un controller collegato) e poi la ricrea.
    private var holdSince = 0.0
    private var yielding = false
    private var lastYield = -1000.0
    fun stationConnected(): Boolean = try { @Suppress("DEPRECATION") val i = wifi.connectionInfo; i != null && i.networkId != -1 && i.ipAddress != 0 } catch (e: Exception) { false }
    /** 1 = una rete Wi-Fi salvata è a portata, 0 = non si sa (elenco delle reti vuoto), -1 = nessuna rete salvata a portata */
    // ANDROID (target 34, 14/12, lint): permessi controllati prima di start(); una SecurityException è presa qui sotto
    @android.annotation.SuppressLint("MissingPermission")
    private fun savedNetworkInRange(): Int = try {
        @Suppress("DEPRECATION") val saved = (wifi.configuredNetworks ?: emptyList()).mapNotNull { it.SSID?.trim('"') }.filter { it.isNotEmpty() && !it.startsWith("DIRECT-") }.toSet()
        val seen = (wifi.scanResults ?: emptyList()).mapNotNull { it.SSID }.toSet()
        if (saved.isEmpty()) -1 else if (seen.isEmpty()) 0 else if (saved.any { it in seen }) 1 else -1
    } catch (e: Exception) { -1 }
    /** chiude un momento la rete diretta perché il Wi-Fi normale si colleghi; done(true) se alla fine è collegato */
    // ANDROID (finestre di sistema 14/12): chiudere la rete diretta la fa ricreare, a volte con un NOME NUOVO (visto: DIRECT-te
    // → DIRECT-TB): un controller con Android 10+ chiedeva ad Android la rete vecchia («Nessun dispositivo trovato») e poi di
    // nuovo «Connetti». Quindi: (a) senza aggiornamento, al più UNA volta in tutta la sessione dell'app e solo se in questa
    // sessione non si è mai collegato un controller (in pratica: all'avvio); (b) per un aggiornamento (perAggiornamento) sì,
    // anche con un controller (è fermo sulla finestra dell'aggiornamento), ma solo se la rete di casa non è tornata da sola.
    @Volatile private var everClient = false
    private var startupYieldDone = false
    fun letStationConnect(done: ((Boolean) -> Unit)?, perAggiornamento: Boolean = false) {
        val p = p2p; val ch = channel
        val now = CACurrentMediaTime()
        if (stationConnected()) { done?.invoke(true); return }
        if (!perAggiornamento && (everClient || startupYieldDone)) { done?.invoke(false); return }
        if (!running || sleeping || yielding || p == null || ch == null || !wifi.isWifiEnabled || (!perAggiornamento && hasClient()) || savedNetworkInRange() < 0 || now - lastYield < 60) { done?.invoke(false); return }
        if (!perAggiornamento) startupYieldDone = true
        yielding = true; lastYield = now
        SFLog.log("collegamento diretto: rete Wi-Fi Direct chiusa un momento per far collegare il Wi-Fi con internet")
        try { p.clearLocalServices(ch, null); p.stopPeerDiscovery(ch, null); p.removeGroup(ch, null) } catch (e: Exception) {}
        searching = false; service = null
        try { @Suppress("DEPRECATION") wifi.startScan(); wifi.reconnect() } catch (e: Exception) {}
        var n = 0
        fun poll() {
            n++
            val ok = stationConnected()
            if (!ok && n < 15 && running) { Uk.after(1.0) { poll() }; return }
            yielding = false; holdSince = 0.0
            SFLog.log(if (ok) "collegamento diretto: Wi-Fi con internet collegato, la rete Wi-Fi Direct riparte" else "collegamento diretto: il Wi-Fi con internet non si è collegato, la rete Wi-Fi Direct riparte")
            ensureGroup()
            done?.invoke(ok)
        }
        Uk.after(1.5) { poll() }
    }

    private fun ensureGroup() {
        val p = p2p ?: return; val ch = channel ?: return
        if (creating || sleeping || yielding) return
        if (!wifi.isWifiEnabled) {
            if (lastError != "Wi-Fi spento") { lastError = "Wi-Fi spento"; ssid = null; passphrase = null; service = null; SFLog.log("collegamento diretto: Wi-Fi spento, rete Wi-Fi Direct non disponibile"); onChange?.invoke() }
            return
        }
        try {
            p.requestGroupInfo(ch) { g: WifiP2pGroup? ->
                if (sleeping) { if (g != null) try { p.removeGroup(ch, null) } catch (e: Exception) {}; return@requestGroupInfo }   // ANDROID (consumi 29/11)
                if (g != null && g.isGroupOwner) { have(g); return@requestGroupInfo }
                if (g != null) {      // in un gruppo altrui (non dovrebbe capitare): lo si lascia e si crea il proprio
                    p.removeGroup(ch, null); retryGroup(1.5); return@requestGroupInfo
                }
                // (1) si lascia prima collegare il Wi-Fi normale: fino a 10 s se una rete salvata è a portata, 4 s se non si sa
                if (!stationConnected()) {
                    val r = savedNetworkInRange(); val now = CACurrentMediaTime()
                    if (r >= 0) {
                        if (holdSince == 0.0) { holdSince = now; SFLog.log("collegamento diretto: aspetto che il Wi-Fi con internet si colleghi prima di creare la rete Wi-Fi Direct") }
                        if (now - holdSince < (if (r == 1) 10.0 else 4.0)) { retryGroup(1.0); return@requestGroupInfo }
                    }
                }
                creating = true
                // ANDROID (finestre di sistema 14/12): da Android 10 il gruppo si ricrea con lo STESSO nome e la stessa password
                // dell'ultima volta (WifiP2pConfig). Su Android 9 non si può scegliere: createGroup() senza configurazione chiede
                // un gruppo «persistente» e wpa_supplicant riusa quello salvato (stesso nome e password) se lo trova per
                // l'indirizzo Wi-Fi Direct del tablet; il nome cambia solo se quel gruppo salvato non c'è più (visto il 14/12
                // dopo la chiusura per far collegare il Wi-Fi di casa: per questo la chiusura ora è rarissima).
                val cfg = configSalvata()
                val al = object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        creating = false; lastFailure = -1; SFLog.log("collegamento diretto: rete Wi-Fi Direct creata")
                        if (sleeping) { try { p.removeGroup(ch, null) } catch (e: Exception) {}; return }      // ANDROID (consumi 29/11): nel frattempo a riposo
                        Uk.after(1.0) { ensureGroup() }
                    }
                    override fun onFailure(reason: Int) {
                        creating = false
                        lastError = when (reason) { WifiP2pManager.BUSY -> "Wi-Fi Direct occupato, nuovo tentativo"; WifiP2pManager.P2P_UNSUPPORTED -> "Wi-Fi Direct non supportato"; else -> "Wi-Fi Direct non avviato (Wi-Fi acceso?)" }
                        if (reason != lastFailure) { lastFailure = reason; SFLog.log("collegamento diretto: rete non creata (codice $reason), riprovo ogni 5 s") }
                        onChange?.invoke()
                        if (running) retryGroup(5.0)
                        if (cfg != null) { configRifiutata = true; SFLog.log("collegamento diretto: rete con il nome di prima non creata, la prossima con un nome nuovo") }
                    }
                }
                if (cfg != null && android.os.Build.VERSION.SDK_INT >= 29) p.createGroup(ch, cfg, al) else p.createGroup(ch, al)
            }
        } catch (e: SecurityException) { lastError = "manca il permesso di posizione"; onChange?.invoke() }
    }

    // ANDROID (finestre di sistema 14/12): nome e password del gruppo ricordati fra un avvio e l'altro
    private val prefs = ctx.applicationContext.getSharedPreferences("sf_direct", Context.MODE_PRIVATE)
    private var configRifiutata = false
    private fun configSalvata(): android.net.wifi.p2p.WifiP2pConfig? {
        if (android.os.Build.VERSION.SDK_INT < 29 || configRifiutata) return null
        val n = prefs.getString("ssid", null) ?: return null; val pw = prefs.getString("pass", null) ?: return null
        if (!n.startsWith("DIRECT-") || pw.length !in 8..63) return null
        return try { android.net.wifi.p2p.WifiP2pConfig.Builder().setNetworkName(n).setPassphrase(pw).enablePersistentMode(true).build() } catch (e: Exception) { null }
    }
    private fun ricorda(g: WifiP2pGroup) {
        val n = g.networkName ?: return; val pw = g.passphrase ?: return
        val old = prefs.getString("ssid", null)
        if (old == n && prefs.getString("pass", null) == pw) return
        if (old != null && old != n) SFLog.log("collegamento diretto: la rete Wi-Fi Direct ha cambiato nome ($old → $n): i controller la rileggono dall'annuncio")
        prefs.edit().putString("ssid", n).putString("pass", pw).apply()
    }

    private fun have(g: WifiP2pGroup) {
        ricorda(g)
        if (android.os.Build.VERSION.SDK_INT >= 29) { val f = g.frequency; if (f > 0 && f != groupFreq) { groupFreq = f; SFLog.log("collegamento diretto: gruppo a $f MHz") } }
        val changed = g.networkName != ssid || g.passphrase != passphrase
        ssid = g.networkName; passphrase = g.passphrase; lastError = null; holdSince = 0.0
        if (changed) { SFLog.log(String.format(Locale.US, "collegamento diretto: rete %s pronta", ssid)); service = null }
        publish()
        if (changed) onChange?.invoke()
    }

    private fun publish() {
        val p = p2p ?: return; val ch = channel ?: return
        if (service != null || ssid == null) return
        val a = announce?.invoke() ?: return
        val txt = HashMap<String, String>()
        // ANDROID (fix 21/11): il TXT deve restare CORTO. Con «busy» = «similFranz Controller F2D4» la risposta superava il limite
        // e il Wi-Fi Direct Samsung del controller la scartava («Malformed bonjour service response»): monitor in uso = invisibile.
        // Niente "api" (sottinteso v1), nomi senza il prefisso «similFranz », «busy» al massimo 20 caratteri.
        txt["type"] = "monitor"
        for (k in listOf("name", "id", "ver", "code", "port", "busy")) a[k]?.let {
            val v = it.removePrefix("similFranz ").replace("=", "-")
            if (v.isNotEmpty()) txt[k] = v.take(if (k == "busy") 20 else 40)
        }
        // ANDROID (fix 21/11, causa vera): Android scarta TUTTA la risposta se un campo TXT ha il valore vuoto («busy=»:
        // split("=") dà un solo pezzo → «Malformed bonjour service response»). Un monitor LIBERO era quindi invisibile.
        // Mai campi vuoti né «=» nei valori; il controller legge l'assenza di «busy» come «libero».
        ssid?.takeIf { it.isNotEmpty() }?.let { txt["s"] = it }; passphrase?.takeIf { it.isNotEmpty() }?.let { txt["p"] = it }
        val inst = (a["code"] ?: "monitor").lowercase(Locale.ROOT)
        val info = WifiP2pDnsSdServiceInfo.newInstance("similfranz-$inst", kService, txt)
        service = info
        try {
            p.clearLocalServices(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { add(info) }
                override fun onFailure(reason: Int) { add(info) }
            })
        } catch (e: SecurityException) { service = null }
    }
    // ANDROID (target 34, 14/12): da Android 13 serve «Dispositivi nelle vicinanze»; se è stato tolto, niente arresto dell'app
    @android.annotation.SuppressLint("MissingPermission")
    private fun add(info: WifiP2pDnsSdServiceInfo) {
        val p = p2p ?: return; val ch = channel ?: return
        try {
            p.addLocalService(ch, info, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { SFLog.log("collegamento diretto: annuncio pubblicato"); listen() }
                override fun onFailure(reason: Int) { SFLog.log("collegamento diretto: annuncio NON pubblicato (codice $reason)"); if (service === info) service = null }
            })
        } catch (e: SecurityException) { SFLog.log("collegamento diretto: annuncio NON pubblicato (permesso mancante)"); if (service === info) service = null }
    }
    private fun listen() {
        val p = p2p ?: return; val ch = channel ?: return
        if (sleeping) return
        if (hasClient()) { quiet(); return }          // ANDROID (audit 21/11): collegati, la ricerca farebbe perdere il canale
        if (!searching) SFLog.log("collegamento diretto: ricerca Wi-Fi Direct (per farsi trovare dai controller)")
        searching = true
        try { p.discoverPeers(ch, null) } catch (e: SecurityException) {}
    }

    companion object {
        /** indirizzo di provenienza nella rete Wi-Fi Direct (192.168.49.x) */
        fun isDirectAddress(a: String?): Boolean = a != null && a.startsWith("192.168.49.")
    }
}
