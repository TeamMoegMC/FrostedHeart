"""Hunting base: the hunters' drying frame — two oak posts on trestle feet with a crossbar and a lower bar, a hide laced
into the frame with cord, a pair of antlers on the crossbar, and in front of it an iron brazier cage on a copper band,
fed by the heat network.

State: warm (lit) shows coals glowing through the cage's slots; cold has grey ash and rime on the tops. The frame
shows how the hunt goes: when it runs, a hide is laced in the frame and a second pelt is thrown over the crossbar; when
it is held back (a cool room, hunters missing, game piling up or running out) only the laced hide is left; when it has
stopped the frame is bare, its cords hanging loose. The beacon over the right post gives the board's status.
"""
from kit import Sheet, prop
from style import (OAK, STEEL, COPPER, EMBER, FROST, SOOT, boards, fill, STATUS, beacon, core_blockstate, core_model,
                   core_states, LAMPS, LAMP_REF, ref)

NAME = "hunting_base"
DIR = "town"
HEATED = True
ITEM_MODEL = core_model(NAME, "running", True, HEATED)
STATES = core_states(NAME, HEATED)

# The laced hide is a pale caribou, the thrown pelt a grey wolf; both muted to sit with the oak. Dark → light.
CARIBOU = ["#5b4a37", "#7d6a52", "#9c8a6f", "#b5a68a", "#cbbfa3"]
WOLF = ["#36312c", "#4f4840", "#6a6157", "#877d70", "#a39889"]
SKIN = ["#6d5b43", "#8a7556", "#a38d69"]
BONE = ["#5f5644", "#8f8466", "#b8ab87", "#d6cba9"]
CORD = "#2a1d12"
# The frame's opening, 10 × 9: a hide stretched by its four leg tabs, with cords out to the posts and bars.
LACED = [
    "c........c",
    ".XX....XX.",
    ".XXXXXXXX.",
    "c.XXXXXX.c",
    "..XXXXXX..",
    "c.XXXXXX.c",
    ".XXXXXXXX.",
    ".XX.XX.XX.",
    "c........c",
]
# The bare frame: only the cords, hanging from the crossbar.
LOOSE = [
    ".c......c.",
    ".c......c.",
    ".c......c.",
    "..........",
    "..........",
    "..........",
    "..........",
    "..........",
    "..........",
]
ANTLERS = ["X...X", "XX.XX", ".XXX."]
# The brazier cage's side: a lit rim, two slots the coals glow through, a copper band at the foot. 6 × 4.
CAGE = ["RRRRRR", "S.SS.S", "S.SS.S", "CCCCCC"]


def laced(rows, cold):
    """The frame's opening: cords, and a hide whose outline is a shade darker than its body, with a darker saddle."""
    def draw(t, x0, y0, x1, y1):
        def inside(i, j):
            return 0 <= j < len(rows) and 0 <= i < len(rows[j]) and rows[j][i] == "X"

        for j, row in enumerate(rows):
            for i, c in enumerate(row):
                if c == "c":
                    t.set(x0 + i, y0 + j, CORD)
                elif c == "X":
                    edge = not all(inside(i + di, j + dj) for di, dj in ((1, 0), (-1, 0), (0, 1), (0, -1)))
                    color = CARIBOU[1] if edge else CARIBOU[3]
                    if not edge and 3 <= i <= 6 and 2 <= j <= 4:
                        color = CARIBOU[2]  # the darker saddle along the back
                    if not edge and (i + j) % 5 == 0:
                        color = CARIBOU[4]
                    t.set(x0 + i, y0 + j, color)
        if cold:
            for i in (3, 6):
                t.set(x0 + i, y0 + 2, FROST[2])
    return draw


def laced_back(rows):
    """The same hide from behind: its scraped skin."""
    def draw(t, x0, y0, x1, y1):
        for j, row in enumerate(rows):
            for i, c in enumerate(row):
                if c == "c":
                    t.set(x0 + i, y0 + j, CORD)
                elif c == "X":
                    color = SKIN[0] if i in (1, 8) or j in (1, 7) else SKIN[2] if (i * 3 + j) % 7 == 0 else SKIN[1]
                    t.set(x0 + i, y0 + j, color)
    return draw


def pelt(rows, cold, top_row_frost=True):
    """Wolf fur for the thrown pelt: lighter at the edges of a flap, ragged where a flap ends."""
    def draw(t, x0, y0, x1, y1):
        for j, row in enumerate(rows):
            for i, c in enumerate(row):
                if c == "X":
                    color = WOLF[3] if (i + j) % 3 else WOLF[2]
                    if i in (0, len(row) - 1):
                        color = WOLF[2]
                    if j == len(rows) - 1:
                        color = WOLF[1]
                    t.set(x0 + i, y0 + j, color)
        if cold and top_row_frost:
            for i in range(0, x1 - x0, 2):
                t.set(x0 + i, y0, FROST[2])
    return draw


