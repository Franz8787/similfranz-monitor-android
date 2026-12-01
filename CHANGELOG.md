# Registro delle versioni

Tutte le modifiche che contano per chi usa similFranz Monitor per Android, versione per versione, con il **perché**.
Il formato segue [Keep a Changelog](https://keepachangelog.com/it-IT/1.1.0/) e i numeri di versione seguono il
[Versionamento Semantico](https://semver.org/lang/it/): finché il progetto è in `0.x` ogni versione minore può cambiare
l'interfaccia. Gli APK di ogni versione sono nella pagina [Releases](https://github.com/Franz8787/similfranz-monitor-android/releases);
ogni versione ha anche un DOI su Zenodo (quello generale, [10.5281/zenodo.24563982](https://doi.org/10.5281/zenodo.24563982),
punta sempre all'ultima).

## [Non ancora rilasciato]

## [0.2.1] · 2026-12-01 · DOI [10.5281/zenodo.24702650](https://doi.org/10.5281/zenodo.24702650)

### Cambiato
- Monitor, tasti del guscio: per uscire alla Home (o aprire le app recenti con Indietro) le tre pressioni devono essere
  **rapide**, ognuna entro circa mezzo secondo (450 ms) dalla precedente; prima bastavano tre pressioni in 1,5 s dalla
  prima. Due pressioni più lente valgono come due azioni, e Home e Indietro alternati non si sommano. *Perché:* con
  la regola vecchia due cariche ravvicinate seguite da una terza pressione potevano far uscire dalla simulazione; ora
  l'uscita chiede un gesto voluto, che nessuno fa per sbaglio con il dito sui tasti.
- Monitor: l'avviso rosso della seconda pressione compare subito, anche se l'app è occupata. *Perché:* deve arrivare
  prima della terza pressione, quando serve ancora.

### Corretto
- Monitor: il servizio dei tasti del guscio si spegneva da solo a ogni «Termina» dell'app (Impostazioni, ottimizzazione
  della batteria) e Home tornava a far uscire dal monitor. Ora l'app lo **riattiva da sola**, se dal computer ha
  ricevuto il permesso (`scripts/installa.sh` o `scripts/tasti-guscio.sh attiva`); se non ci riesce lo dice con
  l'avviso «Tasti del guscio NON attivi» e il pulsante per riattivarlo. *Perché:* i tasti fisici sono il modo in cui i
  partecipanti caricano e scaricano senza guardare lo schermo; devono funzionare sempre, anche dopo un aggiornamento.
- Monitor: il servizio dei tasti gira in un **processo separato** e decide da solo. *Perché:* prima bastava che l'app
  restasse occupata per mezzo secondo perché Android lasciasse passare Home, e il monitor si chiudeva in mano ai
  partecipanti.
- Monitor: nel primo secondo dopo la riaccensione dello schermo i tasti non fanno nulla; durante la schermata iniziale
  e subito dopo l'uscita con tre pressioni non fanno azioni; le pressioni rimaste in coda durante un blocco dell'app si
  scartano. *Perché:* chi preme Home per riaccendere lo schermo non deve caricare il defibrillatore, e una carica non
  deve partire secondi dopo il gesto.
- Monitor: se l'app si chiude da sola mentre è a schermo, il servizio dei tasti la riapre e tiene i tasti nel frattempo;
  la simulazione riprende da dove era. *Perché:* un arresto dell'app non deve trasformare il tasto Home in un'uscita
  né interrompere lo scenario.
- Monitor: se l'app si chiudeva da sola a scenario avviato ma con il dispositivo ancora spento, alla riapertura lo
  scenario ripartiva da zero (timer, parametri, transizioni e RCP persi). *Perché:* lo scenario parte con l'arrivo del
  paziente, prima che i partecipanti accendano il monitor: anche quel tratto va ripreso.
- Monitor: il riepilogo del debriefing (anche in Storia Sim e nel PDF) indicava per una scarica l'energia selezionata
  subito dopo, non quella erogata (DAE: «300 J» per una scarica da 200 J). *Perché:* nel debriefing le energie si
  discutono, e devono essere quelle vere.
- Controller: avviando uno scenario si apriva la fase con il numero dello scenario scelto e la fase 1, quella in corso,
  restava fuori vista. *Perché:* all'avvio chi conduce deve trovare davanti la fase che sta correndo.
- Controller: il piano di debriefing restava alzato dopo aver chiuso la tastiera con «Indietro». *Perché:* restavano
  tagliati il tasto «Chiudi» e la parte bassa del piano.
- Controller: «Indietro» chiudeva l'app anche con l'editor di uno scenario aperto (modifiche perse) o con la «Sala» in
  diretta. Ora con l'editor o il debriefing aperti non fa nulla, e con la Sala la chiude. *Perché:* un tocco sul tasto
  sbagliato non deve far perdere il lavoro né lasciare accesa la fotocamera del monitor.
- Controller: «(ROSC)» non compare più fra gli esiti proposti dopo una cardioversione con polso. *Perché:* il ROSC
  ha senso solo dopo un arresto (FV, TV senza polso, asistolia, PEA).

Dettagli, cosa è stato provato sui tablet e come aggiornare: [note della versione 0.2.1](https://github.com/Franz8787/similfranz-monitor-android/releases/tag/v0.2.1).

## [0.2.0] · 2026-12-01 · DOI [10.5281/zenodo.24698632](https://doi.org/10.5281/zenodo.24698632)

### Aggiunto
- Controller: **scheda dei dispositivi** con batteria dei due tablet, volume del monitor e forza del collegamento.
  *Perché:* in sala chi conduce deve accorgersi prima dei partecipanti di una batteria scarica o di un monitor muto.
- Controller: **miniature della morfologia ECG**. *Perché:* scegliere un'alterazione a colpo d'occhio, senza leggere
  un elenco mentre lo scenario corre.
- Guscio: **cornice v7** con contorni colorati dei tre tasti e targhetta; progetti pronti per Bambu Studio™.
  *Perché:* il pollice entra meglio nello scasso e i tasti si riconoscono al colore, come su un defibrillatore vero.

### Cambiato
- Controller: **pannello destro riordinato** (accensione, sonde, azioni rapide, RCP) con tessere delle sonde più alte;
  Layout, allarmi e audio, trend e Sala nel menu del tasto del monitor. *Perché:* le azioni che servono durante lo
  scenario stanno dove cade il pollice; quelle che si usano prima o dopo non ingombrano.
- Monitor: SpO₂ a schermo più pronta (media di 3 s). *Perché:* una desaturazione rapida deve vedersi mentre avviene.
- Monitor e controller: **consumi** ridotti quando i tablet restano fermi (audio chiuso fuori dallo schermo, riposo
  dopo 10 minuti senza regia, schermo libero di spegnersi a simulazione ferma). *Perché:* i tablet devono arrivare a
  fine giornata di corso senza cavo.

### Corretto
- Controller: elenco dei monitor che restava vuoto dopo «Scollega e scegli un altro monitor»; ricollegamento lento dopo
  il riavvio del monitor; piano di debriefing che non si svuotava o si riapriva vuoto.
- Monitor: avviso «trasduttore scollegato» con la linea arteriosa non collegata; bip del QRS assente con le sole
  placche; tentativi infiniti di creare il collegamento a Wi-Fi spento.
- Controller e regia web: lo stato «Sano» non riportava la temperatura a 36,8 °C.

Dettagli, cosa è stato provato sui tablet e come aggiornare: [note della versione 0.2.0](https://github.com/Franz8787/similfranz-monitor-android/releases/tag/v0.2.0).

## [0.1.0] · 2026-11-26 · DOI [10.5281/zenodo.24563983](https://doi.org/10.5281/zenodo.24563983)

### Aggiunto
- Prima versione pubblica: monitor con layout ICU, extraH e DAE; ECG a 12 derivazioni con trasmissione simulata;
  collegamento diretto fra i due tablet senza rete; scenari a fasi, registro, debriefing e Storia Sim; regia web dal
  computer; tasti fisici del tablet come ACCENSIONE, CARICA e SCARICA; guscio stampabile in 3D.

[Non ancora rilasciato]: https://github.com/Franz8787/similfranz-monitor-android/compare/v0.2.1...HEAD
[0.2.1]: https://github.com/Franz8787/similfranz-monitor-android/compare/v0.2.0...v0.2.1
[0.2.0]: https://github.com/Franz8787/similfranz-monitor-android/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/Franz8787/similfranz-monitor-android/releases/tag/v0.1.0
