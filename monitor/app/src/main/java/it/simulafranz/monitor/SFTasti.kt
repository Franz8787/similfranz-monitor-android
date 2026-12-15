package it.simulafranz.monitor

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import it.simulafranz.core.SFLog
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

// ANDROID (guscio 25/11): tasti fisici del tablet nel guscio. Con il monitor in primo piano: «app recenti» = SCARICA,
// «indietro» = ACCENSIONE (tre pressioni rapide = app recenti), Home = CARICA (tre pressioni rapide = schermata Home),
// per non uscire per sbaglio dalla simulazione. Un'app normale non riceve il tasto Home: lo vede solo un servizio di accessibilità che filtra i tasti.
// Il servizio guarda SOLO i tre tasti fisici e solo con il monitor a schermo; non legge lo schermo e non raccoglie nulla.
// ANDROID (13/12): unica eccezione, le finestre dell'installatore di Android durante un aggiornamento comandato dal controller
// (SFConfermaInstalla.kt).
// Va attivato una volta: Impostazioni › Accessibilità › Servizi installati › «similFranz: tasti del monitor».
object SFTasti {
    // ANDROID (tasti 01/12): il servizio dei tasti gira in un processo a parte (":tasti", vedi SFTastiService e SFTastiPonte):
    // decide da solo e subito se un tasto è del monitor, anche con l'app bloccata. Questo oggetto vive nel processo dell'app:
    // tiene il collegamento col servizio (Messenger legato a SFTastiPonte), gli manda «monitor a schermo sì/no» e riceve le azioni.
    const val ATTESA_MS = 450L            // passo massimo fra una pressione e la successiva della serie; attesa prima di CARICA / ACCENSIONE
    // messaggi app -> servizio
    const val MSG_REGISTRA = 1            // replyTo = Messenger dell'app
    const val MSG_STATO = 2               // arg1 = 1 monitor a schermo (anche a schermo spento senza blocco), 0 no
    const val MSG_AVVISO = 3              // data "testo": avviso rosso disegnato dal servizio (prova dal Mac)
    // messaggi servizio -> app
    const val MSG_SERVIZIO = 10           // arg1 = 1 servizio di accessibilità legato da Android, 0 no
    const val MSG_AZIONE = 11             // arg1 = AZ_*, data "quando" = uptimeMillis della pressione
    const val AZ_CARICA = 1; const val AZ_ACCENSIONE = 2; const val AZ_SCARICA_GIU = 3; const val AZ_SCARICA_SU = 4
    /** azione più vecchia di così (app rimasta bloccata): CARICA e ACCENSIONE non si eseguono in ritardo */
    const val VECCHIA_MS = 2000L

