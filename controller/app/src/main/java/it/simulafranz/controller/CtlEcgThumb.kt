// ANDROID (figurine morfologia ECG 30/11) — file nuovo, solo Android.
// Miniature delle morfologie nel pannello «Morfologia ECG»: per ogni voce una traccia schematica nella derivazione dove
// l'alterazione si riconosce (una o due derivazioni affiancate, con la sigla), oppure una striscia di ritmo per i blocchi AV.
// Sono disegni didattici calcolati (somma di gaussiane + tratto ST), a 25 mm/s e 10 mm/mV in proporzione: servono a scegliere,
// non sono la traccia del monitor (quella la genera il motore del monitor).
package it.simulafranz.controller

import it.simulafranz.uk.*

/** un battito: gaussiane (ampiezza mV, centro ms dal picco R, sigma ms) + tratto ST (livello mV fra j e fine, con i due raccordi) */
private class EcgBeat(val g: DoubleArray, val st: Double = 0.0, val j: Double = 45.0, val end: Double = 200.0, val ej: Double = 8.0, val ee: Double = 30.0) {
    fun at(t: Double): Double {
        var v = 0.0; var i = 0
        while (i < g.size) { val d = (t - g[i + 1]) / g[i + 2]; if (d > -6 && d < 6) v += g[i] * Math.exp(-0.5 * d * d); i += 3 }
        if (st != 0.0) v += st * (1 / (1 + Math.exp(-(t - j) / ej)) - 1 / (1 + Math.exp(-(t - end) / ee)))
        return v
    }
}
/** complesso «standard»: P, q, R, s, T; w = larghezza del QRS (1 = 90 ms circa) */
private fun beat(p: Double = 0.12, pc: Double = -170.0, q: Double = -0.07, r: Double = 1.0, s: Double = -0.18, t: Double = 0.28, tc: Double = 250.0, ts: Double = 48.0,
                 w: Double = 1.0, st: Double = 0.0, j: Double = 45.0, end: Double = 200.0, ej: Double = 8.0, ee: Double = 30.0, extra: DoubleArray = DoubleArray(0)): EcgBeat =
    EcgBeat(doubleArrayOf(p, pc, 22.0, q, -24.0 * w, 7.0 * w, r, 0.0, 10.0 * w, s, 24.0 * w, 8.0 * w, t, tc, ts) + extra, st, j, end, ej, ee)

