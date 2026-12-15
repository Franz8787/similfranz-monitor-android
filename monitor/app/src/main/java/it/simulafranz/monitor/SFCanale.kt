// ANDROID (canale unico 14/12): nessun file corrispondente sull'iPad. La rete Wi-Fi di casa NON deve mai peggiorare il
// collegamento diretto con il controller (regola dell'utente: «senza internet tutto funziona, e con internet il collegamento
// diretto non peggiora mai»).
//
// IL PROBLEMA (registri del 13/12, monitor Tab Active 2 + controller Lenovo): rete di casa a 5745 MHz (5 GHz), gruppo Wi-Fi
// Direct del monitor a 2437 MHz. Una sola radio su due canali lavora a tempo diviso: ping verso il controller 78 ms di media,
// 177 ms al massimo, 5 % di pacchetti persi; il controller vedeva comandi «senza risposta» che il monitor aveva eseguito.
//
// PERCHÉ I CANALI SONO DIVERSI (Android 9, verificato sul codice di AOSP, non sul tablet): WifiP2pManager.createGroup() senza
// configurazione non permette di scegliere il canale (WifiP2pConfig.Builder.setGroupOperatingFrequency c'è solo da Android 10).
// Il framework passa «p2p_group_add» a wpa_supplicant, che sceglie il canale del gruppo così: se la radio è già usata dalla
// rete di casa e quel canale è permesso a un gruppo (proprietario), usa LO STESSO canale; altrimenti un canale «sociale» a
// 2,4 GHz (1, 6 o 11: 2437 MHz = canale 6). I canali a 5 GHz come il 149 (5745 MHz) di solito non sono permessi al gruppo
// (regole del paese, canali «indoor»/DFS): con la rete di casa a 5 GHz il gruppo finisce quasi sempre a 2,4 GHz.
// Con la rete di casa a 2,4 GHz il gruppo prende lo stesso canale SE viene creato DOPO che la rete di casa si è collegata
// (è ciò che fa già SFDirect dalla 1.0.1) e la rete di casa non cambia canale dopo.
//
// LA REGOLA (ogni 5 s):
//  1. controller collegato in diretto + rete di casa collegata su un canale DIVERSO dal gruppo → la rete di casa va in pausa:
//     disableNetwork (riesce solo per le reti salvate da quest'app: Android 9 non lascia toccare quelle salvate dall'utente)
//     e disconnect. Le reti NON si dimenticano mai (niente removeNetwork). Se Android la ricollega da solo, la si stacca di
//     nuovo (al più ogni 20 s). Così la radio resta su un solo canale, quello del controller.
//  2. eccezioni, la rete di casa resta: regia web dalla rete di casa negli ultimi 120 s; aggiornamento in corso; stesso canale.
//  3. ripresa (enableNetwork di tutte le reti messe in pausa + reconnect): controller scollegato da più di 60 s; uscita
//     dall'app; aggiornamento che parte (lì, se la rete di casa non torna in 12 s, anche il rimedio della 1.0.1:
//     SFDirect.letStationConnect). Finito l'aggiornamento, con il controller ancora collegato, si torna in pausa da soli.
//     Controllo automatico del giorno e avviso dei 30 giorni: solo senza controller (onLibero).
//  4. senza controller da più di 60 s, rete di casa a 2,4 GHz su un canale diverso da quello (noto) del gruppo: il gruppo si
//     ricrea, così il framework lo mette sul canale della rete di casa (al più ogni 10 minuti; mai con un controller).
// CANALE DEL GRUPPO: da Android 10 lo dice il gruppo (WifiP2pGroup.frequency); su Android 9 lo dice il controller 1.0.3
// (intestazione X-SimulaFranz-Freq, la frequenza della rete in cui è entrato). Se non si sa: rete di casa a 5 GHz = diverso.
// Da Android 10 un'app con target recente non può staccare la rete di casa (disconnect/disableNetwork non fanno nulla):
// lì resta solo la riga informativa.
package it.simulafranz.monitor

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import it.simulafranz.core.SFLog
import it.simulafranz.uk.CACurrentMediaTime
import it.simulafranz.uk.NSTimer
import it.simulafranz.uk.Uk
import java.util.Locale

