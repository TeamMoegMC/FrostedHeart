"""Experiment bench: a small lab side table — a tiled top in an oak rim with steel corner caps, an apron, four legs on
steel feet and a lower shelf. Items set on it are drawn on the flat top by ExperimentBenchRenderer.

Symmetric on both axes, since the bench has no facing; ExperimentBenchBlock's shape follows these boxes.
"""
from kit import Tex, box, face
from style import OAK, STEEL, TILE, boards, steel, ref

NAME = "experiment_bench"
NAMESPACE = "frostedresearch"
DIR = "experiment"


def top():
    t = Tex()
    boards(t, 0, 0, 16, 16, seed=31, band=4, nails=False, base=4)
    # Three by three ceramic tiles with grout between, inside a one-pixel rim.
    t.rect(1, 1, 15, 15, TILE[0])
    for gy, y0 in enumerate((1, 6, 11)):
        for gx, x0 in enumerate((1, 6, 11)):
            base = 2 if (gx + gy) % 2 == 0 else 1
            t.rect(x0, y0, x0 + 4, y0 + 4, TILE[base])
            t.hline(x0, x0 + 4, y0, TILE[base + 1])
            t.vline(x0, y0, y0 + 4, TILE[base + 1])
    t.set(9, 9, TILE[0])  # a chipped corner
    for x, y in ((7, 7), (8, 7), (7, 8), (12, 3), (3, 12)):  # soot and a scorch from a burner
        t.set(x, y, "#5f5b52")
    for x, y in ((0, 0), (14, 0), (0, 14), (14, 14)):
        steel(t, x, y, x + 2, y + 2, mid=5, bevel=False)
        t.set(x + (x == 0), y + (y == 0), STEEL[7])
    return t


def side():
    """Elevation of a side: board edge y 13–16, apron y 11–13, legs y 0–11 on steel feet, the shelf's edge y 3–4."""
    t = Tex()
    boards(t, 0, 0, 16, 3, seed=33, band=3, nails=False, base=4)
    t.hline(0, 16, 0, OAK[6])
    t.hline(0, 16, 2, OAK[1])
    for x0 in (0, 14):
        steel(t, x0, 0, x0 + 2, 3, mid=5)
    boards(t, 1, 3, 15, 5, seed=34, band=2, nails=False, base=3)
    t.hline(1, 15, 3, OAK[1])
    t.set(7, 4, STEEL[7])
    t.set(8, 4, STEEL[7])
    for x0 in (1, 12):
        boards(t, x0, 5, x0 + 3, 16, seed=35 + x0, band=3, nails=False, vertical=True, base=4)
        steel(t, x0, 13, x0 + 3, 16, mid=4)
    t.hline(4, 12, 12, OAK[5])
    return t


def under():
    t = Tex()
    boards(t, 0, 0, 16, 16, seed=37, band=4, nails=False, base=3)
    for x, y in ((1, 1), (12, 1), (1, 12), (12, 12)):
        steel(t, x, y, x + 3, y + 3, mid=4)
    return t


TEXTURES = {"bench_top": top, "bench_side": side, "bench_under": under}
BOXES = [([0, 13, 0], [16, 16, 16]), ([1, 11, 1], [15, 13, 15]), ([1, 0, 1], [4, 11, 4]), ([12, 0, 1], [15, 11, 4]),
         ([1, 0, 12], [4, 11, 15]), ([12, 0, 12], [15, 11, 15]), ([2, 3, 2], [14, 4, 14])]


def models():
    sides = {n: face("#side") for n in ("north", "south", "west", "east")}
    elements = [box(*BOXES[0], {"up": face("#top", cull="up"), "down": face("#under"),
                                **{n: face("#side", cull=n) for n in ("north", "south", "west", "east")}}),
                box(*BOXES[1], {"down": face("#under"), **sides})]
    for a, b in BOXES[2:6]:
        elements.append(box(a, b, {"down": face("#under", cull="down"), **sides}))
    elements.append(box(*BOXES[6], {"up": face("#under"), "down": face("#under"), **sides}))
    textures = {"particle": ref(NAMESPACE, DIR, "bench_side"), "top": ref(NAMESPACE, DIR, "bench_top"),
                "side": ref(NAMESPACE, DIR, "bench_side"), "under": ref(NAMESPACE, DIR, "bench_under")}
    return {NAME: {"parent": "minecraft:block/block", "textures": textures, "elements": elements}}


def blockstate():
    return {"variants": {"": {"model": f"{NAMESPACE}:block/{NAME}"}}}
