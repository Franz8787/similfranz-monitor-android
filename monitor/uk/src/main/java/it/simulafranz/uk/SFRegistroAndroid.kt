// ANDROID (registro tecnico 13/12): nessun file corrispondente sull'iPad. STESSO FILE per monitor e controller (modulo uk).
// Sceglie la cartella del registro tecnico (SFRegistro nel cuore) e mette il gestore degli arresti.
//
// CARTELLA: memoria interna › Documents › similFranz › log › <monitor|controller>, cioè /sdcard/Documents/similFranz/log/…:
// si apre dall'app «I miei file» del tablet e dal Mac via cavo USB (MTP), senza adb. Su Android 9 serve il permesso
// WRITE_EXTERNAL_STORAGE e READ_EXTERNAL_STORAGE (senza READ Android 9 non monta la memoria in scrittura; li danno scripts/installa*.sh e scripts/chiave-aggiornamenti.sh). Senza permesso l'app NON lo
// chiede a schermo (davanti ai partecipanti) e ripiega su Android › data › <pacchetto> › files › log (leggibile con adb).
// Ogni file nuovo si annuncia al MediaScanner, così compare subito anche via MTP.
// ANDROID (target 34, 14/12): STESSA CARTELLA su tutte le versioni. Android 10: come Android 9 (requestLegacyExternalStorage
// nel manifest). Da Android 11 l'app scrive i PROPRI file in Documents senza permesso (archiviazione delimitata): niente
// permesso da chiedere, si prova a scrivere un file di prova; se non si può (per esempio la cartella è di un'installazione
// precedente dell'app, poi disinstallata) si ripiega su Android › data come sopra. scripts/prendi-log.sh legge tutte e due.
// Arresti: il gestore di sistema resta (si chiama dopo aver scritto il file crash_…txt).
package it.simulafranz.uk

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import it.simulafranz.core.SFRegistro
import java.io.File

object SFRegistroAndroid {
    /** testo per i menu «Informazioni»: dove sta il registro */
    var dove = "Documenti › similFranz › log"; private set
    private var avviato = false
    private var pubblica: File? = null
    private var app: Context? = null

    /** Documenti › similFranz › log › <app> se c'è il permesso, altrimenti Android › data › <pacchetto> › files › log */
    private fun scegli(app: Context): File {
        val p = pubblica
        if (p != null && SFCompat.scritturaOk(app) && SFCompat.letturaOk(app))
            try { p.mkdirs(); if (p.isDirectory && scrivibile(p)) { dove = "Documenti › similFranz › log"; return p } } catch (e: Exception) {}
        dove = "Android › data › " + app.packageName + " › files › log"
        return try { app.getExternalFilesDir("log") } catch (e: Exception) { null } ?: File(app.filesDir, "log")
    }
    /** fino ad Android 10 come prima (canWrite); da Android 11 si prova davvero a creare un file */
    private fun scrivibile(d: File): Boolean {
        if (!SFCompat.memoriaLibera()) return d.canWrite()
        return try { val f = File(d, ".prova-scrittura"); f.writeText("ok"); f.delete(); true } catch (e: Exception) { false }
    }
    /** permesso dato dopo l'avvio (scripts/chiave-aggiornamenti.sh, aggiornamento): si passa a Documenti senza riavviare */
    private fun riprova() {
        val a = app ?: return
        if (SFRegistro.dir == pubblica) return
        val d = scegli(a)
        if (d == pubblica) { SFRegistro.dir = d; SFRegistro.scrivi(SFRegistro.AVVIO, "registro spostato in " + dove + " (permesso concesso)") }
    }

