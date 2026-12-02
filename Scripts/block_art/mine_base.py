"""Mining base: the foreman's assay workbench — a heavy spruce bench on iron-bound legs with a vise on its front edge,
a tray of ore samples, a hard hat with a carbide lamp, a lantern and a rolled survey map on top, a green strongbox and
a coil of rope on the shelf below, a pickaxe leaning on the front and a shovel on the west side.

The bench is square and centred, so the front elevation differs from the other three only by its drawer; the south,
west and east faces share one elevation. Rows: top board y 10.5–12.5 (rows 7–10), apron y 8.5–10.5 (rows 11–14),
shelf y 2.5–3.5 (rows 25–26), legs y 0–10.5 at columns 2–6 and 25–29.
"""
import random

from kit import (SPRUCE, WOOD, IRON, STEEL, BRASS, STONE, COAL, ORE_IRON, ORE_GOLD, ORE_COPPER, REDSTONE, BURLAP,
                 CREAM, PAPER, PAINT_GREEN, BLACK, Tex, Sheet, box, face, prop, planks, grain, disc, hline, vline,
                 fill_region, bevel_region, strip_region, ref, horizontal_blockstate)

NAME = "mine_base"
DIR = "town"
PREVIEWS = [("mine_base", False)]

DARK = ["#1c1d1f", "#28292c", "#35373a", "#43454a", "#53565b", "#666a70", "#7c8086", "#959aa0"]
HAT = ["#4a2c0e", "#704315", "#97601f", "#ba7c2b", "#d69a3d", "#e9b95e", "#f5d896"]
FLAME = ["#7a2e0a", "#c4570f", "#f0912a", "#ffd166", "#fff2c2"]
LEGS = ((1, 3.5), (12.5, 15))


def px(v):
    return int(round(v * 2))


def top_edge(t):
    """The thick top board's edge, rows 7–10, with iron caps wrapped over the corners."""
    grain(t, 1, 7, 31, 11, 71, vertical=False, palette=SPRUCE, base=4)
    hline(t, 1, 31, 7, SPRUCE[6])
    hline(t, 1, 31, 10, SPRUCE[1])
    for x0 in (1, 28):
        t.rect(x0, 7, x0 + 3, 11, DARK[3])
        hline(t, x0, x0 + 3, 7, DARK[5])
        hline(t, x0, x0 + 3, 10, DARK[1])
        t.set(x0 + 1, 8, DARK[6])


def leg(t, c0, seed):
    """A leg, 5 px wide, rows 11–31: dark spruce with an iron angle on its outer edge, two bands and an iron shoe."""
    grain(t, c0, 11, c0 + 5, 32, seed, vertical=True, palette=SPRUCE, base=3)
    hline(t, c0, c0 + 5, 11, SPRUCE[1])  # in the top's shadow
    for y0 in (15, 23):
        hline(t, c0, c0 + 5, y0, DARK[4])
        hline(t, c0, c0 + 5, y0 + 1, DARK[2])
        t.set(c0 + 2, y0, DARK[6])
    t.rect(c0, 29, c0 + 5, 32, DARK[3])
    hline(t, c0, c0 + 5, 29, DARK[5])
    hline(t, c0, c0 + 5, 31, DARK[1])


def shelf_edge(t):
    hline(t, 7, 25, 25, SPRUCE[5])
    hline(t, 7, 25, 26, SPRUCE[2])


def front():
    t = Tex()
    top_edge(t)
    # Apron between the legs, with a drawer and its brass pull.
    grain(t, 7, 11, 25, 15, 72, vertical=False, palette=SPRUCE, base=3)
    hline(t, 7, 25, 11, SPRUCE[1])
    grain(t, 11, 12, 21, 15, 73, vertical=False, palette=SPRUCE, base=4)
    t.outline(11, 12, 21, 15, SPRUCE[6], SPRUCE[1])
    t.rect(15, 13, 17, 14, BRASS[3])
    t.set(15, 13, BRASS[5])
    for c0, seed in ((2, 74), (25, 75)):
        leg(t, c0, seed)
    shelf_edge(t)
    return t


