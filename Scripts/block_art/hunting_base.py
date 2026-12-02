"""Hunting base: a hunter's trunk — walnut boards bound with leather straps and iron corners, rope handles at the ends —
with a fur pelt thrown over the lid and hanging down the front, a recurve bow lying across it and a leather quiver of
fletched arrows standing at the back corner.

The trunk is centred in x and z, so opposite faces sample the same columns of their elevation textures; the pelt, bow,
quiver, arrows and handles are props on the gear sheet.
"""
import random

from kit import (WALNUT, LEATHER, FUR, STEEL, BRASS, BURLAP, CLOTH, RED, BLACK, Tex, Sheet, box, face, prop, planks,
                 rivet, hline, vline, line, fill_region, bevel_region, strip_region, ref, horizontal_blockstate)

NAME = "hunting_base"
DIR = "town"
PREVIEWS = [(NAME, False)]

BODY_X, BODY_Z, BODY_TOP = (1, 15), (2.5, 13.5), 8  # the box
LID_X, LID_Z, LID_TOP = (0.5, 15.5), (2, 14), 10.5  # the lid, overhanging by half a unit
PELT_X = (3.5, 12.5)
STRAPS = ((2.5, 3.5), (12.5, 13.5))  # x of the two straps, which run up the front, over the lid and down the back
ROPE = "#b59c68"
ROPE_DARK = "#7f6a42"
BOW = ["#1f130a", "#3a2412", "#5a3a1e", "#b5803f", "#cfa05a"]


def px(v):
    return int(round(v * 2))


# Rows: the lid is y 8–10.5 (rows 11–15), the body y 0–8 (rows 16–31).

def corner_iron(t, x0, x1, y0, y1, left):
    """An L of iron over a corner of the body: a vertical leg along the edge and a foot along the bottom."""
    t.rect(x0, y0, x1, y1, STEEL[4])
    for y in range(y0, y1):
        t.set(x0, y, STEEL[6])
        t.set(x1 - 1, y, STEEL[2])
    t.set(x0, y0, STEEL[7])
    rivet(t, x0 + (0 if left else x1 - x0 - 2), y0 + 2, STEEL)
    rivet(t, x0 + (0 if left else x1 - x0 - 2), y1 - 4, STEEL)


def body_boards(t, x0, x1, seed):
    planks(t, x0, 16, x1, 32, seed, board=5, palette=WALNUT, base=4)
    hline(t, x0, x1, 16, WALNUT[0])  # in the shadow of the lid
    hline(t, x0, x1, 17, WALNUT[2])
    # The bottom rail: a darker board the trunk stands on.
    t.rect(x0, 29, x1, 32, WALNUT[3])
    hline(t, x0, x1, 29, WALNUT[5])
    hline(t, x0, x1, 31, WALNUT[1])
    vline(t, x0, 16, 32, WALNUT[5])
    vline(t, x1 - 1, 16, 32, WALNUT[1])


def lid_band(t, x0, x1, seed):
    planks(t, x0, 11, x1, 16, seed, board=6, palette=WALNUT, base=5)
    hline(t, x0, x1, 11, WALNUT[7])
    hline(t, x0, x1, 15, WALNUT[2])
    # Iron caps over the lid's corners.
    for cx in (x0, x1 - 3):
        t.rect(cx, 11, cx + 3, 16, STEEL[4])
        hline(t, cx, cx + 3, 11, STEEL[6])
        hline(t, cx, cx + 3, 15, STEEL[2])
        t.set(cx + 1, 13, STEEL[7])
        t.set(cx + 2, 14, STEEL[1])


def strap(t, col, y0, y1, buckle=None):
    """A leather strap two pixels wide, with stitching on its lit edge and an optional brass buckle at row buckle."""
    for y in range(y0, y1):
        t.set(col, y, LEATHER[3])
        t.set(col + 1, y, LEATHER[1])
        if y % 3 == 0:
            t.set(col, y, LEATHER[2])
    if buckle is not None:
        t.outline(col - 1, buckle, col + 3, buckle + 4, BRASS[5], BRASS[2])
        t.set(col, buckle + 1, BRASS[4])
        t.set(col + 1, buckle + 2, LEATHER[0])


