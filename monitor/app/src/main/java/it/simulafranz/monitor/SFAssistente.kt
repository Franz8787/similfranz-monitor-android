// ANDROID (assistente del collegamento 14/12): nessun file corrispondente sull'iPad. Richiesta dell'utente: le reti si
// sistemano da sole; quando serve un gesto, il software lo chiede con una frase semplice, un passo alla volta.
// Sul monitor l'assistente è DISCRETO: lavora da solo (ogni 30 s, ogni azione nel registro tecnico) e si mostra solo da
// ☰ › «Controlla il collegamento» (il monitor sta davanti ai partecipanti: nessuna finestra che si apre da sola).
// La guida completa, passo per passo, è sul controller (CtlAssistente): legge lo stato del monitor in /api/v1/health («link»).
package it.simulafranz.monitor

import android.content.Context
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import it.simulafranz.core.SFLog
import it.simulafranz.uk.NSTimer
import it.simulafranz.uk.SFCompat
import it.simulafranz.uk.Uk
import java.util.Locale

object SFAssistente {
    /** livello: 0 verde, 1 giallo, 2 rosso. «cosa» = la frase per chi usa il tablet (null = niente da fare) */
    /** livello -1 = informazione (grigio, mai «da sistemare»). sezione: 0 controller (collegamento diretto), 1 regia web, 2 aggiornamenti
     *  (richiesta dell'utente 14/12: tre sezioni; verde se la regia web non si usa, il riassunto conta solo il controller) */
    class Voce(val livello: Int, val titolo: String, val cosa: String?, val sezione: Int = 0)

    private var ctx: Context? = null
    private var direct: SFDirect? = null
    private var timer: NSTimer? = null
    /** dati dati da MainActivity */
    var serverAttivo: (() -> Boolean)? = null
    var bloccoWifi: (() -> Boolean)? = null          // true = blocco Wi-Fi tenuto (o non serve: a riposo)
    var riprendiBlocco: (() -> Unit)? = null
    var chiediPermessi: (() -> Unit)? = null
    /** porta del server (regia web) */
    var porta: (() -> Int)? = null
    /** ultimo controller collegato in diretto (192.168.49.x): per la misura del ritardo */
    @Volatile var ipController: String? = null
    @Volatile var ultimaMisura: String? = null; private set
    @Volatile var ultimaMisuraLivello = 0; private set
    private var ultimoEsito: String? = null

    fun start(c: Context, d: SFDirect) {
        ctx = c.applicationContext; direct = d
        timer?.invalidate()
        timer = NSTimer.scheduledTimerWithTimeInterval(30.0, true) { correggi() }
    }
    fun stop() { timer?.invalidate(); timer = null }

