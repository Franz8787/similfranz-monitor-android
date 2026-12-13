// ANDROID (registro tecnico 13/12): nessun file corrispondente sull'iPad. STESSO FILE per monitor e controller (modulo core-state).
// Registro tecnico locale, solo sul tablet: niente viene mandato in rete. Chi lo vuole lo prende via cavo
// (app «I miei file», MTP dal Mac, oppure scripts/prendi-log.sh).
//
// DOVE: <Documenti>/similFranz/log/<monitor|controller>/ (la cartella la sceglie l'app, vedi SFRegistroAndroid nel modulo uk)
//   AAAA-MM-GG.log                  un file al giorno, una riga per evento: "hh:mm:ss ETICHETTA testo"
//   crash_AAAA-MM-GG_hhmmss.txt     un file per ogni arresto dell'app, con lo stack trace
//   LEGGIMI.txt                     una riga: cosa c'è nella cartella
// ROTAZIONE: si tolgono i file più vecchi di 30 giorni e, se la cartella supera 20 MB, i più vecchi finché si rientra.
//
// ETICHETTE: AVVIO, COLLEGAMENTO, COMANDO, AGGIORNAMENTO, RETE, WIFI-DIRECT, ERRORE; in più (richiesta dell'utente 13/12:
// «tracciare tutte le azioni» per ritrovare i bug) TOCCO (pulsanti dell'interfaccia), SCHERMATA (pannelli, menu, ciclo di
// vita dell'app), STATO (cambi della simulazione: scenario, fasi, layout, sonde, ritmo, parametri, carica/scarica, allarmi,
// volume, schermo, tasti fisici), BATTERIA (ogni 10 minuti).
// REGOLA: MAI dati personali: nomi, testi liberi scritti da chi usa l'app, PIN o chiavi. I valori clinici simulati sì.
//  - chi chiama scrive fatti tecnici; i parametri dei comandi passano da sintesi(): numeri, sì/no e parole-codice
//    (es. "vf", "extrah"); ogni altro testo diventa «testo, N caratteri»;
//  - i nomi dei dispositivi e il PIN registrati con nascondi() si sostituiscono a ogni riga; il testo fra «» o "" delle
//    righe copiate dal registro diagnostico diventa «…»;
//  - si tolgono gli a capo e si taglia a 300 caratteri.
// PRESTAZIONI: le righe si accumulano in memoria e un filo a parte le scrive ogni 2 s (o a 200 righe). Nessuna riga per
// fotogramma. Le righe RETE, COLLEGAMENTO e dei comandi rifiutati: una riga identica entro 60 s si scrive una volta sola
// (un client che riprova di continuo non riempie il registro); i TOCCHI si scrivono sempre.
package it.simulafranz.core

import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

object SFRegistro {
    const val AVVIO = "AVVIO"; const val COLLEGAMENTO = "COLLEGAMENTO"; const val COMANDO = "COMANDO"
    const val AGGIORNAMENTO = "AGGIORNAMENTO"; const val RETE = "RETE"; const val WIFI_DIRECT = "WIFI-DIRECT"; const val ERRORE = "ERRORE"
    const val TOCCO = "TOCCO"; const val SCHERMATA = "SCHERMATA"; const val STATO = "STATO"; const val BATTERIA = "BATTERIA"
    const val GIORNI = 30
    const val MAX_BYTES = 20L * 1024 * 1024
    const val LEGGIMI = "Registro tecnico di similFranz (un file al giorno: avvii, tocchi, comandi, stati della simulazione, collegamenti, aggiornamenti, errori; crash_*.txt = arresti dell'app): non contiene dati dei partecipanti, nomi, testi liberi né PIN."

    /** cartella del registro; null = registro spento */
    @Volatile var dir: File? = null
        set(v) { field = v; if (v != null) q.execute { prepara(v) } }
    /** chiamata (sul filo del registro) quando nasce un file nuovo: l'app lo fa vedere subito via MTP */
    @Volatile var nuovoFile: ((File) -> Unit)? = null
    /** orologio (prove sul Mac) */
    @Volatile var now: () -> Long = { System.currentTimeMillis() }