    @Volatile var attivo = false                  // il servizio è legato da Android: l'attività lascia a lui i tasti
    @Volatile var azione: ((Int, Long) -> Unit)? = null
    private var verso: android.os.Messenger? = null
    private var inFront = false
    private var collegato = false
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    private val mio = android.os.Messenger(object : android.os.Handler(android.os.Looper.getMainLooper()) {
        override fun handleMessage(m: android.os.Message) {
            when (m.what) {
                MSG_SERVIZIO -> attivo = m.arg1 == 1
                MSG_AZIONE -> { val q = m.data?.getLong("quando") ?: 0L; try { azione?.invoke(m.arg1, q) } catch (e: Exception) {} }
            }
        }
    })
    private val conn = object : android.content.ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: android.os.IBinder?) {
            verso = android.os.Messenger(b)
            manda(android.os.Message.obtain(null, MSG_REGISTRA).also { it.replyTo = mio })
            manda(android.os.Message.obtain(null, MSG_STATO, if (inFront) 1 else 0, 0))
            android.util.Log.i("SimulaFranz", "tasti del guscio: app collegata al processo dei tasti")
        }
        override fun onServiceDisconnected(n: ComponentName?) { verso = null; attivo = false }   // processo dei tasti caduto: Android lo rilega da solo
    }
    /** una volta per processo (MainActivity.onCreate): lega SFTastiPonte, che fa partire il processo ":tasti" se non c'è */
    fun collega(c: Context) {
        if (collegato) return
        collegato = try { c.applicationContext.bindService(Intent(c, SFTastiPonte::class.java), conn, Context.BIND_AUTO_CREATE) } catch (e: Exception) { false }
    }
    private fun manda(m: android.os.Message) { try { verso?.send(m) } catch (e: Exception) {} }
    /** monitor a schermo (o schermo spento con il monitor davanti): il servizio tiene per sé Home, Indietro, App recenti */
    fun monitorAttivo(on: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) { h.post { monitorAttivo(on) }; return }
        inFront = on; manda(android.os.Message.obtain(null, MSG_STATO, if (on) 1 else 0, 0))
    }
    /** avviso rosso disegnato dal servizio; false = servizio non collegato */
    fun avviso(testo: String): Boolean {
        val v = verso ?: return false
        return try { v.send(android.os.Message.obtain(null, MSG_AVVISO).also { it.data = android.os.Bundle().apply { putString("testo", testo) } }); true } catch (e: Exception) { false }
    }

    // Tasti a schermo CARICA e SCARICA dei layout: il tasto fisico «preme» quello a schermo (stessa animazione, stesso
    // comportamento del layout). Ogni layout registra i suoi quando li crea; vale quello che in questo momento è a schermo e toccabile.
    private val tasti = ArrayList<Pair<String, java.lang.ref.WeakReference<it.simulafranz.uk.UIButton>>>()
    fun register(name: String?, b: it.simulafranz.uk.UIButton) {
        val k = when (name) { "SHOCK", "SCARICA" -> "SHOCK"; "CHARGE", "CARICA" -> "CHARGE"; "POWER", "ON" -> "POWER"; else -> return }
        synchronized(tasti) { tasti.removeAll { it.second.get() == null }; tasti.add(Pair(k, java.lang.ref.WeakReference(b))) }
    }
    /** il tasto a schermo con quel ruolo ("SHOCK" o "CHARGE"), se è visibile e toccabile adesso */
    fun onScreen(role: String): it.simulafranz.uk.UIButton? {
        val c = synchronized(tasti) { tasti.filter { it.first == role }.mapNotNull { it.second.get() } }
        for (b in c.asReversed()) {
            try {
                val w = b.window ?: continue
                val p = b.convertPoint(it.simulafranz.uk.CGPointMake(b.bounds.width / 2, b.bounds.height / 2), w)
                var h = w.hitTest(p); while (h != null && h !is it.simulafranz.uk.UIControl) h = h.superview
                if (h === b) return b
            } catch (e: Exception) {}
        }
        return null
    }
    fun centro(b: it.simulafranz.uk.UIButton) = it.simulafranz.uk.CGPointMake(b.bounds.width / 2, b.bounds.height / 2)
}

