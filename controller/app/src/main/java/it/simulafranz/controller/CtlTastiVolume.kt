// Portato da src/CtlVolumeKeys.h/.m (controller iPad, 05/12/2026) — ANDROID 13/12/2026.
// similFranz Controller — tasti fisici del volume: «Di quale dispositivo vuoi variare il volume?».
// Collegato a un monitor (stage Ready), la PRIMA pressione di + o − non cambia il volume del controller e non mostra il
// riquadro di sistema: si apre il pannello a tema (CtlSheet) con «Questo controller» / «Monitor (<nome>)» / Annulla; il verso
// del tasto si applica subito al dispositivo scelto. La scelta vale per kFinestraS = 6 s dall'ultima pressione: le pressioni
// seguenti agiscono sullo stesso dispositivo senza chiedere, con un piccolo indicatore (nome + barra + %). Dopo 6 s si richiede.
// Se a pannello aperto si continua a premere senza scegliere, vale «Questo controller» (dalla 2ª pressione in poi).
//  - controller: AudioManager.adjustStreamVolume(STREAM_MUSIC, ±1, 0): un passo di Android (1/15 ≈ 7 % sul Tab Active 2),
//    senza il riquadro di sistema (flag 0): al suo posto il nostro indicatore con la %;
//  - monitor: comando set_tablet_volume (volume di sistema del tablet monitor, come la riga «Volume del tablet monitor»
//    del pannello Volume), passi di 7 %.
// ANDROID, differenze dall'iPad:
//  - i tasti si intercettano in MainActivity.dispatchKeyEvent (KEYCODE_VOLUME_UP/DOWN): quando li gestiamo noi si consumano
//    sia ACTION_DOWN sia ACTION_UP; nessun trucco su MPVolumeView né tetto a 94 % (Android non ha il limite del 0/100 %);
//  - tenendo premuto, le ripetizioni (repeatCount > 0) sono altri passi; MA le ripetizioni della stessa pressione che ha aperto
//    il pannello non lo chiudono (altrimenti tenere premuto mezzo secondo sceglierebbe da solo «Questo controller»): per la
//    regola «si continua a premere» serve una pressione nuova;
//  - nessun cambio di tema sul controller Android: l'indicatore non va ricostruito.
// In sola osservazione la voce Monitor è bloccata con il motivo; un comando rifiutato dal monitor compare nell'indicatore in
// ambra (mai come riuscito). Scollegati: i tasti non si intercettano (riquadro di sistema normale, come sempre).
// Verifiche da Mac (solo build di prova): simulafranz-controller://volkey?dir=up|down · volkey?choose=controller|monitor
package it.simulafranz.controller

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import it.simulafranz.core.SFLog
import it.simulafranz.uk.*
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val kFinestraS = 6.0       // la scelta vale 6 s dall'ultima pressione
private const val kMonStep = 7           // passo del monitor, in punti percentuali (come la riga del pannello Volume)
private const val VKNone = 0
private const val VKController = 1
private const val VKMonitor = 2

object CtlTastiVolume {
    private var m: CtlModel? = null
    private var am: AudioManager? = null
    private var target = VKNone
    private var lastPress = 0.0
    private var ask: CtlSheet? = null
    private var askHeld = false                    // il tasto che ha aperto il pannello è ancora giù (ripetizioni da ignorare)
    private val consumed = HashSet<Int>()          // tasti di cui abbiamo preso ACTION_DOWN: si prende anche ACTION_UP
    private var monPct = -1; private var monPctAt = 0.0   // volume del monitor mandato da qui (lo stato arriva con un po' di ritardo)
    private var hud: UIView? = null; private var hudName: UILabel? = null; private var hudPct: UILabel? = null
    private var hudMsg: UILabel? = null; private var hudTrack: UIView? = null; private var hudFill: UIView? = null; private var hudGen = 0

