# Registro delle versioni

Tutte le modifiche che contano per chi usa similFranz Monitor per Android, versione per versione, con il **perché**.
Il formato segue [Keep a Changelog](https://keepachangelog.com/it-IT/1.1.0/) e i numeri di versione seguono il
[Versionamento Semantico](https://semver.org/lang/it/). Gli APK di ogni versione sono nella pagina [Releases](https://github.com/Franz8787/similfranz-monitor-android/releases);
ogni versione ha anche un DOI su Zenodo (quello generale, [10.5281/zenodo.24563982](https://doi.org/10.5281/zenodo.24563982),
punta sempre all'ultima).

## [Non ancora rilasciato]

## [1.0.15] · 2026-12-15

Raccoglie le versioni dalla 1.0.3 alla 1.0.14, servite solo per le prove sui tablet. Si installa da sola sopra la 1.0.2.

### Aggiunto
- **Il controller si aggiorna dal monitor, da solo.** Quando il monitor si aggiorna tiene da parte anche il controller
  della stessa versione, già controllato; appena un controller più vecchio si collega, una schermata a tutto schermo
  dice «Passo 1 di 2 · Scarico… dal monitor» e «Passo 2 di 2 · Tocca «Installa»». Al controller non serve internet.
  Mai a scenario avviato. *Perché:* monitor e controller devono restare alla stessa versione senza che nessuno debba
  ricordarsene o portare il controller su una rete con internet.
- Controller: tasto **«Aggiornamenti»** nella schermata «Scegli il monitor». *Perché:* prima, senza un monitor
  collegato, il controller non aveva modo di aggiornarsi.
- Monitor: **☰ › Controlla il collegamento** ha tre parti: collegamento diretto con il controller, **Regia web da PC**
  (indirizzo e istruzioni; solo da computer con il browser) e **Aggiornamenti**. Il riassunto conta solo il
  collegamento con il controller. *Perché:* una rete Wi-Fi® assente non è un problema per chi non usa la regia web.
- Controller: **aspetto chiaro** («Monitor ⋯ › Aspetto»), progettato per gli ambienti molto illuminati; lo segue anche
  Storia Sim. *Perché:* in una sala luminosa il fondo scuro si legge male.
- Controller: tasto **«Movimenti»** fra le azioni rapide (movimenti del paziente, ambulanza in movimento).
  *Perché:* sono artefatti che si usano durante lo scenario e stavano in fondo a un menu.

### Cambiato
- Controller: la tessera del respiro si chiama **Respiro/Ventilazione** e contiene ventilatore e pallone; linea
  arteriosa, PVC e PPV si aprono dalla tessera della **pressione**; la temperatura centrale dalla tessera della
  temperatura. La voce «Linee e ventilazione» non c'è più. *Perché:* ogni funzione avanzata sta accanto al parametro
  a cui si riferisce.
- Controller: nella barra di stato il tocco su **VOLUME** apre i volumi e quello su **SEGNALE** apre «Controlla il
  collegamento»; il fulmine della carica si vede anche a batteria quasi scarica.
- Il controllo automatico delle versioni parte appena il monitor autorizza il controller.

### Corretto
- Aggiornamento del controller attraverso il monitor: falliva con «Nessun collegamento a internet» quando il monitor
  aveva messo in pausa la sua rete Wi-Fi®, e a volte con «Il file scaricato non corrisponde». Ora il monitor scarica e
  controlla il file per intero prima di passarlo, e non mette in pausa la rete mentre scarica.
- «Aggiorna monitor e controller» diceva «Non ci sono versioni più nuove» con una versione appena pubblicata.
- Monitor: la rete Wi-Fi® risultava «in pausa» anche quando era collegata; il nome della rete compariva come
  «<unknown ssid>».
- Regia web: istruzioni della pagina di accesso corrette; messaggi chiari quando il monitor non risponde.
- Layout DAE: la spia «Non toccare il paziente» resta accesa al momento della scarica.
- Controller: doppio tocco su «Avvia» e sulle voci del registro, testi tagliati, registro delle piastre attribuito
  all'istruttore quando le applica dalla regia.

Dettagli e come aggiornare: [note della versione 1.0.15](https://github.com/Franz8787/similfranz-monitor-android/releases/tag/v1.0.15).

## [1.0.2] · 2026-12-13

Prima versione 1.0 pubblica: raccoglie tutto quello che è stato fatto dopo la 0.2.1 (le versioni intermedie, dalla 0.2.2
alla 1.0.1, sono servite solo per le prove sui tablet). **Dalla 0.2.1 si aggiorna a mano una volta** (APK della
Release, come sempre); da qui in poi monitor e controller si aggiornano da soli, con un clic.

### Aggiunto
- **Aggiornamento con un clic**: sul monitor ☰ › Aggiornamenti, sul controller «Monitor ⋯ › Aggiornamenti del
  controller». L'app legge l'ultima Release di questa repository, controlla edizione, versione, impronta SHA-256 e firma
  dell'APK e lo passa ad Android™, che chiede «Installa»; poi l'app si riapre da sola. Il controller collegato al monitor
  (che non ha internet) scarica attraverso il monitor. Il controllo automatico si fa al più una volta al giorno e mai a
  scenario avviato. *Perché:* chi riceve i tablet deve poter avere le correzioni senza computer, cavi o comandi.
- Schermata a tutto schermo durante scaricamento e installazione, e avviso se gli aggiornamenti non vengono controllati
  da 30 giorni. *Perché:* durante l'installazione nessuno deve toccare il tablet pensando che sia bloccato, e un tablet
  rimasto a lungo in un armadio deve ricordare di aggiornarsi prima della sessione.
- Controller: **«Monitor ⋯ › Aggiorna monitor e controller»** aggiorna prima il monitor e poi il controller; se le due
  versioni restano diverse lo dicono tutti e due. *Perché:* monitor e controller devono parlare la stessa versione.
- **Registro tecnico** sul tablet, in Documenti › similFranz › log: avvii, tocchi, comandi, collegamenti, aggiornamenti
  ed errori, **senza dati dei partecipanti**. *Perché:* quando qualcosa non va durante una sessione, il registro permette
  di capire che cosa è successo anche giorni dopo, senza ricostruirlo a memoria.
- Controller: i **tasti fisici del volume**, con il controller collegato a un monitor, chiedono «Di quale dispositivo
  vuoi variare il volume?» (questo controller o il monitor); la scelta vale qualche secondo dall'ultima pressione.
  *Perché:* chi conduce la simulazione regola l'audio del monitor senza alzarsi e senza aprire menu.
- **Regia web rinnovata**, con la stessa impaginazione del controller: tema chiaro (☰ › Aspetto), metronomo RCP per
  l'istruttore, volume del tablet monitor, avviso «Automatico … Annulla», pannello DAE con la voce del DAE, scheda SpO₂
  separata. Nel menu ☰ si leggono la versione del monitor e, se c'è, l'aggiornamento disponibile (si installa dal menu
  del monitor). *Perché:* formatori, istruttori e facilitatori di simulazione che usano il computer al posto del
  controller devono trovare gli stessi comandi, nello stesso posto.

### Cambiato
- Monitor: l'avviso «Tasti del guscio NON attivi» compare solo a chi ha attivato i tasti del guscio almeno una volta.
  *Perché:* chi usa il tablet senza guscio non ha bisogno dei tasti e non deve vedere un avviso fisso.
- Monitor: nel menu, «Spegni lo schermo» ricorda che nel guscio lo schermo si riaccende con il tasto giallo.
  *Perché:* a schermo spento il tablet nel guscio non deve sembrare guasto.
- Controller: «Elimina questo stato» chiede conferma. *Perché:* uno stato personale preparato con cura non deve
  sparire con un tocco sbagliato.

### Corretto
- Monitor: con l'app aperta il Wi-Fi® con internet non si ricollegava più dopo essere stato spento e riacceso (la rete
  diretta per il controller, nata prima, lo impediva). Ora il monitor aspetta qualche secondo il Wi-Fi normale prima di
  creare la rete diretta, e «Aggiornamenti» prova da solo a rimettere il collegamento a internet prima di dire che
  manca. *Perché:* senza internet non arrivano gli aggiornamenti, e chiudere il monitor per rimediare non è ovvio.
- Controller: dopo «Attiva» la riga dello stato si chiude e l'elenco si sposta; un secondo tocco nello stesso punto
  apriva lo stato sotto. Ora per un secondo e mezzo i tocchi sulle righe non fanno nulla. *Perché:* chi tocca due volte
  per sicurezza non deve trovarsi aperto un altro stato.
- Storia Sim e debriefing: anche le simulazioni salvate prima della 0.2.1 mostrano l'energia erogata di ogni scarica,
  ricavata dal registro. *Perché:* le energie si discutono nel debriefing anche a distanza di giorni.

Dettagli e come aggiornare: [note della versione 1.0.2](https://github.com/Franz8787/similfranz-monitor-android/releases/tag/v1.0.2).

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
