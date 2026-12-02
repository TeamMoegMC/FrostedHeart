"""Warehouse: the stock of a town storeroom on a spruce pallet — a big iron-strapped crate with an inventory clipboard,
a smaller crate set on it at an angle, a tied burlap sack and a small iron-hooped keg.

Everything above the pallet samples the gear sheet; the pallet's deck is its own elevation texture.
"""
import random

from kit import (SPRUCE, IRON, BURLAP, PAPER, CREAM, INK, BLACK, Tex, Sheet, box, face, prop, planks, grain, rivet,
                 hline, vline, fill_region, bevel_region, strip_region, ref, horizontal_blockstate, lerp)

NAME = "warehouse"
DIR = "town"
PREVIEWS = [(NAME, False)]

# Fresh crate pine, a little yellower and lighter than the spruce of the pallet and the floor.
PINE = ["#3d2a17", "#55391f", "#6e4d2b", "#866137", "#9b7444", "#ad8652", "#bf9963", "#cfac78"]
ROPE = ["#5d4a2e", "#7f6740", "#a38857", "#c4a974"]
STENCIL = "#2e2219"
RED_STENCIL = "#7a2e22"

PALLET_TOP = 1.5


def pc(palette, i):
    return palette[max(0, min(len(palette) - 1, i))]


def pallet():
    """The deck seen from above: five boards along x with dark gaps, nail heads over the three stringers below."""
    t = Tex()
    t.rect(0, 0, 32, 32, SPRUCE[0])
    rnd = random.Random(3)
    for i, y0 in enumerate((1, 7, 13, 19, 25)):
        grain(t, 1, y0, 31, y0 + 5, 40 + i, vertical=False, palette=SPRUCE, base=5)
        hline(t, 1, 31, y0, SPRUCE[6])
        hline(t, 1, 31, y0 + 4, SPRUCE[3])
        for x in (2, 15, 29):
            t.set(x, y0 + 1 + rnd.randrange(3), IRON[5])
    # The stringers show in the gaps.
    for x0 in (1, 14, 27):
        for y0 in (6, 12, 18, 24):
            t.rect(x0, y0, x0 + 4, y0 + 1, SPRUCE[2])
    return t


gear = Sheet("warehouse_gear")


def pallet_edge(boards_along):
    """A pallet side, 15 × 1.5 units: the deck's edge on top, then the blocks with dark gaps between."""

    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, SPRUCE[0])
        if boards_along:
            hline(t, x0, x1, y0, SPRUCE[6])
        else:
            for i, b in enumerate((0, 6, 12, 18, 24)):
                hline(t, x0 + b, min(x1, x0 + b + 5), y0, SPRUCE[6] if i % 2 else SPRUCE[5])
        for b in (0, 13, 26):
            t.rect(x0 + b, y0 + 1, x0 + b + 4, y1, SPRUCE[4])
            vline(t, x0 + b, y0 + 1, y1, SPRUCE[5])
            vline(t, x0 + b + 3, y0 + 1, y1, SPRUCE[2])

    return draw


gear.add("pallet_long", 15, PALLET_TOP, pallet_edge(True))
gear.add("pallet_end", 15, PALLET_TOP, pallet_edge(False))

UP_ARROW = ["..#..", ".###.", "#.#.#", "..#..", "..#.."]


def stencil(t, x, y, rows, color=STENCIL):
    for j, row in enumerate(rows):
        for i, c in enumerate(row):
            if c == "#":
                t.set(x + i, y + j, color)


