"""Transport station: a parcel platform scale — a cast-iron base painted dark green with gold pinstripes, an oak
weighing deck in an iron frame, a column at the back carrying a steelyard beam with a sliding brass poise and hanging
counterweights, and on the deck a string-tied kraft parcel with a shipping tag and a smaller parcel on top of it.
"""
import random

from kit import (PAINT_GREEN, GOLD_LEAF, BRASS, IRON, BLACK, WOOD, CREAM, PAPER, INK, RED, Tex, Sheet, box, face, prop,
                 grain, hline, vline, fill_region, bevel_region, strip_region, ref, horizontal_blockstate)

NAME = "transport_station"
DIR = "town"
PREVIEWS = [(NAME, False)]

KRAFT = ["#4f3820", "#6a4b2a", "#86613a", "#9b7347", "#ad8556", "#c09a69"]
STRING = ["#9c9378", "#c9c1a6", "#ebe6d4"]
G = PAINT_GREEN
BASE_TOP = 2
DECK_TOP = 2.75


def pinstripe(t, x0, y0, x1, y1, inset=1):
    """A gold line inset in a painted panel."""
    for x in range(x0 + inset, x1 - inset):
        t.set(x, y0 + inset, GOLD_LEAF[3])
        t.set(x, y1 - 1 - inset, GOLD_LEAF[2])
    for y in range(y0 + inset, y1 - inset):
        t.set(x0 + inset, y, GOLD_LEAF[3])
        t.set(x1 - 1 - inset, y, GOLD_LEAF[2])


def painted(x0, y0, x1, y1, base=3, stripe=True):
    """Fill with green paint, a lit top and left edge, a dark bottom and right edge."""

    def draw(t, *_):
        t.rect(x0, y0, x1, y1, G[base])
        t.outline(x0, y0, x1, y1, G[base + 2], G[base - 2])
        if stripe and x1 - x0 > 4 and y1 - y0 > 4:
            pinstripe(t, x0, y0, x1, y1, 2 if min(x1 - x0, y1 - y0) > 8 else 1)

    return draw


def base_top():
    """The base seen from above (y 2): green paint, a gold line round the edge, bolts at the corners."""
    t = Tex()
    t.rect(0, 0, 32, 32, G[2])
    t.rect(2, 2, 30, 30, G[3])
    t.outline(2, 2, 30, 30, G[5], G[1])
    pinstripe(t, 2, 2, 30, 30, 1)
    for x, y in ((3, 3), (27, 3), (3, 27), (27, 27)):
        t.rect(x, y, x + 2, y + 2, BRASS[3])
        t.set(x, y, BRASS[5])
        t.set(x + 1, y + 1, BRASS[1])
    # The deck's shadow on the frame, towards the south and east.
    hline(t, 4, 29, 23, G[1])
    vline(t, 28, 4, 24, G[1])
    return t


def base_bottom():
    t = Tex()
    t.rect(0, 0, 32, 32, G[1])
    t.outline(2, 2, 30, 30, G[2], G[0])
    return t


gear = Sheet("transport_station_gear")


def base_side(plate):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, G[3])
        hline(t, x0, x1, y0, G[5])
        hline(t, x0, x1, y1 - 1, G[0])
        hline(t, x0 + 2, x1 - 2, y0 + 1, GOLD_LEAF[3])
        # Feet at the corners.
        for fx in (x0, x1 - 3):
            t.rect(fx, y1 - 2, fx + 3, y1, BLACK[2])
            t.set(fx, y1 - 2, BLACK[3])
        if plate:
            mx = (x0 + x1) // 2
            t.rect(mx - 4, y0 + 1, mx + 4, y0 + 4, BRASS[3])
            t.outline(mx - 4, y0 + 1, mx + 4, y0 + 4, BRASS[5], BRASS[1])
            for x in (mx - 2, mx - 1, mx + 1, mx + 2):
                t.set(x, y0 + 2, BRASS[1])

    return draw


gear.add("base_front", 14, BASE_TOP, base_side(True))
gear.add("base_side", 14, BASE_TOP, base_side(False))