    fun install(model: CtlModel, ctx: Context) {
        m = model
        am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    private val enabled: Boolean get() = m?.stage == CtlStageReady

    /** da MainActivity.dispatchKeyEvent: true = evento gestito qui (non va al sistema) */
    fun handleKey(e: KeyEvent): Boolean {
        val code = e.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (e.action == KeyEvent.ACTION_UP) {
            if (ask != null) askHeld = false
            return consumed.remove(code)
        }
        if (e.action != KeyEvent.ACTION_DOWN) return consumed.contains(code)
        if (!enabled) { if (ask != null || target != VKNone) reset(); consumed.remove(code); return false }
        consumed.add(code)
        val dir = if (code == KeyEvent.KEYCODE_VOLUME_UP) 1 else -1
        if (e.repeatCount > 0 && askHeld && ask?.isOpen == true) return true      // stessa pressione che ha aperto il pannello
        press(dir)
        return true
    }

    private fun reset() { ask?.dismiss(); ask = null; askHeld = false; target = VKNone; SFLog.log("volkey: spento (non collegato)") }

    fun debug(q: Map<String, String>) {
        val c = q["choose"]
        if (c != null) {
            val s = ask
            if (s == null || CtlSheet.current !== s) { SFLog.log("volkey: nessun pannello aperto"); return }
            val b = find(s.root, "volkeys.$c")
            if (b is UIControl) b.sendActionsForControlEvents(UIControlEventTouchUpInside) else SFLog.log("volkey: voce volkeys.$c non trovata")
            return
        }
        if (!enabled) { SFLog.log("volkey: non collegato, nessun pannello"); return }
        press(if (q["dir"] == "down") -1 else 1)
    }
    private fun find(v: UIView, id: String): UIView? {
        if (v.accessibilityIdentifier == id) return v
        for (s in v.subviews) find(s, id)?.let { return it }
        return null
    }

    private fun press(dir: Int) {
        val now = CACurrentMediaTime()
        // pannello aperto e si continua a premere senza scegliere: vale «Questo controller» (questo passo e i seguenti)
        val a = ask
        if (a != null && CtlSheet.current === a) {
            a.dismiss(); ask = null; askHeld = false; target = VKController; lastPress = now
            stepController(dir); return
        }
        ask = null; askHeld = false
        val inWindow = target != VKNone && now - lastPress <= kFinestraS
        if (!inWindow) {
            target = VKNone
            if (CtlSheet.current != null) { stepController(dir); return }    // un altro pannello aperto: non lo si chiude
            askWithDir(dir); return
        }
        lastPress = now
        if (target == VKController) stepController(dir) else stepMonitor(dir)
    }

    // MARK: controller

    private fun controllerPct(): Int {
        val a = am ?: return -1
        val mx = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC); if (mx <= 0) return -1
        return (a.getStreamVolume(AudioManager.STREAM_MUSIC) * 100.0 / mx).roundToInt()
    }
    private fun stepController(dir: Int) {
        try { am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (dir > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0) }
        catch (e: Exception) { SFLog.log("volkey: volume del controller non cambiato: $e") }      // «Non disturbare» può rifiutare
        showHud("Questo controller", controllerPct(), null)
    }

    // MARK: monitor

    /** sola osservazione (comanda un altro): chi comanda, altrimenti null */
    private fun obsWho(): String? {
        val mm = m ?: return null
        if (mm.observing?.invoke() != true) return null
        val c = mm.controller
        val n = if (c?.get("active") == true && c["mine"] != true) (c["name"] as? String) else null
        return if (!n.isNullOrEmpty()) "«$n»" else "un altro dispositivo"
    }
    private fun obsText(who: String) = "Comanda $who: tocca «Prendi il comando»"
    // ANDROID: il nome di serie è già «Monitor B87A»: niente «Monitor (Monitor B87A)»
    private fun monitorTitle(): String { val n = m?.monitorName; return if (n.isNullOrEmpty()) "Monitor" else if (n.startsWith("Monitor")) n else "Monitor ($n)" }

    private fun monitorPct(): Int {
        if (monPct >= 0 && CACurrentMediaTime() - monPctAt < kFinestraS + 4) return monPct
        (m?.state?.get("tablet_volume_percent") as? Number)?.toInt()?.let { if (it >= 0) return min(100, it) }
        return (m?.monitorTablet?.get("volume") as? Number)?.toInt()?.let { max(0, min(100, it)) } ?: -1
    }

    private fun askWithDir(dir: Int) {
        val cp = controllerPct(); val mp = monitorPct()
        val s = CtlSheet.actions("Di quale dispositivo vuoi variare il volume?", "Continua a premere per regolare questo controller.")
        s.columns = 2; s.cancelTitle = "Annulla"; s.idPrefix = "volkeys"
        val c = CtlSheetItem("Questo controller", sub = if (cp >= 0) "Volume di questo tablet: $cp%" else "Volume di questo tablet",
            icon = "speaker.1", id = "volkeys.controller", handler = { choose(VKController, dir) })
        val who = obsWho()
        val mo = if (who == null)
            CtlSheetItem(monitorTitle(), sub = if (mp >= 0) "Volume del tablet monitor: $mp%" else "Volume del tablet monitor",
                icon = "monitor", id = "volkeys.monitor", handler = { choose(VKMonitor, dir) })
        else      // sola osservazione: la voce Monitor resta visibile ma bloccata, con il motivo
            CtlSheetItem(monitorTitle(), sub = "Non disponibile: comanda $who", icon = "monitor", id = "volkeys.monitor",
                keepOpen = true, locked = true, handler = { s.note(obsText(who), CTL_AMBER, 4.0) })
        s.addItem(c); s.addItem(mo)
        s.present()
        ask = s; askHeld = true
    }

    private fun choose(t: Int, dir: Int) {
        ask = null; askHeld = false; target = t; lastPress = CACurrentMediaTime()
        if (!enabled) return
        if (t == VKController) stepController(dir) else stepMonitor(dir)
    }