// ANDROID (tasti 01/12): Android 9 TOGLIE il servizio dall'elenco dei servizi abilitati a ogni «Termina» dell'app
// (am force-stop, Impostazioni › App › Termina, ottimizzazione di Samsung): AccessibilityManagerService.onHandleForceStop.
// Senza servizio Home esce subito dal monitor. Con il permesso WRITE_SECURE_SETTINGS (dato una volta via adb:
// scripts/installa.sh o tasti-guscio.sh attiva; resta valido negli aggiornamenti) l'app lo rimette da sola:
// all'avvio, a ogni ritorno a schermo, dopo un aggiornamento, all'accensione del tablet e con un controllo leggero
// mentre il monitor è a schermo. Gli altri servizi di accessibilità già attivi restano com'erano.
object SFTastiGuardia {
    const val PERMESSO = "android.permission.WRITE_SECURE_SETTINGS"
    private fun comp(c: Context) = ComponentName(c.packageName, SFTastiService::class.java.name)
    private fun voci(s: String?) = (s ?: "").split(':').map { it.trim() }.filter { it.isNotEmpty() }
    private fun nostro(v: String, cn: ComponentName) = ComponentName.unflattenFromString(v) == cn
    /** il servizio è fra gli abilitati e l'accessibilità è accesa */
    fun abilitato(c: Context): Boolean = try {
        val r = c.contentResolver; val cn = comp(c)
        Settings.Secure.getInt(r, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1 &&
            voci(Settings.Secure.getString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)).any { nostro(it, cn) }
    } catch (e: Exception) { false }
    fun permesso(c: Context) = c.checkSelfPermission(PERMESSO) == PackageManager.PERMISSION_GRANTED
    /** rimette il servizio se manca; true = abilitato (già o adesso) */
    fun ripara(c: Context, motivo: String): Boolean {
        if (abilitato(c)) return true
        if (!permesso(c)) { log("tasti del guscio: servizio NON abilitato e permesso WRITE_SECURE_SETTINGS assente ($motivo)"); return false }
        try {
            val r = c.contentResolver; val cn = comp(c)
            val altri = voci(Settings.Secure.getString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)).filter { !nostro(it, cn) }
            Settings.Secure.putString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (altri + cn.flattenToString()).joinToString(":"))
            Settings.Secure.putInt(r, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        } catch (e: Exception) { log("tasti del guscio: riattivazione fallita ($motivo): $e"); return false }
        val ok = abilitato(c)
        log("tasti del guscio: servizio riattivato da solo ($motivo) -> " + (if (ok) "ok" else "NON riuscito"))
        return ok
    }
    @Volatile private var ultimo = ""
    private fun log(m: String) {          // la stessa riga una volta sola (il controllo periodico non riempie il registro)
        val k = m.substringBefore(" ("); if (k == ultimo && !m.contains("riattivato")) return; ultimo = k
        android.util.Log.i("SimulaFranz", m); try { SFLog.log(m) } catch (e: Exception) {}
    }
}

/** accensione del tablet e aggiornamento dell'app: rimette il servizio dei tasti (vedi SFTastiGuardia) */
class SFTastiRiavvio : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        SFTastiGuardia.ripara(context, intent?.action ?: "ricevitore")
        // ANDROID (aggiornamento con un clic 13/12): dopo un aggiornamento chiesto dal menu il monitor si riapre da solo
        if (intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED && it.simulafranz.uk.SFUpdater.shouldRestartAfterReplace(context))
            try { context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}
    }
}

// =====================================================================================================================
// ANDROID (tasti 01/12): da qui in giù tutto gira nel processo ":tasti" (android:process nel manifest), separato dall'app.
// Se l'app si blocca il servizio decide lo stesso subito (Android aspetta la risposta di onKeyEvent al massimo 0,5 s, poi
// lascia passare il tasto: era così che Home poteva uscire). Lo stato «monitor a schermo» glielo manda l'app (SFTasti.monitorAttivo);
// se il processo dell'app muore il collegamento cade e i tasti tornano subito ad Android.