def crate_face(seed, palette=PINE, straps=(), mark=None, base=4, lid=False):
    """A crate side: boards inside a raised frame of battens, iron corner brackets, optional straps and stencil.

    straps: columns (px from the region's left edge) of vertical iron straps; mark: "arrows", "number" or None.
    lid: boards run the other way, for the top.
    """

    def draw(t, x0, y0, x1, y1):
        w, h = x1 - x0, y1 - y0
        planks(t, x0, y0, x1, y1, seed, board=5, vertical=lid, palette=palette, base=base - 1)
        # The frame: 2 px battens, lit along their top and left, the field below them in their shadow.
        for (a, b, c, d) in ((x0, y0, x1, y0 + 2), (x0, y1 - 2, x1, y1), (x0, y0, x0 + 2, y1), (x1 - 2, y0, x1, y1)):
            t.rect(a, b, c, d, pc(palette, base + 1))
        grain(t, x0 + 2, y0, x1 - 2, y0 + 2, seed + 1, vertical=False, palette=palette, base=base + 1)
        grain(t, x0 + 2, y1 - 2, x1 - 2, y1, seed + 2, vertical=False, palette=palette, base=base + 1)
        hline(t, x0, x1, y0, pc(palette, base + 3))
        vline(t, x0, y0, y1, pc(palette, base + 2))
        hline(t, x0, x1, y1 - 1, pc(palette, base - 2))
        vline(t, x1 - 1, y0, y1, pc(palette, base - 2))
        hline(t, x0 + 2, x1 - 2, y0 + 2, pc(palette, base - 3))
        vline(t, x0 + 2, y0 + 2, y1 - 2, pc(palette, base - 2))
        # Iron corner brackets.
        for cx, cy, sx, sy in ((x0, y0, 1, 1), (x1 - 1, y0, -1, 1), (x0, y1 - 1, 1, -1), (x1 - 1, y1 - 1, -1, -1)):
            for i in range(3):
                t.set(cx + sx * i, cy, IRON[3])
                t.set(cx, cy + sy * i, IRON[3])
            t.set(cx, cy, IRON[5])
            t.set(cx + sx, cy + sy, IRON[1])
        for sx in straps:
            x = x0 + sx
            vline(t, x, y0, y1, IRON[2])
            vline(t, x + 1, y0, y1, IRON[0])
            for ry in (y0 + 1, y1 - 2):
                t.set(x, ry, IRON[5])
        if mark == "arrows":
            mx = x0 + w // 2 - 6
            my = y0 + h // 2 - 3
            stencil(t, mx, my, UP_ARROW, RED_STENCIL)
            stencil(t, mx + 7, my, UP_ARROW, RED_STENCIL)
            hline(t, mx, mx + 12, my + 6, RED_STENCIL)
        elif mark == "diamond":
            # A shipper's mark: a stencilled diamond round a dot.
            mx, my = x0 + w // 2 - 3, y0 + h // 2 - 3
            stencil(t, mx, my, ["...#...", "..#.#..", ".#...#.", "#..#..#", ".#...#.", "..#.#..", "...#..."])

    return draw


# Big crate A: x 1.5–10.5, y 1.5–10.5, z 5–14.5.
A = ((1.5, PALLET_TOP, 5), (10.5, 10.5, 14.5))
gear.add("a_north", 9, 9, crate_face(11, straps=(4, 13)))
gear.add("a_south", 9, 9, crate_face(12, straps=(4, 13), mark="diamond"))
gear.add("a_side", 9.5, 9, crate_face(13, mark="arrows"))
gear.add("a_top", 9, 9.5, crate_face(14, straps=(4, 13), lid=True, base=5))

# Small crate B, darker and weathered, set on A and turned.
B = ((2.5, 10.5, 6.75), (8.5, 15.5, 12.75))
gear.add("b_side", 6, 5, crate_face(21, palette=SPRUCE, base=5))
gear.add("b_front", 6, 5, crate_face(22, palette=SPRUCE, base=5, mark="diamond"))


def b_top(t, x0, y0, x1, y1):
    crate_face(23, palette=SPRUCE, base=5, lid=True)(t, x0, y0, x1, y1)
    # A paper label tacked on the lid.
    t.rect(x0 + 3, y0 + 4, x0 + 9, y0 + 8, PAPER[3])
    t.outline(x0 + 3, y0 + 4, x0 + 9, y0 + 8, PAPER[4], PAPER[1])
    hline(t, x0 + 4, x0 + 8, y0 + 5, INK)
    hline(t, x0 + 4, x0 + 7, y0 + 6, PAPER[0])


gear.add("b_top", 6, 6, b_top)


def clipboard(t, x0, y0, x1, y1):
    """The inventory sheet: a hardboard backing, a steel clip, ruled lines and a column of ticks."""
    t.rect(x0, y0, x1, y1, SPRUCE[3])
    t.outline(x0, y0, x1, y1, SPRUCE[4], SPRUCE[1])
    t.rect(x0 + 1, y0 + 2, x1 - 1, y1 - 1, PAPER[4])
    vline(t, x1 - 2, y0 + 2, y1 - 1, PAPER[2])
    for y in range(y0 + 3, y1 - 1, 2):
        hline(t, x0 + 1, x1 - 3, y, PAPER[1])
        t.set(x0 + 1, y, INK)
    t.set(x1 - 2, y0 + 3, "#3b6f3b")
    t.set(x1 - 2, y0 + 5, "#3b6f3b")
    t.set(x1 - 2, y0 + 7, "#a33b2c")
    t.rect(x0 + 2, y0, x1 - 2, y0 + 2, IRON[5])
    hline(t, x0 + 2, x1 - 2, y0 + 1, IRON[3])
    t.set(x0 + 2, y0, IRON[7])


