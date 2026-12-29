#!/usr/bin/env python3
"""Loghi Ortix: da una sola geometria produce SVG, strati Android, PNG e tavole.

Serve: pip install skia-pathops cairosvg fonttools pillow
Uso:   python3 sorgenti/genera.py   (dalla cartella loghi-ortix)

Coordinate: quelle di Chitarra Ortix, prima del gruppo "translate(0,-8) scale(.88)".
Il germoglio si pianta in (54,59); il corpo parte da y=56.5 circa e deve stare
entro 37.5 unità da (54,62), che equivale all'area sicura di 66 dp su 108.
"""
import math, re, shutil
from pathlib import Path
import cairosvg, pathops
from fontTools.svgLib.path import parse_path
from PIL import Image, ImageDraw, ImageFont

QUI = Path(__file__).resolve().parent.parent
NERO, FONDO = "#0B0B0C", "#18181B"
CORPO = ("#8FD86E", "#3E9A2E")      # gradiente del corpo
SCURO = ("#5BBF45", "#2E7D23")      # secondo piano
CHIARO = "#C9EDB2"                  # parti chiare
FOGLIA = ("#A3EC82", "#5BBF45")
S, TX, TY = .88, 54 * .12, 62 * .12 - 8     # trasformazione del gruppo


# ---------- forme ----------
def P(d, fill=None, stroke=None, sw=0, a=1, mono=None, msw=None):
    """mono: 'su' aggiunge, 'giu' buca, 'no' ignora; None = decide il colore."""
    return dict(d=d, fill=fill, stroke=stroke, sw=sw, a=a, mono=mono, msw=msw)

def n(v):
    return f"{v:.3f}".rstrip("0").rstrip(".") if "." in f"{v:.3f}" else str(v)

def cer(x, y, r):
    return f"M{n(x-r)},{n(y)} a{n(r)},{n(r)} 0 1,0 {n(2*r)},0 a{n(r)},{n(r)} 0 1,0 {n(-2*r)},0 Z"

def ret(x, y, w, h, r=0):
    if not r:
        return f"M{n(x)},{n(y)} h{n(w)} v{n(h)} h{n(-w)} Z"
    return (f"M{n(x+r)},{n(y)} h{n(w-2*r)} a{n(r)},{n(r)} 0 0,1 {n(r)},{n(r)} v{n(h-2*r)} "
            f"a{n(r)},{n(r)} 0 0,1 {n(-r)},{n(r)} h{n(2*r-w)} a{n(r)},{n(r)} 0 0,1 {n(-r)},{n(-r)} "
            f"v{n(2*r-h)} a{n(r)},{n(r)} 0 0,1 {n(r)},{n(-r)} Z")

def corpo(d, y0=56, y1=92, col=CORPO, **k):
    f = (y0, y1, *col) if isinstance(col, tuple) else col
    return P(d, fill=f, stroke=NERO, sw=1.8, **k)

def righe(d, sw=1.3, a=.45, **k):
    return P(d, stroke=NERO, sw=sw, a=a, **k)

def punti(d, a=.8, **k):
    return P(d, fill=NERO, a=a, **k)

GAMBO = "M54,59 C54,54.5 52,51.5 49.5,49.5 M54,59 C54,54.5 56,51.5 58.5,49.5"
GERMOGLIO = [
    P(GAMBO, stroke=NERO, sw=4, msw=4.6),
    P(GAMBO, stroke="#6FCB55", sw=2, msw=2.3),
    corpo("M49.5,49.5 Q51.6,38.1 40,38.5 Q37.9,49.9 49.5,49.5 Z", 38.5, 49.5, FOGLIA),
    corpo("M58.5,49.5 Q56.4,38.1 68,38.5 Q70.1,49.9 58.5,49.5 Z", 38.5, 49.5, FOGLIA),
    P("M48.5,48.1 Q45,44.1 42,40.5 M45.7,44.9 l0.1,-2.6 M45.7,44.9 l-2.6,0.1 "
      "M59.5,48.1 Q63,44.1 66,40.5 M62.3,44.9 l-0.1,-2.6 M62.3,44.9 l2.6,0.1", stroke=NERO, sw=1.1),
    P(" ".join([cer(41.8, 39.9, .9), cer(66.2, 39.9, .9), cer(39.7, 45.1, .6), cer(68.3, 45.1, .6)]),
      fill="#FFFFFF", mono="no"),
]