def front():
    t = Tex()
    x0, x1 = px(16 - BODY_X[1]), px(16 - BODY_X[0])
    body_boards(t, x0, x1, 11)
    lid_band(t, px(16 - LID_X[1]), px(16 - LID_X[0]), 12)
    corner_iron(t, x0, x0 + 3, 18, 32, True)
    corner_iron(t, x1 - 3, x1, 18, 32, False)
    for a, b in STRAPS:
        col = px(16 - b)
        strap(t, col, 11, 29, buckle=21)
    return t


def back():
    t = Tex()
    x0, x1 = px(BODY_X[0]), px(BODY_X[1])
    body_boards(t, x0, x1, 21)
    lid_band(t, px(LID_X[0]), px(LID_X[1]), 22)
    corner_iron(t, x0, x0 + 3, 18, 32, True)
    corner_iron(t, x1 - 3, x1, 18, 32, False)
    for a, b in STRAPS:
        strap(t, px(a), 11, 29)
    # Two hinges across the seam between lid and body.
    for hx in (10, 20):
        t.rect(hx, 12, hx + 3, 19, STEEL[3])
        vline(t, hx, 12, 19, STEEL[5])
        vline(t, hx + 2, 12, 19, STEEL[1])
        hline(t, hx, hx + 3, 15, STEEL[6])
        t.set(hx + 1, 13, STEEL[6])
        t.set(hx + 1, 17, STEEL[6])
    return t


def side():
    t = Tex()
    x0, x1 = px(BODY_Z[0]), px(BODY_Z[1])
    body_boards(t, x0, x1, 31)
    lid_band(t, px(LID_Z[0]), px(LID_Z[1]), 32)
    corner_iron(t, x0, x0 + 3, 18, 32, True)
    corner_iron(t, x1 - 3, x1, 18, 32, False)
    return t


def top():
    t = Tex()
    x0, x1, z0, z1 = px(LID_X[0]), px(LID_X[1]), px(LID_Z[0]), px(LID_Z[1])
    planks(t, x0, z0, x1, z1, 41, board=6, palette=WALNUT, base=5)
    t.outline(x0, z0, x1, z1, WALNUT[7], WALNUT[2])
    for cx, cz in ((x0, z0), (x1 - 3, z0), (x0, z1 - 3), (x1 - 3, z1 - 3)):
        t.rect(cx, cz, cx + 3, cz + 3, STEEL[4])
        t.outline(cx, cz, cx + 3, cz + 3, STEEL[6], STEEL[2])
        t.set(cx + 1, cz + 1, STEEL[7])
    for a, b in STRAPS:
        col = px(a)
        for z in range(z0, z1):
            t.set(col, z, LEATHER[3])
            t.set(col + 1, z, LEATHER[2])
            if z % 3 == 0:
                t.set(col, z, LEATHER[2])
    return t


def bottom():
    t = Tex()
    planks(t, 0, 0, 32, 32, 51, board=8, palette=WALNUT, base=2)
    return t


# --- The gear sheet. -------------------------------------------------------------------------------------------------

gear = Sheet("hunting_base_gear")


