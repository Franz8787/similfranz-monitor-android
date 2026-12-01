// ANDROID (notte 01/12): bug trovati percorrendo i flussi di simulazione sui due tablet.
package it.simulafranz.coretests

import it.simulafranz.core.SFSessionLog
import it.simulafranz.core.SimulationState

private fun Started(): SimulationState { val s = NewState(); Cmd(s, "start_scenario"); s.devicePowered = true; return s }

fun testNotte0112() {
    // riepilogo del debriefing: l'energia della scarica è quella EROGATA, anche se subito dopo l'energia selezionata cambia
    // (nel DAE il dispositivo passa da solo all'energia successiva: il riepilogo diceva «300 J» per una scarica da 200 J)
    run {
        val s = Started(); val lg = SFSessionLog(null, s); lg.observe()
        Cmd(s, "defib_mode", "manual", null); Sensor(s, "pads", true); RhythmNow(s, "vf", null); lg.observe()
        Cmd(s, "defib_energy", 200, null); Cmd(s, "defib_charge", null, null); Tick(s, 5)
        Cmd(s, "defib_shock", null, null); Cmd(s, "defib_energy", 300, null); lg.observe()
        @Suppress("UNCHECKED_CAST")
        val sh = lg.summary()["shocks"] as List<Map<String, Any?>>
        CHECK(sh.size == 1 && INT(sh[0]["energy_j"]) == 200, { "riepilogo: scarica da 200 J anche con 300 J selezionati dopo ($sh)" })
    }
}