def side():
    t = Tex()
    top_edge(t)
    grain(t, 7, 11, 25, 15, 76, vertical=False, palette=SPRUCE, base=3)
    hline(t, 7, 25, 11, SPRUCE[1])
    for x in (10, 21):
        t.set(x, 13, DARK[5])
        t.set(x + 1, 14, DARK[1])
    for c0, seed in ((2, 77), (25, 78)):
        leg(t, c0, seed)
    shelf_edge(t)
    return t


def top():
    """The bench top: worn boards, iron corner plates, a scatter of ore dust by the tray and a scorch by the lantern."""
    t = Tex()
    planks(t, 1, 1, 31, 31, 79, board=6, palette=SPRUCE, base=4)
    for cx, cy, sx, sy in ((1, 1, 1, 1), (30, 1, -1, 1), (1, 30, 1, -1), (30, 30, -1, -1)):
        for i in range(4):
            t.set(cx + sx * i, cy, DARK[4])
            t.set(cx, cy + sy * i, DARK[4])
            t.set(cx + sx * i, cy + sy, DARK[3])
            t.set(cx + sx, cy + sy * i, DARK[3])
        t.set(cx + sx, cy + sy, DARK[6])
    rnd = random.Random(80)
    for _ in range(9):
        t.set(rnd.randrange(16, 30), rnd.randrange(3, 14), rnd.choice((STONE[2], STONE[3], SPRUCE[2])))
    for x, y in ((25, 21), (26, 20), (27, 20), (28, 21), (28, 22), (27, 23), (26, 23), (25, 22)):
        t.set(x, y, SPRUCE[1])
    return t


def under():
    t = Tex()
    planks(t, 0, 0, 32, 32, 81, board=8, palette=SPRUCE, base=3)
    return t


# --- Gear. ------------------------------------------------------------------------------------------------------------

gear = Sheet("mine_base_gear")


def add(key, w, h, draw):
    gear.add(key, w, h, draw)


# Vise: blued steel body and jaws, bright serrated jaw plates, an iron base plate and a T-bar.
def draw_jaw(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, STEEL[3])
    t.outline(x0, y0, x1, y1, STEEL[5], STEEL[1])
    for x in range(x0, x1):
        t.set(x, y0, STEEL[7] if x % 2 else STEEL[5])
    t.set(x0 + 1, y0 + 2, STEEL[1])
    t.set(x1 - 2, y0 + 2, STEEL[1])


add("jaw_front", 3, 2.5, draw_jaw)
add("jaw_rear", 3, 3, draw_jaw)
add("jaw_back", 3, 3, bevel_region(STEEL, 3))
add("jaw_ew_f", 1, 2.5, bevel_region(STEEL, 2, 1, 1))
add("jaw_ew_r", 1.5, 3, bevel_region(STEEL, 2, 1, 1))
add("jaw_top_f", 3, 1, strip_region(STEEL, 5))
add("jaw_top_r", 3, 1.5, strip_region(STEEL, 5))
add("slide_side", 1.5, 1, strip_region(STEEL, 4))
add("slide_top", 1.5, 1.5, fill_region(STEEL[6]))
add("vbase_top", 4, 4, lambda t, x0, y0, x1, y1: (bevel_region(DARK, 3)(t, x0, y0, x1, y1),
                                                  t.set(x0 + 1, y0 + 1, DARK[6]), t.set(x1 - 2, y0 + 1, DARK[6]),
                                                  t.set(x0 + 1, y1 - 2, DARK[6]), t.set(x1 - 2, y1 - 2, DARK[6])))
add("vbase_side", 4, 0.5, fill_region(DARK[2]))
add("tbar", 4, 0.5, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, STEEL[5]), t.set(x0, y0, BLACK[2]),
                                               t.set(x1 - 1, y0, BLACK[2])))
add("tbar_end", 0.5, 0.5, fill_region(BLACK[2]))