def deck_top(t, x0, y0, x1, y1):
    """Oak boards across the deck inside a riveted iron frame."""
    for i, bx in enumerate(range(x0 + 1, x1 - 1, 4)):
        grain(t, bx, y0 + 1, min(bx + 4, x1 - 1), y1 - 1, 70 + i, vertical=True, palette=WOOD, base=4)
        vline(t, min(bx + 3, x1 - 2), y0 + 1, y1 - 1, WOOD[1])
    t.outline(x0, y0, x1, y1, IRON[3], IRON[1])
    for x in (x0 + 1, x1 - 2):
        for y in (y0 + 1, y1 - 2):
            t.set(x, y, IRON[4])


gear.add("deck_top", 12, 9.5, deck_top)
gear.add("deck_long", 12, 0.75, strip_region(IRON, 2))
gear.add("deck_short", 9.5, 0.75, strip_region(IRON, 2))

# The column: a pedestal, the shaft, a brass head and finial.
gear.add("ped_ns", 5, 1.5, lambda t, x0, y0, x1, y1: painted(x0, y0, x1, y1, 3, False)(t))
gear.add("ped_ew", 3, 1.5, lambda t, x0, y0, x1, y1: painted(x0, y0, x1, y1, 3, False)(t))
gear.add("ped_top", 5, 3, lambda t, x0, y0, x1, y1: painted(x0, y0, x1, y1, 4, False)(t))


def column(t, x0, y0, x1, y1):
    painted(x0, y0, x1, y1, 3, True)(t)
    # A brass collar near the top.
    hline(t, x0, x1, y0 + 2, BRASS[4])
    hline(t, x0, x1, y0 + 3, BRASS[2])


gear.add("col_ns", 3, 7.5, column)
gear.add("col_ew", 2, 7.5, column)
gear.add("head_ns", 3.5, 1.5, strip_region(BRASS, 2))
gear.add("head_ew", 2, 1.5, strip_region(BRASS, 2))
gear.add("head_top", 3.5, 2, bevel_region(BRASS, 3))
gear.add("finial", 1, 1, bevel_region(BRASS, 4, 1, 2))


def beam(t, x0, y0, x1, y1):
    """The steelyard beam: blackened iron with brass graduations."""
    t.rect(x0, y0, x1, y1, BLACK[2])
    hline(t, x0, x1, y0, BLACK[3])
    for x in range(x0 + 3, x1 - 2, 4):
        t.set(x, y0, BRASS[4] if (x - x0) % 8 == 3 else BRASS[1])


gear.add("beam_ns", 13, 1, beam)
gear.add("beam_top", 13, 1, beam)
gear.add("beam_end", 1, 1, fill_region(BLACK[1]))


def poise(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, BRASS[3])
    t.outline(x0, y0, x1, y1, BRASS[5], BRASS[1])
    t.set(x0 + 1, y0 + 1, BRASS[6])


gear.add("poise", 1.5, 1.5, poise)
gear.add("pointer", 0.5, 1.5, fill_region(BRASS[5]))
gear.add("pointer_top", 0.5, 0.5, fill_region(BRASS[6]))
gear.add("rod", 0.5, 2.5, fill_region(IRON[2]))
gear.add("weight_side", 2, 1, strip_region(IRON, 3))
gear.add("weight_top", 2, 2, bevel_region(IRON, 4))
gear.add("weight2_side", 1.5, 0.75, strip_region(IRON, 3))
gear.add("weight2_top", 1.5, 1.5, bevel_region(IRON, 4))


