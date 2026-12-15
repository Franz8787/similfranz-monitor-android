// ANDROID (aggiornamento con un clic 13/12): STESSO FILE per monitor e controller (modulo uk). Corrisponde a SFNetUpdate
// dell'iPad, con l'APK al posto del .deb.
//
// FONTE: l'ultima Release del repository dell'edizione (api.github.com/repos/<repo>/releases/latest). Alla Release sono
// allegati gli APK e «latest.json» (scritto da scripts/prepara-release-android.sh):
//   {"schema":1, "platform":"android", "edition":"pubblica"|"privata", "release":"0.2.2", "apps": {"monitor": {"package",
//    "version", "version_code", "file", "sha256", "size", "notes"}, "controller": {…}}}
// Si scarica tutto dall'API (asset con Accept: application/octet-stream): la stessa strada vale per la repository pubblica
// (senza chiave) e per quella privata (chiave di sola lettura sul tablet). La chiave va SOLO ad api.github.com, mai ai
// server a cui GitHub rimanda per i file.
//
// SECONDA FONTE (controller collegato al monitor, quindi senza internet): il monitor fa da ponte con
// /api/v1/update/manifest e /api/v1/update/file?name=… (SFUpdateRelay). I controlli sul pacchetto sono gli stessi.
//
// CONTROLLI prima di installare: edizione uguale, versione più nuova, dimensione e SHA-256 del manifest, nome del pacchetto
// e FIRMA uguale a quella dell'app installata. Android chiede poi una conferma («Installa»): nessuna installazione
// senza un tocco.
package it.simulafranz.uk

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import it.simulafranz.core.SFRegistro
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** errore con un testo già leggibile da chi usa il tablet */
class SFUpdateError(message: String) : Exception(message)

/** una voce di latest.json: il pacchetto da installare per questa app */
class SFUpdateOffer(val app: String, val pkg: String, val version: String, val code: Int, val file: String,
                    val sha256: String, val size: Long, val notes: String)

/** da dove si leggono latest.json e i file */
interface SFUpdateSource {
    fun manifestText(): String
    /** flusso del file allegato (chi chiama lo chiude) */
    fun open(name: String): InputStream
}

private fun sfReadAll(c: HttpURLConnection, max: Int = 2_000_000): ByteArray {
    val s = c.inputStream
    try {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(16384)
        while (true) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > max) throw SFUpdateError("Risposta troppo lunga.") }
        return out.toByteArray()
    } finally { try { s.close() } catch (e: Exception) {} }
}

/** GitHub: ultima Release pubblicata del repository (con la chiave per il repository privato) */
class SFGitHubSource(private val repo: String, private val token: String?, private val apiBase: String = "https://api.github.com") : SFUpdateSource {
    private var assets: Map<String, String>? = null          // nome del file -> indirizzo dell'API

    private fun allowed(u: URL): Boolean {
        if (u.protocol != "https") return false
        val h = u.host.lowercase()
        return h == "api.github.com" || h == "github.com" || h.endsWith(".githubusercontent.com") || h.endsWith(".github.com")
    }

    /** richiesta con i rimandi seguiti a mano: la chiave non lascia mai api.github.com */
    private fun connect(address: String, accept: String): HttpURLConnection {
        var u = URL(address)
        for (hop in 0 until 6) {
            if (!allowed(u)) throw SFUpdateError("Indirizzo non previsto: ${u.host}")
            val c = u.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false; c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("Accept", accept); c.setRequestProperty("User-Agent", "similFranz")
            if (u.host.lowercase() == "api.github.com") {
                c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                if (!token.isNullOrEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
            }
            val code = c.responseCode
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                val loc = c.getHeaderField("Location"); c.disconnect()
                if (loc.isNullOrEmpty()) throw SFUpdateError("GitHub ha risposto con un rimando vuoto.")
                u = URL(u, loc); continue
            }
            if (code == 200) return c
            c.disconnect()
            throw SFUpdateError(when (code) {
                401 -> "La chiave della repository non è valida o è scaduta."
                403, 429 -> "GitHub ha rifiutato la richiesta (troppe richieste o chiave senza permesso). Riprova tra qualche minuto."
                404 -> if (token.isNullOrEmpty()) "Nessuna versione pubblicata (oppure manca la chiave della repository)."
                       else "Nessuna versione pubblicata, oppure la chiave non vede la repository."
                else -> "GitHub ha risposto con l'errore $code."
            })
        }
        throw SFUpdateError("Troppi rimandi da GitHub.")
    }