# Sample tray: oak, three by two compartments, each holding a different ore.
def draw_tray_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, WOOD[6])
    samples = [(ORE_GOLD, STONE), (ORE_IRON, STONE), (ORE_COPPER, None), (COAL + ["#43434a"], None),
               (REDSTONE[2:], STONE), (STONE, None)]
    i = 0
    for row in range(2):
        for col in range(3):
            cx0, cy0 = x0 + 1 + col * 4, y0 + 1 + row * 4
            t.rect(cx0, cy0, cx0 + 3, cy0 + 3, WOOD[2])
            ore, matrix = samples[i]
            i += 1
            if matrix:
                t.set(cx0, cy0 + 1, matrix[3])
                t.set(cx0 + 1, cy0 + 1, matrix[2])
                t.set(cx0 + 1, cy0, ore[2])
                t.set(cx0 + 2, cy0 + 1, ore[1])
                t.set(cx0 + 1, cy0 + 2, matrix[1])
            else:
                t.set(cx0 + 1, cy0, ore[3] if len(ore) > 3 else ore[2])
                t.set(cx0, cy0 + 1, ore[2])
                t.set(cx0 + 1, cy0 + 1, ore[2])
                t.set(cx0 + 2, cy0 + 1, ore[1])
                t.set(cx0 + 1, cy0 + 2, ore[1])
    for x in range(x0, x1):
        t.set(x, y0, WOOD[7])
    for y in range(y0, y1):
        t.set(x0, y, WOOD[7])


add("tray_top", 6.5, 4.5, draw_tray_top)
add("tray_ns", 6.5, 1, strip_region(WOOD, 5))
add("tray_ew", 4.5, 1, strip_region(WOOD, 4))


def nugget(pal, fleck=None):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, pal[2])
        t.set(x0, y0, pal[3])
        t.set(x1 - 1, y1 - 1, pal[1])
        if fleck:
            t.set(x0 + 1, y0, fleck)

    return draw


add("gold_nugget", 1.5, 1, nugget(ORE_GOLD))
add("gold_nugget_top", 1.5, 1.5, nugget(ORE_GOLD, ORE_GOLD[3]))
add("copper_chunk", 1.5, 1, nugget(ORE_COPPER[1:] + [ORE_COPPER[3]], ORE_COPPER[3]))
add("copper_chunk_top", 1.5, 1.5, nugget([ORE_COPPER[0], ORE_COPPER[1], ORE_COPPER[2], ORE_COPPER[3]],
                                         ORE_COPPER[3]))


# Hard hat: ochre with a ridge, a brass carbide lamp with a polished reflector.
def draw_hat_top(ridge_vertical):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, HAT[4])
        t.outline(x0, y0, x1, y1, HAT[5], HAT[2])
        if ridge_vertical:
            mid = (x0 + x1) // 2
            vline(t, mid - 1, y0, y1, HAT[6])
            vline(t, mid, y0, y1, HAT[3])

    return draw


def draw_brim(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, HAT[3])
    t.outline(x0, y0, x1, y1, HAT[4], HAT[2])


add("brim_a_top", 5, 3, draw_brim)
add("brim_b_top", 3, 5, draw_brim)
add("brim_a_ns", 5, 0.5, fill_region(HAT[2]))
add("brim_a_ew", 3, 0.5, fill_region(HAT[2]))
add("brim_b_ns", 3, 0.5, fill_region(HAT[2]))
add("brim_b_ew", 5, 0.5, fill_region(HAT[2]))


def draw_crown_side(t, x0, y0, x1, y1):
    """The crown's side: lit towards the top, darker at the band where it meets the brim, rounded corners."""
    t.rect(x0, y0, x1, y1, HAT[4])
    hline(t, x0, x1, y0, HAT[5])
    hline(t, x0, x1, y1 - 1, HAT[2])
    t.set(x0, y0, (0, 0, 0, 0))
    t.set(x1 - 1, y0, (0, 0, 0, 0))


def draw_dome_side(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, HAT[5])
    t.set(x0, y1 - 1, HAT[4])
    t.set(x1 - 1, y1 - 1, HAT[3])


add("crown_side", 3, 1.5, draw_crown_side)
add("crown_top", 3, 3, draw_hat_top(False))
add("dome_side", 2, 0.75, draw_dome_side)
add("dome_top", 2, 2, draw_hat_top(True))


