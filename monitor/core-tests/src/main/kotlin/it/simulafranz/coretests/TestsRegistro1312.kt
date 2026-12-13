// ANDROID (registro tecnico 13/12): SFRegistro (registro tecnico locale di monitor e controller): file al giorno,
// rotazione 30 giorni / 20 MB, nessun PIN, nome o testo libero nelle righe, comandi dell'API registrati con l'esito.
package it.simulafranz.coretests

import it.simulafranz.core.*
import java.io.File

fun testRegistro1312() {
    val d = File(System.getProperty("java.io.tmpdir"), "sf-registro-" + System.nanoTime()); d.mkdirs()
    val oldNow = SFRegistro.now; val oldDir = SFRegistro.dir
    try {
        val giorno = 86_400_000L; val t0 = 1_765_000_000_000L
        // file vecchi: uno di 40 giorni fa (si toglie), uno di 10 giorni fa (resta)
        val vecchio = File(d, "2020-01-01.log").apply { writeText("x\n"); setLastModified(t0 - 40 * giorno) }
        val recente = File(d, "2020-01-02.log").apply { writeText("x\n"); setLastModified(t0 - 10 * giorno) }
        SFRegistro.now = { t0 }
        SFRegistro.dir = d
        SFRegistro.nascondi("pin", "482913", "‹PIN›")
        SFRegistro.nascondi("monitor", "Monitor di Mario", "‹nome del monitor›")
        SFRegistro.scrivi(SFRegistro.AVVIO, "prova con PIN 482913 e Monitor di Mario\nseconda riga")
        SFRegistro.scrivi(SFRegistro.COMANDO, "set_heart_rate " + SFRegistro.sintesi(mapOf("value" to 120, "pin" to "482913", "text" to "Paziente Rossi, 54 anni", "rhythm" to "vf", "ok" to true)))
        SFRegistro.scrivi(SFRegistro.TOCCO, "uguale"); SFRegistro.scrivi(SFRegistro.TOCCO, "uguale")
        SFRegistro.scrivi(SFRegistro.RETE, "ripetuta"); SFRegistro.scrivi(SFRegistro.RETE, "ripetuta")
        SFRegistro.flush()
        val oggi = d.listFiles()!!.first { it.name.endsWith(".log") && it.name != "2020-01-02.log" }
        val t = oggi.readText()
        CHECK(!vecchio.exists(), "file di 40 giorni fa tolto")
        CHECK(recente.exists(), "file di 10 giorni fa conservato")
        CHECK(File(d, "LEGGIMI.txt").readText().contains("non contiene dati dei partecipanti"), "LEGGIMI.txt scritto")
        CHECK(!t.contains("482913") && t.contains("‹PIN›"), { "PIN mai scritto: $t" })
        CHECK(!t.contains("Mario") && !t.contains("Rossi"), { "nomi e testi liberi mai scritti: $t" })
        CHECK(t.contains("value=120") && t.contains("rhythm=vf") && t.contains("«testo, 23 caratteri»") && t.contains("ok=sì"), { "sintesi dei parametri: $t" })
        CHECK(t.lines().count { it.contains("AVVIO") } == 1 && !t.contains("\nseconda riga"), "una riga per evento")
        CHECK(t.lines().count { it.endsWith("TOCCO uguale") } == 2, "i tocchi si scrivono tutti")
        CHECK(t.lines().count { it.endsWith("RETE ripetuta") } == 1, "riga RETE ripetuta entro 60 s: una sola")
        // tetto dei 20 MB: i più vecchi si tolgono
        val grandi = (1..3).map { i -> File(d, "2020-02-0$i.log").apply { writeBytes(ByteArray(8 * 1024 * 1024)); setLastModified(t0 - (5 - i) * giorno) } }
        SFRegistro.ruota(d, t0 + giorno)
        CHECK(!grandi[0].exists() && grandi[2].exists(), "oltre 20 MB si tolgono i file più vecchi")
        // API: comando ricevuto e comando rifiutato
        val st = SimulationState("monitor-test")
        val api = APIController(st, { "1234" }, null)
        val ok = api.handle(Req("POST", "/api/v1/command", mapOf("x-simulafranz-token" to "1234", "content-type" to "application/json"), "{\"command\":\"set_heart_rate\",\"value\":95}"))
        val no = api.handle(Req("POST", "/api/v1/command", mapOf("x-simulafranz-token" to "0000", "content-type" to "application/json"), "{\"command\":\"set_heart_rate\",\"value\":96}"))
        SFRegistro.flush()
        val t2 = d.listFiles()!!.filter { it.name.endsWith(".log") }.joinToString("\n") { it.readText() }
        CHECK(ok.status == 200 && t2.contains("COMANDO POST /api/v1/command set_heart_rate value=95") && t2.contains("-> ok"), { "comando registrato: $t2" })
        CHECK(no.status == 401 && t2.contains("rifiutato POST /api/v1/command set_heart_rate value=96") && t2.contains("RIFIUTATO 401"), { "rifiuto registrato: $t2" })
        CHECK(!t2.contains("1234") && !t2.contains("0000"), "il token non compare")
    } finally {
        SFRegistro.dir = oldDir; SFRegistro.now = oldNow
        SFRegistro.nascondi("pin", null, ""); SFRegistro.nascondi("monitor", null, "")
        d.deleteRecursively()
    }
}

private fun Req(m: String, p: String, h: Map<String, String>, body: String): SLHTTPRequest {
    val r = SLHTTPRequest(); r.method = m; r.path = p; r.headers = h; r.body = body.toByteArray(); r.remoteAddress = "10.0.0.50"; return r
}