def kraft(seed, string_cols=(), string_rows=(), label=False, stamp=False, palette=KRAFT, base=3, twine=STRING):
    """Wrapping paper with soft creases, a lit top edge, string crossing it at the given px offsets."""

    def draw(t, x0, y0, x1, y1):
        rnd = random.Random(seed)
        t.rect(x0, y0, x1, y1, palette[base])
        for _ in range((x1 - x0) * (y1 - y0) // 14):
            x, y = rnd.randrange(x0, x1), rnd.randrange(y0, y1)
            t.set(x, y, palette[min(len(palette) - 1, base + (1 if rnd.random() < 0.5 else -1))])
        t.outline(x0, y0, x1, y1, palette[min(len(palette) - 1, base + 2)], palette[base - 2])
        if label:
            # An address label: cream with two lines of ink.
            lw, lh = min(6, x1 - x0 - 4), min(4, y1 - y0 - 2)
            lx, ly = x0 + (x1 - x0 - lw) // 2 + (2 if x1 - x0 > 10 else 0), y0 + 1 + (1 if y1 - y0 > 6 else 0)
            t.rect(lx, ly, lx + lw, ly + lh, CREAM[4])
            hline(t, lx, lx + lw, ly + lh - 1, CREAM[2])
            hline(t, lx + 1, lx + lw - 2, ly + 1, INK)
            if lh > 3:
                hline(t, lx + 1, lx + lw - 3, ly + 2, CREAM[1])
        if stamp:
            sx, sy = x1 - 4, y0 + 2
            t.rect(sx, sy, sx + 2, sy + 2, RED[2])
            t.set(sx, sy, RED[3])
        for c in string_cols:
            vline(t, x0 + c, y0, y1, twine[1])
            vline(t, x0 + c + 1, y0, y1, twine[0])
        for r in string_rows:
            hline(t, x0, x1, y0 + r, twine[1])
            hline(t, x0, x1, y0 + r + 1, twine[0])
        if string_cols and string_rows:
            # The knot where the strings cross.
            kx, ky = x0 + string_cols[0], y0 + string_rows[0]
            t.rect(kx - 1, ky - 1, kx + 3, ky + 3, twine[1])
            t.set(kx - 1, ky - 1, twine[2])
            t.set(kx + 2, ky + 2, twine[0])

    return draw


# Big parcel: x 3–10, y 2.75–7.75, z 3–9.5 (7 × 5 × 6.5).
P = ((3, DECK_TOP, 3), (10, DECK_TOP + 5, 9.5))
gear.add("parcel_n", 7, 5, kraft(81, string_cols=(6,)))
gear.add("parcel_s", 7, 5, kraft(82, string_cols=(6,)))
gear.add("parcel_ew", 6.5, 5, kraft(83, string_cols=(6,), label=True))
gear.add("parcel_top", 7, 6.5, kraft(84, string_cols=(6,), string_rows=(6,), stamp=True, base=4))

# Small parcel on top, in a darker paper, turned.
DARK_KRAFT = ["#3e2b18", "#553c22", "#6e4f2e", "#80603a", "#937046", "#a68253"]
SP = ((4.25, DECK_TOP + 5, 4.25), (8.75, DECK_TOP + 7.5, 8.25))
gear.add("sp_ns", 4.5, 2.5, kraft(91, string_cols=(4,), palette=DARK_KRAFT))
gear.add("sp_ew", 4, 2.5, kraft(92, string_cols=(3,), palette=DARK_KRAFT, label=True))
gear.add("sp_top", 4.5, 4, kraft(93, string_cols=(4,), string_rows=(3,), palette=DARK_KRAFT, base=4))


def tag(t, x0, y0, x1, y1):
    """A buff shipping tag with a reinforced eyelet and two lines of address."""
    t.rect(x0, y0, x1, y1, PAPER[3])
    t.outline(x0, y0, x1, y1, PAPER[4], PAPER[1])
    t.set(x0 + 1, y0 + 1, BRASS[3])
    t.set(x0, y0, (0, 0, 0, 0))
    t.set(x1 - 1, y0, (0, 0, 0, 0))
    hline(t, x0 + 1, x1 - 1, y0 + 3, INK)


gear.add("tag", 1.75, 2.5, tag)
gear.add("tag_edge", 0.25, 2.5, fill_region(PAPER[2]))
gear.add("tag_top", 1.75, 0.25, fill_region(PAPER[3]))
gear.add("tag_string", 0.5, 1, fill_region(STRING[1]))


def model():
    T = "#gear"
    (px0, py0, pz0), (px1, py1, pz1) = P
    (sx0, sy0, sz0), (sx1, sy1, sz1) = SP
    sp_rot = {"origin": [(sx0 + sx1) / 2, sy0, (sz0 + sz1) / 2], "axis": "y", "angle": -22.5}
    beam_y = (11, 12)
    elements = [
        # Base and deck.
        box([1, 0, 1], [15, BASE_TOP, 15], {
            "north": face(T, gear.uv("base_front")), "south": face(T, gear.uv("base_side")),
            "west": face(T, gear.uv("base_side")), "east": face(T, gear.uv("base_side")),
            "up": face("#base"), "down": face("#bottom", cull="down")}),
        prop([2, BASE_TOP, 2], [14, DECK_TOP, 11.5], gear, T, ns="deck_long", ew="deck_short", up="deck_top"),
        # Column: pedestal, shaft, brass head and finial.
        prop([5.5, BASE_TOP, 11.5], [10.5, 3.5, 14.5], gear, T, ns="ped_ns", ew="ped_ew", up="ped_top"),
        prop([6.5, 3.5, 12], [9.5, beam_y[0], 14], gear, T, ns="col_ns", ew="col_ew"),
        prop([6.25, beam_y[0], 12], [9.75, beam_y[1] + 0.5, 14], gear, T, ns="head_ns", ew="head_ew", up="head_top",
             down="head_top"),
        prop([7.5, beam_y[1] + 0.5, 12.5], [8.5, beam_y[1] + 1.5, 13.5], gear, T, ns="finial", ew="finial",
             up="finial"),
        # Steelyard beam, poise, pointer at the west end, counterweights hanging at the east end.
        prop([1.5, beam_y[0] + 0.25, 12.5], [14.5, beam_y[1] + 0.25, 13.5], gear, T, ns="beam_ns", ew="beam_end",
             up="beam_top", down="beam_top"),
        prop([3.25, beam_y[0], 12.25], [4.75, beam_y[0] + 1.5, 13.75], gear, T, ns="poise", ew="poise", up="poise"),
        prop([1.25, beam_y[1] + 0.25, 12.75], [1.75, beam_y[1] + 1.75, 13.25], gear, T, ns="pointer",
             ew="pointer", up="pointer_top"),
        prop([13.5, 8.75, 12.75], [14, beam_y[0] + 0.25, 13.25], gear, T, ns="rod", ew="rod"),
        prop([12.75, 7.75, 12], [14.75, 8.75, 14], gear, T, ns="weight_side", ew="weight_side", up="weight_top",
             down="weight_top"),
        prop([13, 7, 12.25], [14.5, 7.75, 13.75], gear, T, ns="weight2_side", ew="weight2_side",
             down="weight2_top"),
        # Parcels and the tag.
        prop([px0, py0, pz0], [px1, py1, pz1], gear, T, north="parcel_n", south="parcel_s", ew="parcel_ew",
             up="parcel_top"),
        prop([sx0, sy0, sz0], [sx1, sy1, sz1], gear, T, ns="sp_ns", ew="sp_ew", up="sp_top", rotation=sp_rot),
        prop([6.75, DECK_TOP + 3.5, pz0 - 0.25], [7.25, DECK_TOP + 4.5, pz0], gear, T, ns="tag_string"),
        prop([7, DECK_TOP + 1, pz0 - 0.5], [8.75, DECK_TOP + 3.5, pz0 - 0.25], gear, T, ns="tag", ew="tag_edge",
             up="tag_top"),
    ]
    return {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": ref(DIR, "transport_station_base"), "base": ref(DIR, "transport_station_base"),
                     "bottom": ref(DIR, "transport_station_bottom"), "gear": ref(DIR, "transport_station_gear")},
        "elements": elements,
    }


def models():
    return {NAME: model()}


def blockstate():
    return horizontal_blockstate(lambda c: "frostedheart:block/transport_station", legacy_vertical="south")


TEXTURES = {"transport_station_base": base_top, "transport_station_bottom": base_bottom,
            "transport_station_gear": gear.draw}