private val NORM = beat()
/** derivazioni affiancate: sigla + battito */
private fun leadsOf(key: String): List<Pair<String, EcgBeat>>? = when (key) {
    "st:none", "bbb:none" -> listOf("II" to NORM)
    // STEMI: sopraslivellamento convesso che si fonde con la T, onda q; speculare nelle derivazioni opposte
    "st:stemi_inferior" -> listOf("III" to beat(q = -0.2, r = 0.5, s = 0.0, t = 0.3, st = 0.62, end = 225.0), "aVL" to beat(r = 0.45, s = -0.1, t = -0.15, st = -0.32, ee = 22.0))
    "st:stemi_inferoposterior" -> listOf("III" to beat(q = -0.2, r = 0.5, s = 0.0, t = 0.3, st = 0.62, end = 225.0), "V2" to beat(q = 0.0, r = 0.8, s = -0.3, t = 0.3, st = -0.42, w = 1.15, ee = 22.0))
    "st:stemi_anterior" -> listOf("V3" to beat(q = -0.28, r = 0.25, s = 0.0, t = 0.4, st = 0.8, end = 230.0), "III" to beat(r = 0.45, t = -0.1, st = -0.25, ee = 22.0))
    "st:stemi_lateral" -> listOf("aVL" to beat(q = -0.15, r = 0.5, s = 0.0, t = 0.25, st = 0.5, end = 220.0), "III" to beat(r = 0.4, s = -0.3, t = -0.12, st = -0.32, ee = 22.0))
    "st:stemi_posterior" -> listOf("V2" to beat(q = 0.0, r = 0.85, s = -0.25, t = 0.32, st = -0.45, w = 1.2, ee = 22.0), "V8" to beat(q = -0.1, r = 0.3, s = 0.0, t = 0.12, st = 0.3, end = 215.0))
    "st:nstemi_depression" -> listOf("V5" to beat(r = 0.75, t = 0.05, st = -0.4, ee = 18.0), "V6" to beat(r = 0.65, t = -0.12, st = -0.32, ee = 18.0))
    "st:left_main" -> listOf("aVR" to beat(p = -0.08, q = 0.0, r = -0.55, s = 0.1, t = 0.12, st = 0.4, end = 215.0), "V5" to beat(r = 0.75, t = 0.05, st = -0.5, ee = 18.0))
    // Wellens: ST quasi isoelettrico, T profonda e simmetrica (o bifasica) in V2-V3
    "st:wellens" -> listOf("V2" to beat(q = 0.0, r = 0.5, s = -0.7, t = -0.12, tc = 270.0, ts = 34.0, extra = doubleArrayOf(0.12, 205.0, 28.0)), "V3" to beat(q = 0.0, r = 0.8, s = -0.4, t = -0.55, tc = 265.0, ts = 46.0))
    // de Winter: ST sottoslivellato in salita dal punto J dentro una T alta e simmetrica
    "st:de_winter" -> listOf("V3" to beat(q = 0.0, r = 0.6, s = -0.55, t = 0.95, tc = 235.0, ts = 46.0, extra = doubleArrayOf(-0.28, 70.0, 30.0)))
    // pericardite: ST sopraslivellato concavo («a sella») diffuso + PR sottoslivellato
    "st:pericarditis" -> listOf("II" to beat(r = 0.7, s = -0.05, t = 0.3, st = 0.36, ej = 22.0, end = 195.0, extra = doubleArrayOf(-0.12, -95.0, 30.0)), "V5" to beat(r = 0.75, s = -0.05, t = 0.32, st = 0.34, ej = 22.0, end = 195.0, extra = doubleArrayOf(-0.11, -95.0, 30.0)))
    // blocchi di branca: QRS >= 120 ms
    "bbb:rbbb" -> listOf("V1" to EcgBeat(doubleArrayOf(0.1, -170.0, 22.0, 0.28, -34.0, 10.0, -0.45, -6.0, 12.0, 0.85, 34.0, 20.0, -0.22, 260.0, 50.0)),
                         "V6" to EcgBeat(doubleArrayOf(0.12, -170.0, 22.0, -0.06, -30.0, 7.0, 0.9, -8.0, 11.0, -0.38, 40.0, 26.0, 0.25, 260.0, 48.0)))
    "bbb:lbbb" -> listOf("V1" to EcgBeat(doubleArrayOf(0.1, -175.0, 22.0, 0.06, -52.0, 8.0, -1.15, 0.0, 30.0, 0.35, 255.0, 55.0), 0.16, 70.0, 200.0, 14.0, 30.0),
                         "V6" to EcgBeat(doubleArrayOf(0.12, -175.0, 22.0, 0.75, -22.0, 22.0, 0.75, 28.0, 22.0, -0.3, 265.0, 55.0), -0.1, 80.0, 200.0, 14.0, 30.0))
    // emiblocco anteriore sinistro: asse a sinistra, qR in I-aVL e rS in II-III, QRS stretto
    "bbb:lafb" -> listOf("I" to beat(q = -0.12, r = 0.9, s = 0.0), "III" to beat(q = 0.0, r = 0.22, s = -0.95, t = 0.12, extra = doubleArrayOf(0.0, 0.0, 1.0)))
    "bbb:rbbb_lafb" -> listOf("V1" to EcgBeat(doubleArrayOf(0.1, -170.0, 22.0, 0.28, -34.0, 10.0, -0.45, -6.0, 12.0, 0.85, 34.0, 20.0, -0.22, 260.0, 50.0)),
                              "III" to EcgBeat(doubleArrayOf(0.1, -170.0, 22.0, 0.22, -30.0, 9.0, -0.95, 4.0, 14.0, -0.25, 44.0, 22.0, 0.12, 260.0, 48.0)))
    // altre alterazioni
    "extra:hyperkalemia" -> listOf("V3" to beat(p = 0.06, q = 0.0, r = 0.7, s = -0.45, t = 1.05, tc = 225.0, ts = 26.0, w = 1.15))
    "extra:hyperkalemia_severe" -> listOf("II" to EcgBeat(doubleArrayOf(0.75, 0.0, 34.0, -0.6, 95.0, 48.0, 0.7, 250.0, 62.0)))
    "extra:hypokalemia" -> listOf("V3" to beat(t = 0.08, st = -0.1, ee = 20.0, extra = doubleArrayOf(0.2, 420.0, 45.0)))
    "extra:long_qt" -> listOf("II" to beat(t = 0.3, tc = 400.0, ts = 70.0))
    "extra:lvh" -> listOf("V1" to beat(q = 0.0, r = 0.18, s = -1.7, t = 0.3, st = 0.12), "V5" to beat(r = 2.0, s = -0.1, t = -0.4, tc = 270.0, ts = 46.0, st = -0.22, ee = 34.0))
    // WPW: PR corto, onda delta (salita «impastata» del QRS), QRS largo
    "extra:wpw" -> listOf("II" to beat(pc = -115.0, q = 0.0, r = 1.0, s = -0.1, t = -0.12, w = 1.25, extra = doubleArrayOf(0.34, -42.0, 20.0)))
    // Brugada tipo 1: in V1-V2 ST «a tenda» >= 2 mm che scende in una T negativa
    "extra:brugada" -> listOf("V1" to EcgBeat(doubleArrayOf(0.08, -170.0, 22.0, 0.2, -30.0, 9.0, -0.4, -4.0, 11.0, 0.7, 36.0, 18.0, 0.32, 85.0, 34.0, -0.3, 215.0, 44.0)),
                              "V2" to EcgBeat(doubleArrayOf(0.1, -170.0, 22.0, 0.25, -30.0, 9.0, -0.6, -4.0, 11.0, 0.85, 36.0, 18.0, 0.4, 88.0, 36.0, -0.35, 220.0, 44.0)))
    // embolia polmonare: S in I, Q e T negativa in III
    "extra:pe" -> listOf("I" to beat(q = 0.0, r = 0.6, s = -0.5), "III" to beat(q = -0.28, r = 0.6, s = 0.0, t = -0.22))
    // ipotermia: onda J di Osborn alla fine del QRS, bradicardia, QT lungo
    "extra:hypothermia" -> listOf("V4" to beat(p = 0.07, s = -0.05, t = 0.22, tc = 380.0, ts = 65.0, extra = doubleArrayOf(0.36, 48.0, 15.0)))
    else -> null
}