object SFCanale {
    private const val kWebN = 120.0           // regia web dalla rete di casa: la rete resta per 120 s dall'ultima richiesta
    private const val kRipresaSenzaController = 60.0
    private const val kRicreaOgni = 600.0

    /** riga per il pannello «Informazioni e collegamenti» (null = niente da dire) */
    @Volatile var nota: String? = null; private set
    val inPausa: Boolean get() = paused && !rinuncia      // 15/12: dopo la rinuncia la rete di casa è collegata davvero

    private var wifi: WifiManager? = null
    private var direct: SFDirect? = null
    private var timer: NSTimer? = null
    /** aggiornamento in corso (SFAggiorna): la rete di casa serve */
    var aggiornamento: (() -> Boolean)? = null
    /** nessun controller da più di 60 s (o mai) e rete di casa non in pausa: SFAggiorna fa qui il controllo del giorno */
    var onLibero: (() -> Unit)? = null
    /** nessun controller collegato adesso né nell'ultimo minuto (all'avvio: vero finché non se ne collega uno) */
    fun liberoDaController(): Boolean = direct?.hasClientNow() != true && CACurrentMediaTime() - lastClientAt > kRipresaSenzaController

    private var paused = false
    private var pausedNet = -1
    private var disabled = false
    private val disabili = ArrayList<Int>()      // reti salvate messe in pausa con disableNetwork (da riabilitare)
    private var pausedAt = 0.0
    private var lastDisc = 0.0
    @Volatile private var lastWebAt = -1e9
    private var lastClientAt = -1e9
    @Volatile private var ctlFreq = 0             // frequenza del gruppo detta dal controller
    private var lastRecreate = -1e9
    private var lastNota: String? = null
    private var ritorni = 0                      // volte che la rete di casa (salvata dalle impostazioni) è tornata in questa pausa
    private var ritornoSsid: String? = null
    private var rinuncia = false                 // rete salvata da altri che torna sempre: lasciata collegata fino a fine pausa
    private fun consiglioPer(ssid: String) = "La rete «$ssid» è salvata nelle impostazioni del tablet: Android la ricollega da sola e similFranz non può metterla in pausa, così il controller è un po' più lento. " +
        "Per sistemarlo una volta per tutte: ☰ › Wi-Fi › aggiungi «$ssid» con la sua password, poi in Impostazioni del tablet › Wi-Fi tieni premuta «$ssid» › Elimina. Da lì in poi la mette in pausa similFranz."
    /** consiglio per l'assistente: rete salvata dalle impostazioni del tablet che si ricollega da sola (null = niente) */
    @Volatile var consiglio: String? = null; private set
    private var appCtx: Context? = null
    private var rx: android.content.BroadcastReceiver? = null