def fur_fill(t, x0, y0, x1, y1, seed):
    """Fur, hair lying away from the region's top edge: a darker spine down the middle, lighter flanks, and soft
    streaks one shade either side of the ground they lie on."""
    rnd = random.Random(seed)
    w = x1 - x0
    tone = {}
    for y in range(y0, y1):
        for x in range(x0, x1):
            d = abs((x - x0) + 0.5 - w / 2) / (w / 2)  # 0 on the spine, 1 at the edges
            k = 2 if d < 0.2 else 3 if d < 0.45 else 4 if d < 0.82 else 5
            tone[x, y] = k
            t.set(x, y, FUR[k])
    for _ in range(w * (y1 - y0) // 9):
        x = rnd.randrange(x0, x1)
        y = rnd.randrange(y0, y1)
        k = tone[x, y] + (1 if rnd.random() < 0.45 else -1)
        for i in range(rnd.randrange(2, 4)):
            if y + i < y1:
                t.set(x, y + i, FUR[max(0, min(7, k))])


CLEAR = (0, 0, 0, 0)


def hide_outline(t, x0, y0, x1, y1, seed, top_full=True):
    """Cuts the outline of a hide out of a filled region: sides ragged by a pixel, the far end ragged and three or four
    pixels short in the middle, a leg flap reaching to the end at each corner, a dark rim of hair along the cut."""
    rnd = random.Random(seed)
    w, h = x1 - x0, y1 - y0
    for i in range(w):
        middle = abs(i + 0.5 - w / 2) / (w / 2)
        if middle > 0.72:
            cut = 0 if 0.8 < middle < 0.97 else 1  # the legs, a little ragged at their tips
        else:
            cut = 3 + rnd.randrange(0, 2)
        for y in range(y1 - cut, y1):
            t.set(x0 + i, y, CLEAR)
        t.set(x0 + i, y1 - cut - 1, FUR[0] if middle < 0.4 else FUR[1])
    for y in range(y0 + (2 if top_full else 0), y1):
        for x in (x0, x1 - 1):
            if rnd.random() < 0.45:
                t.set(x, y, CLEAR)


def draw_pelt_drape(t, x0, y0, x1, y1):
    fur_fill(t, x0, y0, x1, y1, 61)
    hline(t, x0, x1, y0, FUR[4])  # the fold over the lid's edge catches the light
    for x in range(x0 + 2, x1 - 2):
        if abs(x + 0.5 - (x0 + x1) / 2) < 2:
            t.set(x, y0, FUR[2])
    hide_outline(t, x0, y0, x1, y1, 62)


def draw_pelt_top(t, x0, y0, x1, y1):
    """The pelt seen from above: the spine running back from the fold to the hide's ragged end and its hind legs."""
    fur_fill(t, x0, y0, x1, y1, 71)
    hide_outline(t, x0, y0, x1, y1, 72)


def draw_pelt_edge(t, x0, y0, x1, y1):
    """The pelt's thickness seen from the side, gapped like the ragged edge above it."""
    rnd = random.Random(x0 * 31 + y0)
    for x in range(x0, x1):
        if rnd.random() < 0.8:
            t.set(x, y0, FUR[2] if rnd.random() < 0.5 else FUR[3])


PELT_W = PELT_X[1] - PELT_X[0]
gear.add("pelt_drape", PELT_W, 8.5, draw_pelt_drape)
gear.add("pelt_drape_side", 0.5, 8.5, lambda t, x0, y0, x1, y1: [t.set(x0, y, FUR[2]) for y in range(y0, y1 - 4)])
gear.add("pelt_top", PELT_W, 11, draw_pelt_top)
gear.add("pelt_top_side", 11, 0.5, draw_pelt_edge)
gear.add("pelt_top_front", PELT_W, 0.5, fill_region(FUR[4]))


def draw_bow(t, x0, y0, x1, y1):
    """A recurve bow seen from above, 26 × 10 px: a leather grip at the top edge, dark lacquered limbs sweeping down
    towards the string, horn tips flicking back away from it, and the string straight across near the bottom."""
    w = x1 - x0
    for i in range(w):
        d = abs(i + 0.5 - w / 2) / (w / 2)  # 0 at the grip, 1 at a tip
        if d < 0.84:
            row = 1.0 + 5.6 * (d / 0.84) ** 1.7
        else:
            row = 6.6 - 3.0 * ((d - 0.84) / 0.16)
        r = int(round(row))
        x = x0 + i
        if d < 0.92:
            t.set(x, y0 + r, BOW[2])
            t.set(x, y0 + r + 1, BOW[0])
        else:
            t.set(x, y0 + r, CLOTH[3])  # horn nock
    mid = x0 + w // 2
    for x in range(mid - 2, mid + 2):
        t.set(x, y0 + 0, LEATHER[3])
        t.set(x, y0 + 1, LEATHER[2])
        t.set(x, y0 + 2, LEATHER[1])
    t.set(mid - 1, y0 + 1, BRASS[4])
    hline(t, x0 + 2, x1 - 2, y0 + 8, CLOTH[4])


gear.add("bow", 13, 5, draw_bow)

BUCKSKIN = ["#4a3a22", "#6b5534", "#8a7246", "#a08756", "#b89f6c", "#cdb684"]
QUIVER_DARK = ["#24160c", "#352214", "#4a301c"]


def draw_quiver(t, x0, y0, x1, y1):
    """A buckskin quiver, 5 × 10 px: a dark leather collar, a laced seam, a fringe along its foot."""
    t.rect(x0, y0, x1, y1, BUCKSKIN[3])
    vline(t, x0, y0, y1, BUCKSKIN[4])
    vline(t, x1 - 1, y0, y1, BUCKSKIN[1])
    t.rect(x0, y0, x1, y0 + 2, QUIVER_DARK[2])
    hline(t, x0, x1, y0, QUIVER_DARK[1] if False else "#5f3f25")
    hline(t, x0, x1, y0 + 2, BUCKSKIN[1])
    for y in range(y0 + 3, y1 - 3):
        t.set(x0 + 2, y, BUCKSKIN[2] if (y - y0) % 2 else QUIVER_DARK[1])
    for x in range(x0, x1):
        for y in range(y1 - 3, y1):
            t.set(x, y, BUCKSKIN[4] if (x - x0) % 2 == 0 else BUCKSKIN[1])
    hline(t, x0, x1, y1 - 4, QUIVER_DARK[1])


def draw_quiver_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, "#5f3f25")
    t.rect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, BLACK[0])


