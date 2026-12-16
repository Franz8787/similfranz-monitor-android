# similFranz Monitor per Android

[![DOI](https://zenodo.org/badge/DOI/10.5281/zenodo.24563982.svg)](https://doi.org/10.5281/zenodo.24563982)

Parte dell'**ecosistema similFranz** · [tutti gli strumenti](https://franz8787.github.io/similfranz/) · 🇬🇧 [Read in English](README.en.md)

**In mano è un defibrillatore, non un tablet.**

Due tablet Android™ diventano un monitor-defibrillatore da simulazione e la sua cabina di regia, per formatori,
istruttori e facilitatori di simulazione sanitaria. Open source: nessun abbonamento, nessun account, nessun costo ricorrente.

<p align="center">
  <img src="docs/img/render_monitor_controller.jpg" width="80%" alt="Render del monitor nel guscio stampato, con il layout extraH sullo schermo e i tasti di accensione, CARICA e SCARICA segnati a colori; davanti il tablet controller">
</p>

> **Solo per la simulazione sanitaria.** Non è un dispositivo medico, non misura né eroga nulla: mai su persone o per decisioni cliniche.

## In breve

| | |
|---|---|
| **Ti serve** | due tablet Android™ 8 o successivi; l'ideale è il Samsung® Galaxy® Tab Active2 |
| **Facoltativo** | una stampante 3D per il guscio con maniglia e tasti, un computer per la regia web |
| **Impegno** | 🟢 facile · mezz'ora · nessun jailbreak |
| **Costo** | i tablet che hai già (o usati), circa mezzo chilo di PLA, inserti a caldo e viti per il guscio |
| **Rete** | nessuna: i due tablet si collegano direttamente (Wi-Fi Direct®) |

## Avvio rapido

1. Dalla pagina [Releases](https://github.com/Franz8787/similfranz-monitor-android/releases) scarica i due APK:
   `similfranz-monitor-<versione>.apk` e `similfranz-controller-<versione>.apk`.
2. Installa il monitor sul primo tablet e il controller sul secondo; al primo avvio concedi i permessi richiesti.
3. Sul monitor apri il menu **☰ → Informazioni e collegamenti** e leggi il **PIN** (6 cifre).
4. Sul controller tocca il monitor nell'elenco e scrivi il PIN: basta il Wi-Fi® acceso su entrambi.
5. Installazione dal computer, tasti del guscio, problemi: [docs/02-installazione.md](docs/02-installazione.md).

Con **Claude Code™** puoi farti guidare: apri questa cartella e chiedi «installa similFranz sui miei tablet» ([CLAUDE.md](CLAUDE.md)).
Che cosa cambia tra le versioni: [registro delle versioni](CHANGELOG.md).

## Che cosa fa

- **Il monitor.** Tre layout originali: **ICU**, **extraH** (emergenza territoriale, con ECG a 12 derivazioni e
  trasmissione simulata alla Centrale Operativa) e **DAE** con voce guida, più i tuoi layout personalizzati. Ritmi,
  SpO₂, pressione, capnografia, defibrillazione, cardioversione e pacing, legati da un modello fisiologico.
- **Tasti veri.** I tasti fisici del tablet diventano ACCENSIONE, CARICA e SCARICA: chi defibrilla guarda il paziente e
  la squadra, non lo schermo, e il dito trova il tasto al tatto ([perché](docs/monitor.md#perché-tasti-veri)).
- **Il controller.** Collegamento diretto con PIN, valori subito o con una transizione, scenari a fasi, esito di ogni
  scarica deciso da te, volume del monitor a distanza, registro e verbale di debriefing in PDF.
- **Insieme.** Ogni tocco sul controller cambia il monitor in tempo reale, come cambierebbe il paziente
  ([video](docs/img/insieme_video.mp4)).
- **La sala in diretta.** Fotocamera e microfono del monitor in diretta sul controller: puoi condurre da un'altra
  stanza. Nulla viene registrato; serve il consenso dei partecipanti (GDPR).
- **La regia web.** Dal browser di un computer sulla stessa rete: indirizzo e PIN, nessuna installazione.
- **Il guscio.** Stampabile in 3D, con maniglia, schermo inclinato e borsa per le sonde: [stampa3d/](stampa3d/).

**Videotutorial (circa 9 minuti e mezzo)**, dal primo collegamento al debriefing, con le pause «prova tu»:

[![Videotutorial: i due tablet](docs/video/videotutorial_poster.jpg)](https://franz8787.github.io/similfranz-monitor-android/#videotutorial)

## Da dove partire

| Voglio… | Leggi |
|---|---|
| installare le app sui tablet | [docs/02-installazione.md](docs/02-installazione.md) |
| vedere come si usa, in video | [videotutorial sulla pagina del progetto](https://franz8787.github.io/similfranz-monitor-android/#videotutorial) |
| usarlo in un corso | [docs/03-uso.md](docs/03-uso.md) |
| un esempio completo di scenario | [docs/04-caso-d-uso.md](docs/04-caso-d-uso.md) |
| usare i tasti fisici, bloccare lo schermo, regolare il volume dal guscio | [docs/monitor.md](docs/monitor.md#tasti-fisici-del-tablet-e-schermo) |
| dedicare il tablet solo alla simulazione (facoltativo) | [docs/ottimizzazione.md](docs/ottimizzazione.md) |
| conoscere ogni schermata del monitor | [docs/monitor.md](docs/monitor.md) |
| conoscere ogni tasto del controller | [docs/controller.md](docs/controller.md) |
| usare la regia web dal computer | [docs/regia-web.md](docs/regia-web.md) |
| creare un mio layout | [docs/layout-personalizzati.md](docs/layout-personalizzati.md) |
| stampare il guscio | [stampa3d/](stampa3d/) |
| sapere come è stato verificato | [revisioni/](revisioni/) e [stampa3d/](stampa3d/) |

## Verifiche

- **Clinica.** Revisioni specialistiche **simulate con l'intelligenza artificiale** (Claude Code nei ruoli di esperto di
  simulazione, anestesista-rianimatore, cardiologo, elettrofisiologo, infermiere di area critica e altri), guidate e
  verificate dall'autore: 44 correzioni, ognuna con il suo test ([revisioni/](revisioni/)). Non sono una validazione clinica.
- **Software.** Oltre mille test automatici del cuore del simulatore (`cd monitor && ./gradlew :core-tests:run`).
- **Guscio.** Stabilità, montabilità e mesh: [stampa3d/verifiche/VERIFICHE.md](stampa3d/verifiche/VERIFICHE.md). Simulazioni, non una certificazione.

## Fallo tuo

Costruiscilo, adattalo ai tuoi scenari e racconta che cosa hai migliorato: apri una
[issue](https://github.com/Franz8787/similfranz-monitor-android/issues) o proponi una modifica. Come è organizzato il
codice e come contribuire: [CONTRIBUTING.md](CONTRIBUTING.md).

Nell'ecosistema anche il [monitor-defibrillatore per iPad®](https://github.com/Franz8787/similfranz-monitor)
e il [saturimetro su iPod touch®](https://github.com/Franz8787/similfranz-saturimetro).

## Come citarlo

Usalo liberamente in un corso, un poster, una tesi o un articolo: è nato per questo. La citazione è pronta con il
pulsante **Cite this repository** (file [`CITATION.cff`](CITATION.cff)); ogni versione è archiviata su
[Zenodo](https://zenodo.org) con un DOI permanente che punta sempre all'ultima versione.

> Palmisano, F. (2026). *similFranz Monitor per Android: simulatore di monitor-defibrillatore guidato dal facilitatore,
> su tablet riutilizzati, per la simulazione sanitaria*. Zenodo. https://doi.org/10.5281/zenodo.24563982

## Licenze, marchi e responsabilità

- Codice e documentazione: [GPL-3.0](LICENSE). Modelli 3D: [CC BY-NC 4.0](stampa3d/LICENSE). Materiale di terzi:
  [CREDITI.md](CREDITI.md); la figura del paziente della regia web (`body.svg`) resta sotto **CC BY-SA 4.0**.
- Software e modelli forniti «così come sono», senza garanzie. Installazione, stampa 3D e montaggio sono sotto la
  responsabilità di chi li esegue.
- **Privacy**: se usi la Sala o scrivi nomi nel verbale, informa i partecipanti e raccogli il loro consenso secondo il
  GDPR e le regole della tua struttura. Il progetto non invia dati a nessun server.
- I layout sono originali e non riproducono dispositivi in commercio. Progetto indipendente, non affiliato né approvato
  dai titolari dei marchi citati né da alcun produttore di monitor o defibrillatori. Samsung® e Galaxy® sono marchi di
  Samsung Electronics Co., Ltd.; Android™ di Google LLC; Wi-Fi® e Wi-Fi Direct® di Wi-Fi Alliance; Claude™ di
  Anthropic, PBC; GitHub® di GitHub, Inc.; iPad® e iPod touch® di Apple Inc.

Grazie a **FraPizz**, il collega che ha messo a disposizione i due tablet Android su cui questo progetto è nato e cresciuto.

© 2026 Francesco Palmisano (ilFranz) · [ORCID 0009-0009-9368-0212](https://orcid.org/0009-0009-9368-0212).
Sviluppato con l'aiuto di Claude Code, sotto la guida e la verifica dell'autore.
