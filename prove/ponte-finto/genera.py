#!/usr/bin/env python3
"""Genera la mappa inventata del ponte finto: un archivio PMTiles v3 con strade, un lago e un bosco
che non esistono, nella zona finta delle prove (lat 45.00-45.20, lon 9.00-9.40), e uno stile minimo.
Solo libreria standard. Uso: python3 genera.py  (scrive in src/main/assets/)"""
import gzip
import json
import math
import struct
from pathlib import Path

USCITA = Path(__file__).resolve().parent / "src" / "main" / "assets"
SUD, OVEST, NORD, EST = 45.04, 9.14, 45.20, 9.36
ZMAX, ESTENSIONE = 14, 4096


# ---- la mappa inventata -------------------------------------------------------------------
def infittisci(punti, passo=0.002):
    fuori = [punti[0]]
    for (x0, y0), (x1, y1) in zip(punti, punti[1:]):
        n = max(1, int(max(abs(x1 - x0), abs(y1 - y0)) / passo))
        fuori += [(x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n) for i in range(1, n + 1)]
    return fuori


STRADE = []  # (classe, [(lon, lat), ...])
for i in range(8):  # griglia di strade minori
    lat = SUD + 0.02 * (i + 0.5)
    STRADE.append(("minor", infittisci([(OVEST, lat), (EST, lat)])))
for i in range(11):
    lon = OVEST + 0.02 * (i + 0.5)
    STRADE.append(("minor", infittisci([(lon, SUD), (lon, NORD)])))
# Una provinciale a curve e una strada principale ad anello: il giro simulato le segue.
STRADE.append(("primary", [(OVEST + (EST - OVEST) * t / 200, 45.085 + 0.012 * math.sin(t / 9)) for t in range(201)]))
STRADE.append(("trunk", [(9.25 + 0.012 * math.sin(a), 45.12 + 0.008 * (1 - math.cos(a))) for a in [i * 2 * math.pi / 120 for i in range(121)]]))
LAGO = [(9.215 + 0.011 * math.cos(a) * (1 + 0.25 * math.sin(3 * a)), 45.158 + 0.007 * math.sin(a)) for a in [i * 2 * math.pi / 48 for i in range(49)]]
BOSCO = [(9.30, 45.06), (9.34, 45.06), (9.345, 45.085), (9.31, 45.095), (9.295, 45.08), (9.30, 45.06)]


# ---- tessere vettoriali (MVT) -------------------------------------------------------------
def varint(n):
    fuori = bytearray()
    while True:
        b = n & 0x7F
        n >>= 7
        fuori.append(b | (0x80 if n else 0))
        if not n:
            return bytes(fuori)


def campo(numero, tipo, dati):
    return varint(numero << 3 | tipo) + (varint(len(dati)) + dati if tipo == 2 else dati)


def zigzag(n):
    return (n << 1) ^ (n >> 31)


def mondo(lon, lat, z):
    n = 2 ** z
    return (lon + 180) / 360 * n, (1 - math.asinh(math.tan(math.radians(lat))) / math.pi) / 2 * n


def geometria(pezzi, chiusa):
    fuori, cx, cy = [], 0, 0
    for pezzo in pezzi:
        if chiusa:
            pezzo = pezzo[:-1]
        fuori += [1 << 3 | 1, zigzag(pezzo[0][0] - cx), zigzag(pezzo[0][1] - cy)]
        cx, cy = pezzo[0]
        fuori.append((len(pezzo) - 1) << 3 | 2)
        for x, y in pezzo[1:]:
            fuori += [zigzag(x - cx), zigzag(y - cy)]
            cx, cy = x, y
        if chiusa:
            fuori.append(1 << 3 | 7)
    return b"".join(varint(v) for v in fuori)


def livello(nome, elementi):
    """elementi: (tipo 2 linea | 3 poligono, {chiave: valore}, [pezzi])"""
    chiavi, valori, corpo = [], [], b""
    for tipo, proprieta, pezzi in elementi:
        etichette = []
        for k, v in proprieta.items():
            if k not in chiavi:
                chiavi.append(k)
            if v not in valori:
                valori.append(v)
            etichette += [chiavi.index(k), valori.index(v)]
        corpo += campo(2, 2, campo(2, 2, b"".join(varint(e) for e in etichette)) + campo(3, 0, varint(tipo)) + campo(4, 2, geometria(pezzi, tipo == 3)))
    testa = campo(1, 2, nome.encode())
    coda = b"".join(campo(3, 2, k.encode()) for k in chiavi) + b"".join(campo(4, 2, campo(1, 2, v.encode())) for v in valori)
    return campo(3, 2, campo(15, 0, varint(2)) + testa + corpo + coda + campo(5, 0, varint(ESTENSIONE)))


def nella_tessera(punti, z, x, y):
    return [(round((mx - x) * ESTENSIONE), round((my - y) * ESTENSIONE)) for mx, my in (mondo(lon, lat, z) for lon, lat in punti)]


def senza_doppi(punti):
    fuori = [punti[0]]
    for p in punti[1:]:
        if p != fuori[-1]:
            fuori.append(p)
    return fuori