gear.add("quiver_side", 2.5, 5, draw_quiver)
gear.add("quiver_top", 2.5, 2.5, draw_quiver_top)


def draw_shaft(t, x0, y0, x1, y1):
    for y in range(y0, y1):
        t.set(x0, y, BOW[4] if y < y1 - 1 else BOW[3])
    t.set(x0, y0, BLACK[1])  # the nock


def draw_fletch(colors):
    def draw(t, x0, y0, x1, y1):
        """Three pixels wide, four tall: a vane either side of the shaft, barred, trimmed to a slope."""
        a, b = colors
        for y in range(y0, y1):
            k = y - y0
            if k >= 1:
                t.set(x0, y, a if k % 2 else b)
                t.set(x1 - 1, y, a if k % 2 else b)
            if k == 0:
                t.set(x0 + 1, y, BLACK[1])
            else:
                t.set(x0 + 1, y, BOW[4])
        t.set(x0, y1 - 1, (0, 0, 0, 0))
        t.set(x1 - 1, y1 - 1, (0, 0, 0, 0))

    return draw


gear.add("shaft", 0.5, 3, draw_shaft)
gear.add("shaft_top", 0.5, 0.5, fill_region(BLACK[1]))
gear.add("fletch_white", 1.5, 2, draw_fletch((CLOTH[4], CLOTH[2])))
gear.add("fletch_red", 1.5, 2, draw_fletch((RED[3], CLOTH[4])))


def draw_rope(t, x0, y0, x1, y1):
    """A twisted rope seen side on: diagonal strands, lit above and shaded below."""
    for x in range(x0, x1):
        for y in range(y0, y1):
            lit = (x + (y - y0)) % 3 != 0
            if y - y0 == 0:
                t.set(x, y, ROPE if lit else ROPE_DARK)
            else:
                t.set(x, y, ROPE_DARK if lit else "#5c4a2c")


gear.add("rope", 5, 1, draw_rope)
gear.add("rope_top", 0.5, 5, fill_region(ROPE))
gear.add("rope_end", 0.5, 1, fill_region(ROPE_DARK))
gear.add("cleat_face", 1, 2.5, bevel_region(STEEL, 4))
gear.add("cleat_edge", 0.5, 2.5, fill_region(STEEL[3]))
gear.add("cleat_top", 0.5, 1, fill_region(STEEL[5]))


