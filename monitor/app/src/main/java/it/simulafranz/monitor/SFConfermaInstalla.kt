// ANDROID (aggiornamento di monitor e controller 13/12): nessun file corrispondente sull'iPad.
// Conferma automatica di «Installa» quando il CONTROLLER chiede al monitor di aggiornarsi (POST /api/v1/update/install):
// il monitor sta in sala, spesso nel guscio, e nessuno è lì a toccare la finestra di Android.
//
// Chi la fa: il servizio di accessibilità dei tasti (SFTastiService, processo ":tasti"), già attivo. Il servizio riceve SOLO
// gli eventi delle finestre dell'installatore di Android (packageNames in res/xml/tasti_service.xml): nessun'altra app.
// CONTROLLI, tutti insieme, prima di toccare:
//  1. ARMATA: il processo del monitor scrive <files>/conferma-installa.txt («pacchetto codice scadenza») SOLO subito prima
//     di passare ad Android un aggiornamento comandato dal controller, già scaricato e controllato (SHA-256, firma uguale,
//     versione più nuova: SFNetUpdate.verifyApk). Vale 3 minuti e una volta sola (il file si cancella al primo tocco).
//  2. PACCHETTO: l'armatura è per it.simulafranz.monitor, e il codice armato è più alto di quello installato.
//  3. FINESTRA: l'evento arriva dall'installatore di Android; il campo app_name della finestra è il nome di QUESTA app (etichetta esatta).
//  4. TASTO: un solo tasto con id …packageinstaller:id/ok_button, attivo e toccabile.
// Se un controllo non torna non si tocca niente: resta la finestra di Android e il controller dice «Sul monitor tocca «Installa»».
package it.simulafranz.monitor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.io.File

object SFConfermaInstalla {
    private const val FILE = "conferma-installa.txt"
    const val VALIDITA_MS = 3 * 60_000L
    val INSTALLATORI = setOf("com.android.packageinstaller", "com.google.android.packageinstaller")

    /** processo del monitor: arma la conferma per l'aggiornamento al codice `code` */
    fun arma(ctx: Context, code: Int) {
        try { File(ctx.filesDir, FILE).writeText(ctx.packageName + " " + code + " " + (System.currentTimeMillis() + VALIDITA_MS)) } catch (e: Exception) {}
    }
    fun disarma(ctx: Context) { try { File(ctx.filesDir, FILE).delete() } catch (e: Exception) {} }

    private fun log(m: String) = android.util.Log.i("SimulaFranz", "conferma installazione: $m")

    private var ultimoTentativo = 0L

    /** processo ":tasti": un evento dell'installatore */
    fun evento(s: AccessibilityService, e: AccessibilityEvent) {
        val pk = e.packageName?.toString() ?: return
        if (pk !in INSTALLATORI) return
        val f = File(s.filesDir, FILE)
        if (!f.isFile) return
        val parti = try { f.readText().trim().split(' ') } catch (x: Exception) { return }
        val code = parti.getOrNull(1)?.toIntOrNull() ?: 0; val fino = parti.getOrNull(2)?.toLongOrNull() ?: 0L
        if (parti.getOrNull(0) != s.packageName || parti.getOrNull(0) != "it.simulafranz.monitor") { f.delete(); log("armatura non valida"); return }
        if (System.currentTimeMillis() > fino) { f.delete(); log("scaduta"); return }
        @Suppress("DEPRECATION") val installato = try { s.packageManager.getPackageInfo(s.packageName, 0).versionCode } catch (x: Exception) { 0 }
        if (code <= installato) { f.delete(); log("versione già installata"); return }
        val now = android.os.SystemClock.uptimeMillis()
        if (now - ultimoTentativo < 250) return
        ultimoTentativo = now
        val root = s.rootInActiveWindow ?: return
        try {
            if (root.packageName?.toString() !in INSTALLATORI) return
            // sul Galaxy Tab Active 2 (Android 9) l'installatore è com.google.android.packageinstaller ma gli id delle viste
            // restano com.android.packageinstaller:id/… (verificato con uiautomator il 13/12): si cercano tutti e due
            fun ids(n: String) = (listOf("com.android.packageinstaller:id/$n", "$pk:id/$n").distinct()).flatMap { root.findAccessibilityNodeInfosByViewId(it) }
            val nome = s.packageManager.getApplicationLabel(s.applicationInfo).toString()
            if (ids("app_name").none { it.text?.toString()?.trim() == nome }) { log("finestra senza il nome dell'app: non tocco"); return }
            val ok = ids("ok_button")
            if (ok.size != 1) { log("tasto non trovato (" + ok.size + ")"); return }
            val b: AccessibilityNodeInfo = ok[0]
            if (!b.isEnabled || !b.isClickable || !b.isVisibleToUser) { log("tasto non ancora attivo"); retry(s); return }
            if (b.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { f.delete(); log("«" + (b.text ?: "Installa") + "» toccato per il codice $code") }
            else { log("tocco non riuscito"); retry(s) }
        } finally { try { root.recycle() } catch (x: Exception) {} }
    }

    // il tasto dell'installatore si attiva un attimo dopo la comparsa della finestra: si riprova qualche volta
    private var tentativi = 0
    private fun retry(s: AccessibilityService) {
        if (++tentativi > 20) { tentativi = 0; return }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            val r = s.rootInActiveWindow ?: return@postDelayed
            val pk = r.packageName?.toString(); r.recycle()
            if (pk in INSTALLATORI) {
                val ev = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED); ev.packageName = pk
                ultimoTentativo = 0; evento(s, ev)
            }
        }, 400)
    }
}
