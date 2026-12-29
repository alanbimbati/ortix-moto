#!/usr/bin/env python3
"""Copertina 1280x720 nello stile delle altre app Ortix.

Uso: copertina.py <versione> <schermata dietro> <schermata davanti> <uscita.png>
Servono Pillow, il carattere Montserrat installato e l'icona già generata
(strumenti/icona/moto.py). Le schermate devono venire da prove con dati finti.
"""
import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

QUI = Path(__file__).resolve().parent
VERDE, CHIARO, GRIGIO, FONDO = "#8FD86E", "#ECEFE8", "#9AA39A", "#141615"


def carattere(stile, misura):
    percorso = subprocess.run(["fc-match", "-f", "%{file}", f"Montserrat:style={stile}"],
                              capture_output=True, text=True).stdout
    return ImageFont.truetype(percorso, misura)


def telefono(schermata, altezza):
    foto = Image.open(schermata).convert("RGB")
    larghezza = round(foto.width * altezza / foto.height)
    foto = foto.resize((larghezza, altezza), Image.LANCZOS)
    bordo, raggio = 8, 34
    corpo = Image.new("RGBA", (larghezza + 2 * bordo, altezza + 2 * bordo), (0, 0, 0, 0))
    d = ImageDraw.Draw(corpo)
    d.rounded_rectangle((0, 0, corpo.width - 1, corpo.height - 1), raggio, fill="#0c0d0c", outline="#2E7D23", width=2)
    maschera = Image.new("L", foto.size, 0)
    ImageDraw.Draw(maschera).rounded_rectangle((0, 0, foto.width - 1, foto.height - 1), raggio - bordo, fill=255)
    corpo.paste(foto, (bordo, bordo), maschera)
    return corpo


def main(versione, dietro, davanti, uscita):
    tela = Image.new("RGB", (1280, 720), FONDO)
    alone = Image.new("RGB", (1280, 720), FONDO)
    ImageDraw.Draw(alone).ellipse((760, 60, 1380, 680), fill="#1f3a1a")
    ImageDraw.Draw(alone).ellipse((-40, 120, 320, 440), fill="#1a2a18")
    tela = Image.blend(tela, alone.filter(ImageFilter.GaussianBlur(140)), 0.9).convert("RGBA")

    for schermata, x, y, h in ((dietro, 722, 64, 552), (davanti, 956, 104, 552)):
        t = telefono(schermata, h)
        ombra = Image.new("RGBA", tela.size, (0, 0, 0, 0))
        ImageDraw.Draw(ombra).rounded_rectangle((x + 6, y + 14, x + t.width + 6, y + t.height + 14), 34, fill=(0, 0, 0, 150))
        tela = Image.alpha_composite(tela, ombra.filter(ImageFilter.GaussianBlur(16)))
        tela.paste(t, (x, y), t)

    icona = Image.open(QUI / "icona" / "uscita" / "moto" / "icona-512.png").convert("RGBA").resize((132, 132), Image.LANCZOS)
    tela.paste(icona, (72, 166), icona)

    d = ImageDraw.Draw(tela)
    d.text((72, 330), "Ortix Moto", font=carattere("ExtraBold", 76), fill=VERDE)
    d.text((72, 424), "Piega, velocità e giri in moto,", font=carattere("SemiBold", 27), fill=CHIARO)
    d.text((72, 461), "in file tuoi e senza Google", font=carattere("SemiBold", 27), fill=CHIARO)
    x = 72
    piccolo = carattere("SemiBold", 17)
    for parola in ("Tutto libero", "Sincronizza con Ortix", "Senza account"):
        w = d.textlength(parola, font=piccolo)
        d.rounded_rectangle((x, 523, x + w + 32, 559), 18, fill="#23401d")
        d.text((x + 16, 530), parola, font=piccolo, fill=VERDE)
        x += w + 42
    d.text((72, 668), f"LE MIE APP · ANDROID · V{versione}", font=carattere("SemiBold", 16), fill=GRIGIO)
    tela.convert("RGB").save(uscita)


if __name__ == "__main__":
    main(*sys.argv[1:5])
