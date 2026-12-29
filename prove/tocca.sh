#!/usr/bin/env bash
# Tocca nell'emulatore l'elemento che ha quel testo (o lo contiene). Uso: prove/tocca.sh "Testo" [n-esimo]
# Con «--elenco» stampa i testi sullo schermo.
SERIALE="${SERIALE:-emulator-5616}"; ADB="${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb -s $SERIALE"
$ADB shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
$ADB shell cat /sdcard/u.xml | python3 -c '
import re, sys
xml = sys.stdin.read()
nodi = re.findall(r"<node[^>]*?(?:text|content-desc)=\"[^\"]*\"[^>]*>", xml)
voci = []
for n in nodi:
    t = re.search(r" text=\"([^\"]*)\"", n).group(1) or re.search(r"content-desc=\"([^\"]*)\"", n).group(1)
    b = re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", n)
    if t and b:
        x0, y0, x1, y1 = map(int, b.groups()); voci.append((t.replace("&apos;", chr(39)).replace("&#10;", " "), (x0 + x1) // 2, (y0 + y1) // 2))
if sys.argv[1] == "--elenco":
    print("\n".join(v[0] for v in voci)); sys.exit()
trovate = [v for v in voci if v[0] == sys.argv[1]] or [v for v in voci if sys.argv[1] in v[0]]
i = int(sys.argv[2]) - 1 if len(sys.argv) > 2 else 0
if len(trovate) <= i: sys.exit("non trovo: " + sys.argv[1])
print(trovate[i][1], trovate[i][2])
' "$@" | { read -r x y || exit 1; if [ "$1" = "--elenco" ]; then echo "$x $y"; cat; else $ADB shell input tap "$x" "$y"; fi; }
