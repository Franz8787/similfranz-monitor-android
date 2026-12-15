#!/bin/bash
# Installa un'app sul tablet collegato con il cavo USB (Debug USB attivo), dà i permessi e la apre.
# Uso: scripts/installa.sh monitor|controller [file.apk]
#   senza file.apk usa apk/similfranz-<app>.apk (scaricato dalla Release o creato da scripts/compila.sh)
# Con più tablet collegati: ANDROID_SERIAL=<seriale> scripts/installa.sh ...   (seriali: adb devices)
set -e
R="$(cd "$(dirname "$0")/.." && pwd)"; source "$R/scripts/env.sh"
APP="$1"; case "$APP" in monitor|controller) ;; *) echo "Uso: scripts/installa.sh monitor|controller [file.apk]" >&2; exit 1;; esac
APK="${2:-$R/apk/similfranz-$APP.apk}"
[ -f "$APK" ] || { echo "Non trovo $APK: scaricalo dalla Release oppure lancia scripts/compila.sh" >&2; exit 1; }
n=$(adb devices | grep -c -E '\sdevice$' || true)
[ "$n" = 0 ] && { echo "Nessun tablet: collega il cavo, attiva Debug USB e tocca «Consenti» sul tablet" >&2; exit 1; }
[ "$n" -gt 1 ] && [ -z "$ANDROID_SERIAL" ] && { echo "Più tablet collegati: scegli con ANDROID_SERIAL=<seriale> (vedi adb devices)" >&2; exit 1; }
PKG=it.simulafranz.$APP
adb install -r "$APK"
SDK="$(adb shell getprop ro.build.version.sdk | tr -d '\r')"; SDK="${SDK:-28}"
# Wi-Fi Direct: posizione fino ad Android 12 (il monitor la usa anche per l'elenco delle reti), da Android 13
# «Dispositivi Wi-Fi nelle vicinanze»
if [ "$APP" = monitor ] || [ "$SDK" -le 32 ]; then
  adb shell pm grant $PKG android.permission.ACCESS_FINE_LOCATION || true
  [ "$SDK" -ge 31 ] && { adb shell pm grant $PKG android.permission.ACCESS_COARSE_LOCATION || true; }
fi
[ "$SDK" -ge 33 ] && { adb shell pm grant $PKG android.permission.NEARBY_WIFI_DEVICES || true; }
# aggiornamento con un clic: l'app può installare il proprio aggiornamento (Android chiede comunque «Installa»)
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow || true
if [ "$APP" = monitor ]; then
  # «Sala» (audio e video in diretta per il controller): si apre solo quando lo chiedi tu dalla regia
  adb shell pm grant $PKG android.permission.CAMERA || true
  adb shell pm grant $PKG android.permission.RECORD_AUDIO || true
  # tasti del guscio: con questo permesso l'app attiva il servizio dei tasti e lo rimette da sola se Android lo toglie
  # (Android 9 lo fa a ogni «Termina» dell'app). Resta negli aggiornamenti. «Blocca schermo» e la disattivazione dei
  # tasti: scripts/tasti-guscio.sh attiva|disattiva
  adb shell pm grant $PKG android.permission.WRITE_SECURE_SETTINGS || true
  SVC=$PKG/$PKG.SFTastiService
  ora="$(adb shell settings get secure enabled_accessibility_services | tr -d '\r')"; [ "$ora" = null ] && ora=""
  senza="$(echo "$ora" | tr ':' '\n' | grep -v -F "$SVC" | grep -v -F "$PKG/.SFTastiService" | grep -v '^$' | paste -sd: - || true)"
  adb shell settings put secure enabled_accessibility_services "${senza:+$senza:}$SVC" || true
  adb shell settings put secure accessibility_enabled 1 || true
  adb shell dumpsys deviceidle whitelist +$PKG >/dev/null 2>&1 || true      # fuori dall'ottimizzazione della batteria
  adb shell cmd appops set $PKG RUN_IN_BACKGROUND allow >/dev/null 2>&1 || true
else
  :
fi
# Storia Sim e registro tecnico in Documenti: permesso solo fino ad Android 10 (da Android 11 non serve)
if [ "$SDK" -le 29 ]; then
  adb shell pm grant $PKG android.permission.WRITE_EXTERNAL_STORAGE || true
  adb shell pm grant $PKG android.permission.READ_EXTERNAL_STORAGE || true
fi
adb shell am start -n $PKG/.MainActivity >/dev/null
echo "OK: similFranz $APP installato e aperto"
