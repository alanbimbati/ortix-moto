#!/usr/bin/env python3
"""Icona di Ortix Moto: il germoglio Ortix sopra un quadrante da inclinometro.

Usa il generatore comune dei loghi Ortix (genera.py, copiato qui senza modifiche).
Serve: pip install skia-pathops cairosvg fonttools pillow
Uso:   python3 strumenti/icona/moto.py      (dalla radice del repository)
Scrive gli strati in app/src/main/res e l'icona completa in strumenti/icona/uscita/.
"""
import math, shutil, sys
from pathlib import Path

QUI = Path(__file__).resolve().parent
sys.path.insert(0, str(QUI))
import genera as g


def moto():
    c = (54, 83)
    def raggio(gradi, r):          # gradi dalla verticale, positivo a destra
        a = math.radians(gradi)
        return c[0] + r * math.sin(a), c[1] - r * math.cos(a)
    tacche = " ".join("M{},{} L{},{}".format(*map(g.n, raggio(t, 13.6) + raggio(t, 17)))
                      for t in (-66, -44, -22, 22, 44, 66))
    punta = raggio(36, 15.5)
    lancetta = f"M{c[0]},{c[1]} L{g.n(punta[0])},{g.n(punta[1])}"
    return [g.corpo("M29.6,84 A24.4,24.4 0 0,1 78.4,84 V85.2 C78.4,87.1 77.3,88.1 75.3,88.1 H32.7 C30.7,88.1 29.6,87.1 29.6,85.2 Z", 58, 89),
            g.corpo("M34.6,83.4 A19.4,19.4 0 0,1 73.4,83.4 Z", 62, 84, ("#2E7D23", "#1C5216"), mono="giu"),
            g.P(tacche, stroke="#A3EC82", sw=1.9, msw=2.2),
            g.P(lancetta, stroke=g.NERO, sw=5.2, mono="no"), g.P(lancetta, stroke="#F1FBEA", sw=2.9, msw=3.4),
            g.corpo(g.cer(c[0], c[1], 3.4), col="#F1FBEA")]


if __name__ == "__main__":
    forme = moto() + g.GERMOGLIO
    mono = g.dati(g.unisci(moto() + g.GERMOGLIO_MONO))
    r = g.raggio(forme)
    print(f"raggio {r:.1f} / 33 {'ok' if r <= 33.05 else 'FUORI'}")
    g.QUI = QUI / "uscita"
    g.esporta("", "moto", "Moto", forme, mono)
    res = QUI.parent.parent / "app/src/main/res"
    for f in (g.QUI / "moto/android/res").rglob("*.xml"):
        dest = res / f.relative_to(g.QUI / "moto/android/res")
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(f, dest)
    shutil.rmtree(g.QUI / "moto/android")
