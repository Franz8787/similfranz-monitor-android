// ANDROID (aggiornamento con un clic 13/12): dopo un aggiornamento chiesto da «Aggiornamenti del controller» l'app si riapre da sola.
package it.simulafranz.controller

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class CtlRiavvio : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED && it.simulafranz.uk.SFUpdater.shouldRestartAfterReplace(context))
            try { context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}
    }
}