GERMOGLIO_MONO = [
    P(GAMBO, stroke=NERO, sw=4, msw=5),
    P(GAMBO, stroke="#6FCB55", sw=2, msw=2.6),
] + [P(d, fill="#fff", stroke="#fff", sw=1.4, msw=1.4) for d in (
    "M49.5,49.5 Q51.6,38.1 40,38.5 Q37.9,49.9 49.5,49.5 Z", "M58.5,49.5 Q56.4,38.1 68,38.5 Q70.1,49.9 58.5,49.5 Z")
] + [P("M48,47.7 Q45.4,44.4 42.8,41.4 M60,47.7 Q62.6,44.4 65.2,41.4", stroke=NERO, sw=1.5, msw=1.5)]

# ---------- corpi ----------
def chitarra():
    return [corpo("M28,63 C28,57 41,56.5 54,56.5 C67,56.5 80,57 80,63 C80,73 63,86 54,92 C45,86 28,73 28,63 Z"),
            righe("M33,65.5 H75 M37,71.5 H71 M42,77.5 H66"),
            punti(" ".join([cer(48.8, 71.5, 2.3), cer(59.3, 65.5, 2.3), cer(55, 77.5, 2.3)]))]

def scrobbler():   # cuffie + colonne delle statistiche
    arco = "M33,78 V77.5 A21,20 0 0,1 75,77.5 V78"
    return [P(arco, stroke=NERO, sw=7.4), P(arco, stroke="#7ACB5C", sw=3.8),
            corpo(ret(28.5, 73, 10.5, 17, 4.6), 73, 90),
            corpo(ret(69, 73, 10.5, 17, 4.6), 73, 90),
            corpo(ret(43.6, 80, 5.6, 9.5, 1.6), col=CHIARO),
            corpo(ret(51.2, 74.5, 5.6, 15, 1.6), col=CHIARO),
            corpo(ret(58.8, 69, 5.6, 20.5, 1.6), col=CHIARO)]

def calendario():
    celle = [(x, y) for y in (73, 81.5) for x in (36, 45, 54, 63, 72)]
    return [corpo(ret(29, 58, 50, 31.5, 5.5), 58, 90),
            P("M29.9,68.2 V63.5 a4.6,4.6 0 0,1 4.6,-4.6 H73.5 a4.6,4.6 0 0,1 4.6,4.6 V68.2 Z", fill=CHIARO),
            righe("M29.9,68.2 H78.1", 1.8, 1),
            corpo(ret(36.6, 54.6, 4.8, 8.6, 2.4), col="#5BBF45"),
            corpo(ret(66.6, 54.6, 4.8, 8.6, 2.4), col="#5BBF45"),
            punti(" ".join(ret(x-2.3, y-.6, 4.6, 4.6, 1.2) for x, y in celle if (x, y) != (63, 81.5)), .7),
            P(ret(59.6, 79.6, 6.8, 6.8, 1.8), fill="#FFFFFF")]

def telefono():    # apparecchio da tavolo: cornetta e disco
    buchi = [cer(54+5.1*math.cos(math.radians(t)), 79+5.1*math.sin(math.radians(t)), 1.25) for t in range(0, 360, 60)]
    return [corpo("M43,67 H65 C68,67 69.5,69 70.6,72 L75,84.5 C76,87.6 74.6,90 71.5,90 H36.5 C33.4,90 32,87.6 33,84.5 L37.4,72 C38.5,69 40,67 43,67 Z", 66, 90),
            corpo("M54,56.8 C67,56.8 79.5,59.5 79.5,67 V70 C79.5,71.6 78.5,72.6 77,72.6 H69.5 C68,72.6 67,71.6 67,70 V67.6 C63,66 45,66 41,67.6 V70 C41,71.6 40,72.6 38.5,72.6 H31 C29.5,72.6 28.5,71.6 28.5,70 V67 C28.5,59.5 41,56.8 54,56.8 Z", 56, 73, ("#A3EC82", "#5BBF45")),
            corpo(cer(54, 79, 8.4), col=CHIARO),
            punti(" ".join(buchi)), ]