def draw_reflector(t, x0, y0, x1, y1):
    # A polished reflector dish: bright, a brass rim, the burner tip a darker brass point in the middle.
    t.rect(x0, y0, x1, y1, BRASS[6])
    t.set(x0, y0, BRASS[4])
    t.set(x1 - 1, y0, BRASS[3])
    t.set(x0, y1 - 1, BRASS[3])
    t.set(x1 - 1, y1 - 1, BRASS[2])
    t.set(x0 + 1, y0 + 1, BRASS[3])


add("reflector", 1.5, 1.5, draw_reflector)
add("reflector_ew", 0.5, 1.5, fill_region(BRASS[3]))
add("reflector_top", 1.5, 0.5, fill_region(BRASS[4]))


# Lantern: dark iron frame, amber glass, a small flame.
def draw_globe(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, "#6b4a22")
    for y in range(y0, y1):
        t.set(x0, y, DARK[3])
        t.set(x1 - 1, y, DARK[1])
    cx = (x0 + x1) // 2
    t.set(cx - 1, y1 - 3, FLAME[2])
    t.set(cx, y1 - 3, FLAME[1])
    t.set(cx - 1, y1 - 4, FLAME[3])
    t.set(cx, y1 - 4, FLAME[3])
    t.set(cx - 1, y1 - 5, FLAME[4])
    t.set(cx - 1, y1 - 2, DARK[2])
    t.set(cx, y1 - 2, DARK[2])
    t.set(x0 + 1, y0 + 1, "#a7865a")


add("globe", 2, 3, draw_globe)
add("lbase_side", 3, 0.5, fill_region(DARK[2]))
add("lbase_top", 3, 3, bevel_region(DARK, 3, 2, 1))
add("lcap_side", 3, 0.5, strip_region(DARK, 4))
add("lcap_top", 3, 3, lambda t, x0, y0, x1, y1: (bevel_region(DARK, 4, 2, 2)(t, x0, y0, x1, y1),
                                                 t.rect(x0 + 2, y0 + 2, x1 - 2, y1 - 2, DARK[2])))
add("vent", 1, 1, fill_region(DARK[3]))
add("vent_top", 1, 1, fill_region(DARK[5]))


def draw_bail(t, x0, y0, x1, y1):
    """The lantern's wire bail seen side on: an arch, open in the middle."""
    w, h = x1 - x0, y1 - y0
    for x in range(x0, x1):
        t.set(x, y0, DARK[5])
    for y in range(y0, y1):
        t.set(x0, y, DARK[4])
        t.set(x1 - 1, y, DARK[3])


add("bail", 2, 1.5, draw_bail)
add("bail_ns", 0.5, 1.5, fill_region(DARK[4]))
add("bail_top", 0.5, 2, fill_region(DARK[5]))


# Survey map, rolled and tied.
def draw_roll_side(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, CREAM[2])
    hline(t, x0, x1, y0, CREAM[3])
    hline(t, x0, x1, y1 - 1, CREAM[0])
    for x in (x0 + 2, x1 - 3):
        vline(t, x, y0, y1, "#8b3a2a")


def draw_roll_end(t, x0, y0, x1, y1):
    """The end of the roll: turns of paper, darker towards the core."""
    t.rect(x0, y0, x1, y1, CREAM[3])
    t.set(x1 - 1, y0, CREAM[1])
    t.set(x0, y1 - 1, CREAM[1])
    t.set(x1 - 1, y1 - 1, PAPER[0])


add("roll_side", 3.5, 1, draw_roll_side)
add("roll_end", 1, 1, draw_roll_end)


# Strongbox: green-painted steel with brass corners, a hasp and a padlock.
def draw_box_front(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, PAINT_GREEN[3])
    t.outline(x0, y0, x1, y1, PAINT_GREEN[5], PAINT_GREEN[1])
    hline(t, x0, x1, y0 + 2, PAINT_GREEN[1])  # the lid's seam
    hline(t, x0, x1, y0 + 3, PAINT_GREEN[4])
    for cx, cy in ((x0, y0), (x1 - 2, y0), (x0, y1 - 2), (x1 - 2, y1 - 2)):
        t.rect(cx, cy, cx + 2, cy + 2, BRASS[3])
        t.set(cx, cy, BRASS[5])
    mid = (x0 + x1) // 2
    t.rect(mid - 1, y0 + 1, mid + 1, y0 + 5, BRASS[3])
    t.set(mid - 1, y0 + 1, BRASS[5])
    t.set(mid, y0 + 4, BRASS[1])


