"""Experiment bench: a small lab side table with a tiled top, oak apron and legs on iron feet, and a lower shelf."""
import random

from pix import WOOD, IRON, TILE, BRASS, Tex, planks, grain, rivet, plate, speckle

NS = "frostedresearch:block/"


def top():
    t = Tex()
    # Oak rim, its grain running along each side, mitred at the corners.
    grain(t, 0, 0, 32, 3, 11, vertical=False, base=4)
    grain(t, 0, 29, 32, 32, 12, vertical=False, base=4)
    grain(t, 0, 0, 3, 32, 13, vertical=True, base=4)
    grain(t, 29, 0, 32, 32, 14, vertical=True, base=4)
    for i in range(3):  # mitre lines
        t.set(i, i, WOOD[2]);
        t.set(31 - i, i, WOOD[2]);
        t.set(i, 31 - i, WOOD[2]);
        t.set(31 - i, 31 - i, WOOD[2])
    # The rim's inner edge drops into the tile field.
    for i in range(3, 29):
        t.set(i, 2, WOOD[2]);
        t.set(2, i, WOOD[2]);
        t.set(i, 29, WOOD[5]);
        t.set(29, i, WOOD[5])
    # Three by three ceramic tiles with grout between.
    rnd = random.Random(7)
    starts = [3, 12, 21]
    for gy, y0 in enumerate(starts):
        for gx, x0 in enumerate(starts):
            base = 4 if (gx + gy) % 2 == 0 else 3
            t.rect(x0, y0, x0 + 8, y0 + 8, TILE[base])
            t.outline(x0, y0, x0 + 8, y0 + 8, TILE[base + 2], TILE[base - 2])
            speckle(t, x0 + 1, y0 + 1, x0 + 7, y0 + 7, [TILE[base - 1], TILE[base + 1]], 0.12, rnd.randrange(1000))
    for i in range(3, 29):
        t.set(11, i, TILE[1]);
        t.set(20, i, TILE[1]);
        t.set(i, 11, TILE[1]);
        t.set(i, 20, TILE[1])
    # A little life: a faint ring where a beaker stood, a chipped corner.
    for x, y in [(14, 14), (15, 13), (16, 13), (17, 14), (17, 15), (16, 16), (15, 16), (14, 15)]:
        t.set(x, y, TILE[2])
    t.set(27, 21, TILE[1])
    # Iron caps over the four corners, as on the edges below them.
    for cx, cy in [(0, 0), (29, 0), (0, 29), (29, 29)]:
        plate(t, cx, cy, cx + 3, cy + 3)
        t.set(cx + 1, cy + 1, IRON[7])
    return t


def side():
    """Elevation of one side: every element samples its own height and position from it."""
    t = Tex()
    # Board edge, y 13–16 (rows 0–5).
    grain(t, 0, 0, 32, 6, 21, vertical=False, base=4)
    for x in range(32):
        t.set(x, 0, WOOD[6]);
        t.set(x, 5, WOOD[1])
    for x0 in (0, 29):
        plate(t, x0, 0, x0 + 3, 6)
        t.set(x0 + 1, 2, IRON[7]);
        t.set(x0 + 2, 3, IRON[1])
    # Apron, y 11–13 (rows 6–9), between the legs' outer faces.
    grain(t, 3, 6, 29, 10, 22, vertical=False, base=3)
    for x in range(3, 29):
        t.set(x, 6, WOOD[1])  # in the shadow of the board
    for x in (9, 22):
        rivet(t, x, 7)
    # A small brass plate in the middle of each apron.
    t.rect(13, 7, 19, 10, BRASS[3])
    for x in range(13, 19):
        t.set(x, 7, BRASS[5]);
        t.set(x, 9, BRASS[1])
    t.set(13, 8, BRASS[2]);
    t.set(18, 8, BRASS[2])
    for x in (14, 16, 17):
        t.set(x, 8, BRASS[1])  # engraved letters
    # Legs, y 0–11 (rows 10–31), on iron feet.
    for x0 in (3, 24):
        grain(t, x0, 10, x0 + 5, 32, 23 + x0, vertical=True, base=4)
        t.set(x0, 10, WOOD[2]);
        t.set(x0 + 4, 10, WOOD[2])
        plate(t, x0, 27, x0 + 5, 32, mid=3)
        t.set(x0 + 1, 28, IRON[6])
        for x in range(x0, x0 + 5):
            t.set(x, 26, IRON[1])  # the ferrule's top lip
    # Shelf edge, y 3–4 (rows 24–25), seen between the legs.
    for x in range(8, 24):
        t.set(x, 24, WOOD[5]);
        t.set(x, 25, WOOD[2])
    return t


def under():
    """Plan view for the faces looking up or down: boards, with the iron feet under the legs."""
    t = Tex()
    planks(t, 0, 0, 32, 32, 31, board=8, base=3)
    for x0, y0 in [(3, 3), (24, 3), (3, 24), (24, 24)]:
        plate(t, x0, y0, x0 + 5, y0 + 5, mid=3)
    return t


def model():
    def box(a, b, faces, **extra):
        return {"from": a, "to": b, "faces": faces, **extra}

    def sides(texture="#side", cull=None):
        faces = {}
        for name in ("north", "south", "west", "east"):
            face = {"texture": texture}
            if cull and name in cull:
                face["cullface"] = name
            faces[name] = face
        return faces

    elements = [
        # Top board with the tile inlay.
        box([0, 13, 0], [16, 16, 16], {"up": {"texture": "#top", "cullface": "up"}, "down": {"texture": "#under"},
                                       **sides(cull=("north", "south", "west", "east"))}),
        # Apron under the board.
        box([1.5, 11, 1.5], [14.5, 13, 14.5], {"down": {"texture": "#under"}, **sides()}),
    ]
    for x in (1.5, 12):
        for z in (1.5, 12):
            elements.append(
                box([x, 0, z], [x + 2.5, 11, z + 2.5], {"down": {"texture": "#under", "cullface": "down"}, **sides()}))
    elements.append(
        box([2.5, 3, 2.5], [13.5, 4, 13.5], {"up": {"texture": "#under"}, "down": {"texture": "#under"}, **sides()}))
    return {
        "parent": "minecraft:block/block",
        "textures": {"particle": NS + "experiment_bench_side", "top": NS + "experiment_bench_top",
                     "side": NS + "experiment_bench_side", "under": NS + "experiment_bench_under"},
        "elements": elements,
    }


TEXTURES = {"experiment_bench_top": top, "experiment_bench_side": side, "experiment_bench_under": under}