gear.add("clip", 3.5, 4.5, clipboard)
gear.add("clip_edge", 0.25, 4.5, fill_region(SPRUCE[2]))
gear.add("clip_top", 3.5, 0.25, fill_region(SPRUCE[4]))


# Keg: a stepped barrel, x 11–15.5, z 9.75–14.25.
def staves(hoops, palette=SPRUCE, base=4, ends=False):
    """Vertical staves with dark joints; iron hoops on the given rows (px from the top)."""

    def draw(t, x0, y0, x1, y1):
        for x in range(x0, x1):
            i = x - x0
            color = pc(palette, base - 2) if i % 3 == 2 else pc(palette, base + 1) if i % 3 == 0 else pc(palette, base)
            vline(t, x, y0, y1, color)
        for r in hoops:
            hline(t, x0, x1, y0 + r, IRON[1])
            if r + 1 < y1 - y0:
                hline(t, x0, x1, y0 + r + 1, IRON[3])

    return draw


def keg_top(t, x0, y0, x1, y1):
    """The head: a round lid of boards in a chime of stave ends, with a bung."""
    t.rect(x0, y0, x1, y1, SPRUCE[2])
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    r = (x1 - x0) / 2 - 0.6
    for y in range(y0, y1):
        for x in range(x0, x1):
            d = ((x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2) ** 0.5
            if d <= r - 1:
                t.set(x, y, SPRUCE[5] if (x - x0) % 3 else SPRUCE[4])
            elif d <= r:
                t.set(x, y, SPRUCE[3])
    t.set(int(cx), int(cy) - 1, SPRUCE[0])
    t.set(int(cx) + 1, int(cy) - 1, SPRUCE[1])


gear.add("keg_side", 4, 6.5, staves((1, 10), base=4))
gear.add("keg_belly", 5, 3, staves((0, 4), base=5))
gear.add("keg_top", 4, 4, keg_top)
gear.add("keg_belly_top", 5, 5, fill_region(SPRUCE[3]))


# Burlap sack: a full belly, a narrower body, shoulders gathered into a neck, a twine tie and a frayed tuft.
def burlap(seed, base=3, stamp=False, light_top=True, fray=False):
    """Woven sacking: a soft row weave, lighter towards the top; fray leaves a ragged top edge."""

    def draw(t, x0, y0, x1, y1):
        rnd = random.Random(seed)
        h = y1 - y0
        for y in range(y0, y1):
            row = base
            if light_top and h > 3:
                row = base + 1 if y - y0 < h // 3 else base - 1 if y - y0 >= h - 2 else base
            for x in range(x0, x1):
                c = BURLAP[row]
                if (y - y0) % 2 == 0 and (x - x0 + y) % 3 == 0:
                    c = BURLAP[max(0, row - 1)]
                elif rnd.random() < 0.05:
                    c = BURLAP[min(5, row + 1)]
                t.set(x, y, c)
        if fray:
            for x in range(x0, x1):
                if rnd.random() < 0.5:
                    t.set(x, y0, (0, 0, 0, 0))
        if stamp:
            # A faded wheat-ear stamp.
            mx, my = (x0 + x1) // 2, y0 + 2
            vline(t, mx, my, my + 4, "#6b583a")
            for j in (0, 2):
                t.set(mx - 1, my + j, "#6b583a")
                t.set(mx + 1, my + j, "#6b583a")

    return draw


gear.add("belly_side", 4.5, 3.5, burlap(31, base=3, stamp=True))
gear.add("belly_back", 4.5, 3.5, burlap(32, base=3))
gear.add("belly_top", 4.5, 4.5, burlap(33, base=3, light_top=False))
gear.add("body_side", 4, 2.5, burlap(34, base=4, light_top=False))
gear.add("body_top", 4, 4, burlap(35, base=4, light_top=False))
gear.add("shoulder_side", 2.5, 0.5, fill_region(BURLAP[3]))
gear.add("shoulder_top", 2.5, 2.5, burlap(36, base=3, light_top=False))
gear.add("neck", 1.5, 0.75, fill_region(BURLAP[2]))
gear.add("tie", 2, 0.5, strip_region(ROPE, 2))
gear.add("tie_top", 2, 2, fill_region(ROPE[2]))
gear.add("tuft", 2.5, 1, burlap(37, base=4, light_top=False, fray=True))
gear.add("tuft_top", 2.5, 2.5, burlap(38, base=4, light_top=False))


def coil_top(t, x0, y0, x1, y1):
    """A coil of rope seen from above: rings of twisted rope, the hole in the middle open."""
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    for y in range(y0, y1):
        for x in range(x0, x1):
            d = ((x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2) ** 0.5
            if d > (x1 - x0) / 2:
                continue
            if d < 1.6:
                continue
            ring = int(d)
            twist = (x + y) % 2
            t.set(x, y, ROPE[3] if ring % 2 == 0 and twist else ROPE[2] if ring % 2 == 0 else ROPE[1])


def coil_side(t, x0, y0, x1, y1):
    for x in range(x0, x1):
        t.set(x, y0, ROPE[3] if x % 2 else ROPE[2])
        t.set(x, y1 - 1, ROPE[1] if x % 2 else ROPE[0])


gear.add("coil_top", 4, 4, coil_top)
gear.add("coil_side", 4, 1, coil_side)
gear.add("coil_in", 1, 1, fill_region(ROPE[1]))


def model():
    T = "#gear"
    (ax0, ay0, az0), (ax1, ay1, az1) = A
    (bx0, by0, bz0), (bx1, by1, bz1) = B
    b_rot = {"origin": [(bx0 + bx1) / 2, by0, (bz0 + bz1) / 2], "axis": "y", "angle": 22.5}
    sack_rot = {"origin": [12.75, PALLET_TOP, 3.75], "axis": "y", "angle": 22.5}
    elements = [
        # Pallet.
        box([0.5, 0, 0.5], [15.5, PALLET_TOP, 15.5], {
            "north": face(T, gear.uv("pallet_long")), "south": face(T, gear.uv("pallet_long")),
            "west": face(T, gear.uv("pallet_end")), "east": face(T, gear.uv("pallet_end")),
            "up": face("#pallet"), "down": face("#pallet", cull="down")}),
        # Big crate and the clipboard on its front.
        prop([ax0, ay0, az0], [ax1, ay1, az1], gear, T, north="a_north", south="a_south", ew="a_side", up="a_top"),
        prop([4.5, 4, az0 - 0.25], [8, 8.5, az0], gear, T, ns="clip", ew="clip_edge", up="clip_top"),
        # Small crate on top, turned.
        prop([bx0, by0, bz0], [bx1, by1, bz1], gear, T, north="b_front", south="b_side", ew="b_side", up="b_top",
             rotation=b_rot),
        # Keg.
        prop([11.25, PALLET_TOP, 10], [15.25, 8, 14], gear, T, ns="keg_side", ew="keg_side", up="keg_top"),
        prop([10.75, 3.25, 9.5], [15.75, 6.25, 14.5], gear, T, ns="keg_belly", ew="keg_belly", up="keg_belly_top",
             down="keg_belly_top"),
        # Sack, turned a little, in front of the keg.
        prop([10.5, PALLET_TOP, 1.5], [15, 5, 6], gear, T, north="belly_side", south="belly_back",
             ew="belly_back", up="belly_top", rotation=sack_rot),
        prop([10.75, 5, 1.75], [14.75, 7.5, 5.75], gear, T, ns="body_side", ew="body_side", up="body_top",
             rotation=sack_rot),
        prop([11.5, 7.5, 2.5], [14, 8, 5], gear, T, ns="shoulder_side", ew="shoulder_side", up="shoulder_top",
             rotation=sack_rot),
        prop([12, 8, 3], [13.5, 8.75, 4.5], gear, T, ns="neck", ew="neck", rotation=sack_rot),
        prop([11.75, 8.25, 2.75], [13.75, 8.75, 4.75], gear, T, ns="tie", ew="tie", up="tie_top", down="tie_top",
             rotation=sack_rot),
        prop([11.5, 8.75, 2.5], [14, 9.75, 5], gear, T, ns="tuft", ew="tuft", up="tuft_top", down="tuft_top",
             rotation=sack_rot),
        # A coil of rope on the free corner of the pallet.
        prop([3.5, PALLET_TOP, 0.75], [7.5, PALLET_TOP + 1, 4.75], gear, T, ns="coil_side", ew="coil_side",
             up="coil_top"),
    ]
    return {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": ref(DIR, "warehouse_pallet"), "pallet": ref(DIR, "warehouse_pallet"),
                     "gear": ref(DIR, "warehouse_gear")},
        "elements": elements,
    }


def models():
    return {NAME: model()}


def blockstate():
    return horizontal_blockstate(lambda c: "frostedheart:block/warehouse", legacy_vertical="south")


TEXTURES = {"warehouse_pallet": pallet, "warehouse_gear": gear.draw}