    fun avvia(ctx: Context, quale: String, versione: String, dettagli: String) {
        if (avviato) return; avviato = true
        val app = ctx.applicationContext
        pubblica = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "similFranz/log/$quale")
        val dir = scegli(app)
        SFRegistro.nuovoFile = { f -> try { MediaScannerConnection.scanFile(app, arrayOf(f.path), null, null) } catch (e: Exception) {} }
        SFRegistro.dir = dir
        SFRegistro.scrivi(SFRegistro.AVVIO, "similFranz " + quale + " " + versione + " · " + dettagli + " · Android " + Build.VERSION.RELEASE +
            " · " + Build.MANUFACTURER + " " + Build.MODEL + (if (dir == pubblica) "" else " · registro in " + dove + " (manca il permesso di scrivere in Documenti)"))
        this.app = app
        // batteria ogni 10 minuti (livello e carica): una riga, niente di più
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        fun batteria() {
            try {
                val i = app.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
                if (i != null) {
                    val l = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1); val s = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
                    val st = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, 0)
                    val car = st == android.os.BatteryManager.BATTERY_STATUS_CHARGING || st == android.os.BatteryManager.BATTERY_STATUS_FULL
                    val temp = i.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0
                    SFRegistro.scrivi(SFRegistro.BATTERIA, String.format(java.util.Locale.US, "%d %%%s · %.1f °C", if (s > 0) l * 100 / s else l, if (car) " in carica" else "", temp))
                }
            } catch (e: Exception) {}
            riprova()
            h.postDelayed({ batteria() }, 10 * 60_000L)
        }
        h.postDelayed({ batteria() }, 5_000L)
        // ciclo di vita delle attività (onResume/onPause): anche le schermate di altre attività dell'app
        (app as? android.app.Application)?.registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            private fun n(a: android.app.Activity) = a.javaClass.simpleName
            override fun onActivityResumed(a: android.app.Activity) { riprova(); SFRegistro.scrivi(SFRegistro.SCHERMATA, "app a schermo (onResume " + n(a) + ")") }
            override fun onActivityPaused(a: android.app.Activity) { SFRegistro.scrivi(SFRegistro.SCHERMATA, "app non più a schermo (onPause " + n(a) + ")") }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) { SFRegistro.scrivi(SFRegistro.SCHERMATA, "onCreate " + n(a) + (if (b != null) " (ricreata)" else "")) }
            override fun onActivityDestroyed(a: android.app.Activity) { SFRegistro.scrivi(SFRegistro.SCHERMATA, "onDestroy " + n(a)) }
            override fun onActivityStarted(a: android.app.Activity) {}
            override fun onActivityStopped(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
        })
        // schermo acceso/spento
        try {
            SFCompat.registra(app, object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context, i: android.content.Intent) { SFRegistro.scrivi(SFRegistro.STATO, if (i.action == android.content.Intent.ACTION_SCREEN_ON) "schermo acceso" else "schermo spento") }
            }, android.content.IntentFilter().apply { addAction(android.content.Intent.ACTION_SCREEN_ON); addAction(android.content.Intent.ACTION_SCREEN_OFF) })
        } catch (e: Exception) {}
        val sistema = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { SFRegistro.crash(t.name, e, "$quale $versione") } catch (x: Throwable) {}
            if (sistema != null) sistema.uncaughtException(t, e) else { android.os.Process.killProcess(android.os.Process.myPid()); System.exit(10) }
        }
    }
}

/** ANDROID (registro tecnico 13/12): tocchi e schermate per il registro tecnico. Un tocco = una riga:
 *  «TOCCO <id> '<titolo>' in <schermata>». Il titolo si scrive solo se il controllo NON sta dentro una vista con testi
 *  scritti da chi usa l'app (UIView.sfTestoLibero) e comunque con il testo fra «» o "" sostituito da «…». Le righe di un
 *  elenco (UITableViewCell) si scrivono come «riga N», mai con il loro testo. */
object UkTraccia {
    private val citazione = Regex("«[^»]*»|\"[^\"]*\"|“[^”]*”")
    fun testo(t: String?): String? {
        val s = t?.replace('\n', ' ')?.trim() ?: return null
        if (s.isEmpty()) return null
        val c = citazione.replace(s, "«…»")
        return if (c.length > 40) c.substring(0, 40) + "…" else c
    }
    private fun nomeClasse(v: Any): String = v.javaClass.name.substringAfterLast('.').substringBefore('$').ifEmpty { "?" }
    /** dove sta il controllo: primo identificativo di un contenitore e prima classe dell'app (non dello strato uk) */
    private fun schermata(v: UIView): String {
        var p: android.view.ViewParent? = v.parent; var id: String? = null; var cls: String? = null
        while (p != null) {
            if (p is UIView) {
                if (id == null) p.accessibilityIdentifier?.let { if (it.isNotEmpty()) id = it }
                if (cls == null && !p.javaClass.name.startsWith("it.simulafranz.uk.")) cls = nomeClasse(p)
            }
            if (id != null && cls != null) break
            p = p.parent
        }
        return listOfNotNull(cls, id).joinToString(" / ").ifEmpty { "?" }
    }
    private fun privato(v: UIView): Boolean {
        var p: android.view.ViewParent? = v
        while (p != null) { if (p is UIView && p.sfTestoLibero) return true; p = p.parent }
        return false
    }
    fun tocco(c: UIControl) {
        try {
            if (SFRegistro.dir == null) return
            val parti = ArrayList<String>()
            c.accessibilityIdentifier?.let { if (it.isNotEmpty()) parti.add(it) }
            if (c is UITableViewCell) parti.add("riga " + c.row)
            else if (!privato(c)) testo((c as? UIButton)?.currentTitle)?.let { parti.add("'$it'") }
            if (parti.isEmpty()) parti.add(nomeClasse(c))
            SFRegistro.scrivi(SFRegistro.TOCCO, parti.joinToString(" ") + " in " + schermata(c))
        } catch (e: Throwable) {}
    }
    /** pannello, menu o avviso aperto */
    fun schermata(cosa: String, titolo: String?) {
        if (SFRegistro.dir == null) return
        SFRegistro.scrivi(SFRegistro.SCHERMATA, cosa + (testo(titolo)?.let { " '$it'" } ?: ""))
    }
}