/** stato del processo ":tasti": lo tengono aggiornato l'app (SFTastiPonte) e il servizio; tutto sul filo principale di ":tasti" */
object SFTastiStato {
    var inFront = false                  // l'app dice: monitor a schermo (o schermo spento con il monitor davanti)
    var app: android.os.Messenger? = null
    var servizio: SFTastiService? = null
    private var morte: android.os.IBinder.DeathRecipient? = null
    fun log(m: String) = android.util.Log.i("SimulaFranz", "tasti del guscio: $m")
    fun registra(m: android.os.Messenger?) {
        val vecchia = app; val d = morte
        if (vecchia != null && d != null) try { vecchia.binder.unlinkToDeath(d, 0) } catch (e: Exception) {}
        app = m; morte = null
        if (m == null) return
        val nuova = android.os.IBinder.DeathRecipient {
            android.os.Handler(Looper.getMainLooper()).post { if (app === m) { app = null; val era = inFront; inFront = false; appMorta(era) } }
        }
        try { m.binder.linkToDeath(nuova, 0); morte = nuova } catch (e: Exception) { app = null; inFront = false; return }
        log("app registrata"); servizioCambiato()
    }
    // ANDROID (tasti 01/12): se il processo dell'app muore con il monitor a schermo (crash, ucciso dal sistema) Android toglie
    // l'attività e mostra la schermata Home: il servizio riapre subito il monitor (che riprende la sessione salvata) e per
    // qualche secondo tiene per sé i tasti, così Home premuto in quel momento non esce. Al massimo 3 volte al minuto
    // (un'app che si chiude da sola in continuazione non resta in un giro infinito). Con «Termina» (force-stop) muore anche
    // questo processo: niente riapertura.
    const val RIPARTE_MS = 6000L
    var riparteFino = 0L                 // uptimeMillis fino a cui i tasti restano del monitor mentre l'app riparte
    private val ripartenze = ArrayList<Long>()
    private fun appMorta(eraAschermo: Boolean) {
        val ora = android.os.SystemClock.uptimeMillis()
        ripartenze.removeAll { ora - it > 60_000 }
        val c = servizio
        if (!eraAschermo || c == null || ripartenze.size >= 3) { riparteFino = 0; log("app chiusa: i tasti tornano ad Android"); return }
        ripartenze.add(ora); riparteFino = ora + RIPARTE_MS
        log("app chiusa con il monitor a schermo: la riapro (tasti del monitor per " + RIPARTE_MS / 1000 + " s)")
        try { c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { riparteFino = 0; log("riapertura non riuscita: $e") }
    }
    fun servizioCambiato() { manda(android.os.Message.obtain(null, SFTasti.MSG_SERVIZIO, if (servizio != null) 1 else 0, 0)) }
    fun azione(az: Int, quando: Long) {
        manda(android.os.Message.obtain(null, SFTasti.MSG_AZIONE, az, 0).also { it.data = android.os.Bundle().apply { putLong("quando", quando) } })
    }
    private fun manda(m: android.os.Message) { try { app?.send(m) } catch (e: Exception) { log("app non raggiungibile: $e") } }
}

/** servizio legato dall'app (non esportato): Messenger per lo stato e per le azioni */
class SFTastiPonte : android.app.Service() {
    private val messenger = android.os.Messenger(object : android.os.Handler(Looper.getMainLooper()) {
        override fun handleMessage(m: android.os.Message) {
            when (m.what) {
                SFTasti.MSG_REGISTRA -> SFTastiStato.registra(m.replyTo)
                SFTasti.MSG_STATO -> { val on = m.arg1 == 1; if (on) SFTastiStato.riparteFino = 0L; if (on != SFTastiStato.inFront) SFTastiStato.log("monitor a schermo: " + (if (on) "sì" else "no")); SFTastiStato.inFront = on }
                SFTasti.MSG_AVVISO -> SFTastiStato.servizio?.mostraAvviso(m.data?.getString("testo") ?: return)
            }
        }
    })
    override fun onBind(intent: Intent?): android.os.IBinder = messenger.binder
}

class SFTastiService : AccessibilityService() {
    private val h = android.os.Handler(Looper.getMainLooper())
    // ANDROID (aggiornamento di monitor e controller 13/12): arrivano solo gli eventi dell'installatore di Android
    // (packageNames del servizio): conferma di «Installa» per un aggiornamento comandato dal controller, con i controlli di SFConfermaInstalla
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { if (event != null) try { SFConfermaInstalla.evento(this, event) } catch (e: Exception) {} }
    override fun onInterrupt() {}
    override fun onServiceConnected() {
        super.onServiceConnected(); SFTastiStato.servizio = this; SFTastiStato.servizioCambiato()
        SFTastiStato.log("servizio legato (processo " + android.os.Process.myPid() + ")")
        try { it.simulafranz.uk.SFCompat.registra(this, acceso, android.content.IntentFilter(Intent.ACTION_SCREEN_ON)) } catch (e: Exception) {}
    }
    // ANDROID (tasti 01/12): il primo Home a schermo spento lo usa Android per riaccendere lo schermo; chi preme due volte
    // «perché non si accendeva» non deve caricare il defibrillatore: per 1 s dopo la riaccensione i tasti sono del monitor
    // (non escono) ma non fanno nulla.
    private var accesoAlle = 0L
    private val acceso = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { accesoAlle = android.os.SystemClock.uptimeMillis(); home.serie.azzera(); indietro.serie.azzera() }
    }
    private fun appenaAcceso(t: Long) = t - accesoAlle in 0 until 1000
    private fun staccato() { try { unregisterReceiver(acceso) } catch (e: Exception) {}; if (SFTastiStato.servizio === this) { SFTastiStato.servizio = null; SFTastiStato.servizioCambiato() }; togliAvviso() }
    override fun onUnbind(intent: Intent?): Boolean { staccato(); return super.onUnbind(intent) }
    override fun onDestroy() { staccato(); super.onDestroy() }
    private var scaricaGiu = false
    private var scaricaVuota = false      // SCARICA premuta subito dopo la riaccensione: si ingoia senza erogare
    private var uscitaFino = 0L           // eventTime fino a cui i tasti vanno ad Android dopo un'uscita con tre pressioni
    private val keyguard by lazy { getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager }
    /** il monitor è a schermo (lo dice l'app, ancora viva) e non c'è la schermata di blocco sopra */
    private fun monitorAttivo() = ((SFTastiStato.inFront && SFTastiStato.app != null) || android.os.SystemClock.uptimeMillis() < SFTastiStato.riparteFino) && !(try { keyguard.isKeyguardLocked } catch (e: Exception) { false })