def draw_box_side(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, PAINT_GREEN[3])
    t.outline(x0, y0, x1, y1, PAINT_GREEN[5], PAINT_GREEN[1])
    hline(t, x0, x1, y0 + 2, PAINT_GREEN[1])
    hline(t, x0, x1, y0 + 3, PAINT_GREEN[4])
    for cx, cy in ((x0, y0), (x1 - 2, y0), (x0, y1 - 2), (x1 - 2, y1 - 2)):
        t.rect(cx, cy, cx + 2, cy + 2, BRASS[3])
    # A drop handle.
    mid = (x0 + x1) // 2
    hline(t, mid - 2, mid + 2, y0 + 5, DARK[4])


def draw_box_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, PAINT_GREEN[4])
    t.outline(x0, y0, x1, y1, PAINT_GREEN[6], PAINT_GREEN[2])
    for cx, cy in ((x0, y0), (x1 - 2, y0), (x0, y1 - 2), (x1 - 2, y1 - 2)):
        t.rect(cx, cy, cx + 2, cy + 2, BRASS[4])
    t.set(x0 + 1, y0 + 1, BRASS[6])


add("box_front", 6, 4, draw_box_front)
add("box_side", 6, 4, draw_box_side)
add("box_top", 6, 6, draw_box_top)
add("lock", 1, 1, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, BRASS[2]), t.set(x0, y0, BRASS[4])))
add("lock_s", 0.5, 1, fill_region(BRASS[2]))
add("lock_top", 1, 0.5, fill_region(BRASS[4]))


# Coil of rope.
def draw_rope_top(t, x0, y0, x1, y1):
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    disc(t, cx, cy, 3.1, BURLAP[2])
    disc(t, cx, cy, 2.4, BURLAP[4])
    disc(t, cx, cy, 1.7, BURLAP[2])
    disc(t, cx, cy, 1.0, BURLAP[0])


def draw_rope_side(t, x0, y0, x1, y1):
    """Turns of rope stacked up: each row a strand, twisted (lit and shaded pixels alternating along it)."""
    for j, y in enumerate(range(y0, y1)):
        for x in range(x0, x1):
            lit = (x + j) % 2 == 0
            t.set(x, y, BURLAP[4 - j % 2] if lit else BURLAP[2 - j % 2])
    t.set(x0, y0, (0, 0, 0, 0))
    t.set(x1 - 1, y0, (0, 0, 0, 0))


add("rope_top", 3, 3, draw_rope_top)
add("rope_side", 3, 1.5, draw_rope_side)


# Tools.
def draw_shaft(vertical):
    def draw(t, x0, y0, x1, y1):
        grain(t, x0, y0, x1, y1, 91 + x0, vertical=vertical, palette=SPRUCE, base=5)

    return draw