    private val q = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "it.simulafranz.registro").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val ultime = HashMap<String, Long>()
    private val coda = ArrayList<Pair<Long, String>>()
    private var programmato = false
    private val segreti = HashMap<String, String>()

    /** testo da non scrivere mai (nome di un dispositivo, PIN): al suo posto `come`. null/corto = niente */
    fun nascondi(chiave: String, testo: String?, come: String) {
        synchronized(segreti) {
            segreti.entries.removeAll { it.value.substringBefore('\u0000') == chiave }      // il valore di prima per la stessa chiave
            val t = testo?.trim() ?: ""
            if (t.length >= 3) segreti[t] = chiave + "\u0000" + come
        }
    }
    private fun maschera(s: String): String {
        var t = s
        synchronized(segreti) { for ((k, v) in segreti) if (t.contains(k)) t = t.replace(k, v.substringAfter('\u0000')) }
        return t
    }

    /** sintesi dei parametri di un comando: numeri, sì/no e parole-codice; gli altri testi solo come lunghezza */
    fun sintesi(m: Map<*, *>?, max: Int = 12): String {
        if (m == null) return ""
        val out = ArrayList<String>()
        for ((k, v) in m) {
            if (out.size >= max) { out.add("…"); break }
            val key = k.toString().take(24)
            if (key == "pin" || key == "token" || key.contains("password")) { out.add("$key=‹nascosto›"); continue }
            out.add(key + "=" + valore(v))
        }
        return out.joinToString(" ")
    }
    private val parola = Regex("^[a-z0-9_.:+-]{1,24}$")
    private fun valore(v: Any?): String = when (v) {
        null -> "null"
        is Boolean -> if (v) "sì" else "no"
        is Number -> { val d = v.toDouble(); if (d == Math.floor(d) && Math.abs(d) < 1e15) d.toLong().toString() else String.format(Locale.US, "%.2f", d) }
        is String -> if (parola.matches(v)) v else "«testo, " + v.length + " caratteri»"
        is Map<*, *> -> "{" + sintesi(v, 8) + "}"
        is List<*> -> "[" + v.size + " elementi]"
        else -> "?"
    }
    private var pulitoIl = ""

    private fun day(t: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(t))
    private fun hms(t: Long) = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(t))

    /** testo di una riga: senza a capo, al più 300 caratteri */
    fun pulisci(s: String): String {
        val t = s.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ').trim()
        return if (t.length > 300) t.substring(0, 300) + "…" else t
    }

    fun scrivi(tag: String, msg: String) {
        if (dir == null) return
        val t = now(); val m = maschera(pulisci(msg))
        if (tag == RETE || tag == COLLEGAMENTO || m.contains("rifiutat")) synchronized(ultime) {
            val k = "$tag|$m"; val prima = ultime[k]
            if (prima != null && t - prima < 60_000) return
            if (ultime.size > 200) ultime.clear()
            ultime[k] = t
        }
        synchronized(coda) {
            coda.add(Pair(t, "$tag $m"))
            if (coda.size >= 200) q.execute { scarica() }
            else if (!programmato) { programmato = true; q.schedule({ scarica() }, 2, java.util.concurrent.TimeUnit.SECONDS) }
        }
    }

    /** scrive le righe in coda (filo del registro, oppure subito prima di un arresto) */
    private fun scarica() {
        val righe: List<Pair<Long, String>>
        synchronized(coda) { righe = ArrayList(coda); coda.clear(); programmato = false }
        val d = dir ?: return
        if (righe.isEmpty()) return
        try {
            for ((giorno, gruppo) in righe.groupBy { day(it.first) }) {
                val f = File(d, "$giorno.log")
                val nuovo = !f.exists()
                if (nuovo) { d.mkdirs(); ruota(d, gruppo[0].first) }
                val sb = StringBuilder(); for ((t, r) in gruppo) sb.append(hms(t)).append(' ').append(r).append('\n')
                synchronized(this) { FileOutputStream(f, true).use { it.write(sb.toString().toByteArray(Charsets.UTF_8)) } }
                if (nuovo) avvisa(f)
            }
        } catch (e: Exception) { /* il registro non deve mai bloccare l'app */ }
    }

    /** arresto dell'app: file a parte con lo stack trace, scritto SUBITO (il processo sta per chiudersi) */
    fun crash(thread: String, e: Throwable, versione: String) {
        val d = dir ?: return
        val t = now()
        try { scarica() } catch (x: Throwable) {}
        try {
            d.mkdirs()
            val f = File(d, "crash_" + SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(Date(t)) + ".txt")
            val sw = java.io.StringWriter(); e.printStackTrace(java.io.PrintWriter(sw))
            f.writeText("Arresto dell'app similFranz " + versione + " alle " + day(t) + " " + hms(t) + " (thread " + thread + ")\n\n" + sw, Charsets.UTF_8)
            FileOutputStream(File(d, day(t) + ".log"), true).use {
                it.write((hms(t) + " " + ERRORE + " arresto dell'app: " + pulisci(e.javaClass.name + ": " + (e.message ?: "")) + " (" + f.name + ")\n").toByteArray(Charsets.UTF_8))
            }
            try { nuovoFile?.invoke(f) } catch (x: Throwable) {}
        } catch (x: Throwable) {}
    }

    private fun avvisa(f: File) { try { nuovoFile?.invoke(f) } catch (e: Throwable) {} }

    private fun prepara(d: File) {
        try {
            d.mkdirs()
            val l = File(d, "LEGGIMI.txt")
            if (!l.isFile || l.readText(Charsets.UTF_8).trim() != LEGGIMI) { l.writeText(LEGGIMI + "\n", Charsets.UTF_8); avvisa(l) }
            ruota(d, now())
        } catch (e: Exception) {}
    }

    /** toglie i file più vecchi di 30 giorni e, oltre 20 MB in tutto, i più vecchi (mai LEGGIMI.txt né il file di oggi) */
    fun ruota(d: File, t: Long) {
        val oggi = day(t)
        if (pulitoIl == oggi + d.path) return
        pulitoIl = oggi + d.path
        val nostri = (d.listFiles() ?: return).filter { it.isFile && (it.name.endsWith(".log") || (it.name.startsWith("crash_") && it.name.endsWith(".txt"))) }
        val limite = t - GIORNI * 86_400_000L
        val resto = ArrayList<File>()
        for (f in nostri) if (f.lastModified() < limite && f.name != "$oggi.log") f.delete() else resto.add(f)
        resto.sortBy { it.lastModified() }
        var tot = resto.sumOf { it.length() }
        for (f in resto) { if (tot <= MAX_BYTES) break; if (f.name == "$oggi.log") continue; tot -= f.length(); f.delete() }
    }

    /** solo per le prove: aspetta che le righe in coda siano scritte */
    fun flush() { try { q.submit { scarica() }.get() } catch (e: Exception) {} }

    /** Dal registro diagnostico (SFLog) passano al registro tecnico SOLO le righe che iniziano con uno dei prefissi
     *  elencati (testi tecnici scritti dal codice, senza dati dei partecipanti). */
    fun daDiagnostico(line: String, regole: List<Pair<String, String>>) {
        for ((pre, tag) in regole) if (line.startsWith(pre)) { scrivi(tag, line.replace(Regex("«[^»]*»"), "«…»").replace(Regex("\"[^\"]*\""), "«…»")); return }
    }
}
