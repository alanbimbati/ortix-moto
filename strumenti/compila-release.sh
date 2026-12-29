#!/usr/bin/env bash
# Compila l'APK di rilascio, lo allinea e lo firma.
#   ORTIX_MOTO_CHIAVE         file .jks con la chiave di firma
#   ORTIX_MOTO_PASSWORD_FILE  file che contiene solo la password
#   ORTIX_MOTO_ALIAS          nome della chiave dentro il file .jks
# La password non passa mai dalla riga di comando né finisce nei messaggi.
# Uso: strumenti/compila-release.sh [cartella di uscita]   (argomenti in più vanno a Gradle con GRADLE_OPZIONI)
set -euo pipefail
cd "$(dirname "$0")/.."

: "${ORTIX_MOTO_CHIAVE:?manca ORTIX_MOTO_CHIAVE}"
: "${ORTIX_MOTO_PASSWORD_FILE:?manca ORTIX_MOTO_PASSWORD_FILE}"
: "${ORTIX_MOTO_ALIAS:?manca ORTIX_MOTO_ALIAS}"
uscita="${1:-build/rilascio}"

sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$sdk" ] && [ -f local.properties ]; then
  sdk="$(sed -n 's/^sdk\.dir=//p' local.properties)"
fi
[ -d "$sdk/build-tools" ] || { echo "SDK Android non trovato: imposta ANDROID_HOME" >&2; exit 1; }
strumenti="$(ls -d "$sdk"/build-tools/* | sort -V | tail -1)"

# shellcheck disable=SC2086
./gradlew ${GRADLE_OPZIONI:-} :app:testDebugUnitTest :app:assembleRelease

versione="$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)"
grezzo="app/build/outputs/apk/release/app-release-unsigned.apk"
mkdir -p "$uscita"
finale="$uscita/OrtixMoto-$versione.apk"
rm -f "$finale" "$finale.idsig"

"$strumenti/zipalign" -P 16 -f 4 "$grezzo" "$uscita/allineato.apk"
"$strumenti/apksigner" sign \
  --ks "$ORTIX_MOTO_CHIAVE" --ks-key-alias "$ORTIX_MOTO_ALIAS" \
  --ks-pass "file:$ORTIX_MOTO_PASSWORD_FILE" \
  --out "$finale" "$uscita/allineato.apk"
rm -f "$uscita/allineato.apk" "$finale.idsig"
"$strumenti/apksigner" verify "$finale"
echo "Firmato: $finale"
sha256sum "$finale" | cut -d' ' -f1
