// ANDROID (tasti 01/12): regola dei tempi dei tasti fisici del guscio (SFTastiSerie): ogni pressione conta per la serie
// solo se arriva entro 450 ms dalla precedente; la pressione rimasta sola diventa la funzione del monitor e chiude la serie.
package it.simulafranz.coretests

import it.simulafranz.core.SFTastiSerie

/** simula il servizio: pressioni agli istanti dati (ms), con l'attesa della singola che scade a t+451 (450 ms compresi) se nel frattempo non arriva altro */
private fun esito(tempi: List<Long>): List<String> {
    val s = SFTastiSerie(450); val out = ArrayList<String>()
    var attesa: Pair<Long, Long>? = null           // (scadenza, serie)
    for (t in tempi) {
        val a = attesa
        if (a != null && a.first <= t) { if (s.singola(a.second)) out.add("una"); attesa = null }
        when (s.premi(t)) { 1 -> attesa = Pair(t + 450 + 1, s.id); 2 -> out.add("avviso"); else -> out.add("tre") }
    }
    val a = attesa; if (a != null && s.singola(a.second)) out.add("una")
    return out
}

fun testTasti0112() {
    CHECK(esito(listOf(0)) == listOf("una"), "una pressione: funzione del monitor")
    CHECK(esito(listOf(0, 300, 600)) == listOf("avviso", "tre"), { "tre pressioni a 300 ms: avviso e Android (${esito(listOf(0, 300, 600))})" })
    CHECK(esito(listOf(0, 450, 900)) == listOf("avviso", "tre"), "450 ms esatti dalla precedente: contano ancora")
    CHECK(esito(listOf(0, 300, 800)) == listOf("avviso", "una"), { "terza a 500 ms dalla seconda: serie nuova, diventa CARICA (${esito(listOf(0, 300, 800))})" })
    CHECK(esito(listOf(0, 500, 1000)) == listOf("una", "una", "una"), "tre pressioni lente (500 ms): tre volte la funzione del monitor")
    // la vecchia regola (1,5 s dalla prima) le contava come tre: ora no
    CHECK(esito(listOf(0, 700, 1400)) == listOf("una", "una", "una"), "tre pressioni in 1,4 s ma lente: niente uscita")
    CHECK(esito(listOf(0, 200, 400, 600)) == listOf("avviso", "tre", "una"), { "quarta dopo l'uscita: serie nuova (${esito(listOf(0, 200, 400, 600))})" })
    CHECK(esito(listOf(0, 300, 1000, 1300, 1600)) == listOf("avviso", "avviso", "tre"), "due pressioni, pausa, tre pressioni: esce solo con le ultime tre")
    // Home e Indietro alternati (h b h b h, 250 ms fra un tasto e l'altro): nessuna uscita, ogni pressione è singola
    run {
        val home = SFTastiSerie(450); val ind = SFTastiSerie(450); val out = ArrayList<String>()
        var attH: Pair<Long, Long>? = null; var attB: Pair<Long, Long>? = null
        fun scade(t: Long) {
            attH?.let { if (it.first <= t) { if (home.singola(it.second)) out.add("CARICA"); attH = null } }
            attB?.let { if (it.first <= t) { if (ind.singola(it.second)) out.add("ACCENSIONE"); attB = null } }
        }
        fun premi(s: SFTastiSerie, altro: SFTastiSerie, t: Long, una: String): Long? {
            scade(t); altro.interrompi()
            val n = s.premi(t); if (s.orfana) out.add(una)
            when (n) { 1 -> return t + 451; 2 -> out.add("avviso"); else -> out.add("USCITA") }
            return null
        }
        var t = 0L
        for (k in 0 until 5) {
            if (k % 2 == 0) premi(home, ind, t, "CARICA")?.let { attH = Pair(it, home.id) }
            else premi(ind, home, t, "ACCENSIONE")?.let { attB = Pair(it, ind.id) }
            t += 250
        }
        scade(t + 1000)
        CHECK(!out.contains("USCITA") && !out.contains("avviso"), { "alternati: nessuna uscita né avviso ($out)" })
        CHECK(out.count { it == "CARICA" } == 3 && out.count { it == "ACCENSIONE" } == 2, { "alternati: 3 CARICA e 2 ACCENSIONE ($out)" })
        // due Home (avviso), poi Indietro: la serie di Home si chiude, la Home dopo è la prima di una serie nuova
        val s = SFTastiSerie(450); s.premi(0); CHECK(s.premi(200) == 2, "seconda"); s.interrompi()
        CHECK(s.premi(400) == 1 && !s.orfana, "dopo un altro tasto: serie nuova, niente uscita")
    }
    // la singola già eseguita chiude la serie: la pressione dopo ne apre una nuova anche se è «vicina» alla precedente
    run {
        val s = SFTastiSerie(450)
        CHECK(s.premi(1000) == 1, "prima"); val id = s.id
        CHECK(s.singola(id), "scaduta l'attesa: singola")
        CHECK(s.premi(1460) == 1, "dopo la singola: serie nuova")
        CHECK(!s.singola(id), "l'attesa della serie vecchia non vale per la nuova")
        CHECK(s.premi(1700) == 2, "seconda della serie nuova")
        CHECK(!s.singola(s.id), "con due pressioni nessuna singola")
        s.azzera(); CHECK(s.premi(1800) == 1, "dopo azzera: si riparte da capo")
    }
}