    private fun load(): Map<String, String> {
        assets?.let { return it }
        if (!Regex("^[A-Za-z0-9-]{1,39}/[A-Za-z0-9._-]{1,100}$").matches(repo)) throw SFUpdateError("Repository non valida.")
        val c = connect("$apiBase/repos/$repo/releases/latest", "application/vnd.github+json")
        val j = try { JSONObject(String(sfReadAll(c), Charsets.UTF_8)) } catch (e: SFUpdateError) { throw e } catch (e: Exception) { throw SFUpdateError("Risposta di GitHub non leggibile.") }
        val arr = j.optJSONArray("assets")
        val m = HashMap<String, String>()
        if (arr != null) for (i in 0 until arr.length()) { val a = arr.getJSONObject(i); m[a.optString("name")] = a.optString("url") }
        assets = m
        return m
    }

    override fun manifestText(): String {
        val u = load()["latest.json"] ?: throw SFUpdateError("L'ultima versione pubblicata non ha le informazioni per l'aggiornamento (latest.json).")
        return String(sfReadAll(connect(u, "application/octet-stream")), Charsets.UTF_8)
    }

    override fun open(name: String): InputStream {
        val u = load()[name] ?: throw SFUpdateError("Nell'ultima versione pubblicata manca il file $name.")
        return connect(u, "application/octet-stream").inputStream
    }
}

/** il monitor fa da ponte per il controller collegato alla sua rete (che non ha internet). `open` apre la richiesta
 *  sul collegamento col monitor (null = non collegati). */
// 15/12: fresh = controllo chiesto a mano dall'utente (il monitor prova prima internet, se la sua scorta non ha nulla di più
// nuovo di code, il versionCode di chi chiede); senza fresh il monitor risponde dalla scorta, senza toccare la rete di casa
class SFRelaySource(private val fresh: Boolean = false, private val code: Int = 0, private val opener: (path: String) -> HttpURLConnection?) : SFUpdateSource {
    private fun connect(path: String): HttpURLConnection {
        val c = opener(path) ?: throw SFUpdateError("Il monitor non risponde. Riprova.")
        val code = c.responseCode
        if (code == 200) return c
        c.disconnect()
        throw SFUpdateError(if (code == 404) "Il monitor collegato non sa ancora passare gli aggiornamenti: aggiorna prima il monitor (☰ › Aggiornamenti)." else "Il monitor ha risposto con l'errore $code.")
    }
    override fun manifestText(): String {
        val t = String(sfReadAll(connect("/api/v1/update/manifest" + (if (fresh) "?fresh=1&code=$code" else if (code > 0) "?code=$code" else ""))), Charsets.UTF_8)
        val e = try { val j = JSONObject(t); if (j.has("schema")) "" else j.optString("error") } catch (x: Exception) { "" }
        if (e.isNotEmpty()) throw SFUpdateError("Dal monitor: $e")
        return t
    }
    override fun open(name: String): InputStream = connect("/api/v1/update/file?name=" + java.net.URLEncoder.encode(name, "UTF-8")).inputStream
}

/** ANDROID (aggiornamento di monitor e controller 13/12): FONTE DI PROVA, per provare l'aggiornamento senza pubblicare una
 *  Release. Una cartella sul tablet con latest.json e gli APK (come release/<versione>/ sul Mac), messa via cavo in
 *  Android/data/it.simulafranz.monitor/files/aggiornamento-prova/. Se c'è, il monitor la usa al posto di GitHub (e la passa
 *  al controller con il ponte). I controlli sono gli stessi (edizione, versione, SHA-256, FIRMA uguale a quella installata):
 *  un pacchetto non firmato con la chiave del progetto non si installa. Togliere la cartella dopo la prova. */