def file():        # cartella
    return [corpo("M29,78 V62 C29,59.5 30.5,58 33,58 H44 C45.5,58 46.5,58.5 47.3,59.7 L49,62 H75 C77.5,62 79,63.5 79,66 V78 H29 Z", 58, 80, SCURO),
            P("M35,72 V66.2 H73 V72 Z", fill="#F1FBEA"),
            corpo("M32.4,70 H75.6 C78.6,70 80,71.6 79.5,74.4 L77.5,85.6 C77,88.4 75.6,89.6 73,89.6 H35 C32.4,89.6 31,88.4 30.5,85.6 L28.5,74.4 C28,71.6 29.4,70 32.4,70 Z", 68, 91),
            righe("M45,82.5 H63", 2.4, .6)]

def note():        # foglio con angolo piegato e matita
    return [corpo("M41,57 H67 L73.5,63.5 V87 C73.5,89.8 72,91.2 69.2,91.2 H41 C38.2,91.2 36.7,89.8 36.7,87 V61.2 C36.7,58.4 38.2,57 41,57 Z", 57, 91, (CHIARO, "#8FD86E")),
            righe("M42.5,67 H63 M42.5,73.3 H58 M42.5,79.6 H52", 2, .55),
            corpo("M75.2,62.8 L80.3,67.9 L62.6,85.6 L55.6,87.4 L57.5,80.5 Z", 62, 88, SCURO),
            righe("M57.9,80.8 L62.3,85.2 M71.3,66.8 L76.3,71.8", 1.4, 1)]

def foto():        # stampa con monti e sole
    return [corpo(ret(29, 57.5, 50, 32, 5), col="#F1FBEA"),
            P(ret(33.2, 61.7, 41.6, 23.6, 2), fill=(61, 86, "#5BBF45", "#2E7D23"), mono="giu"),
            P(cer(65.5, 68.2, 3.7), fill="#F1FBEA"),
            P("M33.2,83.3 V80.5 L44.2,68.2 C45,67.3 46.2,67.3 47,68.2 L55.3,77.6 L58.8,74 C59.6,73.2 60.7,73.2 61.5,74 L74.8,83.3 A2,2 0 0,1 72.8,85.3 H35.2 A2,2 0 0,1 33.2,83.3 Z",
              fill=(67, 86, "#A3EC82", "#6FCB55"))]

def musica():      # due crome legate
    return [corpo("M39.5,61 C39.5,58.8 40.6,57.6 42.8,57.3 L70.8,55.6 C73.2,55.4 74.5,56.6 74.5,59 V80.5 A8,6.6 0 1,1 68.5,74.6 V65.6 L45.5,67.4 V84.6 A8,6.6 0 1,1 39.5,78.6 Z", 55, 92)]

