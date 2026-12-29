#!/usr/bin/env bash
# Emulatore AOSP (senza Google) solo per Ortix Moto, con guardia sulla memoria di qemu.
# Uso: prove/emulatore.sh avvia | spegni | guardia
set -uo pipefail
AVD=ortix_moto_aosp; PORTA=5616; SERIALE="emulator-$PORTA"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"; ADB="$SDK/platform-tools/adb"
STATO="${XDG_CACHE_HOME:-$HOME/.cache}/ortix-moto"; mkdir -p "$STATO"

mio() { pgrep -f "qemu-system.*-avd $AVD " | head -1; }

avvia() {
  [ -n "$(mio)" ] && { echo "già acceso"; return; }
  nohup "$SDK/emulator/emulator" -avd "$AVD" -port "$PORTA" -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader_indirect -memory 2048 -cores 2 >"$STATO/emulatore.log" 2>&1 &
  "$ADB" -s "$SERIALE" wait-for-device
  until [ "$("$ADB" -s "$SERIALE" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 3; done
  "$ADB" -s "$SERIALE" shell settings put global window_animation_scale 0
  "$ADB" -s "$SERIALE" shell settings put global transition_animation_scale 0
  "$ADB" -s "$SERIALE" shell settings put global animator_duration_scale 0
  echo "acceso: $SERIALE"
}

spegni() {
  "$ADB" -s "$SERIALE" emu kill >/dev/null 2>&1; sleep 3
  p="$(mio)"; [ -n "$p" ] && kill "$p"
  echo "spento"
}

# Ogni minuto: sopra 6 GB di memoria qemu viene riavviato.
guardia() {
  while sleep 60; do
    p="$(mio)"; [ -z "$p" ] && exit 0
    kb="$(awk '/VmRSS/{print $2}' "/proc/$p/status" 2>/dev/null || echo 0)"
    if [ "$kb" -gt 6291456 ]; then echo "$(date -Is) qemu a $((kb/1024)) MB: riavvio" >>"$STATO/guardia.log"; spegni; avvia; fi
  done
}

"${1:-avvia}"