class SFFolderSource(private val dir: File) : SFUpdateSource {
    override fun manifestText(): String = try { File(dir, "latest.json").readText(Charsets.UTF_8) } catch (e: Exception) { throw SFUpdateError("Fonte di prova: latest.json non leggibile.") }
    override fun open(name: String): InputStream {
        if (!Regex("^[A-Za-z0-9._-]{1,120}\\.apk$").matches(name)) throw SFUpdateError("Nome di file non valido.")
        val f = File(dir, name)
        if (!f.isFile) throw SFUpdateError("Fonte di prova: manca il file $name.")
        return f.inputStream()
    }
    companion object {
        /** la cartella di prova dell'app, se contiene latest.json */
        fun find(ctx: Context): SFFolderSource? {
            val d = try { File(ctx.getExternalFilesDir(null), "aggiornamento-prova") } catch (e: Exception) { return null }
            return if (File(d, "latest.json").isFile) SFFolderSource(d) else null
        }
    }
}

object SFNetUpdate {
    /** confronto di versioni "0.2.10" > "0.2.9": >0 se a è più nuova */
    fun compare(a: String, b: String): Int {
        val x = a.trim().split('.', '-', '+'); val y = b.trim().split('.', '-', '+')
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrNull(i)?.toIntOrNull() ?: 0; val q = y.getOrNull(i)?.toIntOrNull() ?: 0
            if (p != q) return p.compareTo(q)
        }
        return 0
    }

    fun describe(e: Throwable): String = when (e) {
        is SFUpdateError -> e.message ?: "Errore."
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException -> "Nessun collegamento a internet. Collega il tablet a una rete Wi-Fi con internet e riprova."
        is java.net.SocketTimeoutException -> "La rete non risponde. Riprova."
        is javax.net.ssl.SSLException -> "Collegamento sicuro non riuscito (controlla data e ora del tablet)."
        else -> "Errore: " + (e.message ?: e.javaClass.simpleName)
    }

    /** latest.json controllato: la voce per questa app, oppure null se nel manifest l'app non c'è */
    fun parse(text: String, app: String, edition: String): SFUpdateOffer? {
        val j = try { JSONObject(text) } catch (e: Exception) { throw SFUpdateError("Informazioni di aggiornamento non leggibili.") }
        if (j.optInt("schema") != 1 || j.optString("platform") != "android") throw SFUpdateError("Informazioni di aggiornamento di un formato non previsto.")
        if (j.optString("edition") != edition) throw SFUpdateError("La versione pubblicata è di un'altra edizione: non si installa.")
        val a = j.optJSONObject("apps")?.optJSONObject(app) ?: return null
        val o = SFUpdateOffer(app, a.optString("package"), a.optString("version"), a.optInt("version_code"), a.optString("file"),
            a.optString("sha256").lowercase(), a.optLong("size"), a.optString("notes"))
        if (o.pkg.isEmpty() || o.version.isEmpty() || o.code <= 0 || o.size <= 0 || o.size > 200_000_000 ||
            !Regex("^[0-9a-f]{64}$").matches(o.sha256) || !Regex("^[A-Za-z0-9._-]{1,120}\\.apk$").matches(o.file))
            throw SFUpdateError("Informazioni di aggiornamento incomplete.")
        return o
    }

    fun installedCode(ctx: Context): Int = try { @Suppress("DEPRECATION") ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode } catch (e: Exception) { 0 }

    /** l'offerta è più nuova dell'app installata? */
    fun isNewer(ctx: Context, o: SFUpdateOffer): Boolean = o.pkg == ctx.packageName && o.code > installedCode(ctx)

    /** scarica il file dell'offerta in dest controllando dimensione e SHA-256 */
    fun download(src: SFUpdateSource, o: SFUpdateOffer, dest: File, progress: (Double) -> Unit) {
        val md = MessageDigest.getInstance("SHA-256"); var total = 0L
        dest.parentFile?.mkdirs(); dest.delete()
        val input = src.open(o.file)
        try {
            dest.outputStream().use { out ->
                val buf = ByteArray(65536)
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); md.update(buf, 0, n); total += n
                    if (total > o.size) throw SFUpdateError("Il file scaricato è più grande del previsto: non si installa.")
                    progress(total.toDouble() / o.size)
                }
            }
        } catch (e: Exception) { dest.delete(); throw e } finally { try { input.close() } catch (e: Exception) {} }
        val hex = md.digest().joinToString("") { String.format("%02x", it) }
        if (total != o.size || hex != o.sha256) { dest.delete(); throw SFUpdateError("Il file scaricato non corrisponde a quello pubblicato (controllo SHA-256): non si installa. Riprova.") }
    }

    /** il pacchetto scaricato: stesso nome, versione più nuova e STESSA FIRMA dell'app installata */
    fun verifyApk(ctx: Context, apk: File, o: SFUpdateOffer) {
        val pm = ctx.packageManager
        @Suppress("DEPRECATION") val info = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES) ?: throw SFUpdateError("Il file scaricato non è un pacchetto valido.")
        if (info.packageName != ctx.packageName || info.packageName != o.pkg) throw SFUpdateError("Il pacchetto scaricato è di un'altra app: non si installa.")
        @Suppress("DEPRECATION") if (info.versionCode != o.code || info.versionCode <= installedCode(ctx)) throw SFUpdateError("Il pacchetto scaricato non è più nuovo di quello installato.")
        @Suppress("DEPRECATION") val mine = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES).signatures
        @Suppress("DEPRECATION") val theirs = info.signatures
        val a = mine?.map { it.toCharsString() }?.toSet() ?: emptySet(); val b = theirs?.map { it.toCharsString() }?.toSet() ?: emptySet()
        if (a.isEmpty() || a != b) throw SFUpdateError("Il pacchetto scaricato ha una firma diversa da quella dell'app installata: non si installa.")
    }

    private const val ACTION = "it.simulafranz.AGGIORNAMENTO_ESITO"
    private var receiver: BroadcastReceiver? = null

    /** consegna il pacchetto ad Android: compare la conferma «Installa». onProblem arriva (sul filo principale) solo se
     *  l'installazione non parte o viene annullata; se va bene l'app viene chiusa e sostituita. */
    fun install(ctx: Context, apk: File, onProblem: (String) -> Unit) {
        val app = ctx.applicationContext
        receiver?.let { try { app.unregisterReceiver(it) } catch (e: Exception) {} }
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (val st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        @Suppress("DEPRECATION") val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        if (confirm != null) try { confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); app.startActivity(confirm) } catch (e: Exception) { onProblem("Android non ha aperto la conferma dell'installazione.") }
                    }
                    PackageInstaller.STATUS_SUCCESS -> {}
                    PackageInstaller.STATUS_FAILURE_ABORTED -> onProblem("Installazione annullata.")
                    PackageInstaller.STATUS_FAILURE_STORAGE -> onProblem("Spazio insufficiente sul tablet.")
                    else -> onProblem("Android non ha installato l'aggiornamento (codice $st" + (i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { ": $it" } ?: "") + ").")
                }
            }
        }
        receiver = r
        // ANDROID (target 34, 14/12): ricevitore non esportato (l'esito arriva dal PendingIntent dell'app stessa)
        SFCompat.registra(app, r, IntentFilter(ACTION))
        val pi = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(app.packageName); params.setSize(apk.length())
        val id = pi.createSession(params)
        val s = pi.openSession(id)
        try {
            s.openWrite("similfranz.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out, 65536) }; s.fsync(out) }
            val pending = PendingIntent.getBroadcast(app, id, Intent(ACTION).setPackage(app.packageName), PendingIntent.FLAG_UPDATE_CURRENT or SFCompat.modificabile)      // Android 12+: Android ci scrive l'esito
            s.commit(pending.intentSender)
        } catch (e: Exception) { try { s.abandon() } catch (x: Exception) {}; throw e } finally { try { s.close() } catch (e: Exception) {} }
    }

    /** controllo automatico: al massimo uno per giorno di calendario, mai con uno scenario avviato */
    fun shouldAutoCheck(lastMs: Long, nowMs: Long, scenarioRunning: Boolean): Boolean {
        if (scenarioRunning) return false
        if (lastMs <= 0) return true
        val f = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
        return f.format(java.util.Date(lastMs)) != f.format(java.util.Date(nowMs))
    }
}

