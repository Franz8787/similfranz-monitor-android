// ANDROID (target 34, 14/12): nessun file corrispondente sull'iPad. Permessi del controller al primo avvio.
// Prima di ogni finestra di Android una spiegazione breve nel tema della regia (CtlSheet.confirm), poi la richiesta vera:
//  1. Wi-Fi Direct: posizione (Android 9–12) o «Dispositivi Wi-Fi nelle vicinanze» (Android 13+). Senza, i monitor non si
//     trovano: si chiede a ogni avvio finché manca (come prima, quando si chiedeva subito la posizione).
//  2. «Installa app sconosciute» (aggiornamento con un clic): una volta sola; si apre la pagina delle Impostazioni. Se non lo si
//     dà, Android lo chiede comunque al primo aggiornamento.
// Niente notifiche: l'app non ne usa (POST_NOTIFICATIONS non serve). La memoria (Storia Sim) si chiede quando si salva, come prima.
// Sui tablet preparati con gli script adb i permessi ci sono già: non compare niente.
package it.simulafranz.controller

import android.app.Activity
import it.simulafranz.core.SFLog
import it.simulafranz.uk.SFCompat
import it.simulafranz.uk.UIAlertAction
import it.simulafranz.uk.UIAlertActionStyleDefault
import it.simulafranz.uk.Uk

object CtlPermessi {
    private const val kPrefs = "sf_permessi"
    private const val kInstallaChiesto = "installa_chiesto"

    fun primoAvvio(a: Activity, requestCode: Int) {
        if (SFCompat.wifiDirectOk(a)) { dopoWifi(a); return }
        Uk.after(0.6) {
            val s = CtlSheet.confirm("Permesso per trovare i monitor",
                if (android.os.Build.VERSION.SDK_INT >= 33)
                    "Il controller trova il monitor e si collega a lui con Wi-Fi Direct. Android lo chiama «Dispositivi nelle vicinanze»: nella finestra che segue tocca «Consenti». La posizione non viene usata."
                else
                    "Il controller trova il monitor e si collega a lui con Wi-Fi Direct. Per farlo Android chiede il permesso di posizione: nella finestra che segue tocca «Consenti». La posizione non viene usata né salvata.")
            s.cancelTitle = "Più tardi"
            s.onCancel = { SFLog.log("permesso di posizione NEGATO: la ricerca dei monitor non funzionerà"); dopoWifi(a) }
            s.addAction(UIAlertAction.actionWithTitle("Continua", UIAlertActionStyleDefault) {
                try { a.requestPermissions(SFCompat.permessiWifiDirect(), requestCode) } catch (e: Exception) {}
            })
            s.present()
        }
    }

    /** dopo il permesso del Wi-Fi: una volta sola, il permesso di installare gli aggiornamenti */
    fun dopoWifi(a: Activity) {
        val p = a.getSharedPreferences(kPrefs, Activity.MODE_PRIVATE)
        if (p.getBoolean(kInstallaChiesto, false) || SFCompat.installazioneOk(a)) return
        p.edit().putBoolean(kInstallaChiesto, true).apply()
        Uk.after(0.8) {
            val s = CtlSheet.confirm("Aggiornamenti con un clic",
                "Per installare da solo le versioni nuove, il controller ha bisogno del permesso «Installa app sconosciute». Si apre la pagina delle Impostazioni: attiva l'interruttore e torna indietro.\n\nOgni aggiornamento chiede comunque conferma.")
            s.cancelTitle = "Più tardi"
            s.addAction(UIAlertAction.actionWithTitle("Apri le Impostazioni", UIAlertActionStyleDefault) {
                if (!SFCompat.apriPermessoInstallazione(a)) SFLog.log("aggiornamento: impostazioni di installazione non aperte")
            })
            s.present()
        }
    }
}
