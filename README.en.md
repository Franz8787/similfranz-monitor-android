# similFranz Monitor for Android

[![DOI](https://zenodo.org/badge/DOI/10.5281/zenodo.24563982.svg)](https://doi.org/10.5281/zenodo.24563982)

Part of the **similFranz ecosystem** · [all the tools](https://franz8787.github.io/similfranz/) · 🇮🇹 [Leggi in italiano](README.md)

**In your hands it's a defibrillator, not a tablet.**

Two Android™ tablets become a simulated monitor-defibrillator and its control room, for simulation educators,
instructors and facilitators in healthcare simulation. Open source: no subscription, no account, no recurring costs.

<p align="center">
  <img src="docs/img/render_monitor_controller.jpg" width="80%" alt="Render of the monitor in its printed case, with the extraH layout on screen and colour-coded power, CHARGE and SHOCK buttons; the controller tablet in front">
</p>

> **For healthcare simulation only.** It is not a medical device, measures and delivers nothing: never use it on people or for clinical decisions.

## At a glance

| | |
|---|---|
| **You need** | two tablets running Android™ 8 or later; ideally the Samsung® Galaxy® Tab Active2 |
| **Optional** | a 3D printer for the case with handle and buttons, a computer for the web control room |
| **Effort** | 🟢 easy · half an hour · no jailbreak |
| **Cost** | the tablets you already have (or second-hand ones), about half a kilo of PLA, heat-set inserts and screws for the case |
| **Network** | none: the two tablets connect directly (Wi-Fi Direct®) |

## Quick start

1. From the [Releases](https://github.com/Franz8787/similfranz-monitor-android/releases) page download the two APKs:
   `similfranz-monitor-<version>.apk` and `similfranz-controller-<version>.apk`.
2. Install the monitor on the first tablet and the controller on the second; grant the permissions on first launch.
3. On the monitor open the **☰ → Informazioni e collegamenti** (Info and connections) menu and read the 6-digit **PIN**.
4. On the controller tap the monitor in the list and type the PIN: Wi-Fi® switched on on both is all it takes.
5. Installing from a computer, case buttons, troubleshooting: [docs/02-installazione.md](docs/02-installazione.md).

With **Claude Code™** you can be guided step by step: open this folder and ask "install similFranz on my tablets" ([CLAUDE.md](CLAUDE.md)).
What changes between versions: [changelog](CHANGELOG.md).

## What it does

- **The monitor.** Three original layouts: **ICU**, **extraH** (prehospital emergency, with 12-lead ECG and simulated
  transmission to the dispatch centre) and **DAE** (AED) with voice prompts, plus your own custom layouts. Rhythms, SpO₂,
  blood pressure, capnography, defibrillation, cardioversion and pacing, tied together by a physiological model.
- **Real buttons.** The tablet's physical keys become POWER, CHARGE and SHOCK: whoever defibrillates watches the patient
  and the team, not the screen, and finds the button by touch ([why](docs/monitor.md#perché-tasti-veri)).
- **The controller.** Direct PIN pairing, values applied instantly or over a transition, phased scenarios, the outcome
  of every shock decided by you, remote monitor volume, event log and PDF debriefing record.
- **Together.** Every tap on the controller changes the monitor in real time, as the patient would
  ([video](docs/img/insieme_video.mp4)).
- **Live room view.** The monitor's camera and microphone stream live to the controller, so you can run the scenario
  from another room. Nothing is recorded; participants' consent is required (GDPR).
- **Web control room.** From a browser on a computer on the same network: address and PIN, nothing to install.
- **The case.** 3D-printable, with handle, tilted screen and a bag for the probes: [stampa3d/](stampa3d/).

**Video tutorial (about 9½ minutes, in Italian)**, from first pairing to debriefing, with "try it yourself" pauses:

[![Video tutorial: the two tablets](docs/video/videotutorial_poster.jpg)](https://franz8787.github.io/similfranz-monitor-android/#videotutorial)

## Where to start

Detailed guides are in Italian.

| I want to… | Read |
|---|---|
| install the apps on the tablets | [docs/02-installazione.md](docs/02-installazione.md) |
| see how it works, on video | [video tutorial on the project page](https://franz8787.github.io/similfranz-monitor-android/#videotutorial) |
| use it in a course | [docs/03-uso.md](docs/03-uso.md) |
| follow a complete scenario example | [docs/04-caso-d-uso.md](docs/04-caso-d-uso.md) |
| use the physical keys, lock the screen, adjust volume from the case | [docs/monitor.md](docs/monitor.md#tasti-fisici-del-tablet-e-schermo) |
| dedicate the tablet to simulation only (optional) | [docs/ottimizzazione.md](docs/ottimizzazione.md) |
| learn every monitor screen | [docs/monitor.md](docs/monitor.md) |
| learn every controller button | [docs/controller.md](docs/controller.md) |
| use the web control room from a computer | [docs/regia-web.md](docs/regia-web.md) |
| create my own layout | [docs/layout-personalizzati.md](docs/layout-personalizzati.md) |
| print the case | [stampa3d/](stampa3d/) |
| know how it was verified | [revisioni/](revisioni/) and [stampa3d/](stampa3d/) |

## Verification

- **Clinical.** Specialist reviews **simulated with artificial intelligence** (Claude Code in the roles of simulation
  expert, anaesthesiologist-intensivist, cardiologist, electrophysiologist, critical care nurse and others), led and
  checked by the author: 44 fixes, each with its own test ([revisioni/](revisioni/)). They are not a clinical validation.
- **Software.** Over a thousand automated tests of the simulator core (`cd monitor && ./gradlew :core-tests:run`).
- **Case.** Stability, assembly and mesh checks: [stampa3d/verifiche/VERIFICHE.md](stampa3d/verifiche/VERIFICHE.md). Simulations, not a certification.

## Make it yours

Build it, adapt it to your scenarios and tell us what you improved: open an
[issue](https://github.com/Franz8787/similfranz-monitor-android/issues) or propose a change. How the code is organised
and how to contribute: [CONTRIBUTING.md](CONTRIBUTING.md).

Also in the ecosystem: the [monitor-defibrillator for iPad®](https://github.com/Franz8787/similfranz-monitor)
and the [pulse oximeter on iPod touch®](https://github.com/Franz8787/similfranz-saturimetro).

## How to cite

Use it freely in a course, a poster, a thesis or a paper: that is what it was made for. The citation is ready under
the **Cite this repository** button (file [`CITATION.cff`](CITATION.cff)); every version is archived on
[Zenodo](https://zenodo.org) with a permanent DOI that always points to the latest version.

> Palmisano, F. (2026). *similFranz Monitor per Android: simulatore di monitor-defibrillatore guidato dal facilitatore,
> su tablet riutilizzati, per la simulazione sanitaria*. Zenodo. https://doi.org/10.5281/zenodo.24563982

## Licences, trademarks and liability

- Code and documentation: [GPL-3.0](LICENSE). 3D models: [CC BY-NC 4.0](stampa3d/LICENSE). Third-party material:
  [CREDITI.md](CREDITI.md); the patient figure in the web control room (`body.svg`) remains under **CC BY-SA 4.0**.
- Software and models are provided "as is", without warranty. Installation, 3D printing and assembly are the
  responsibility of whoever carries them out.
- **Privacy**: if you use the live room view or write names in the record, inform participants and obtain their consent
  under the GDPR and your institution's rules. The project sends no data to any server.
- The layouts are original and do not reproduce any commercial device. Independent project, not affiliated with or
  endorsed by the owners of the trademarks mentioned or by any monitor or defibrillator manufacturer. Samsung® and
  Galaxy® are trademarks of Samsung Electronics Co., Ltd.; Android™ of Google LLC; Wi-Fi® and Wi-Fi Direct® of Wi-Fi
  Alliance; Claude™ of Anthropic, PBC; GitHub® of GitHub, Inc.; iPad® and iPod touch® of Apple Inc.

Thanks to **FraPizz**, the colleague who provided the two Android tablets on which this project was born and grew.

© 2026 Francesco Palmisano (ilFranz) · [ORCID 0009-0009-9368-0212](https://orcid.org/0009-0009-9368-0212).
Developed with the help of Claude Code, under the author's direction and review.