def tessera(z, x, y):
    margine = 512
    dentro = lambda p: -margine <= p[0] <= ESTENSIONE + margine and -margine <= p[1] <= ESTENSIONE + margine
    strade = []
    for classe, punti in STRADE:
        if classe == "minor" and z < 11:
            continue
        locali = nella_tessera(punti, z, x, y)
        pezzi, corrente = [], []
        for a, b in zip(locali, locali[1:]):  # solo i tratti vicini alla tessera
            if dentro(a) or dentro(b):
                if not corrente:
                    corrente = [a]
                corrente.append(b)
            elif corrente:
                pezzi.append(corrente); corrente = []
        if corrente:
            pezzi.append(corrente)
        pezzi = [p for p in (senza_doppi(p) for p in pezzi) if len(p) >= 2]
        if pezzi:
            strade.append((2, {"class": classe}, pezzi))
    aree = {}
    for nome, proprieta, anello in (("water", {"class": "lake"}, LAGO), ("landcover", {"class": "wood"}, BOSCO)):
        locali = senza_doppi(nella_tessera(anello, z, x, y))
        if len(locali) >= 4 and any(dentro(p) for p in locali):
            aree[nome] = [(3, proprieta, [locali])]
    dati = b"".join(livello(n, e) for n, e in aree.items())
    if strade:
        dati += livello("transportation", strade)
    return dati


# ---- archivio PMTiles v3 ------------------------------------------------------------------
def numero(z, x, y):
    """Numero della tessera, scritto come nel programma di riferimento (diverso dal lettore in Kotlin)."""
    acc = ((1 << (z * 2)) - 1) // 3
    a = z - 1
    s = 1 << a if z > 0 else 0
    while s > 0:
        rx, ry = s & x, s & y
        acc += ((3 * rx) ^ ry) << a
        if ry == 0:
            if rx != 0:
                x, y = s - 1 - x, s - 1 - y
            x, y = y, x
        s >>= 1
        a -= 1
    return acc


def archivio():
    tessere = {}
    for z in range(ZMAX + 1):
        x0, y1 = mondo(OVEST, SUD, z)
        x1, y0 = mondo(EST, NORD, z)
        for x in range(int(x0), int(x1) + 1):
            for y in range(int(y0), int(y1) + 1):
                dati = tessera(z, x, y)
                if dati:
                    tessere[numero(z, x, y)] = gzip.compress(dati, mtime=0)
    ordinate = sorted(tessere)
    corpo, posti = b"", []
    for n in ordinate:
        posti.append((n, len(corpo), len(tessere[n])))
        corpo += tessere[n]
    elenco = varint(len(posti))
    ultimo = 0
    for n, _, _ in posti:
        elenco += varint(n - ultimo); ultimo = n
    elenco += b"".join(varint(1) for _ in posti)
    elenco += b"".join(varint(lunga) for _, _, lunga in posti)
    elenco += b"".join(varint(posto + 1) for _, posto, _ in posti)
    elenco = gzip.compress(elenco, mtime=0)
    dati_meta = gzip.compress(json.dumps({"name": "Mappa inventata per le prove", "vector_layers": []}).encode(), mtime=0)
    p_elenco = 127
    p_meta = p_elenco + len(elenco)
    p_tessere = p_meta + len(dati_meta)
    e7 = lambda v: int(round(v * 1e7))
    testa = b"PMTiles" + bytes([3]) + struct.pack(
        "<QQQQQQQQQQQ", p_elenco, len(elenco), p_meta, len(dati_meta), 0, 0, p_tessere, len(corpo), len(posti), len(posti), len(posti))
    testa += bytes([1, 2, 2, 1, 0, ZMAX]) + struct.pack("<iiii", e7(OVEST), e7(SUD), e7(EST), e7(NORD))
    testa += bytes([12]) + struct.pack("<ii", e7((OVEST + EST) / 2), e7((SUD + NORD) / 2))
    assert len(testa) == 127
    return testa + elenco + dati_meta + corpo, len(posti)


STILE = {
    "version": 8, "name": "Stile di prova",
    "sources": {"openmaptiles": {"type": "vector", "url": "https://esempio.invalid/non-usato"}},
    "layers": [
        {"id": "fondo", "type": "background", "paint": {"background-color": "#F2EFE9"}},
        {"id": "bosco", "type": "fill", "source": "openmaptiles", "source-layer": "landcover", "paint": {"fill-color": "#CFE3C0"}},
        {"id": "acqua", "type": "fill", "source": "openmaptiles", "source-layer": "water", "paint": {"fill-color": "#A6CDEE"}},
        {"id": "strade-bordo", "type": "line", "source": "openmaptiles", "source-layer": "transportation",
         "layout": {"line-cap": "round", "line-join": "round"},
         "paint": {"line-color": "#B9B2A6", "line-width": ["match", ["get", "class"], "trunk", 9, "primary", 7, 3.5]}},
        {"id": "strade", "type": "line", "source": "openmaptiles", "source-layer": "transportation",
         "layout": {"line-cap": "round", "line-join": "round"},
         "paint": {"line-color": ["match", ["get", "class"], "trunk", "#F7D58B", "primary", "#FBE9B7", "#FFFFFF"],
                   "line-width": ["match", ["get", "class"], "trunk", 6.5, "primary", 5, 2]}},
    ],
}

if __name__ == "__main__":
    USCITA.mkdir(parents=True, exist_ok=True)
    dati, quante = archivio()
    (USCITA / "finta.pmtiles").write_bytes(dati)
    (USCITA / "stile.json").write_text(json.dumps(STILE, indent=1) + "\n")
    print(f"{quante} tessere, {len(dati)} byte")