    private fun wifi(): WifiManager? = ctx?.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private fun aereo(): Boolean = try { Settings.Global.getInt(ctx!!.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0 } catch (e: Exception) { false }
    private fun posizioneAccesa(): Boolean = try {
        val lm = ctx!!.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled else true
    } catch (e: Exception) { true }

    /** correzioni automatiche (main thread, ogni 30 s): ogni azione nel registro */
    fun correggi() {
        val c = ctx ?: return; val d = direct ?: return
        val w = wifi() ?: return
        if (!w.isWifiEnabled && SFCompat.wifiDaApp) {
            @Suppress("DEPRECATION") val ok = try { w.setWifiEnabled(true) } catch (e: Exception) { false }
            SFLog.log("assistente: Wi-Fi spento, " + if (ok) "riacceso dall'app" else "non riaccendibile dall'app")
        }
        if (w.isWifiEnabled && SFCompat.wifiDirectOk(c) && !d.isOn && !d.isSleeping && !d.hasClientNow()) {
            SFLog.log("assistente: rete Wi-Fi Direct assente (" + (d.lastError ?: "non ancora pronta") + "), la ricreo")
            d.controlla()
        }
        if (serverAttivo?.invoke() == true && bloccoWifi?.invoke() == false) {
            SFLog.log("assistente: blocco Wi-Fi ad alte prestazioni non tenuto, lo riprendo")
            riprendiBlocco?.invoke()
        }
    }

    /** diagnosi completa, in ordine di importanza (la prima voce non verde è il passo da fare) */
    fun diagnosi(): List<Voce> {
        val c = ctx ?: return listOf(Voce(2, "Monitor non pronto", "Chiudi e riapri l'app similFranz Monitor."))
        val d = direct; val w = wifi()
        val out = ArrayList<Voce>()
        val wOn = w?.isWifiEnabled == true
        if (!wOn) out.add(Voce(2, "Wi-Fi spento", if (aereo()) "Modalità aereo: scorri dall'alto e tocca il Wi-Fi per riaccenderlo (la modalità aereo può restare)." else "Scorri dall'alto e tocca il Wi-Fi per accenderlo."))
        else out.add(Voce(0, if (aereo()) "Wi-Fi acceso (modalità aereo: va bene)" else "Wi-Fi acceso", null))
        if (!SFCompat.wifiDirectOk(c)) out.add(Voce(2, "Manca il permesso per il collegamento diretto", "Tocca «Riprova» e nella finestra di Android tocca «Consenti»."))
        // Android 9: la rete diretta funziona anche con la Posizione spenta (serve solo all'elenco delle reti Wi-Fi): solo un'informazione
        if (!posizioneAccesa()) out.add(if (Build.VERSION.SDK_INT >= 29) Voce(1, "Posizione spenta", "Scorri dall'alto e tocca «Posizione» per accenderla.")
                                        else Voce(0, "Posizione spenta (serve solo per l'elenco delle reti Wi-Fi)", null))
        if (serverAttivo?.invoke() != true) out.add(Voce(2, "Server del monitor fermo", "Chiudi e riapri l'app similFranz Monitor."))
        when {
            d == null -> {}
            d.isSleeping -> out.add(Voce(1, "Collegamento diretto a riposo", "Si riaccende da solo appena il monitor torna a schermo."))
            d.isOn -> out.add(Voce(0, "Rete Wi-Fi Direct pronta (" + (d.ssid ?: "") + ")", null))
            else -> out.add(Voce(2, "Rete Wi-Fi Direct non pronta" + (d.lastError?.let { ": $it" } ?: ""), if (wOn) "La ricreo io: tocca «Riprova» fra qualche secondo." else "Prima accendi il Wi-Fi."))
        }
        val peers = d?.peers() ?: emptyList()
        if (peers.isEmpty()) out.add(Voce(-1, "Nessun controller collegato", "Sul controller apri similFranz Controller e tocca questo monitor (codice " + SFIdentity.code() + ")."))
        else out.add(Voce(0, "Controller collegato: " + peers.joinToString(", "), null))
        if (bloccoWifi?.invoke() == false && serverAttivo?.invoke() == true) out.add(Voce(1, "Wi-Fi in risparmio energetico", "Lo rimetto io ad alte prestazioni."))
        ultimaMisura?.let { out.add(Voce(ultimaMisuraLivello, it, if (ultimaMisuraLivello == 0) null else "Avvicina i due tablet; se il monitor è anche sulla rete di casa a 5 GHz, la metto in pausa io.")) }
        out.addAll(regiaWeb())
        out.addAll(aggiornamenti())
        return out
    }

    /** indirizzo della regia web sulla rete Wi-Fi del tablet (null = non è su una rete Wi-Fi) */
    fun indirizzoWeb(): String? {
        @Suppress("DEPRECATION") val i = try { wifi()?.connectionInfo } catch (e: Exception) { null } ?: return null
        val ip = i.ipAddress; if (i.networkId == -1 || ip == 0) return null
        return String.format(Locale.US, "http://%d.%d.%d.%d:%d", ip and 0xff, (ip shr 8) and 0xff, (ip shr 16) and 0xff, (ip shr 24) and 0xff, porta?.invoke() ?: 8080)
    }
    @Suppress("DEPRECATION")
    private fun nomeRete(): String? = try { wifi()?.connectionInfo?.ssid?.trim('"')?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" } } catch (e: Exception) { null }

    /** sezione «Regia web da PC»: solo informazioni e istruzioni, mai «da sistemare» (la regia web è facoltativa) */
    private fun regiaWeb(): List<Voce> {
        val out = ArrayList<Voce>()
        val url = indirizzoWeb()
        when {
            SFCanale.inPausa -> out.add(Voce(-1, "Rete Wi-Fi in pausa mentre il controller è collegato",
                "Normale: così il controller è più veloce. Per usare la regia web tocca «Usa la regia web adesso» qui sotto.", 1))
            url != null -> out.add(Voce(0, "Regia web pronta: " + url, "Rete «" + (nomeRete() ?: "Wi-Fi") + "»: il computer (solo PC o Mac, con il browser) deve stare su questa stessa rete.", 1))
            else -> out.add(Voce(-1, "Monitor non collegato a una rete Wi-Fi",
                "Serve solo per la regia web: Impostazioni del tablet › Wi-Fi, scegli la rete del centro o l'hotspot di un telefono.", 1))
        }
        SFCanale.nota?.let { out.add(Voce(-1, it, "Va bene mentre usi la regia web. Quando la chiudi rimetto in pausa io la rete Wi-Fi.", 1)) }
        SFCanale.consiglio?.let { out.add(Voce(-1, "Rete Wi-Fi che si ricollega da sola", it, 1)) }
        out.add(Voce(-1, "Come si usa",
            "Solo da computer (PC o Mac) con il browser: non da telefoni o tablet.\n1. Monitor e computer sulla stessa rete Wi-Fi: va bene anche l'hotspot di un telefono, internet non serve.\n" +
            "2. Sul computer apri il browser all'indirizzo qui sopra.\n3. Comandi il monitor come dal controller; il controller può restare collegato.", 1))
        return out
    }

    /** sezione «Aggiornamenti»: stato e istruzioni */
    private fun aggiornamenti(): List<Voce> {
        val out = ArrayList<Voce>()
        val u = SFAggiorna.updater
        out.add(Voce(0, "Versione installata: " + SFVersionShown(), null, 2))
        u?.knownNewer()?.let { out.add(Voce(0, "Disponibile la versione $it", "Tocca «Apri gli aggiornamenti» qui sotto.", 2)) }
        val last = u?.lastCheck ?: 0L
        out.add(Voce(-1, if (last > 0) "Ultimo controllo: " + java.text.SimpleDateFormat("d/M/yyyy HH:mm", Locale.ITALY).format(java.util.Date(last)) else "Mai controllato da internet", null, 2))
        out.add(Voce(-1, "Come si aggiorna",
            "Serve un Wi-Fi con internet sul monitor.\n1. Prima il monitor: ☰ › Aggiornamenti › Aggiorna ora, poi «Installa».\n" +
            "2. Poi il controller collegato al monitor: Monitor ⋯ › Aggiorna monitor e controller. Scarica passando dal monitor, non gli serve internet.", 2))
        return out
    }

    /** ANDROID (14/12): «Usa la regia web adesso»: la rete Wi-Fi torna e resta per 2 minuti; con la pagina aperta resta finché la usi */
    fun usaRegiaWeb() { SFCanale.perRegiaWeb() }

    /** riassunto per la riga del menu */
    fun riassunto(v: List<Voce> = diagnosi()): Pair<Int, String> {
        val peggio = maxOf(0, v.filter { it.sezione == 0 }.maxOfOrNull { it.livello } ?: 0)
        val n = v.count { it.sezione == 0 && it.livello > 0 && it.cosa != null }
        return peggio to when { peggio == 0 -> "tutto a posto: collegamento diretto pronto"; n == 1 -> "1 cosa da sistemare"; else -> "$n cose da sistemare" }
    }

    /** misura il ritardo verso il controller collegato (ping di sistema, fuori dal main thread); done sul main thread */
    fun misura(done: () -> Unit) {
        val ip = ipController
        if (ip == null || direct?.hasClientNow() != true) { ultimaMisura = null; done(); return }
        Thread {
            val r = try {
                val p = ProcessBuilder("ping", "-c", "20", "-i", "0.2", "-W", "1", ip).redirectErrorStream(true).start()
                val txt = p.inputStream.bufferedReader().readText(); p.waitFor(); txt
            } catch (e: Exception) { "" }
            val m = Regex("= ([0-9.]+)/([0-9.]+)/([0-9.]+)").find(r)
            val lost = Regex("([0-9.]+)% packet loss").find(r)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
            Uk.async {
                if (m == null) { ultimaMisura = "Ritardo verso il controller non misurato"; ultimaMisuraLivello = 1 }
                else {
                    val avg = m.groupValues[2].toDouble(); val max = m.groupValues[3].toDouble()
                    ultimaMisuraLivello = if (avg < 10 && max < 50 && lost == 0.0) 0 else if (avg < 40 && lost < 10) 1 else 2
                    ultimaMisura = String.format(Locale.US, "Ritardo verso il controller: medio %.0f ms, massimo %.0f ms, persi %.0f %%", avg, max, lost)
                }
                SFLog.log("assistente: " + ultimaMisura)
                done()
            }
        }.start()
    }

    /** una diagnosi a richiesta (menu): correzioni, misura, esito nel registro */
    fun controllaOra(done: (List<Voce>) -> Unit) {
        correggi()
        val v0 = diagnosi()
        if (v0.any { it.titolo.startsWith("Manca il permesso") }) chiediPermessi?.invoke()
        misura {
            val v = diagnosi()
            val (l, t) = riassunto(v)
            val esito = listOf("VERDE", "GIALLO", "ROSSO")[l] + ": " + t + " · " + v.filter { it.sezione == 0 && it.livello > 0 }.joinToString(" · ") { it.titolo }
            if (esito != ultimoEsito) { SFLog.log("assistente: controllo del collegamento: $esito"); ultimoEsito = esito }
            done(v)
        }
    }

    /** per /api/v1/health («link»): lo stesso stato visto dal controller (valori semplici, senza misure lente) */
    fun stato(): Map<String, Any?> {
        val d = direct; val w = wifi()
        return linkedMapOf(
            "wifi" to (w?.isWifiEnabled == true), "airplane" to aereo(), "location" to posizioneAccesa(),
            "permissions" to (ctx?.let { SFCompat.wifiDirectOk(it) } ?: false),
            "group" to (d?.isOn == true), "group_freq" to (d?.groupFreq ?: 0),
            "home_paused" to SFCanale.inPausa, "home_note" to SFCanale.nota,
            "wifi_lock" to (bloccoWifi?.invoke() != false), "controllers" to (d?.peers()?.size ?: 0))
    }
}