/** Macchina dell'aggiornamento di UNA app (monitor o controller): la schermata la legge e la comanda. Tutto lo stato
 *  cambia sul filo principale; rete e file su un filo a parte. */
class SFUpdater(private val ctx: Context, val app: String, val edition: String, private val source: () -> SFUpdateSource,
                private val scenarioRunning: () -> Boolean) {
    enum class Stage { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, CONFIRM, INSTALLING, ERROR }
    var stage = Stage.IDLE; private set
    var message = ""; private set               // testo dell'errore o dell'esito
    var offer: SFUpdateOffer? = null; private set
    var fraction = 0.0; private set
    var onChange: (() -> Unit)? = null
    /** se un controllo chiesto a mano fallisce per mancanza di rete: l'app prova a rimettere il collegamento a internet e
     *  richiama con true se c'è riuscita (allora il controllo si ripete una volta) */
    var fixNetwork: ((done: (Boolean) -> Unit) -> Unit)? = null
    private val prefs = ctx.getSharedPreferences("sf_aggiornamenti", Context.MODE_PRIVATE)
    private fun set(s: Stage, m: String = "") {
        // ANDROID (registro tecnico 13/12): ogni passo dell'aggiornamento nel registro tecnico
        if (s != stage || m != message) SFRegistro.scrivi(SFRegistro.AGGIORNAMENTO,
            app + ": " + s.name.lowercase() + (offer?.let { " (versione " + it.version + ", codice " + it.code + ")" } ?: "") + (if (m.isNotEmpty()) " · $m" else ""))
        stage = s; message = m; onChange?.invoke()
    }
    /** ANDROID (aggiornamento di monitor e controller 13/12): chiamato subito prima di passare il pacchetto ad Android
     *  (il monitor lo usa per armare la conferma automatica di «Installa», vedi SFConfermaInstalla) */
    var beforeInstall: ((SFUpdateOffer) -> Unit)? = null
    val busy: Boolean get() = stage == Stage.CHECKING || stage == Stage.DOWNLOADING
    /** scaricamento, conferma o installazione in corso: la schermata copre tutto e non si chiude */
    val working: Boolean get() = stage == Stage.DOWNLOADING || stage == Stage.CONFIRM || stage == Stage.INSTALLING

    init {
        // la finestra «Installa» di Android copre l'app: quando l'app torna a schermo e nessuno ha annullato, Android sta
        // installando (pochi secondi, poi l'app viene chiusa e riaperta). Si dice a schermo, così non sembra bloccata.
        (ctx.applicationContext as? android.app.Application)?.registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: android.app.Activity) { if (stage == Stage.CONFIRM) Uk.after(0.7) { if (stage == Stage.CONFIRM) { set(Stage.INSTALLING)
                // 15/12: se dopo 90 s l'app è ancora qui l'installazione non è partita (finestra chiusa con Home o Indietro): niente schermata bloccata
                Uk.after(90.0) { if (stage == Stage.INSTALLING) set(Stage.ERROR, "L'installazione non è partita. Riprova e tocca «Installa» nella finestra di Android.") } } } }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) {}
            override fun onActivityStarted(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivityStopped(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        })
        if (prefs.getLong("primo_avvio", 0) == 0L) prefs.edit().putLong("primo_avvio", System.currentTimeMillis()).apply()
    }

    /** avviso dei 30 giorni: testo se l'ultimo controllo riuscito (o il primo avvio) è più vecchio di 30 giorni, altrimenti null */
    fun staleNotice(): String? {
        val from = if (lastCheck > 0) lastCheck else prefs.getLong("primo_avvio", System.currentTimeMillis())
        val days = (System.currentTimeMillis() - from) / 86_400_000L
        if (days < 30) return null
        return "Aggiornamenti non controllati da $days giorni: collega il tablet a un Wi-Fi con internet"
    }

    val lastCheck: Long get() = prefs.getLong("ultimo_controllo", 0)
    /** versione vista nell'ultimo controllo, se più nuova di quella installata (per il segno nel menu) */
    fun knownNewer(): String? {
        val c = prefs.getInt("vista_codice", 0)
        return if (c > SFNetUpdate.installedCode(ctx)) prefs.getString("vista_versione", null) else null
    }

    fun check(manual: Boolean, done: ((SFUpdateOffer?) -> Unit)? = null) { check(manual, false, done) }
    private fun check(manual: Boolean, retried: Boolean, done: ((SFUpdateOffer?) -> Unit)?) {
        if (busy && !retried) return
        if (!manual && !SFNetUpdate.shouldAutoCheck(lastCheck, System.currentTimeMillis(), scenarioRunning())) return
        if (manual) set(Stage.CHECKING)
        Uk.background {
            var o: SFUpdateOffer? = null; var err: String? = null; var net = false
            try { o = SFNetUpdate.parse(source().manifestText(), app, edition) } catch (e: Throwable) {
                err = SFNetUpdate.describe(e)
                net = e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.NoRouteToHostException || e is java.net.SocketTimeoutException
            }
            Uk.async {
                val fix = fixNetwork
                if (err != null && net && manual && !retried && fix != null) { fix { ok -> if (ok) check(true, true, done) else set(Stage.ERROR, err!!) }; return@async }
                if (err == null) {
                    prefs.edit().putLong("ultimo_controllo", System.currentTimeMillis())
                        .putInt("vista_codice", o?.code ?: 0).putString("vista_versione", o?.version).apply()
                    val newer = o != null && SFNetUpdate.isNewer(ctx, o!!)
                    offer = if (newer) o else null
                    if (manual || newer) set(if (newer) Stage.AVAILABLE else Stage.UP_TO_DATE)
                    done?.invoke(offer)
                } else if (manual) set(Stage.ERROR, err!!)
            }
        }
    }

    /** scarica, controlla e passa ad Android per la conferma */
    fun install() {
        val o = offer ?: return
        if (busy) return
        if (scenarioRunning()) { set(Stage.ERROR, "C'è uno scenario avviato: termina lo scenario e poi aggiorna."); offer = o; return }
        fraction = 0.0; set(Stage.DOWNLOADING)
        Uk.background {
            val apk = File(File(ctx.cacheDir, "aggiornamento").apply { mkdirs() }, "similfranz.apk")
            var err: String? = null
            try {
                var last = 0L
                SFNetUpdate.download(source(), o, apk) { f ->
                    val now = System.currentTimeMillis()
                    if (now - last > 200 || f >= 1.0) { last = now; Uk.async { fraction = f; onChange?.invoke() } }
                }
                SFNetUpdate.verifyApk(ctx, apk, o)
            } catch (e: Throwable) { err = SFNetUpdate.describe(e) }
            Uk.async {
                if (err != null) { set(Stage.ERROR, err!!); return@async }
                try {
                    prefs.edit().putInt("riavvia_dopo", o.code).apply()          // dopo la sostituzione l'app si riapre da sola
                    try { beforeInstall?.invoke(o) } catch (e: Throwable) {}
                    SFNetUpdate.install(ctx, apk) { problem -> prefs.edit().remove("riavvia_dopo").apply(); set(Stage.ERROR, problem) }
                    set(Stage.CONFIRM)
                } catch (e: Throwable) { prefs.edit().remove("riavvia_dopo").apply(); set(Stage.ERROR, SFNetUpdate.describe(e)) }
            }
        }
    }

    companion object {
        /** da chiamare nel ricevitore di MY_PACKAGE_REPLACED: true = l'aggiornamento l'ha chiesto l'app, va riaperta */
        fun shouldRestartAfterReplace(ctx: Context): Boolean {
            val p = ctx.getSharedPreferences("sf_aggiornamenti", Context.MODE_PRIVATE)
            val want = p.getInt("riavvia_dopo", 0)
            if (want == 0) return false
            p.edit().remove("riavvia_dopo").putLong("aggiornato_il", System.currentTimeMillis()).apply()
            return SFNetUpdate.installedCode(ctx) >= want
        }
        /** una volta sola dopo un aggiornamento riuscito: true (per l'avviso «Aggiornato alla versione…») */
        fun takeJustUpdated(ctx: Context): Boolean {
            val p = ctx.getSharedPreferences("sf_aggiornamenti", Context.MODE_PRIVATE)
            if (p.getLong("aggiornato_il", 0) == 0L) return false
            p.edit().remove("aggiornato_il").apply(); return true
        }
        /** chiave della repository privata: nelle preferenze dell'app; si carica da un file messo dal computer
         *  (<archivio>/Android/data/<app>/files/chiave-aggiornamenti.txt), che viene letto e cancellato */
        fun token(ctx: Context): String? {
            val p = ctx.getSharedPreferences("sf_aggiornamenti", Context.MODE_PRIVATE)
            try {
                val f = File(ctx.getExternalFilesDir(null), "chiave-aggiornamenti.txt")
                if (f.isFile) {
                    val t = f.readText().trim()
                    if (Regex("^[A-Za-z0-9_]{20,255}$").matches(t)) p.edit().putString("chiave", t).apply()
                    f.delete()
                }
            } catch (e: Exception) {}
            return p.getString("chiave", null)
        }
    }
}