private val PW = EcgBeat(doubleArrayOf(0.13, 0.0, 24.0))
private val QN = EcgBeat(doubleArrayOf(-0.07, -24.0, 7.0, 1.0, 0.0, 10.0, -0.18, 24.0, 8.0, 0.26, 250.0, 46.0))
private val QW = EcgBeat(doubleArrayOf(-0.25, -30.0, 12.0, 0.95, 4.0, 24.0, -0.45, 62.0, 26.0, -0.3, 290.0, 60.0))      // scappamento ventricolare: QRS largo
/** striscia di ritmo: istanti (ms) delle P e dei QRS, tipo di QRS, durata */
private class EcgStrip(val p: List<Double>, val r: List<Pair<Double, Double>>, val wide: Boolean, val dur: Double)
private fun stripOf(key: String): EcgStrip? {
    fun every(t0: Double, step: Double, dur: Double): List<Double> { val l = ArrayList<Double>(); var t = t0; while (t < dur) { l.add(t); t += step }; return l }
    val D = 3600.0
    return when (key) {
        "av_block:none" -> every(150.0, 800.0, D).let { ps -> EcgStrip(ps, ps.map { it + 165 to 1.0 }, false, D) }
        "av_block:first" -> every(120.0, 800.0, D).let { ps -> EcgStrip(ps, ps.map { it + 320 to 1.0 }, false, D) }
        // Wenckebach: PR che si allunga finché una P non passa
        "av_block:mobitz1" -> every(120.0, 720.0, D).let { ps -> EcgStrip(ps, ps.mapIndexedNotNull { i, t -> when (i % 4) { 0 -> t + 170 to 1.0; 1 -> t + 260 to 1.0; 2 -> t + 350 to 1.0; else -> null } }, false, D) }
        // Mobitz II: PR costante, una P bloccata all'improvviso
        "av_block:mobitz2" -> every(120.0, 720.0, D).let { ps -> EcgStrip(ps, ps.mapIndexedNotNull { i, t -> if (i == 2) null else t + 180 to 1.0 }, false, D) }
        "av_block:2to1" -> every(100.0, 600.0, D).let { ps -> EcgStrip(ps, ps.mapIndexedNotNull { i, t -> if (i % 2 == 0) t + 180 to 1.0 else null }, false, D) }
        "av_block:high_grade" -> every(100.0, 520.0, D).let { ps -> EcgStrip(ps, ps.mapIndexedNotNull { i, t -> if (i % 3 == 0) t + 180 to 1.0 else null }, false, D) }
        // BAV completo: P regolari e QRS lenti e larghi, indipendenti
        "av_block:third" -> EcgStrip(every(60.0, 640.0, D), every(520.0, 1650.0, D).map { it to 1.0 }, true, D)
        // bassi voltaggi con alternanza elettrica: complessi piccoli, uno alto e uno basso
        "extra:low_voltage" -> every(100.0, 560.0, D).let { ps -> EcgStrip(ps, ps.mapIndexed { i, t -> t + 160 to (if (i % 2 == 0) 0.42 else 0.24) }, false, D) }
        else -> null
    }
}

class CtlEcgThumbSpec(val image: UIImage, val labels: List<Pair<String, Double>>)      // sigle delle derivazioni e loro posizione (0..1)