def handle(side):
    """Two iron cleats on an end of the trunk and a rope grip between them; side is +1 for east, -1 for west."""
    T = "#gear"
    if side > 0:
        x_cleat, x_rope = (BODY_X[1], BODY_X[1] + 0.5), (BODY_X[1] + 0.5, BODY_X[1] + 1)
        out = {"east": "cleat_face"}
        rope_out = {"east": "rope"}
    else:
        x_cleat, x_rope = (BODY_X[0] - 0.5, BODY_X[0]), (BODY_X[0] - 1, BODY_X[0] - 0.5)
        out = {"west": "cleat_face"}
        rope_out = {"west": "rope"}
    parts = []
    for z0 in (5.5, 9.5):
        parts.append(prop([x_cleat[0], 4, z0], [x_cleat[1], 6.5, z0 + 1], gear, T, ns="cleat_edge", up="cleat_top",
                          **out))
    parts.append(prop([x_rope[0], 4.5, 5.5], [x_rope[1], 5.5, 10.5], gear, T, ns="rope_end", up="rope_top",
                      down="rope_top", **rope_out))
    return parts


def arrow(x, z, top, fletch):
    """A shaft from the quiver's mouth to top, fletched by two crossed vanes."""
    return [
        prop([x, top - 3, z], [x + 0.5, top, z + 0.5], gear, "#gear", ns="shaft", ew="shaft", up="shaft_top"),
        prop([x - 0.5, top - 2, z + 0.25], [x + 1, top, z + 0.25], gear, "#gear", ns=fletch),
        prop([x + 0.25, top - 2, z - 0.5], [x + 0.25, top, z + 1], gear, "#gear", ew=fletch),
    ]


def model():
    T = "#gear"
    bx0, bx1 = BODY_X
    bz0, bz1 = BODY_Z
    lx0, lx1 = LID_X
    lz0, lz1 = LID_Z
    p0, p1 = PELT_X
    elements = [
        # The body and the lid.
        box([bx0, 0, bz0], [bx1, BODY_TOP, bz1], {"north": face("#front"), "south": face("#back"),
                                                  "west": face("#side"), "east": face("#side"),
                                                  "down": face("#bottom", cull="down")}),
        box([lx0, BODY_TOP, lz0], [lx1, LID_TOP, lz1], {"north": face("#front"), "south": face("#back"),
                                                        "west": face("#side"), "east": face("#side"),
                                                        "up": face("#top"), "down": face("#bottom")}),
        # The pelt: lying on the lid, folded over its front edge and hanging down the front.
        prop([p0, LID_TOP, 1.5], [p1, LID_TOP + 0.5, 12.5], gear, T, up="pelt_top", north="pelt_top_front",
             west="pelt_top_side", east=("pelt_top_side", True)),
        prop([p0, 2, 1.5], [p1, LID_TOP, 2], gear, T, north="pelt_drape", ew="pelt_drape_side"),
        # The bow, lying across the pelt.
        prop([1.5, LID_TOP + 0.6, 4.5], [14.5, LID_TOP + 0.6, 9.5], gear, T, up="bow",
             rotation={"origin": [8, LID_TOP + 0.6, 7], "axis": "y", "angle": 22.5}),
        # The quiver at the back corner.
        prop([12.75, LID_TOP, 9.5], [15.25, 15.5, 12], gear, T, ns="quiver_side", ew="quiver_side",
             up="quiver_top"),
        *arrow(13.25, 10.0, 19, "fletch_white"),
        *arrow(14.25, 10.5, 18.25, "fletch_red"),
        *arrow(13.5, 11.0, 19.5, "fletch_white"),
        # Rope handles at both ends.
        *handle(1),
        *handle(-1),
    ]
    return {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": ref(DIR, "hunting_base_side"), "front": ref(DIR, "hunting_base_front"),
                     "back": ref(DIR, "hunting_base_back"), "side": ref(DIR, "hunting_base_side"),
                     "top": ref(DIR, "hunting_base_top"), "bottom": ref(DIR, "hunting_base_bottom"),
                     "gear": ref(DIR, "hunting_base_gear")},
        "elements": elements,
    }


def models():
    return {NAME: model()}


def blockstate():
    return horizontal_blockstate(lambda c: "frostedheart:block/hunting_base", legacy_vertical="south")


TEXTURES = {"hunting_base_front": front, "hunting_base_back": back, "hunting_base_side": side,
            "hunting_base_top": top, "hunting_base_bottom": bottom, "hunting_base_gear": gear.draw}
