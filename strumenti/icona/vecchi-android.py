#!/usr/bin/env python3
"""Icone PNG per Android 7 (prima delle icone adattive): le ricava da uscita/moto/icona-512.png.
Serve Pillow. Uso: python3 strumenti/icona/vecchi-android.py  (dopo moto.py)"""
from pathlib import Path
from PIL import Image, ImageDraw

QUI = Path(__file__).resolve().parent
RES = QUI.parent.parent / "app" / "src" / "main" / "res"
grande = Image.open(QUI / "uscita" / "moto" / "icona-512.png").convert("RGBA")
for nome, lato in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
    cartella = RES / f"mipmap-{nome}"
    cartella.mkdir(exist_ok=True)
    icona = grande.resize((lato, lato), Image.LANCZOS)
    icona.save(cartella / "ic_launcher.png", optimize=True)
    maschera = Image.new("L", (lato * 4, lato * 4), 0)
    ImageDraw.Draw(maschera).ellipse((0, 0, lato * 4 - 1, lato * 4 - 1), fill=255)
    tonda = Image.new("RGBA", (lato, lato), (0, 0, 0, 0))
    tonda.paste(icona, (0, 0), maschera.resize((lato, lato), Image.LANCZOS))
    tonda.save(cartella / "ic_launcher_round.png", optimize=True)
print("fatto")