/** miniatura w x h della voce (gruppo «st», «bbb», «av_block», «extra» + valore); null se non c'è un disegno */
fun CtlEcgThumb(group: String, value: String, w: Double, h: Double): CtlEcgThumbSpec? {
    val key = "$group:$value"
    val leads = leadsOf(key); val strip = if (leads == null) stripOf(key) else null
    if (leads == null && strip == null) return null
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(w, h), false, 0)
    val g = UIGraphicsGetCurrentContext()!!
    g.setFillColor(CTL_THUMB_BG); UIBezierPath.bezierPathWithRoundedRect(CGRectMake(0, 0, w, h), 6).fill()
    // ANDROID (tema chiaro 14/12): carta ECG rosata con il reticolo rosso dei 5 mm, appena accennato (come l'iPad)
    if (CtlLight) {
        val gp = UIBezierPath.bezierPath(); gp.lineWidth = 0.5
        var gx = 6.0; while (gx < w) { gp.moveToPoint(CGPointMake(gx, 1)); gp.addLineToPoint(CGPointMake(gx, h - 1)); gx += 6 }
        var gy = 6.0; while (gy < h) { gp.moveToPoint(CGPointMake(1, gy)); gp.addLineToPoint(CGPointMake(w - 1, gy)); gy += 6 }
        g.setStrokeColor(CTL_THUMB_GRID(0.05)); gp.stroke()
        g.setStrokeColor(CTL_HAIR(0.06)); val fr = UIBezierPath.bezierPathWithRoundedRect(CGRectMake(0.25, 0.25, w - 0.5, h - 0.5), 6); fr.lineWidth = 1.0; fr.stroke()
    }
    // linea di base tratteggiata molto tenue: serve a leggere sopra/sottoslivellamenti
    val labels = ArrayList<Pair<String, Double>>()
    fun trace(x0: Double, x1: Double, t0: Double, t1: Double, f: (Double) -> Double) {
        val n = Math.max(40, ((x1 - x0) * 2).toInt())
        val ys = DoubleArray(n + 1) { f(t0 + (t1 - t0) * it / n) }
        var lo = ys.min(); var hi = ys.max()
        if (hi - lo < 1.25) { val add = (1.25 - (hi - lo)); hi += add * 0.75; lo -= add * 0.25 }      // sotto 1,5 mV la scala non si allarga: i bassi voltaggi restano bassi
        val pad = 4.0; val sc = (h - 2 * pad) / (hi - lo)
        val yb = pad + hi * sc
        val bl = UIBezierPath.bezierPath(); bl.lineWidth = 1.0
        g.setStrokeColor(CTL_THUMB_GRID(0.16))
        var x = x0 + 2; while (x < x1 - 2) { bl.moveToPoint(CGPointMake(x, yb)); bl.addLineToPoint(CGPointMake(Math.min(x + 3, x1 - 2), yb)); x += 7 }
        bl.stroke()
        val p = UIBezierPath.bezierPath(); p.lineWidth = 1.7; p.lineCapStyle = kCGLineCapRound; p.lineJoinStyle = kCGLineJoinRound
        for (i in 0..n) { val pt = CGPointMake(x0 + (x1 - x0) * i / n, yb - ys[i] * sc); if (i == 0) p.moveToPoint(pt) else p.addLineToPoint(pt) }
        g.setStrokeColor(CTL_THUMB_INK); p.stroke()
    }
    if (leads != null) {
        val cw = w / leads.size
        for ((i, l) in leads.withIndex()) {
            trace(i * cw + 3, (i + 1) * cw - 3, -330.0, 560.0) { l.second.at(it) }
            labels.add(l.first to (i * cw + 5) / w)
            if (i > 0) { g.setStrokeColor(CTL_THUMB_GRID(0.10)); val s = UIBezierPath.bezierPath(); s.lineWidth = 1.0; s.moveToPoint(CGPointMake(i * cw, 4)); s.addLineToPoint(CGPointMake(i * cw, h - 4)); s.stroke() }
        }
    } else if (strip != null) {
        val q = if (strip.wide) QW else QN
        trace(3.0, w - 3, 0.0, strip.dur) { t ->
            var v = 0.0
            for (tp in strip.p) if (Math.abs(t - tp) < 150) v += PW.at(t - tp)
            for ((tr, amp) in strip.r) if (t - tr > -120 && t - tr < 520) v += amp * q.at(t - tr)
            v
        }
    }
    val img = UIGraphicsGetImageFromCurrentImageContext()!!; UIGraphicsEndImageContext()
    return CtlEcgThumbSpec(img, labels)
}
