#!/usr/bin/env bash
# Controlla che ciò che va in pubblico non porti con sé cose private.
# Uso: strumenti/controlla-pubblico.sh [file.apk | file.zip | cartella] ...
# Senza argomenti controlla i sorgenti di questo repo (file seguiti e nuovi, non quelli ignorati).
#
# Cerca: chiavi e password, percorsi della cartella personale, nome utente e nome del PC,
# coordinate fuori dalla zona finta, posizioni dentro le immagini, e nell'APK anche
# servizi Google, acquisti, permesso di rete e firma.
# Non sa leggere ciò che si vede in una schermata: quelle vanno guardate a occhio.
set -uo pipefail
radice="$(cd "$(dirname "$0")/.." && pwd)"

# Zona finta: tutte le coordinate di prove ed esempi devono stare qui dentro.
LAT_MIN=45.00; LAT_MAX=45.20; LON_MIN=9.00; LON_MAX=9.40
# Firma attesa dell'APK (certificato pubblico, lo stesso della 0.1.0).
FIRMA="1518d6a770bd4414783054aa29794559351c022815922c09e27cd012bb680bb7"

errori=0
guasto() { echo "  NO  $*"; errori=$((errori + 1)); }
bene() { echo "  ok  $*"; }

# Parole private di questo computer, lette al momento: nello script non ce n'è nessuna.
privati=()
for p in "$(id -un 2>/dev/null)" "$(basename "${HOME:-/x}")" "$(hostname 2>/dev/null)"; do
  [ "${#p}" -ge 4 ] && privati+=("$p")
done
casa='/ho''me/[A-Za-z0-9._-]+|/Us''ers/[A-Za-z0-9._-]+|C:\\\\Us''ers'
segreti='BEGIN [A-Z ]*PRIVATE KEY|(store|key)Password[[:space:]]*[=:][[:space:]]*["'"'"'][^"'"'"']+|nsec1[a-z0-9]{20,}|gh[pousr]_[A-Za-z0-9]{20,}|AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{30,}'

cerca_testo() { # cartella, descrizione
  local dove="$1" che="$2" trovato
  trovato="$(grep -rIlE "$casa" "$dove" 2>/dev/null | head -5)"
  [ -n "$trovato" ] && guasto "$che: percorsi di una cartella personale in: $trovato" || bene "$che: nessun percorso personale"
  trovato="$(grep -rIlE "$segreti" "$dove" 2>/dev/null | head -5)"
  [ -n "$trovato" ] && guasto "$che: chiavi o password in: $trovato" || bene "$che: nessuna chiave o password"
  trovato="$(find "$dove" -type f \( -name '*.jks' -o -name '*.keystore' -o -name '*.pass' -o -name '*.p12' \
      -o -name '*.pem' -o -name 'signing.properties' -o -name 'keystore.properties' -o -name 'local.properties' -o -name '.env*' \) | head -5)"
  [ -n "$trovato" ] && guasto "$che: file di chiavi o locali: $trovato" || bene "$che: nessun file di chiavi"
  local p
  for p in "${privati[@]}"; do
    trovato="$(grep -rilF -- "$p" "$dove" 2>/dev/null | head -5)"
    [ -n "$trovato" ] && guasto "$che: nome utente o del PC in: $trovato"
  done
  [ "${#privati[@]}" -gt 0 ] && bene "$che: cercati ${#privati[@]} nomi di questo computer"
}

cerca_coordinate() { # cartella, descrizione
  local dove="$1" che="$2" fuori
  # Coppie «lat, lon» o lat="…" lon="…" con almeno 3 decimali, in file di prova, esempi e tracce.
  fuori="$(find "$dove" -type f \( -name '*.gpx' -o -name '*.csv' -o -name '*.json' -o -name '*.md' -o -name '*.kt' \
        -o -name '*.sh' -o -name '*.txt' -o -name '*.geojson' -o -name '*.kml' \) -not -path '*/build/*' -print0 |
    xargs -0 -r grep -HnoE '(lat(itude)?"?[[:space:]]*[=:][[:space:]]*"?-?[0-9]{1,2}\.[0-9]{3,}"?[,[:space:]]+"?lon(gitude)?"?[[:space:]]*[=:][[:space:]]*"?-?[0-9]{1,3}\.[0-9]{3,})|(-?[0-9]{1,2}\.[0-9]{4,},[[:space:]]*-?[0-9]{1,3}\.[0-9]{4,})|(geo fix[[:space:]]+-?[0-9]{1,3}\.[0-9]{3,}[[:space:]]+-?[0-9]{1,2}\.[0-9]{3,})' 2>/dev/null |
    awk -v a="$LAT_MIN" -v b="$LAT_MAX" -v c="$LON_MIN" -v d="$LON_MAX" '{
      riga = $0; n = 0
      while (match(riga, /-?[0-9]+\.[0-9]+/)) { v[++n] = substr(riga, RSTART, RLENGTH) + 0; riga = substr(riga, RSTART + RLENGTH) }
      if (n < 2) next
      lat = v[n-1]; lon = v[n]
      if ($0 ~ /geo fix/) { lat = v[n]; lon = v[n-1] }
      if (lat < a || lat > b || lon < c || lon > d) print $0
    }' | head -5)"
  [ -n "$fuori" ] && guasto "$che: coordinate fuori dalla zona finta ($LAT_MIN–$LAT_MAX, $LON_MIN–$LON_MAX): $fuori" \
    || bene "$che: coordinate solo nella zona finta"
}