def draw_pick_head(t, x0, y0, x1, y1):
    """Side or top of a pick head: thick at the eye, tapering to two points."""
    n = x1 - x0
    for i in range(n):
        taper = min(i, n - 1 - i)
        for y in range(y0, y1):
            if taper == 0 and y != y1 - 1:
                continue
            t.set(x0 + i, y, IRON[6] if y == y0 and taper > 0 else IRON[4] if taper > 2 else IRON[3])
    t.set(x0 + n // 2 - 1, y0, DARK[2])
    t.set(x0 + n // 2, y0, DARK[2])


add("pick_shaft", 1, 9.5, draw_shaft(True))
add("pick_shaft_ew", 0.5, 9.5, draw_shaft(True))
add("pick_head_top", 6, 0.75, draw_pick_head)
add("pick_head_ew", 0.75, 1, fill_region(IRON[2]))
add("pick_shaft_end", 1, 0.5, fill_region(SPRUCE[3]))
add("pick_head", 6, 1, draw_pick_head)


def draw_blade(t, x0, y0, x1, y1):
    """A spade's blade seen face on: a dark socket at the top, a dished steel face, a rounded point."""
    w, h = x1 - x0, y1 - y0
    for j in range(h):
        inset = 0 if j < h - 2 else (j - (h - 3))
        for i in range(inset, w - inset):
            x, y = x0 + i, y0 + j
            color = STEEL[5] if i == inset else STEEL[2] if i == w - inset - 1 else STEEL[4]
            if j == 0:
                color = STEEL[1]
            t.set(x, y, color)
    t.set(x0 + w // 2, y0 + 1, STEEL[2])
    t.set(x0 + w // 2, y0 + 2, STEEL[6])


add("blade", 2.5, 3.5, draw_blade)
add("blade_edge", 0.5, 3.5, fill_region(STEEL[3]))
add("blade_top", 0.5, 2.5, fill_region(STEEL[2]))
add("shovel_shaft", 0.75, 5.75, draw_shaft(True))


def draw_grip(t, x0, y0, x1, y1):
    for x in range(x0, x1):
        t.set(x, y0, SPRUCE[6])
    for y in range(y0, y1):
        t.set(x0, y, SPRUCE[5])
        t.set(x1 - 1, y, SPRUCE[3])


add("grip", 2, 1.5, draw_grip)
add("grip_ns", 0.75, 1.5, fill_region(SPRUCE[4]))
add("grip_top", 0.75, 2, fill_region(SPRUCE[6]))


def model():
    T = "#gear"
    elements = [
        # The bench: thick top, apron, shelf, four legs.
        box([0.5, 10.5, 0.5], [15.5, 12.5, 15.5], {"north": face("#front"), "south": face("#side"),
                                                   "west": face("#side"), "east": face("#side"), "up": face("#top"),
                                                   "down": face("#under")}),
        box([1.5, 8.5, 1.5], [14.5, 10.5, 14.5], {"north": face("#front"), "south": face("#side"),
                                                  "west": face("#side"), "east": face("#side"),
                                                  "down": face("#under")}),
        box([1.5, 2.5, 1.5], [14.5, 3.5, 14.5], {"north": face("#front"), "south": face("#side"),
                                                 "west": face("#side"), "east": face("#side"), "up": face("#under"),
                                                 "down": face("#under")}),
    ]
    for x0, x1 in LEGS:
        for z0, z1 in LEGS:
            elements.append(box([x0, 0, z0], [x1, 10.5, z1], {"north": face("#front"), "south": face("#side"),
                                                              "west": face("#side"), "east": face("#side"),
                                                              "down": face("#under", cull="down")}))
    elements += [
        # Vise on the front edge, towards the north-east corner.
        prop([10, 12.5, 1], [14, 13, 5], gear, T, ns="vbase_side", ew="vbase_side", up="vbase_top"),
        prop([10.5, 13, 3.5], [13.5, 16, 5], gear, T, north="jaw_rear", south="jaw_back", ew="jaw_ew_r",
             up="jaw_top_r"),
        prop([11.25, 13, 2], [12.75, 14, 3.5], gear, T, ew="slide_side", up="slide_top"),
        prop([10.5, 13.5, 1], [13.5, 16, 2], gear, T, north="jaw_front", south="jaw_front", ew="jaw_ew_f",
             up="jaw_top_f"),
        prop([10, 14.5, 0.5], [14, 15, 1], gear, T, ns="tbar", ew="tbar_end", up="tbar", down="tbar"),
        # Tray of ore samples, and two samples taken out beside it.
        prop([1.5, 12.5, 1.5], [8, 13.5, 6], gear, T, ns="tray_ns", ew="tray_ew", up="tray_top"),
        prop([8.25, 12.5, 3], [9.75, 13.5, 4.5], gear, T, ns="gold_nugget", ew="gold_nugget", up="gold_nugget_top"),
        prop([8.25, 12.5, 6.5], [9.75, 13.5, 8], gear, T, ns="copper_chunk", ew="copper_chunk",
             up="copper_chunk_top", rotation={"origin": [9, 12.5, 7.25], "axis": "y", "angle": 22.5}),
        # Hard hat with its carbide lamp, the lamp to the north.
        prop([9.5, 12.5, 9.5], [14.5, 13, 12.5], gear, T, ns="brim_a_ns", ew="brim_a_ew", up="brim_a_top"),
        prop([10.5, 12.5, 8.5], [13.5, 13, 13.5], gear, T, ns="brim_b_ns", ew="brim_b_ew", up="brim_b_top"),
        prop([10.5, 13, 9.5], [13.5, 14.5, 12.5], gear, T, ns="crown_side", ew="crown_side", up="crown_top"),
        prop([11, 14.5, 10], [13, 15.25, 12], gear, T, ns="dome_side", ew="dome_side", up="dome_top"),
        prop([11.25, 13.25, 9], [12.75, 14.75, 9.5], gear, T, north="reflector", ew="reflector_ew",
             up="reflector_top"),
        # Lantern at the back, by the west edge.
        prop([2, 12.5, 10], [5, 13, 13], gear, T, ns="lbase_side", ew="lbase_side", up="lbase_top"),
        prop([2.5, 13, 10.5], [4.5, 16, 12.5], gear, T, ns="globe", ew="globe"),
        prop([2, 16, 10], [5, 16.5, 13], gear, T, ns="lcap_side", ew="lcap_side", up="lcap_top"),
        prop([3, 16.5, 11], [4, 17.5, 12], gear, T, ns="vent", ew="vent", up="vent_top"),
        prop([3.25, 17, 10.5], [3.75, 18.5, 12.5], gear, T, ew="bail", ns="bail_ns", up="bail_top"),
        # The survey map, rolled.
        prop([5.5, 12.5, 12.25], [9, 13.5, 13.25], gear, T, ns="roll_side", up="roll_side", ew="roll_end",
             rotation={"origin": [7.25, 12.5, 12.75], "axis": "y", "angle": -22.5}),
        # On the shelf: the strongbox and a coil of rope.
        prop([3.5, 3.5, 5], [9.5, 7.5, 11], gear, T, north="box_front", south="box_side", ew="box_side",
             up="box_top"),
        prop([6, 5, 4.5], [7, 6, 5], gear, T, north="lock", ew="lock_s", up="lock_top", down="lock_top"),
        prop([10.5, 3.5, 6], [13.5, 5, 9], gear, T, ns="rope_side", ew="rope_side", up="rope_top"),
    ]
    # Pickaxe leaning on the front, its head resting against the north-west leg.
    lean = {"origin": [7, 0.3, 0.75], "axis": "z", "angle": 22.5}
    elements += [
        prop([6.5, 0.3, 0.375], [7.5, 9.8, 0.875], gear, T, ns="pick_shaft", ew="pick_shaft_ew",
             down="pick_shaft_end", rotation=lean),
        prop([4, 9, 0.25], [10, 10, 1], gear, T, ns="pick_head", up="pick_head_top", down="pick_head_top",
             ew="pick_head_ew", rotation=lean),
    ]
    # Shovel on the west side, leaning back against the south-west leg.
    tilt = {"origin": [0.625, 0.3, 9.25], "axis": "x", "angle": 22.5}
    elements += [
        prop([0.375, 0.3, 8], [0.875, 3.8, 10.5], gear, T, ew="blade", ns="blade_edge", up="blade_top",
             down="blade_top", rotation=tilt),
        prop([0.25, 3.8, 8.875], [1, 9.55, 9.625], gear, T, ew="shovel_shaft", ns="shovel_shaft", rotation=tilt),
        prop([0.25, 9.55, 8.25], [1, 11.05, 10.25], gear, T, ew="grip", ns="grip_ns", up="grip_top",
             rotation=tilt),
    ]
    return {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": ref(DIR, "mine_base_side"), "front": ref(DIR, "mine_base_front"),
                     "side": ref(DIR, "mine_base_side"), "top": ref(DIR, "mine_base_top"),
                     "under": ref(DIR, "mine_base_under"), "gear": ref(DIR, "mine_base_gear")},
        "elements": elements,
    }


def models():
    return {"mine_base": model()}


def blockstate():
    return horizontal_blockstate(lambda c: "frostedheart:block/mine_base", legacy_vertical="south")


TEXTURES = {"mine_base_front": front, "mine_base_side": side, "mine_base_top": top, "mine_base_under": under,
            "mine_base_gear": gear.draw}
