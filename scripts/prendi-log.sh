#!/bin/bash
# Scarica il registro tecnico di similFranz da TUTTI i tablet collegati (USB o adb via Wi-Fi) in una cartella datata.
# Uso: scripts/prendi-log.sh [cartella di destinazione]      (di serie: ./log-similfranz-AAAA-MM-GG_hhmmss)
# Cosa prende, per ogni tablet e per ogni app (monitor, controller):
#   /sdcard/Documents/similFranz/log/<monitor|controller>/   (AAAA-MM-GG.log, crash_*.txt, LEGGIMI.txt)
#   /sdcard/Android/data/it.simulafranz.<app>/files/log/     (ripiego se l'app non ha il permesso di scrivere in Documenti)
# Il registro resta sul tablet (niente viene cancellato). Non contiene dati dei partecipanti, nomi, testi liberi né PIN.
# Senza computer: app «I miei file» del tablet › Memoria interna › Documents › similFranz › log, oppure via cavo USB dal Mac.
set -u
R="$(cd "$(dirname "$0")/.." && pwd)"
export SF_MON="${SF_MON:-nessuno}"; source "$R/scripts/env.sh"
OUT="${1:-$PWD/log-similfranz-$(date +%Y-%m-%d_%H%M%S)}"
mkdir -p "$OUT"
DEV="$(adb devices | awk 'NR>1 && $2=="device" {print $1}')"
[ -n "$DEV" ] || { echo "Nessun tablet collegato (adb devices)."; exit 1; }
for S in $DEV; do
  MOD="$(adb -s "$S" shell getprop ro.product.model | tr -d '\r')"
  NOME="$(echo "${MOD}_$S" | tr ':/ ' '___')"
  for APP in monitor controller; do
    for SRC in "/sdcard/Documents/similFranz/log/$APP" "/sdcard/Android/data/it.simulafranz.$APP/files/log"; do
      # il ripiego va in una sottocartella a parte: stessi nomi di file (AAAA-MM-GG.log), non deve sovrascrivere Documenti
      D="$OUT/$NOME/$APP"; case "$SRC" in /sdcard/Android/*) D="$D/ripiego-Android-data";; esac
      if adb -s "$S" shell "[ -d '$SRC' ] && ls '$SRC'" 2>/dev/null | grep -q .; then
        mkdir -p "$D"
        adb -s "$S" pull "$SRC/." "$D/" >/dev/null 2>&1 && echo "$S ($MOD) $APP: $(ls "$D" | grep -v ripiego | wc -l | tr -d ' ') file da $SRC"
      fi
    done
  done
done
echo "Registri in: $OUT"
