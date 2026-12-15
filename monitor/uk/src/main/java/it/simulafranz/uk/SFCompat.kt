// ANDROID (target 34, 14/12): nessun file corrispondente sull'iPad. STESSO FILE per monitor e controller (modulo uk).
// Le app sono passate da targetSdk 28 a 34 (Play Protect bloccava l'installazione sugli Android recenti: «sviluppata per una
// versione precedente di Android»). Qui stanno le piccole differenze fra Android 9 (Tab Active 2) e gli Android recenti
// (10–14). REGOLA: su Android 9 ogni funzione fa esattamente quello che l'app faceva prima; il ramo nuovo vale solo da
// Android 10 (29), 11 (30), 12 (31) o 13 (33) in su, come scritto accanto.
package it.simulafranz.uk

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController

object SFCompat {
    /** schermo intero senza barre; trascinando dal bordo riappaiono per un momento (come prima) */
    fun nascondiBarre(w: Window) {
        if (Build.VERSION.SDK_INT >= 30) {
            // Android 11+: systemUiVisibility è deprecato; stesso effetto con WindowInsetsController
            w.setDecorFitsSystemWindows(false)
            val c = w.insetsController ?: return
            c.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    /** Android 12+: la schermata iniziale di sistema (icona su fondo nero, tema SFTema in values-v31) se ne va subito:
     *  la schermata iniziale vera è quella dell'app, così non compaiono due schermate iniziali di fila */
    fun togliSplashDiSistema(a: Activity) {
        if (Build.VERSION.SDK_INT >= 31) try { a.splashScreen.setOnExitAnimationListener { it.remove() } } catch (e: Throwable) {}
    }

    /** registerReceiver: da Android 13 va detto se il ricevitore accetta avvisi da altre app. Qui solo avvisi di sistema
     *  (Wi-Fi, schermo) o dell'app stessa (esito dell'installazione): mai da altre app. */
    fun registra(ctx: Context, r: BroadcastReceiver, f: IntentFilter): Intent? =
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED) else ctx.registerReceiver(r, f)

    /** PendingIntent che Android completa con l'esito (PackageInstaller): da Android 12 va dichiarato modificabile */
    val modificabile: Int get() = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0

    // MARK: permessi

    /** permessi per Wi-Fi Direct (ricerca dei monitor, rete del monitor): posizione fino ad Android 12, da Android 13
     *  «Dispositivi Wi-Fi nelle vicinanze» (NEARBY_WIFI_DEVICES, dichiarato neverForLocation: niente posizione) */
    fun permessiWifiDirect(): Array<String> = when {
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        Build.VERSION.SDK_INT >= 31 -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        else -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    fun concesso(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    fun wifiDirectOk(ctx: Context): Boolean = permessiWifiDirect().all { concesso(ctx, it) }
    /** posizione precisa (elenco delle reti Wi-Fi: serve su tutte le versioni) */
    fun posizioneOk(ctx: Context): Boolean = concesso(ctx, Manifest.permission.ACCESS_FINE_LOCATION)

    /** Documenti (memoria condivisa): fino ad Android 10 serve il permesso di memoria; da Android 11 l'app scrive e legge
     *  i PROPRI file in Documenti senza permesso (i file di altre app o di un'installazione precedente non li vede) */
    fun memoriaLibera(): Boolean = Build.VERSION.SDK_INT >= 30
    fun scritturaOk(ctx: Context): Boolean = memoriaLibera() || concesso(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    fun letturaOk(ctx: Context): Boolean = memoriaLibera() || concesso(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)

    /** l'app può installare il proprio aggiornamento («Installa app sconosciute» concesso)? */
    fun installazioneOk(ctx: Context): Boolean = try { ctx.packageManager.canRequestPackageInstalls() } catch (e: Exception) { false }
    /** Impostazioni › Installa app sconosciute, sulla pagina di questa app */
    fun apriPermessoInstallazione(ctx: Context): Boolean = try {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: Exception) { false }

    /** Android 10+: un'app non accende più il Wi-Fi da sola (setWifiEnabled non fa nulla): si apre il pannello del Wi-Fi */
    val wifiDaApp: Boolean get() = Build.VERSION.SDK_INT < 29
    fun apriPannelloWifi(ctx: Context): Boolean = try {
        ctx.startActivity(Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: Exception) { false }
}
