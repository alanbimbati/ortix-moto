#!/usr/bin/env python3
"""Guida finta nell'emulatore: manda una posizione con velocità al secondo.
Uso: prove/guida-finta.py lat0 lon0 lat1 lon1 kmh [seriale]   (zona inventata delle prove)"""
import math, os, subprocess, sys, time

lat0, lon0, lat1, lon1, kmh = map(float, sys.argv[1:6])
seriale = sys.argv[6] if len(sys.argv) > 6 else "emulator-5616"
adb = os.path.expanduser("~/Android/Sdk/platform-tools/adb")

metri = math.hypot((lat1 - lat0) * 111320, (lon1 - lon0) * 111320 * math.cos(math.radians(lat0)))
passi = max(1, int(metri / (kmh / 3.6)))
for i in range(passi + 1):
    lat = lat0 + (lat1 - lat0) * i / passi; lon = lon0 + (lon1 - lon0) * i / passi
    # «geo fix» vuole longitudine, latitudine, quota, satelliti, velocità in nodi. Non dà la rotta.
    subprocess.run([adb, "-s", seriale, "emu", "geo", "fix", f"{lon:.6f}", f"{lat:.6f}", "100", "9", f"{kmh / 1.852:.1f}"], stdout=subprocess.DEVNULL)
    time.sleep(1)
