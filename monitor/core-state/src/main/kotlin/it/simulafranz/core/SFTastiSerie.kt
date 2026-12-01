package it.simulafranz.core

// ANDROID (tasti 01/12): regola dei tempi dei tasti fisici del guscio (Home, Indietro), senza nulla di Android per poterla
// provare sul Mac (core-tests). Una pressione conta per la serie solo se arriva entro passoMs dalla PRECEDENTE; se passa di
// più la serie ricomincia da capo. Tre pressioni di fila = funzione di Android (tutte e tre in meno di un secondo).
// Una pressione rimasta sola per passoMs diventa la funzione del monitor (CARICA, ACCENSIONE) e chiude la serie: la
// pressione dopo ne apre una nuova. I tempi sono quelli della pressione (KeyEvent.eventTime), non dell'arrivo al servizio.
class SFTastiSerie(val passoMs: Long) {
    var pressioni = 0; private set          // pressioni della serie aperta (0 = nessuna serie)
    var id = 0L; private set                // numero della serie: l'attesa della pressione singola vale solo per la sua
    private var ultimo = 0L
    private var interrotta = false          // premuto un altro tasto: la serie non cresce più
    /** l'ultima premi() ha aperto una serie nuova mentre la pressione singola di quella prima era ancora in attesa
     *  (succede solo se un altro tasto l'ha interrotta): quella singola va eseguita subito, non si perde */
    var orfana = false; private set

    /** nuova pressione all'istante t (ms): restituisce 1, 2 o 3 (3 = funzione di Android, la serie si chiude) */
    fun premi(t: Long): Int {
        orfana = false
        if (pressioni == 0 || interrotta || t - ultimo > passoMs) { orfana = pressioni == 1 && interrotta; pressioni = 0; id++; interrotta = false }
        pressioni++; ultimo = t
        val n = pressioni
        if (n >= 3) pressioni = 0
        return n
    }

    /** finita l'attesa dopo la prima pressione della serie [serie]: true = è rimasta sola (funzione del monitor), la serie si chiude */
    fun singola(serie: Long): Boolean {
        if (serie != id || pressioni != 1) return false
        pressioni = 0; interrotta = false
        return true
    }

    /** monitor non a schermo: si riparte da capo */
    fun azzera() { pressioni = 0; interrotta = false }

    /** premuto un ALTRO tasto del guscio (Home e Indietro alternati): la serie finisce qui. Con due pressioni si chiude
     *  senza azione; con una sola la sua funzione del monitor resta in attesa come prima (o parte subito con orfana). */
    fun interrompi() { if (pressioni >= 2) pressioni = 0 else if (pressioni == 1) interrotta = true }
}