    private fun stepMonitor(dir: Int) {
        val mm = m ?: return
        var cur = monitorPct(); if (cur < 0) cur = 50
        val n = max(0, min(100, cur + (if (dir > 0) kMonStep else -kMonStep)))
        val who = obsWho()
        if (who != null) { showHud(monitorTitle(), -1, "Volume del monitor non cambiato. " + obsText(who)); return }
        SFLog.log("volkey: monitor $cur -> $n %")
        val prev = monPct; val prevAt = monPctAt
        monPct = n; monPctAt = CACurrentMediaTime()
        showHud(monitorTitle(), n, null)
        if (n == cur) return
        mm.command("set_tablet_volume", n) { ok, e ->
            if (ok) return@command
            if (e == null) { obsWho()?.let { w -> showHud(monitorTitle(), -1, "Volume del monitor non cambiato. " + obsText(w)) }; return@command }   // sostituito da uno più nuovo
            if (monPct == n) { monPct = prev; monPctAt = prevAt }
            SFLog.log("volkey: set_tablet_volume $n non eseguito: $e")
            showHud(monitorTitle(), -1, "Volume del monitor non cambiato: $e")
        }
    }

    // MARK: indicatore

    // indicatore a tema: carta in alto al centro, nome + barra + %; sparisce da solo dopo 1,6 s.
    // error: al posto della barra il motivo in ambra (comando non eseguito), resta 4 s
    /** ANDROID (tema chiaro 14/12): al cambio di tema la finestrella si rifà con i colori nuovi */
    fun themeChanged() { hud?.removeFromSuperview(); hud = null }
    private fun showHud(name: String, pct: Int, error: String?) {
        if (!Uk.onMain()) { Uk.async { showHud(name, pct, error) }; return }
        val host = UIViewController.host ?: return
        val W = 340.0; val H = 74.0
        var h = hud
        if (h == null) {
            h = CtlCard(CGRectMake(0, 0, W, H)); h.userInteractionEnabled = false; h.accessibilityIdentifier = "volkeys.hud"
            // ANDROID (tema chiaro 14/12): nel chiaro popup bianco senza filo, ombra morbida nella tinta dei neutri
            h.layer.borderWidth = CTL_T(1.0, 0.0); h.layer.borderColor = CTL_HAIR(0.12).CGColor
            h.layer.shadowColor = CTL_T(UIColor.blackColor, CTL_CARD_SHADOW); h.layer.shadowOpacity = CTL_T(0.5, 0.18); h.layer.shadowRadius = 12.0; h.layer.shadowOffset = CGSizeMake(0, 4)
            val nl = CtlLabel(CGRectMake(16, 10, W - 100, 24), "", 16.0, true, CTL_INK); nl.adjustsFontSizeToFitWidth = true; nl.minimumScaleFactor = 0.75; h.addSubview(nl)
            val pl = CtlLabel(CGRectMake(W - 84, 10, 68, 24), "", 16.0, true, CTL_INK); pl.font = CtlDigits(18.0, true); pl.textAlignment = NSTextAlignmentRight; h.addSubview(pl)
            val tr = UIView(CGRectMake(16, 46, W - 32, 10)); tr.backgroundColor = CTL_TRACK; tr.layer.cornerRadius = 5.0; tr.clipsToBounds = true; h.addSubview(tr)
            val fl = UIView(CGRectMake(0, 0, 0, 10)); fl.backgroundColor = CTL_TINT; tr.addSubview(fl)
            val ml = CtlLabel(CGRectMake(16, 34, W - 32, 36), "", 13.0, true, CTL_AMBER); ml.numberOfLines = 2; ml.adjustsFontSizeToFitWidth = true; ml.minimumScaleFactor = 0.8; h.addSubview(ml)
            hud = h; hudName = nl; hudPct = pl; hudTrack = tr; hudFill = fl; hudMsg = ml
        }
        h.frame = CGRectMake(floor((UIViewController.designWidth - W) / 2), 64.0, W, H)
        if (h.superview !== host) { h.removeFromSuperview(); host.addSubview(h) }
        host.bringSubviewToFront(h)
        hudName?.text = name
        hudPct?.text = if (error != null) "✕" else if (pct < 0) "" else if (pct == 0) "Muto" else "$pct%"
        hudPct?.textColor = if (error != null) CTL_AMBER else if (pct == 0) CTL_RED else CTL_INK
        hudTrack?.hidden = error != null; hudMsg?.hidden = error == null; hudMsg?.text = error
        hudFill?.frame = CGRectMake(0, 0, (W - 32) * max(0, min(100, pct)) / 100.0, 10.0)
        h.alpha = 1f
        val g = ++hudGen
        Uk.after(if (error != null) 4.0 else 1.6) {
            if (hudGen != g) return@after
            val v = hud ?: return@after
            UIView.animateWithDuration(0.25, { v.alpha = 0f }) { _ -> if (hudGen == g) v.removeFromSuperview() }
        }
    }
}