def skin(rows):
    def draw(t, x0, y0, x1, y1):
        for j, row in enumerate(rows):
            for i, c in enumerate(row):
                if c == "X":
                    t.set(x0 + i, y0 + j, SKIN[0] if j == len(rows) - 1 else SKIN[2] if (i * 3 + j) % 7 == 0 else SKIN[1])
    return draw


FRONT_FLAP = ["XXXXX"] * 5 + ["XX.XX", "X...X"]  # 5 × 7, down the front of the crossbar
BACK_FLAP = ["XXXXX"] * 3 + ["X.XXX", "X..X."]   # 5 × 5, down the back
OVER = ["XXXXX"] * 4                             # 5 × 4, over the top of the bar
EDGE_NS = ["XXXXX"]
EDGE_EW = ["XXXX"]


def antlers(cold):
    def draw(t, x0, y0, x1, y1):
        for j, row in enumerate(ANTLERS):
            for i, c in enumerate(row):
                if c == "X":
                    color = BONE[3] if j == 0 else BONE[2] if j == 1 else BONE[1]
                    t.set(x0 + i, y0 + j, FROST[3] if cold and j == 0 else color)
    return draw


def post(t, x0, y0, x1, y1):
    """An oak post seen side on: lit and shaded halves, a steel band with a rivet near its foot."""
    t.vline(x0, y0, y1, OAK[5])
    t.vline(x1 - 1, y0, y1, OAK[3])
    for y in range(y0 + 2, y1 - 3, 4):
        t.set(x0, y, OAK[4])
    t.hline(x0, x1, y1 - 3, STEEL[6])
    t.hline(x0, x1, y1 - 2, STEEL[4])
    t.set(x0, y1 - 3, STEEL[8])


def bar(cold, nails=True):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, OAK[4])
        t.hline(x0, x1, y0, OAK[5])
        if y1 - y0 > 1:
            t.hline(x0, x1, y1 - 1, OAK[2])
        if nails:
            for x in range(x0 + 1, x1 - 1, 5):
                t.set(x, y1 - 1 if y1 - y0 > 1 else y0, OAK[0])
        if cold:
            for x in range(x0 + 1, x1, 4):
                t.set(x, y0, FROST[1])
    return draw


