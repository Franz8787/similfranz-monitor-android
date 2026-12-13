// Banco di PARITÀ iPad/Android (05/12): stessi comandi -> tracce per confronto con il cuore ObjC dell'iPad
// (iPadMini1_Monitor/.../tests/parita: scenari.json + parita.m + confronta.py). Solo sviluppo: SF_PARITA=<scenari.json>|<cartella>
package it.simulafranz.coretests

import it.simulafranz.core.*
import java.io.File
import java.util.Locale

private fun f3(x: Double) = String.format(Locale.US, "%.3f", x)

fun parita(arg: String) {
    val (jsonPath, outDir) = arg.split("|")
    File(outDir).mkdirs()
    @Suppress("UNCHECKED_CAST")
    val scen = Json.parseOrNull(File(jsonPath).readText()) as List<Map<String, Any?>>
    for (sc in scen) {
        val name = sc["name"] as String
        val dur = (sc["duration"] as Number).toDouble()
        gNow = 1000.0
        val s = NewStateRaw()
        val eng = WaveformEngine(12345)
        val out = StringBuilder()
        for (c in sc["pre"] as List<*>) { val e = @Suppress("UNCHECKED_CAST") s.applyCommand(c as Map<String, Any?>); if (e != null) out.append("ERR pre $e\n") }
        @Suppress("UNCHECKED_CAST") val cmds = (sc["cmds"] as List<Map<String, Any?>>)
        var ci = 0
        var lastRev = -1L
        val t0 = 1000.0
        var tS = t0                 // prossimo campione delle curve
        var nextN = t0
        var lastBeat = -1.0; var lastPerf = -1.0
        val frame = 1.0 / 30
        var t = t0
        s.tickAtTime(t)
        while (t <= t0 + dur + 1e-9) {
            gNow = t
            while (ci < cmds.size && (cmds[ci]["at"] as Number).toDouble() + t0 <= t + 1e-9) {
                val c = cmds[ci]
                if (c.containsKey("rwave")) s.defibRWaveAt(t + (c["rwave"] as Number).toDouble())
                else { val e = @Suppress("UNCHECKED_CAST") s.applyCommand(c["cmd"] as Map<String, Any?>); out.append("C ${f3(t - t0)} ${(c["cmd"] as Map<*, *>)["command"]} ${(c["cmd"] as Map<*, *>)["value"].let { if (it is String) it else if (it == null) "-" else "obj" }} -> ${e ?: "ok"}\n") }
                ci++
            }
            s.tickAtTime(t)
            val snap = s.snapshot()
            if (snap.revision.toLong() != lastRev) { lastRev = snap.revision.toLong(); eng.updateWithSnapshot(snap) }
            while (tS <= t + 1e-9) {
                val e = eng.ecgAt(tS, SLLeadII); val p = eng.plethAt(tS); val a = eng.artAt(tS); val k = eng.capnoAt(tS)
                if (Math.round((tS - t0) * 1000).toLong() % 20L == 0L) out.append("E ${f3(tS - t0)} ${f3(e)} ${f3(p)} ${String.format(Locale.US, "%.1f", a)} ${String.format(Locale.US, "%.1f", k)}\n")
                val b = eng.lastBeatAtOrBefore(tS); if (b > 0 && b != lastBeat) { lastBeat = b; out.append("B ${f3(b - t0)}\n") }
                val pb = eng.lastPerfusedBeatAtOrBefore(tS); if (pb > 0 && pb != lastPerf) { lastPerf = pb; out.append("P ${f3(pb - t0)}\n") }
                tS = t0 + Math.round((tS - t0) * 1000 + 4) / 1000.0
            }
            if (t >= nextN - 1e-9) {
                nextN += 0.5
                val d = s.stateDictionary()
                val o = d["rhythm_onset"]
                out.append("N ${f3(t - t0)} ${snap.rhythm} ${o["variant"] ?: "-"}/${o["phase"] ?: "-"} hr=${snap.heartRate} sys=${snap.systolic}/${snap.diastolic} " +
                           "mon=${snap.monHeartRate}/${snap.monPulseRate}/${snap.monSpo2}/${snap.monEtco2}/${snap.monRespRate}/${snap.monArtSystolic}/${snap.monArtDiastolic} " +
                           "pulse=${snap.pulsePresent} disp=${snap.monDisplayedHeartRate} rev=${snap.revision}\n")
            }
            t = t0 + Math.round((t - t0 + frame) * 1e6) / 1e6
        }
        val ev = s.stateDictionary()["defib"]["events"] as? List<*>
        ev?.forEach { out.append("L ${it["text"]}\n") }
        File(outDir, "$name.txt").writeText(out.toString())
    }
    println("parita: ${scen.size} scenari in $outDir")
}
