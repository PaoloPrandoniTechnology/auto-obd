#!/usr/bin/env python3
"""Genera app/src/main/assets/caselli.csv: le barriere a pagamento d'Italia, da OpenStreetMap (© OpenStreetMap contributors, ODbL).

Prima si scarica l'elenco (una volta ogni tanto, quando aprono caselli nuovi) da https://overpass-api.de/api/interpreter con:
  [out:json][timeout:120];area["ISO3166-1"="IT"][admin_level=2]->.i;
  (node["barrier"="toll_booth"](area.i);node["highway"="toll_gantry"](area.i););out;
Uso: python genera.py caselli.json
Una riga per varco: nome;nome in fattura (vuoto = lo stesso);lat;lon. I portali senza nome si saltano, tranne la Pedemontana (PORTALI):
lì ogni portale è un tratto, e il nome in fattura è "da|a". Un varco senza nome a meno di 300 m da uno con nome è un'altra corsia.
"""
import json, math, sys
from pathlib import Path

# nomi di OpenStreetMap che nelle fatture UnipolMove sono scritti in un altro modo
IN_FATTURA = {
    "Barriera di Gallarate": "GALLARATE NORD", "Gallarate": "GALLARATE-SVINCOLO", "Agrate Brianza": "VIMERCATE",
    "Barriera di Besnate": "BESNATE", "Monza": "MILANO EST",   # Monza e Milano Est: stessa barriera, rampe diverse
    "Barriera Napoli Nord": "NAPOLI NORD BARRIERA", "Barriera Napoli Nord-Caserta Centro": "NAPOLI NORD BARRIERA",
    "Caserta Sud-Marcianise": "CASERTA SUD", "A30 Maddaloni": "MADDALONI", "Barriera di Salerno": "SALERNO",
}
# portali della Pedemontana (A36), da ovest a est: longitudine → nome, tratto come in fattura
PORTALI = [(8.8466, "Pedemontana A8–Solbiate Olona", "A8/A36|Solbiate Olona"),
           (8.9142, "Pedemontana Solbiate Olona–Mozzate", "Solbiate Olona|Mozzate"),
           (8.9457, "Pedemontana Mozzate–Cislago", "Mozzate|Cislago"),
           (8.9947, "Pedemontana Cislago–A9", "Cislago|A9/A36"),
           (9.0465, "Pedemontana A9–Lazzate", "A9/A36|Lazzate"),
           (9.0800, "Pedemontana Lazzate–Lentate", "Lazzate|Lentate Seveso")]


def metri(a, b):
    return math.hypot((a[0] - b[0]) * 111320, (a[1] - b[1]) * 111320 * math.cos(math.radians(a[0])))


def righe(nodi):
    con, senza = [], []
    for n in nodi:
        t, p = n["tags"], (n["lat"], n["lon"])
        nome = t.get("name", "").replace(";", ",").strip()
        if nome:
            con.append((nome, IN_FATTURA.get(nome, ""), *p))
        elif t.get("highway") == "toll_gantry":
            con += [(m, f, *p) for lon, m, f in PORTALI if abs(p[1] - lon) < 0.0005 and 45.64 < p[0] < 45.70]
        else:
            senza.append(p)
    for p in senza:
        v = min(con, key=lambda c: metri(p, c[2:]))
        if metri(p, v[2:]) < 300:
            con.append((v[0], v[1], *p))
    return sorted({f"{n};{f};{la:.5f};{lo:.5f}" for n, f, la, lo in con})


if __name__ == "__main__":
    r = righe(json.load(open(sys.argv[1], encoding="utf-8"))["elements"])
    assert len(r) > 900 and sum("Pedemontana" in x for x in r) == 12, (len(r), sum("Pedemontana" in x for x in r))
    (Path(__file__).parent.parent / "app/src/main/assets/caselli.csv").write_text("\n".join(r) + "\n", encoding="utf-8", newline="\n")
    print(len(r), "varchi")