def bar_top(cold):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, OAK[5])
        t.hline(x0, x1, y1 - 1, OAK[3])
        for x in range(x0 + 3, x1, 6):
            t.set(x, y0, OAK[3])
        if cold:
            for x in range(x0, x1, 2):
                t.set(x, y0 + (x // 2) % 2, FROST[2] if x % 4 else FROST[3])
    return draw


def end_grain(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, OAK[3])
    t.set(x0, y0, OAK[5])
    t.set(x1 - 1, y1 - 1, OAK[1])


def cage_side(cold):
    def draw(t, x0, y0, x1, y1):
        for j, row in enumerate(CAGE):
            for i, c in enumerate(row):
                color = {"R": STEEL[7], "S": STEEL[4], "C": COPPER[4], ".": None}[c]
                if c == "S" and i in (2, 3):
                    color = STEEL[5]
                t.set(x0 + i, y0 + j, color)
        t.set(x0, y0 + 3, COPPER[5])
        t.set(x1 - 1, y0 + 3, COPPER[2])
        if cold:
            t.set(x0 + 1, y0, FROST[3])
            t.set(x0 + 4, y0, FROST[2])
    return draw


def cage_top(cold):
    """The cage seen from above: a steel rim round the coal bed, which shows through the open middle."""
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, None)
        t.outline(x0, y0, x1, y1, STEEL[7], STEEL[3])
        if cold:
            for x, y in ((x0 + 1, y0), (x1 - 1, y0 + 2), (x0, y1 - 2)):
                t.set(x, y, FROST[3])
    return draw


def coals(warm, seed):
    """The coal bed: glowing when the base draws heat, grey ash with a little rime when it does not."""
    def draw(t, x0, y0, x1, y1):
        for y in range(y0, y1):
            for x in range(x0, x1):
                k = (x * 5 + y * 3 + seed) % 7
                if warm:
                    color = EMBER[6] if k == 0 else EMBER[4] if k in (1, 4) else EMBER[5]
                else:
                    color = SOOT[3] if k in (0, 3) else SOOT[1] if k == 5 else SOOT[2]
                t.set(x, y, color)
        if not warm:
            t.set(x0 + 1, y0, FROST[1])
    return draw


def sheet(cold):
    s = Sheet("hunting_base_gear_cold" if cold else "hunting_base_gear_warm")
    s.add("foot_end", 2, 1, end_grain)
    s.add("foot_side", 8, 1, bar(False, nails=False))
    s.add("foot_top", 2, 8, lambda t, x0, y0, x1, y1: boards(t, x0, y0, x1, y1, seed=21, band=2, nails=False,
                                                             vertical=True, base=4))
    s.add("post", 2, 12, post)
    s.add("bar_ns", 16, 2, bar(cold))
    s.add("bar_end", 2, 2, end_grain)
    s.add("bar_top", 16, 2, bar_top(cold))
    s.add("bar_down", 16, 2, fill(OAK[2]))
    s.add("low_ns", 10, 1, bar(False, nails=False))
    s.add("low_top", 10, 2, bar_top(cold))
    s.add("laced_front", 10, 9, laced(LACED, cold))
    s.add("laced_back", 10, 9, laced_back(LACED))
    s.add("loose", 10, 9, laced(LOOSE, False))
    s.add("flap_front", 5, 7, pelt(FRONT_FLAP, False))
    s.add("flap_front_skin", 5, 7, skin(FRONT_FLAP))
    s.add("flap_back", 5, 5, pelt(BACK_FLAP, False))
    s.add("flap_back_skin", 5, 5, skin(BACK_FLAP))
    s.add("over_top", 5, 4, pelt(OVER, cold))
    s.add("over_ns", 5, 1, pelt(EDGE_NS, False))
    s.add("over_ew", 4, 1, pelt(EDGE_EW, False))
    s.add("antlers", 5, 3, antlers(cold))
    s.add("leg", 1, 1, fill(STEEL[2]))
    s.add("cage_side", 6, 4, cage_side(cold))
    s.add("cage_top", 6, 6, cage_top(cold))
    s.add("cage_bottom", 6, 6, fill(STEEL[2]))
    s.add("coal_side", 4, 3, coals(not cold, 1))
    s.add("coal_top", 4, 4, coals(not cold, 4))
    return s


WARM, COLD = sheet(False), sheet(True)


def model(status, warm):
    s = WARM if warm else COLD
    T = "#gear"
    elements = [
        # Trestle feet along z, the posts on them, the crossbar resting on the posts, the lower bar between them.
        prop([1, 0, 5], [3, 1, 13], s, T, ns="foot_end", ew="foot_side", up="foot_top", down="foot_top",
             cull=("down",)),
        prop([13, 0, 5], [15, 1, 13], s, T, ns="foot_end", ew="foot_side", up="foot_top", down="foot_top",
             cull=("down",)),
        prop([1, 1, 8], [3, 13, 10], s, T, ns="post", ew="post"),
        prop([13, 1, 8], [15, 13, 10], s, T, ns="post", ew="post"),
        prop([0, 13, 8], [16, 15, 10], s, T, ns="bar_ns", ew="bar_end", up="bar_top", down="bar_down"),
        prop([3, 3, 8], [13, 4, 10], s, T, ns="low_ns", up="low_top", down="low_top"),
        # Antlers on the crossbar, seen from both sides.
        prop([8, 15, 9], [13, 18, 9], s, T, ns="antlers"),
        # The brazier: four feet, an inner bed of coals, the slotted cage round it.
        prop([5, 0, 1], [6, 1, 2], s, T, ns="leg", ew="leg"),
        prop([10, 0, 1], [11, 1, 2], s, T, ns="leg", ew="leg"),
        prop([5, 0, 6], [6, 1, 7], s, T, ns="leg", ew="leg"),
        prop([10, 0, 6], [11, 1, 7], s, T, ns="leg", ew="leg"),
        prop([6, 1, 2], [10, 4, 6], s, T, ns="coal_side", ew="coal_side", up="coal_top", light=9 if warm else None),
        prop([5, 1, 1], [11, 5, 7], s, T, ns="cage_side", ew="cage_side", up="cage_top", down="cage_bottom"),
    ]
    # The frame's opening, in the middle of the bars' thickness: a laced hide, or only its loose cords.
    if status == "stopped":
        elements.append(prop([3, 4, 9], [13, 13, 9], s, T, ns="loose"))
    else:
        elements.append(prop([3, 4, 9], [13, 13, 9], s, T, north="laced_front", south="laced_back"))
    if status == "running":
        # A wolf pelt thrown over the crossbar: a flap down each side and the fold over the top.
        elements += [
            prop([3, 8, 7], [8, 15, 8], s, T, north="flap_front", south="flap_front_skin"),
            prop([3, 10, 10], [8, 15, 11], s, T, south="flap_back", north="flap_back_skin"),
            prop([3, 15, 7], [8, 16, 11], s, T, up="over_top", ns="over_ns", ew="over_ew"),
        ]
    elements += beacon(13, 15, 8, status)
    textures = {"particle": ref("frostedheart", DIR, "hunting_base_gear_warm"),
                "gear": ref("frostedheart", DIR, s.name), "lamp": LAMP_REF}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": textures,
            "elements": elements}


def models():
    return {core_model(NAME, st, w, HEATED): model(st, w) for st in STATUS for w in (True, False)}


def blockstate():
    return core_blockstate(NAME, HEATED)


TEXTURES = {"hunting_base_gear_warm": WARM.draw, "hunting_base_gear_cold": COLD.draw, "signal_lamp": LAMPS.draw}