    fun start(ctx: Context, d: SFDirect) {
        wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        direct = d
        appCtx = ctx.applicationContext
        // 15/12: se l'app è stata chiusa mentre le reti salvate erano in pausa, restavano disabilitate (monitor senza internet
        // finché qualcuno non le riattivava dalle impostazioni): all'avvio si riabilitano quelle annotate.
        try {
            val sp = ctx.applicationContext.getSharedPreferences("sf_canale", 0)
            val v = sp.getString("in_pausa", "") ?: ""
            if (v.isNotEmpty() && !paused) {
                var n = 0
                for (t in v.split(",")) { val id = t.toIntOrNull() ?: continue; try { if (wifi?.enableNetwork(id, false) == true) n++ } catch (e: Exception) {} }
                sp.edit().remove("in_pausa").apply()
                SFLog.log("collegamento diretto: riattivate $n reti salvate rimaste in pausa dalla sessione precedente")
            }
        } catch (e: Exception) {}
        timer?.invalidate()
        timer = NSTimer.scheduledTimerWithTimeInterval(5.0, true) { tick() }
        // ANDROID (pausa immediata 14/12): Android 9 riprova a collegare la rete di casa salvata dalle impostazioni ogni 20 s;
        // col solo controllo ogni 5 s la rete arrivava fino all'IP (1-2 s di radio fuori dal canale del gruppo). Qui la si
        // stacca appena Android comincia ad associarsi.
        if (rx == null) {
            val r = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context?, i: android.content.Intent?) {
                    if (!paused || rinuncia) return
                    @Suppress("DEPRECATION")
                    val st = i?.getParcelableExtra<android.net.wifi.SupplicantState>(WifiManager.EXTRA_NEW_STATE) ?: return
                    if (st == android.net.wifi.SupplicantState.ASSOCIATING || st == android.net.wifi.SupplicantState.AUTHENTICATING ||
                        st == android.net.wifi.SupplicantState.ASSOCIATED || st == android.net.wifi.SupplicantState.FOUR_WAY_HANDSHAKE ||
                        st == android.net.wifi.SupplicantState.COMPLETED) Uk.after(0.0) { stacca("Android la stava ricollegando ($st)") }
                }
            }
            try { appCtx?.registerReceiver(r, android.content.IntentFilter(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION)); rx = r } catch (e: Exception) {}
        }
    }
    fun stop(why: String) {
        timer?.invalidate(); timer = null
        rx?.let { try { appCtx?.unregisterReceiver(it) } catch (e: Exception) {} }; rx = null
        if (paused) riprendi(why)
    }

    /** in pausa: la rete di casa sta tornando (o è tornata): la stacca subito (al più una volta al secondo) */
    @Suppress("DEPRECATION")
    private fun stacca(perche: String) {
        if (!paused) return
        val now = CACurrentMediaTime()
        if (now - lastDisc < 1.0) return
        val i = try { wifi?.connectionInfo } catch (e: Exception) { null }
        if (i == null || i.networkId == -1) return
        if (i.frequency > 0 && !diverso(i.frequency)) return          // stesso canale del gruppo: non disturba
        lastDisc = now
        ritorni++
        val ssid = i.ssid?.trim('"')
        // ANDROID (misura 14/12): una rete salvata dalle impostazioni che non si può mettere in pausa (Android 9) torna ogni
        // 10-20 s, e ogni ritorno (ricerca + associazione) costa punte di 1-2 s: peggio che lasciarla collegata (media
        // 50 ms, massimo 200). Dopo il primo ritorno quindi la si lascia stare fino a fine collegamento, con il consiglio.
        if (!disabili.contains(i.networkId) && ritorni >= 2) {
            if (!rinuncia) { rinuncia = true; SFLog.log("collegamento diretto: la rete di casa «$ssid» è salvata dalle impostazioni e torna da sola: la lascio collegata (staccarla di continuo rallenta di più)") }
            if (ssid != null && !ssid.startsWith("<")) { ritornoSsid = ssid; consiglio = consiglioPer(ssid) }
            setNota((if (ssid == null || ssid.startsWith("<")) "Wi-Fi di casa collegato" else "Wi-Fi di casa «$ssid» collegato") + ": collegamento con il controller un po' più lento", null)
            return
        }
        try { wifi?.disconnect() } catch (e: Exception) {}
        SFLog.log("collegamento diretto: rete di casa staccata subito: $perche (ritorno n. $ritorni)")
        if (ritorni >= 3 && ssid != null && !ssid.startsWith("<")) {
            ritornoSsid = ssid
            consiglio = "La rete «$ssid» è salvata nelle impostazioni del tablet e Android la ricollega da sola: rallenta un po' il controller. " +
                "Per toglierla di mezzo per sempre: ☰ › Wi-Fi › aggiungi «$ssid» con la sua password, poi in Impostazioni del tablet › Wi-Fi tienila premuta › Elimina. Da lì in poi la gestisce similFranz."
        }
    }

    /** thread del server: richiesta della regia web dalla rete di casa (non dal collegamento diretto, non dal tablet stesso) */
    fun notaWeb(remote: String?) {
        if (remote == null || SFDirect.isDirectAddress(remote) || remote.startsWith("127.") || remote == "::1") return
        lastWebAt = CACurrentMediaTime()
    }
    /** ANDROID (14/12): «Usa la regia web adesso» dal menu: rete Wi-Fi subito, e per 2 minuti niente pausa (poi resta finché la pagina chiede) */
    fun perRegiaWeb() { lastWebAt = CACurrentMediaTime(); riprendi("regia web chiesta dal menu del monitor") }
    /** thread del server: frequenza della rete Wi-Fi Direct vista dal controller (MHz) */
    fun notaFreqController(v: String?) { val f = v?.trim()?.toIntOrNull() ?: return; if (f in 2400..6000) ctlFreq = f }

    private fun frequenzaGruppo(): Int { val g = direct?.groupFreq ?: 0; return if (g > 0) g else ctlFreq }
    private class Sta(val on: Boolean, val freq: Int, val netId: Int)
    @Suppress("DEPRECATION")
    private fun sta(): Sta {
        val i = try { wifi?.connectionInfo } catch (e: Exception) { null } ?: return Sta(false, 0, -1)
        val on = i.networkId != -1 && i.ipAddress != 0
        return Sta(on, if (on) i.frequency else 0, i.networkId)
    }
    private fun diverso(staFreq: Int): Boolean {
        val g = frequenzaGruppo()
        return if (g > 0) staFreq != g else staFreq > 4900
    }
    private fun banda(f: Int) = if (f > 4900) "5 GHz" else "2,4 GHz"

    private fun tick() {
        val d = direct ?: return
        val now = CACurrentMediaTime()
        val client = d.hasClientNow()
        if (client) lastClientAt = now
        val s = sta()
        val agg = aggiornamento?.invoke() == true
        if (!paused && !client && now - lastClientAt > kRipresaSenzaController) onLibero?.invoke()
        if (!paused) {
            if (client && s.on && diverso(s.freq)) {
                val eccezione = when {
                    agg -> "aggiornamento in corso"
                    now - lastWebAt < kWebN -> "regia web collegata dalla rete di casa"
                    !SFCompat2.puoStaccare -> "Android 10+ non permette di staccarla"
                    else -> null
                }
                if (eccezione == null) pausa(s)
                else setNota("Wi-Fi di casa a " + banda(s.freq) + ": collegamento con il controller più lento", "canale diverso dal gruppo (" + s.freq + " MHz contro " + (frequenzaGruppo().takeIf { it > 0 }?.toString() ?: "?") + " MHz), rete di casa tenuta: " + eccezione)
            } else {
                setNota(null, null)
                if (!client && now - lastClientAt > kRipresaSenzaController && s.on && s.freq in 2400..2500) {
                    val g = frequenzaGruppo()
                    if (g in 2400..2500 && g != s.freq && now - lastRecreate > kRicreaOgni) {
                        lastRecreate = now
                        SFLog.log(String.format(Locale.US, "collegamento diretto: rete di casa a %d MHz, gruppo a %d MHz: ricreo il gruppo sul canale della rete di casa (nessun controller)", s.freq, g))
                        ctlFreq = 0
                        d.ricreaGruppo()
                    }
                }
            }
            return
        }
        // in pausa
        val motivo = when {
            agg -> "aggiornamento in corso"
            !client && now - lastClientAt > kRipresaSenzaController -> "controller scollegato da più di 60 s"
            now - lastWebAt < kWebN -> "regia web dalla rete di casa"
            else -> null
        }
        if (motivo != null) { riprendi(motivo); return }
        if (!rinuncia) stacca("trovata collegata al controllo periodico")
    }

    @Suppress("DEPRECATION")
    private fun pausa(s: Sta) {
        val w = wifi ?: return
        paused = true; pausedNet = s.netId; pausedAt = CACurrentMediaTime(); lastDisc = pausedAt; ritorni = 0; rinuncia = false
        // ANDROID (bassa latenza 14/12): in pausa TUTTE le reti salvate abilitate, non solo quella attiva: così Android smette
        // di cercarle per ricollegarsi (ogni ricerca porta la radio fuori dal canale del gruppo). Su Android 9 riesce solo
        // per le reti salvate da quest'app; le altre restano abilitate (si ristaccano se si ricollegano). Mai dimenticate.
        disabili.clear()
        disabled = try { w.disableNetwork(s.netId) } catch (e: Exception) { false }
        if (disabled) disabili.add(s.netId)
        try {
            @android.annotation.SuppressLint("MissingPermission")
            val tutte = w.configuredNetworks ?: emptyList()
            for (c in tutte) {
                if (c.networkId == s.netId || c.status == android.net.wifi.WifiConfiguration.Status.DISABLED) continue
                if (c.SSID?.trim('"')?.startsWith("DIRECT-") == true) continue
                if (try { w.disableNetwork(c.networkId) } catch (e: Exception) { false }) disabili.add(c.networkId)
            }
        } catch (e: Exception) {}
        try { appCtx?.getSharedPreferences("sf_canale", 0)?.edit()?.putString("in_pausa", disabili.joinToString(","))?.apply() } catch (e: Exception) {}
        try { w.disconnect() } catch (e: Exception) {}
        SFLog.log(String.format(Locale.US, "collegamento diretto: rete di casa IN PAUSA (%d MHz, gruppo a %s MHz, controller collegato): radio su un solo canale; %d reti salvate in pausa%s",
            s.freq, frequenzaGruppo().takeIf { it > 0 }?.toString() ?: "?", disabili.size, if (disabled) "" else " (quella attiva è salvata da altri: solo scollegata, si ristacca se torna)"))
        setNota("Wi-Fi di casa in pausa durante il collegamento col controller", null)
    }

    /** riaggancia la rete di casa (mai dimenticata). Si può chiamare sempre: se non era in pausa non fa nulla. */
    @Suppress("DEPRECATION")
    fun riprendi(why: String) {
        if (!paused) return
        val w = wifi
        paused = false
        if (w != null) {
            for (id in disabili) try { w.enableNetwork(id, false) } catch (e: Exception) {}
            try { w.reconnect() } catch (e: Exception) {}
        }
        val n = disabili.size
        disabili.clear(); disabled = false
        try { appCtx?.getSharedPreferences("sf_canale", 0)?.edit()?.remove("in_pausa")?.apply() } catch (e: Exception) {}
        if (ritorni > 0) SFLog.log("collegamento diretto: durante la pausa la rete di casa è tornata $ritorni volte (staccata subito)")
        SFLog.log("collegamento diretto: rete di casa riagganciata ($why; $n reti salvate riabilitate)")
        setNota(null, null)
        // ANDROID (finestre di sistema 14/12): qui NIENTE chiusura del gruppo per far collegare il Wi-Fi di casa (rimedio
        // della 1.0.1): dopo un controller collegato il gruppo resta com'è (vedi SFDirect.letStationConnect)
    }

    /** prima di un aggiornamento: rete di casa subito; done(true) se c'è internet entro 15 s */
    // aggiornamento (dal controller o dal menu del monitor): rete di casa riabilitata; se in 12 s non torna da sola, il
    // rimedio della 1.0.1 (gruppo chiuso un momento) anche con il controller collegato: è fermo sulla finestra
    // dell'aggiornamento e nessuno scenario è avviato. A fine aggiornamento, se il controller c'è ancora, la regola qui
    // sopra rimette in pausa la rete di casa da sola (al primo giro dopo che l'aggiornamento non è più in corso).
    fun perAggiornamento(done: (Boolean) -> Unit) {
        riprendi("parte un aggiornamento")
        val d = direct
        if (sta().on) { done(true); return }
        @Suppress("DEPRECATION") try { wifi?.reconnect() } catch (e: Exception) {}
        var n = 0
        fun poll() {
            n++
            if (sta().on) { done(true); return }
            if (n < 12) { Uk.after(1.0) { poll() }; return }
            if (d != null) d.letStationConnect(done, perAggiornamento = true) else done(false)
        }
        Uk.after(1.0) { poll() }
    }

    /** ANDROID (ponte e rete di casa 14/12): il controller scarica dal ponte del monitor: rete di casa subito, done() appena
     *  c'è (o dopo 20 s). Niente rimedio del gruppo chiuso: il controller è collegato proprio al gruppo. */
    fun perPonte(done: () -> Unit) {
        riprendi("il controller cerca un aggiornamento")
        if (sta().on) { done(); return }
        @Suppress("DEPRECATION") try { wifi?.reconnect() } catch (e: Exception) {}
        var n = 0
        fun poll() { n++; if (sta().on || n >= 20) done() else Uk.after(1.0) { poll() } }
        Uk.after(1.0) { poll() }
    }

    private fun setNota(t: String?, log: String?) {
        nota = t
        if (log != null && log != lastNota) SFLog.log("collegamento diretto: $log")
        lastNota = log
    }
}

/** da Android 10 un'app con target recente non stacca né riaggancia la rete di casa */
private object SFCompat2 { val puoStaccare: Boolean get() = Build.VERSION.SDK_INT < 29 }