cerca_immagini() { # cartella, descrizione
  local dove="$1" che="$2" f male=""
  while IFS= read -r -d '' f; do
    if LC_ALL=C grep -qaE 'GPSLatitude|GPSLongitude|exif:GPS|Exif.{0,4}II\*|Exif.{0,4}MM.\*' "$f"; then male="$male $f"; fi
  done < <(find "$dove" -type f \( -iname '*.png' -o -iname '*.jpg' -o -iname '*.jpeg' -o -iname '*.webp' \) -not -path '*/build/*' -print0)
  [ -n "$male" ] && guasto "$che: immagini con dati EXIF o posizione:$male" || bene "$che: immagini senza EXIF"
}

controlla_cartella() {
  cerca_testo "$1" "$2"; cerca_coordinate "$1" "$2"; cerca_immagini "$1" "$2"
}

controlla_sorgenti() {
  echo "Sorgenti di $radice"
  local tmp; tmp="$(mktemp -d)"
  if git -C "$radice" rev-parse --git-dir >/dev/null 2>&1; then
    git -C "$radice" ls-files -co --exclude-standard -z | (cd "$radice" && xargs -0 -r cp --parents -t "$tmp" 2>/dev/null)
  else
    cp -r "$radice/." "$tmp/"
  fi
  controlla_cartella "$tmp" "sorgenti"
  rm -rf "$tmp"
}

controlla_zip() {
  echo "Archivio $1"
  local tmp; tmp="$(mktemp -d)"
  unzip -q "$1" -d "$tmp" || guasto "non si apre"
  controlla_cartella "$tmp" "zip"
  [ -n "$(find "$tmp" -name .git -o -name build -type d | head -1)" ] && guasto "zip: contiene .git o build" || bene "zip: senza storia né prodotti di compilazione"
  rm -rf "$tmp"
}

controlla_apk() {
  echo "APK $1"
  local tmp; tmp="$(mktemp -d)"
  unzip -q "$1" -d "$tmp" || guasto "non si apre"
  local p trovato
  # I file .dex e .arsc sono binari: si cercano le stringhe dentro.
  # «runner» è la macchina pubblica che compila MapLibre, non un computer nostro: resta nella sua libreria.
  trovato="$(grep -raohE "$casa" "$tmp" | grep -vxF '/ho''me/runner' | sort -u | head -5)"
  [ -n "$trovato" ] && guasto "apk: percorsi di una cartella personale in: ${trovato//$tmp\//}" || bene "apk: nessun percorso personale"
  for p in "${privati[@]}"; do
    trovato="$(grep -rlaiF -- "$p" "$tmp" | head -5)"
    [ -n "$trovato" ] && guasto "apk: nome utente o del PC in: ${trovato//$tmp\//}"
  done
  trovato="$(grep -rlaE "$segreti" "$tmp" | head -5)"
  [ -n "$trovato" ] && guasto "apk: chiavi o password in: ${trovato//$tmp\//}" || bene "apk: nessuna chiave o password"
  for p in 'com/google/android/gms' 'com/android/billingclient' 'com/google/firebase' 'com/android/vending/billing' 'io/ktor' 'play-services'; do
    if grep -rqaF -- "$p" "$tmp"; then guasto "apk: contiene $p"; fi
  done
  bene "apk: cercati servizi Google, acquisti e rete (ktor)"

  local sdk attrezzi
  sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  [ -z "$sdk" ] && [ -f "$radice/local.properties" ] && sdk="$(sed -n 's/^sdk\.dir=//p' "$radice/local.properties")"
  attrezzi="$(ls -d "$sdk"/build-tools/* 2>/dev/null | sort -V | tail -1)"
  if [ -x "$attrezzi/aapt2" ]; then
    local permessi; permessi="$("$attrezzi/aapt2" dump permissions "$1" 2>/dev/null)"
    for p in android.permission.INTERNET com.android.vending.BILLING android.permission.ACCESS_NETWORK_STATE \
             com.google.android.gms.permission.AD_ID android.permission.READ_EXTERNAL_STORAGE android.permission.MANAGE_EXTERNAL_STORAGE; do
      echo "$permessi" | grep -qF "'$p'" && guasto "apk: chiede il permesso $p"
    done
    bene "apk: permessi: $(echo "$permessi" | sed -n "s/.*name='android.permission.\([A-Z_]*\)'.*/\1/p" | sort -u | tr '\n' ' ')"
    local firma; firma="$("$attrezzi/apksigner" verify --print-certs "$1" 2>/dev/null | sed -n 's/^.*[Ss]igner.*certificate SHA-256 digest: //p' | sort -u | head -1)"
    [ "$firma" = "$FIRMA" ] && bene "apk: firma attesa" || guasto "apk: firma diversa da quella attesa (${firma:-assente})"
  else
    guasto "apk: SDK Android non trovato, permessi e firma non controllati"
  fi
  rm -rf "$tmp"
}

[ $# -eq 0 ] && controlla_sorgenti
for cosa in "$@"; do
  case "$cosa" in
    *.apk) controlla_apk "$cosa" ;;
    *.zip) controlla_zip "$cosa" ;;
    *) [ -d "$cosa" ] && { echo "Cartella $cosa"; controlla_cartella "$cosa" "cartella"; } || guasto "$cosa: non so che cosa sia" ;;
  esac
done

if [ "$errori" -gt 0 ]; then echo "NON PUBBLICARE: $errori problemi."; exit 1; fi
echo "Tutto a posto. Le schermate vanno comunque guardate a occhio."