def launcher():    # griglia di app
    tono = [CORPO, CORPO, CORPO, CORPO, CHIARO, CORPO]
    o = []
    for i, c in enumerate(tono):
        x, y = 29 + (i % 3) * 17.2, 57 + (i // 3) * 17.2
        o.append(corpo(ret(x, y, 15.6, 15.6, 4.4), y, y+15.6, c))
    return o

def casa():
    return [corpo("M35,70 H73 V87.4 C73,89.8 71.8,91 69.4,91 H38.6 C36.2,91 35,89.8 35,87.4 Z", 68, 92),
            corpo("M51.4,57.6 C53,56.3 55,56.3 56.6,57.6 L78.2,75 C79.9,76.4 80.1,78.4 78.8,79.8 C77.5,81.2 75.6,81.2 74,79.9 L54,64.2 L34,79.9 C32.4,81.2 30.5,81.2 29.2,79.8 C27.9,78.4 28.1,76.4 29.8,75 Z", 56, 81, FOGLIA),
            corpo("M48.4,91 V80.6 A5.6,5.6 0 0,1 59.6,80.6 V91 Z", col="#F1FBEA", mono="giu")]

def mappe():       # carta piegata, percorso e segnaposto
    return [corpo("M30.2,60.6 L46,57 V85 L30.2,88.6 Z", 57, 90, CORPO),
            corpo("M46,57 L62,60.6 V88.6 L46,85 Z", 57, 90, (CHIARO, "#8FD86E")),
            corpo("M62,60.6 L77.8,57 V85 L62,88.6 Z", 57, 90, CORPO),
            P("M35,81.5 C39,74 43,83 48.5,79 S55,71 59.5,78.5", stroke=NERO, sw=2.2, a=.7),
            corpo("M69,83.5 C64.5,77.7 62,74.8 62,71.2 A7,7 0 0,1 76,71.2 C76,74.8 73.5,77.7 69,83.5 Z", col="#F1FBEA"),
            punti(cer(69, 71.2, 2.5))]

def password():    # lucchetto
    arco = "M43.5,75 V68 A10.5,10 0 0,1 64.5,68 V75"
    return [P(arco, stroke=NERO, sw=8), P(arco, stroke="#7ACB5C", sw=4.4),
            corpo(ret(34.5, 70.5, 39, 21, 5.5), 70, 92),
            punti("M52.3,81.6 A3.4,3.4 0 1,1 55.7,81.6 L56.8,87 H51.2 Z", .85)]

def bilancio():    # pile di gettoni che crescono: soldi + colonne del grafico
    o = []
    for x, k in ((29.8, 2), (63.2, 3), (46.5, 5)):
        for i in range(k):
            y = 82.4 - 6.3*i
            o.append(corpo(ret(x, y, 15, 6.3, 2.4), y, y+6.3, CHIARO if i == k-1 else CORPO))
    return o

def libreria():    # libro aperto, com'e' oggi
    return [corpo("M23.4,58 V81.1 C35,79.3 45,80.3 54,85.3 C63,80.3 73,79.3 84.6,81.1 V58", col="#5BBF45", mono="no"),
            corpo("M54,59 C46,54 36,53 26,55 V78.5 C36,76.5 46,77.5 54,82.5 Z", col=CHIARO),
            corpo("M54,59 C62,54 72,53 82,55 V78.5 C72,76.5 62,77.5 54,82.5 Z", col="#8FD86E"),
            righe("M31,61.5 Q38,59.5 48,62.5 M31,66.5 Q38,64.5 48,67.5 M31,71.5 Q38,69.5 45,71.8 "
                  "M60,62.5 Q70,59.5 77,61.5 M60,67.5 Q70,64.5 77,66.5 M63,71.8 Q70,69.5 77,71.5", 1.3, .4)]

def wallet():      # portafoglio con onde NFC, com'e' oggi
    return [corpo(ret(28, 59, 52, 29, 6), 59, 88),
            corpo("M80.9,65.5 H66 a4,4 0 0,0 -4,4 v7 a4,4 0 0,0 4,4 H80.9 Z", 65.5, 80.5, SCURO),
            punti(cer(67.5, 73, 2.1)),
            righe("M41.1,69.9 A4.8,4.8 0 0,1 41.1,77.1 M44.2,66.6 A9.2,9.2 0 0,1 44.2,80.4 M47.3,63.3 A13.6,13.6 0 0,1 47.3,83.7", 2.2, .8),
            punti(cer(37.5, 73.5, 1.7))]

def salute():      # cuore e battito
    return [corpo("M54,62 C50.5,57.6 45.5,56 41,56.6 C34,57.5 29.5,63 30,69.5 C30.6,78 42,85.5 54,92 C66,85.5 77.4,78 78,69.5 C78.5,63 74,57.5 67,56.6 C62.5,56 57.5,57.6 54,62 Z"),
            P("M31.5,73.5 H43.5 L47.5,66.5 L53.5,82 L58.5,70.5 L60.5,73.5 H76.5", stroke=NERO, sw=2.6, a=.8)]

def cronologia():  # astrolabio: quadrante, anello eccentrico, lancetta col sole
    c, r = (54, 75.6), 19
    tacche = " ".join(f"M{n(c[0]+15.1*math.cos(t))},{n(c[1]+15.1*math.sin(t))} L{n(c[0]+16.5*math.cos(t))},{n(c[1]+16.5*math.sin(t))}"
                      for t in (math.radians(30*i) for i in range(12)) if abs(t - math.radians(300)) > .1)
    return [corpo(cer(*c, r), 56, 92, (CHIARO, "#6FCB55")), righe(tacche, 1.9, .75, mono="no"),
            corpo(cer(*c, 12.6), 62, 86, ("#2E7D23", "#1C5216"), mono="giu"),
            P(cer(52.5, 78.4, 7.2), stroke="#A3EC82", sw=2.4),
            P("M54,75.6 L62.4,67.2", stroke=NERO, sw=5), P("M54,75.6 L62.4,67.2", stroke="#F1FBEA", sw=2.8),
            corpo(cer(62.9, 66.7, 4.6), col="#F1FBEA"), P(cer(54, 75.6, 2.4), fill="#F1FBEA")]

NUOVE = [("scrobbler", "Scrobbler", scrobbler), ("calendario", "Calendario", calendario), ("telefono", "Telefono", telefono),
         ("file", "File", file), ("note", "Note", note), ("foto", "Foto", foto), ("musica", "Musica", musica),
         ("launcher", "Launcher", launcher), ("casa", "Casa", casa), ("mappe", "Mappe", mappe), ("password", "Password", password)]
PUBBL = [("bilancio", "Bilancio", bilancio), ("libreria", "Libreria", libreria), ("wallet", "Wallet", wallet),
         ("salute", "Salute", salute), ("nuova-cronologia", "Nuova Cronologia", cronologia)]
RIF = ("chitarra", "Chitarra", chitarra)


# ---------- SVG ----------
def svg_forme(forme, pre):
    defs, out = [], []
    for i, p in enumerate(forme):
        at = [f'd="{p["d"]}"']
        f = p["fill"]
        if isinstance(f, tuple):
            defs.append(f'<linearGradient id="{pre}{i}" x1="0" y1="{n(f[0])}" x2="0" y2="{n(f[1])}" gradientUnits="userSpaceOnUse">'
                        f'<stop offset="0" stop-color="{f[2]}"/><stop offset="1" stop-color="{f[3]}"/></linearGradient>')
            f = f"url(#{pre}{i})"
        at.append(f'fill="{f or "none"}"')
        if f and p["a"] != 1: at.append(f'fill-opacity="{p["a"]}"')
        if p["stroke"]:
            at.append(f'stroke="{p["stroke"]}" stroke-width="{p["sw"]}" stroke-linecap="round" stroke-linejoin="round"')
            if p["a"] != 1: at.append(f'stroke-opacity="{p["a"]}"')
        out.append(f'    <path {" ".join(at)}/>')
    return "".join(f"    {d}\n" for d in defs), "\n".join(out)

def alone(pre):
    return (f'    <radialGradient id="{pre}alone" cx="54" cy="36.4" r="21.12" gradientUnits="userSpaceOnUse">'
            '<stop offset="0" stop-color="#7CFC5A" stop-opacity="0.28"/><stop offset="1" stop-color="#7CFC5A" stop-opacity="0"/></radialGradient>\n',
            f'  <path d="{cer(54, 36.4, 21.12)}" fill="url(#{pre}alone)"/>')

GRUPPO = f'  <g transform="translate({n(TX)},{n(TY)}) scale({S})">'

def interno(forme, pre, fondo=True):
    """contenuto a 108x108 senza il tag svg"""
    d, c = svg_forme(forme, pre)
    ad, ac = alone(pre)
    if not fondo: return f"  <defs>\n{d}  </defs>\n{GRUPPO}\n{c}\n  </g>"
    return f'  <defs>\n{ad}{d}  </defs>\n  <path d="M0,0 H108 V108 H0 Z" fill="{FONDO}"/>\n{ac}\n{GRUPPO}\n{c}\n  </g>'

def svg_icona(forme, pre):
    s = interno(forme, pre).replace('d="M0,0 H108 V108 H0 Z"', f'd="{ret(18, 18, 72, 72, 16)}"')
    # l'alone di Chitarra resta dentro il quadrato: 54-21 > 18 sui lati, 36.4-21.1 = 15.3 in alto -> taglio
    s = s.replace(cer(54, 36.4, 21.12), "M43.76,18 H64.24 A21.12,21.12 0 1,1 43.76,18 Z")
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="512" height="512">\n{s}\n</svg>\n'

def svg108(c):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="432" height="432">\n{c}\n</svg>\n'


# ---------- monocromatico: tutto cio' che e' scuro diventa un vuoto ----------
def traccia(d, sw=0):
    p = pathops.Path()
    parse_path(d, p.getPen())
    if sw:
        p.stroke(sw, pathops.LineCap.ROUND_CAP, pathops.LineJoin.ROUND_JOIN, 4)
        p.convertConicsToQuads()
    p.simplify(fix_winding=True)
    return p

def unisci(forme):
    tot = pathops.Path()
    def op(q, giu):
        nonlocal tot
        tot = pathops.op(tot, q, pathops.PathOp.DIFFERENCE if giu else pathops.PathOp.UNION, fix_winding=True)
    for p in forme:
        if p["mono"] == "no": continue
        if p["fill"]:
            op(traccia(p["d"]), p["mono"] == "giu" or (p["mono"] is None and p["fill"] == NERO))
        if p["stroke"]:
            sw = p["msw"] or max(p["sw"] + .5, 2)
            op(traccia(p["d"], sw), p["stroke"] == NERO)
    return tot

def dati(p):
    q = p.transform(S, 0, 0, S, TX, TY)
    q.convertConicsToQuads()
    o = []
    lettera = {pathops.PathVerb.MOVE: "M", pathops.PathVerb.LINE: "L", pathops.PathVerb.QUAD: "Q",
               pathops.PathVerb.CUBIC: "C", pathops.PathVerb.CLOSE: "Z"}
    for v, pt in q:
        o.append(lettera[v] + " ".join(f"{n(round(x, 2))},{n(round(y, 2))}" for x, y in pt))
    return " ".join(o)

def raggio(forme):
    """distanza massima dal centro dell'icona, in dp (area sicura = 33)"""
    tot = pathops.Path()
    for p in forme:
        q = traccia(p["d"])
        if p["stroke"]:
            tot = pathops.op(tot, traccia(p["d"], p["sw"]), pathops.PathOp.UNION)
        if p["fill"]: tot = pathops.op(tot, q, pathops.PathOp.UNION)
    q = tot.transform(S, 0, 0, S, TX, TY)
    m = 0
    for v, pt in q:
        m = max([m] + [math.hypot(x-54, y-54) for x, y in pt])
    return m


# ---------- VectorDrawable ----------
def vd(corpo_xml, nota):
    return ('<?xml version="1.0" encoding="utf-8"?>\n' f'<!-- {nota} -->\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    xmlns:aapt="http://schemas.android.com/aapt"\n'
            '    android:width="108dp" android:height="108dp"\n    android:viewportWidth="108" android:viewportHeight="108">\n'
            f'{corpo_xml}\n</vector>\n')

def vd_forme(forme):
    o = [f'    <group android:scaleX="{S}" android:scaleY="{S}" android:translateX="{n(TX)}" android:translateY="{n(TY)}">']
    for p in forme:
        at = f'android:pathData="{p["d"]}"'
        f = p["fill"]
        if p["stroke"]:
            at += f' android:strokeColor="{p["stroke"]}" android:strokeWidth="{p["sw"]}" android:strokeLineCap="round" android:strokeLineJoin="round"'
            if p["a"] != 1: at += f' android:strokeAlpha="{p["a"]}"'
        if f and p["a"] != 1: at += f' android:fillAlpha="{p["a"]}"'
        if isinstance(f, tuple):
            o.append(f'        <path {at}><aapt:attr name="android:fillColor"><gradient android:type="linear" android:startX="0" android:startY="{n(f[0])}" '
                     f'android:endX="0" android:endY="{n(f[1])}" android:startColor="{f[2]}" android:endColor="{f[3]}" /></aapt:attr></path>')
        else:
            if f: at += f' android:fillColor="{f}"'
            o.append(f"        <path {at} />")
    return "\n".join(o + ["    </group>"])

VD_SFONDO = (f'    <path android:pathData="M0,0 H108 V108 H0 Z" android:fillColor="{FONDO}" />\n'
             f'    <path android:pathData="{cer(54, 36.4, 21.12)}"><aapt:attr name="android:fillColor"><gradient android:type="radial" android:centerX="54" '
             'android:centerY="36.4" android:gradientRadius="21.12" android:startColor="#477CFC5A" android:endColor="#007CFC5A" /></aapt:attr></path>')
ADATTIVA = ('<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@drawable/ic_launcher_background" />\n    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
            '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n</adaptive-icon>\n')


def scrivi(p, t):
    p.parent.mkdir(parents=True, exist_ok=True); p.write_text(t)

def esporta(cart, chiave, nome, forme, mono):
    b = QUI / cart / chiave
    scrivi(b / "icona.svg", svg_icona(forme, "g"))
    scrivi(b / "primo-piano.svg", svg108(interno(forme, "g", False)))
    ad, ac = alone("g")
    scrivi(b / "sfondo.svg", svg108(f'  <defs>\n{ad}  </defs>\n  <path d="M0,0 H108 V108 H0 Z" fill="{FONDO}"/>\n{ac}'))
    scrivi(b / "monocromatico.svg", svg108(f'  <path d="{mono}" fill="#000000"/>'))
    r = b / "android" / "res"
    scrivi(r / "drawable/ic_launcher_foreground.xml", vd(vd_forme(forme), f"{nome} Ortix: primo piano"))
    scrivi(r / "drawable/ic_launcher_background.xml", vd(VD_SFONDO, "Ortix: sfondo con alone, uguale per tutte le app"))
    scrivi(r / "drawable/ic_launcher_monochrome.xml", vd(f'    <path android:pathData="{mono}" android:fillColor="#FFFFFFFF" />', f"{nome} Ortix: monocromatico per le icone a tema"))
    scrivi(r / "mipmap-anydpi-v26/ic_launcher.xml", ADATTIVA)
    scrivi(r / "mipmap-anydpi-v26/ic_launcher_round.xml", ADATTIVA)
    cairosvg.svg2png(bytestring=svg_icona(forme, "g").encode(), write_to=str(b / "icona-512.png"), output_width=512, output_height=512)


# ---------- tavole ----------
def carica(forme, lato, taglio, colori=None, mono=None):
    """icona resa a `lato` px veri, tagliata come farebbe il launcher"""
    if mono: c = f'<path d="M0,0H108V108H0Z" fill="{colori[0]}"/><path d="{mono}" fill="{colori[1]}"/>'
    else: c = interno(forme, "g")
    m = {"cerchio": cer(54, 54, 36), "quadrato": ret(18, 18, 72, 72, 18 if lato < 100 else 16)}[taglio]
    s = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72"><defs><clipPath id="t"><path d="{m}"/></clipPath></defs><g clip-path="url(#t)">{c}</g></svg>')
    import io
    return Image.open(io.BytesIO(cairosvg.svg2png(bytestring=s.encode(), output_width=lato, output_height=lato))).convert("RGBA")

def carattere(k, peso="Bold"):
    for f in (Path.home() / f".local/share/fonts/Montserrat/Montserrat-{peso}.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"):
        if Path(f).exists(): return ImageFont.truetype(str(f), k)

def tavola(ic):
    L, G, M, COL = 200, 56, 70, 6
    W = 2*M + COL*L + (COL-1)*G
    gruppi = [("Serie nuova, con Chitarra per confronto", [ic["chitarra"]] + [ic[k] for k, *_ in NUOVE]),
              ("Già pubblicate: proposta separata", [ic[k] for k, *_ in PUBBL])]
    H1 = 60 + sum(70 + math.ceil(len(g)/COL)*(L+70) for _, g in gruppi)
    im = Image.new("RGB", (W, 2*H1), "#F4F5F2"); d = ImageDraw.Draw(im)
    d.rectangle((0, H1, W, 2*H1), fill="#2B2D31")
    for t, tinta in ((0, "#18181B"), (1, "#F1FBEA")):
        y = t*H1 + 45
        for titolo, g in gruppi:
            d.text((M, y), titolo, font=carattere(28, "Bold"), fill=tinta); y += 65
            for i, (nome, forme, mono) in enumerate(g):
                x, yy = M + (i % COL)*(L+G), y + (i//COL)*(L+70)
                a = carica(forme, L, "quadrato"); im.paste(a, (x, yy), a)
                d.text((x+L/2, yy+L+12), nome, font=carattere(22), fill=tinta, anchor="ma")
            y += math.ceil(len(g)/COL)*(L+70) + 5
    im.save(QUI / "tavola.png")

def piccole(ic):
    voci = [ic["chitarra"]] + [ic[k] for k, *_ in NUOVE + PUBBL]
    PX, X0, RH = 92, 190, 74
    righe_ = [("48 cerchio", 48, "cerchio", None), ("48 quadrato", 48, "quadrato", None), ("48 mono chiaro", 48, "cerchio", ("#DCEBD3", "#24421B")),
              ("48 mono scuro", 48, "cerchio", ("#22301D", "#B9E6A3")), ("24 cerchio", 24, "cerchio", None), ("24 quadrato", 24, "quadrato", None),
              ("24 mono chiaro", 24, "cerchio", ("#DCEBD3", "#24421B")), ("24 mono scuro", 24, "cerchio", ("#22301D", "#B9E6A3"))]
    W, H1 = X0 + PX*len(voci) + 20, 50 + sum(RH if r[1] == 48 else 44 for r in righe_) + 10
    im = Image.new("RGB", (W, 2*H1), "#F4F5F2"); d = ImageDraw.Draw(im)
    d.rectangle((0, H1, W, 2*H1), fill="#3A3D42")
    for t, tinta in ((0, "#18181B"), (1, "#F1FBEA")):
        y = t*H1 + 16
        for i, (nome, *_r) in enumerate(voci):
            d.text((X0 + i*PX + PX//2, y), nome.replace("Nuova ", "N. "), font=carattere(13), fill=tinta, anchor="ma")
        y += 30
        for et, lato, taglio, col in righe_:
            h = RH if lato == 48 else 44
            d.text((16, y + h//2), et, font=carattere(14), fill=tinta, anchor="lm")
            for i, (nome, forme, mono) in enumerate(voci):
                a = carica(forme, lato, taglio, col, mono if col else None)
                im.paste(a, (X0 + i*PX + (PX-lato)//2, y + (h-lato)//2), a)
            y += h
    im.save(QUI / "piccole.png")


if __name__ == "__main__":
    ic = {}
    for cart, el in (("nuove", NUOVE), ("pubblicate-proposta", PUBBL), (None, [RIF])):
        for k, nome, fn in el:
            forme = fn() + GERMOGLIO
            mono = dati(unisci(fn() + GERMOGLIO_MONO))
            ic[k] = (nome, forme, mono)
            r = raggio(forme)
            print(f"{nome:18} raggio {r:5.1f} / 33 {'ok' if r <= 33.05 else 'FUORI'}  mono {len(mono)} caratteri")
            if cart: esporta(cart, k, nome, forme, mono)
    tavola(ic); piccole(ic)
