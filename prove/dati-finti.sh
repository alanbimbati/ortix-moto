#!/usr/bin/env bash
# Dati finti per le prove. Tutte le coordinate stanno nella zona finta
# (lat 45.00–45.20, lon 9.00–9.40) e non sono posti di nessuno.
# Uso: prove/dati-finti.sh semina  -> tre sessioni finte nell'archivio dell'app installata (serve adb root)
#      prove/dati-finti.sh giro [secondi]  -> un percorso GPS simulato, un punto al secondo
set -euo pipefail
SERIALE="${SERIALE:-emulator-5616}"; ADB="${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb -s $SERIALE"
PACCHETTO=com.velocitrack.app
DB=/data/data/$PACCHETTO/databases/velocitrack.db

semina() {
  $ADB root >/dev/null; sleep 2
  $ADB shell am force-stop $PACCHETTO
  local sql; sql="$(mktemp)"
  {
    echo "BEGIN;"
    # Inizi finti: 2026-03-01 09:00:00, 2026-03-08 15:30:00, 2026-03-15 10:15:00 UTC
    local n=0 t0
    for t0 in 1772355600000 1772983800000 1773569700000; do
      n=$((n + 1)); local punti=$((60 + n * 30))
      echo "INSERT INTO sessions (startedAtMs,endedAtMs,durationMs,distanceKm,maxSpeedKmh,avgSpeedKmh,maxLeanRightDeg,maxLeanLeftDeg,maxAccelG,maxBrakeG)
            VALUES ($t0,$((t0 + punti * 1000)),$((punti * 1000)),$n.$((n * 2))5,$((70 + n * 11)).5,$((40 + n * 3)).25,$((25 + n * 4)).5,$((22 + n * 3)).0,0.4$n,0.6$n);"
      awk -v n="$n" -v t0="$t0" -v punti="$punti" 'BEGIN {
        for (i = 0; i < punti; i++) {
          a = i / punti * 6.2832
          lat = 45.10 + 0.004 * n * sin(a); lon = 9.20 + 0.006 * n * sin(2 * a) / 2 + 0.01 * n
          v = 45 + 30 * sin(a * 3); piega = 28 * sin(a * 4)
          printf "INSERT INTO telemetry_samples (sessionId,timestampMs,latitude,longitude,speedKmh,leanAngleDeg,accelG) VALUES ((SELECT max(id) FROM sessions),%d,%.6f,%.6f,%.1f,%.1f,%.2f);\n",
            t0 + i * 1000, lat, lon, v, piega, 0.3 * cos(a * 5)
        }
      }'
    done
    echo "COMMIT;"
  } >"$sql"
  $ADB push "$sql" /data/local/tmp/semina.sql >/dev/null; rm -f "$sql"
  $ADB shell "sqlite3 $DB < /data/local/tmp/semina.sql && rm /data/local/tmp/semina.sql"
  $ADB shell "chown \$(stat -c %u:%g /data/data/$PACCHETTO) $DB*; restorecon -R /data/data/$PACCHETTO/databases" || true
  $ADB shell "sqlite3 $DB 'SELECT count(*) FROM sessions; SELECT count(*) FROM telemetry_samples;'"
}

giro() {
  local secondi="${1:-90}" i
  for i in $(seq 0 "$secondi"); do
    # Un anello finto percorso a circa 50–90 km/h (geo fix vuole: lon lat quota satelliti nodi).
    read -r lon lat nodi < <(awk -v i="$i" -v n="$secondi" 'BEGIN {
      a = i / n * 6.2832; printf "%.6f %.6f %.1f\n", 9.25 + 0.012 * sin(a), 45.12 + 0.008 * (1 - cos(a)), (70 + 20 * sin(a * 3)) / 1.852 }')
    $ADB emu geo fix "$lon" "$lat" 120 10 "$nodi" >/dev/null
    sleep 1
  done
}

"$@"