    /** tasto con due lavori: una pressione = funzione del monitor, tre pressioni rapide = la sua funzione di Android.
     *  Regola dei tempi in SFTastiSerie (core): ogni pressione entro ATTESA_MS dalla precedente, misurata su event.eventTime.
     *  La funzione del monitor parte ATTESA_MS dopo la pressione, se nel frattempo non ne è arrivata un'altra. */
    private inner class Triplo(val nome: String, val una: Int, val tre: () -> Unit, val avviso: String) {
        val serie = it.simulafranz.core.SFTastiSerie(SFTasti.ATTESA_MS); var ingoiato = false; var prima = 0L
        fun tasto(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) {
                // appena usciti con tre pressioni: le pressioni seguenti (5-10 di fila) vanno ad Android, niente CARICA né avviso fuori dal monitor
                if (!monitorAttivo() || event.eventTime < uscitaFino) { ingoiato = false; serie.azzera(); return false }
                if (event.repeatCount > 0) return ingoiato
                ingoiato = true
                val t = event.eventTime
                if (appenaAcceso(t)) { SFTastiStato.log("$nome subito dopo la riaccensione dello schermo: ignorato"); return true }
                for (o in listOf(home, indietro)) if (o !== this) o.serie.interrompi()     // tasti alternati: ogni serie resta del suo tasto
                val n = serie.premi(t); val id = serie.id
                if (serie.orfana) SFTastiStato.azione(una, t)      // la pressione singola di prima, interrotta da un altro tasto, non si perde
                SFTastiStato.log("$nome $n" + (if (prima > 0) " (+" + (t - prima) + " ms)" else "")); prima = t
                when (n) {
                    1 -> h.postAtTime({ if (serie.singola(id) && monitorAttivo()) SFTastiStato.azione(una, t) }, t + SFTasti.ATTESA_MS + 1)   // +1: una pressione a 450 ms esatti conta ancora per la serie
                    2 -> mostraAvviso(avviso)
                    else -> { togliAvviso(); uscitaFino = t + 1500; SFTastiStato.riparteFino = 0L; try { tre() } catch (e: Exception) {} }
                }
                return true
            }
            val s = ingoiato; if (event.action == KeyEvent.ACTION_UP) ingoiato = false
            return s
        }
    }
    // Home: CARICA, tre pressioni = schermata Home. Indietro (il tasto in alto nel guscio): ACCENSIONE, tre pressioni = app recenti.
    private val home = Triplo("Home", SFTasti.AZ_CARICA, { performGlobalAction(GLOBAL_ACTION_HOME) }, "Premi ancora Home per uscire dal monitor")
    private val indietro = Triplo("Indietro", SFTasti.AZ_ACCENSIONE, { performGlobalAction(GLOBAL_ACTION_RECENTS) }, "Premi ancora per aprire le app recenti")

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_APP_SWITCH) {            // tasto «app recenti» (in basso nel guscio) = SCARICA
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (!monitorAttivo()) { scaricaGiu = false; return false }
                if (event.repeatCount == 0 && appenaAcceso(event.eventTime)) { SFTastiStato.log("SCARICA subito dopo la riaccensione dello schermo: ignorata"); scaricaGiu = true; scaricaVuota = true; return true }
                if (event.repeatCount == 0) { scaricaGiu = true; scaricaVuota = false; home.serie.interrompi(); indietro.serie.interrompi(); SFTastiStato.log("SCARICA giù"); SFTastiStato.azione(SFTasti.AZ_SCARICA_GIU, event.eventTime) }
                return scaricaGiu
            }
            val s = scaricaGiu
            if (s && event.action == KeyEvent.ACTION_UP && scaricaVuota) { scaricaGiu = false; return true }
            if (s && event.action == KeyEvent.ACTION_UP) { scaricaGiu = false; SFTastiStato.log("SCARICA su"); SFTastiStato.azione(SFTasti.AZ_SCARICA_SU, event.eventTime) }
            return s
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return indietro.tasto(event)
        if (event.keyCode == KeyEvent.KEYCODE_HOME) return home.tasto(event)
        return false
    }

    // Avviso rosso della seconda pressione, disegnato qui (finestra di accessibilità sopra tutto): compare subito anche
    // se l'app è lenta. Stesso aspetto di menuToast(alert = true): in alto al centro, fondo rosso, testo bianco grassetto 17 punti
    // (punti della tela 1024×768 adattata allo schermo, come Uk.scale), 1,5 s e poi dissolvenza di 0,4 s; uno nuovo sostituisce il precedente.
    private var avvisoView: android.widget.TextView? = null
    private val chiudi = Runnable { val v = avvisoView ?: return@Runnable; v.animate().alpha(0f).setDuration(400).withEndAction { if (avvisoView === v) togliAvviso() }.start() }
    fun mostraAvviso(testo: String) {
        togliAvviso()
        try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
            val dm = android.util.DisplayMetrics(); @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
            val wpx = maxOf(dm.widthPixels, dm.heightPixels).toFloat(); val hpx = minOf(dm.widthPixels, dm.heightPixels).toFloat()
            val k = minOf(wpx / 1024f, hpx / 768f)
            val tv = android.widget.TextView(this)
            tv.text = testo; tv.setTextColor(android.graphics.Color.WHITE); tv.typeface = android.graphics.Typeface.DEFAULT_BOLD
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 17 * k); tv.gravity = android.view.Gravity.CENTER
            tv.includeFontPadding = false; tv.maxLines = 1
            tv.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.argb((0.96 * 255).toInt(), (0.78 * 255).toInt(), (0.10 * 255).toInt(), (0.10 * 255).toInt()))
                cornerRadius = 20 * k; setStroke(maxOf(1, (2 * k).toInt()), android.graphics.Color.argb((0.9 * 255).toInt(), 255, 140, 140))
            }
            val wPt = minOf(maxOf(520f, wpx / k - 240f), 60f + tv.paint.measureText(testo) / k)
            val lp = android.view.WindowManager.LayoutParams((wPt * k).toInt(), (40 * k).toInt(),
                android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                android.graphics.PixelFormat.TRANSLUCENT)
            lp.gravity = android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL; lp.y = (10 * k).toInt()
            wm.addView(tv, lp); avvisoView = tv
            h.postDelayed(chiudi, 1500)
        } catch (e: Exception) { SFTastiStato.log("avviso non mostrato: $e") }
    }
    private fun togliAvviso() {
        h.removeCallbacks(chiudi)
        val v = avvisoView ?: return; avvisoView = null
        try { v.animate().cancel(); (getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).removeViewImmediate(v) } catch (e: Exception) {}
    }
}
