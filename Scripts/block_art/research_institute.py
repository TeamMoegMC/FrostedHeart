"""Research institute: an engineer's drafting table — oak legs on steel shoes with steel braces, a drawing board tilted
toward the drafter with a pencil ledge along its foot, and under it a copper serpentine heater fed by the heat network.
The back-right leg rises as a post for the beacon.

State: warm (lit) glows ember-red between the coil's turns; cold has the coil dark and rime on the tops. The board
shows how the work goes: when it runs, a blueprint pinned out with loose sheets, a set square and pencils on the
ledge; when it is held back (empty desks, researchers off duty, a cool or dim room) the blueprint alone; when it has
stopped, the board is covered by a canvas sheet. The beacon gives the board's status.
"""
from kit import Sheet, Tex, prop
from style import (OAK, STEEL, COPPER, EMBER, FROST, SOOT, BRASS, CANVAS, PAPER, boards, fill, STATUS, beacon,
                   core_blockstate, core_model, core_states, LAMPS, LAMP_REF, ref)

NAME = "research_institute"
DIR = "town"
HEATED = True
ITEM_MODEL = core_model(NAME, "running", True, HEATED)
STATES = core_states(NAME, HEATED)

# Blueprint paper, muted to sit with the steel. Dark → light.
PRINT = ["#1f3245", "#2a435b", "#365470", "#7d98ae", "#b3c5d3"]
PENCIL = {"yellow": "#b8952e", "red": "#8f3026", "lead": "#2a2a2a"}
CORD = "#4a3c26"
# The drawing board leans toward the drafter at the north: its far edge rises.
TILT = {"origin": [8, 11, 8], "axis": "x", "angle": -22.5}


def turned(fn, w, h):
    """Draws a picture the way the drafter at the north sees it: an up face's texture reads upside down to them."""
    def draw(t, x0, y0, x1, y1):
        tmp = Tex(max(w, h))
        fn(tmp, 0, 0, w, h)
        for y in range(h):
            for x in range(w):
                t.set(x0 + w - 1 - x, y0 + h - 1 - y, tmp.get(x, y))
    return draw


def speckle_frost(t, x0, y0, x1, y1, seed, back_row=True):
    for y in range(y0, y1):
        for x in range(x0, x1):
            k = (x * 7 + y * 13 + seed) % 17
            if k == 0:
                t.set(x, y, FROST[2])
            elif k == 9 and (x + y) % 2:
                t.set(x, y, FROST[3])
    if back_row:
        for x in range(x0, x1, 2):
            t.set(x, y0, FROST[3])


def board_top(extras, cold):
    """The board seen by the drafter: an oak rim, the blueprint pinned at its corners, and for a working table loose
    sheets and a set square. Drawn upright, then turned for the up face."""
    def picture(t, x0, y0, x1, y1):
        boards(t, x0, y0, x1, y1, seed=61, band=4, nails=False, base=4)
        bx0, by0, bx1, by1 = x0 + 1, y0 + 1, x1 - 1, y1 - 1
        t.rect(bx0, by0, bx1, by1, PRINT[1])
        for y in range(by0 + 2, by1, 3):
            for x in range(bx0 + 1, bx1, 3):
                t.set(x, y, PRINT[2])
        t.outline(bx0 + 1, by0 + 1, bx1 - 1, by1 - 1, PRINT[2], PRINT[2])
        # A flywheel with its hub, its shaft out to a cylinder, a title block in the lower right.
        cx, cy = bx0 + 3, by0 + 4
        for dx, dy in ((-1, -2), (0, -2), (1, -2), (2, -1), (2, 0), (2, 1), (1, 2), (0, 2), (-1, 2), (-2, 1),
                       (-2, 0), (-2, -1)):
            t.set(cx + dx, cy + dy, PRINT[4])
        t.set(cx, cy, PRINT[4])
        t.hline(cx + 3, cx + 6, cy, PRINT[3])
        t.outline(cx + 6, cy - 2, cx + 9, cy + 3, PRINT[3], PRINT[3])
        t.rect(bx1 - 4, by1 - 3, bx1 - 1, by1 - 1, PRINT[3])
        t.hline(bx1 - 4, bx1 - 1, by1 - 2, PRINT[2])
        for x, y in ((bx0, by0), (bx1 - 1, by0), (bx0, by1 - 1), (bx1 - 1, by1 - 1)):
            t.set(x, y, BRASS[4])
        if extras:
            # A loose sheet of notes over the lower left, a set square laid at the top right.
            t.rect(bx0 + 1, by1 - 4, bx0 + 5, by1, PAPER[3])
            t.hline(bx0 + 1, bx0 + 5, by1 - 4, PAPER[2])
            for y in (by1 - 3, by1 - 1):
                t.hline(bx0 + 2, bx0 + 4, y, PAPER[0])
            sq = [(0, 0), (0, 1), (1, 1), (0, 2), (2, 2), (0, 3), (1, 3), (2, 3), (3, 3)]
            for dx, dy in sq:
                t.set(bx1 - 5 + dx, by0 + dy, "#a98d5e")
        if cold:
            speckle_frost(t, x0, y0, x1, y1, seed=3, back_row=False)
            t.hline(x0, x1, y0, FROST[3])  # rime along the far edge, the top of the picture
    return turned(picture, 14, 12)


def cover_top(cold):
    """A canvas sheet thrown over the board: fold shadows, a lighter crest, a cord tied across."""
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, CANVAS[2])
        for i in range(-4, x1 - x0, 5):
            for d in range(y1 - y0):
                x = x0 + i + d // 2
                if x0 <= x < x1:
                    t.set(x, y0 + d, CANVAS[1])
                if x0 <= x + 1 < x1:
                    t.set(x + 1, y0 + d, CANVAS[3])
        t.hline(x0, x1, y0 + (y1 - y0) // 2, CORD)
        t.outline(x0, y0, x1, y1, CANVAS[3], CANVAS[0])
        if cold:
            speckle_frost(t, x0, y0, x1, y1, seed=8)
    return draw


def leg(steel_top=False, cold=False):
    """An oak leg seen side on: lit and shaded halves on a steel shoe; the beacon's post also has a steel cap."""
    def draw(t, x0, y0, x1, y1):
        t.vline(x0, y0, y1, OAK[5])
        t.vline(x1 - 1, y0, y1, OAK[3])
        for y in range(y0 + 3, y1 - 2, 4):
            t.set(x0, y, OAK[4])
        t.hline(x0, x1, y1 - 2, STEEL[6])
        t.hline(x0, x1, y1 - 1, STEEL[4])
        if steel_top:
            t.hline(x0, x1, y0, STEEL[7])
            t.hline(x0, x1, y0 + 1, STEEL[5])
            t.set(x0, y0 + 1, STEEL[8])
    return draw


def leg_top(cold):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, OAK[4])
        t.set(x0, y0, FROST[3] if cold else OAK[6])
    return draw


def brace(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, STEEL[5])
    t.set(x0, y0, STEEL[8])
    t.set(x1 - 1, y1 - 1, STEEL[8])


def tube_top(cold):
    def draw(t, x0, y0, x1, y1):
        t.hline(x0, x1, y0, COPPER[5])
        t.hline(x0, x1, y1 - 1, COPPER[3])
        if cold:
            for x in range(x0, x1, 3):
                t.set(x, y0, FROST[3])
    return draw


def glow(warm):
    def draw(t, x0, y0, x1, y1):
        for y in range(y0, y1):
            for x in range(x0, x1):
                t.set(x, y, (EMBER[5] if (x + y) % 3 else EMBER[6]) if warm else SOOT[1])
    return draw


def ledge_up(pencils):
    def draw(t, x0, y0, x1, y1):
        t.hline(x0, x1, y0, OAK[6])
        if pencils:
            t.hline(x0 + 3, x0 + 6, y0, PENCIL["yellow"])
            t.set(x0 + 6, y0, PENCIL["lead"])
            t.hline(x0 + 8, x0 + 10, y0, PENCIL["red"])
            t.set(x0 + 10, y0, PENCIL["lead"])
    return draw


def sheet(cold):
    s = Sheet("research_institute_gear_cold" if cold else "research_institute_gear_warm")
    s.add("board_top_running", 14, 12, board_top(True, cold))
    s.add("board_top_limited", 14, 12, board_top(False, cold))
    s.add("board_down", 14, 12, lambda t, x0, y0, x1, y1: boards(t, x0, y0, x1, y1, seed=62, band=4, nails=False,
                                                                 base=2))
    s.add("board_edge", 14, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, OAK[4]), t.set(x0, y0, OAK[2]),
                                                          t.set(x1 - 1, y0, OAK[2])))
    s.add("board_edge_ew", 12, 1, fill(OAK[3]))
    s.add("ledge_ns", 14, 2, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, OAK[5]), t.hline(x0, x1, y0 + 1, OAK[3])))
    s.add("ledge_up", 14, 1, ledge_up(False))
    s.add("ledge_up_pencils", 14, 1, ledge_up(True))
    s.add("ledge_ew", 1, 2, fill(OAK[3]))
    s.add("ledge_down", 14, 1, fill(OAK[2]))
    s.add("cover_top", 16, 14, cover_top(cold))
    s.add("cover_ns", 16, 2, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, CANVAS[3]), t.hline(x0, x1, y0 + 1, CANVAS[1])))
    s.add("cover_ew", 14, 2, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, CANVAS[3]), t.hline(x0, x1, y0 + 1, CANVAS[1])))
    s.add("cover_down", 16, 14, fill(CANVAS[1]))
    s.add("leg9", 2, 9, leg())
    s.add("leg13", 2, 13, leg())
    s.add("post15", 2, 15, leg(steel_top=True))
    s.add("leg_top", 2, 2, leg_top(cold))
    s.add("brace_long", 8, 1, brace)
    s.add("brace_top", 2, 8, fill(STEEL[6]))
    s.add("brace_back", 10, 1, brace)
    s.add("brace_back_top", 10, 1, fill(STEEL[6]))
    s.add("tube_ns", 8, 1, lambda t, x0, y0, x1, y1: [t.set(x, y0, COPPER[3] if x % 4 else COPPER[5]) for x in range(x0, x1)])
    s.add("tube_top", 8, 2, tube_top(cold))
    s.add("tube_down", 8, 2, fill(COPPER[2]))
    s.add("bend_ns", 1, 3, fill(COPPER[3]))
    s.add("bend_ew", 2, 3, lambda t, x0, y0, x1, y1: (t.vline(x0, y0, y1, COPPER[4]), t.vline(x0 + 1, y0, y1, COPPER[2])))
    s.add("bend_top", 1, 2, fill(FROST[2] if cold else COPPER[5]))
    s.add("collar_ns", 1, 1, fill(STEEL[6]))
    s.add("collar_ew", 2, 1, fill(STEEL[5]))
    s.add("collar_top", 1, 2, fill(STEEL[7]))
    s.add("feed_ns", 1, 1, fill(COPPER[3]))
    s.add("feed_ew", 2, 1, fill(COPPER[2]))
    s.add("foot_ns", 1, 1, fill(STEEL[3]))
    s.add("foot_ew", 2, 1, fill(STEEL[2]))
    s.add("glow_ns", 8, 1, glow(not cold))
    s.add("glow_ew", 2, 1, glow(not cold))
    return s


WARM, COLD = sheet(False), sheet(True)


def model(status, warm):
    s = WARM if warm else COLD
    T = "#gear"
    elements = [
        # Legs: low at the front, taller at the back, the back-right one a post for the beacon.
        prop([1, 0, 2], [3, 9, 4], s, T, ns="leg9", ew="leg9", up="leg_top"),
        prop([13, 0, 2], [15, 9, 4], s, T, ns="leg9", ew="leg9", up="leg_top"),
        prop([1, 0, 12], [3, 13, 14], s, T, ns="leg13", ew="leg13", up="leg_top"),
        prop([13, 0, 12], [15, 15, 14], s, T, ns="post15", ew="post15"),
        # Steel braces low between the legs: along both sides and across the back.
        prop([1, 2, 4], [3, 3, 12], s, T, ew="brace_long", up="brace_top", down="brace_top"),
        prop([13, 2, 4], [15, 3, 12], s, T, ew="brace_long", up="brace_top", down="brace_top"),
        prop([3, 2, 12], [13, 3, 13], s, T, ns="brace_back", up="brace_back_top", down="brace_back_top"),
        # The heater: three copper runs joined at alternate ends, on two steel feet, fed from a pipe in the floor.
        prop([4, 0, 6], [5, 1, 8], s, T, ns="foot_ns", ew="foot_ew"),
        prop([11, 0, 6], [12, 1, 8], s, T, ns="foot_ns", ew="foot_ew"),
        prop([4, 1, 6], [12, 2, 8], s, T, ns="tube_ns", up="tube_top", down="tube_down"),
        prop([4, 3, 6], [12, 4, 8], s, T, ns="tube_ns", up="tube_top", down="tube_down"),
        prop([4, 5, 6], [12, 6, 8], s, T, ns="tube_ns", up="tube_top", down="tube_down"),
        prop([3, 1, 6], [4, 4, 8], s, T, ns="bend_ns", west="bend_ew", up="bend_top", down="bend_top"),
        prop([12, 3, 6], [13, 6, 8], s, T, ns="bend_ns", east="bend_ew", up="bend_top", down="bend_top"),
        prop([12, 1, 6], [13, 2, 8], s, T, ns="collar_ns", ew="collar_ew", up="collar_top"),
        prop([3, 5, 6], [4, 6, 8], s, T, ns="collar_ns", ew="collar_ew", up="collar_top", down="collar_top"),
        prop([12, 0, 6], [13, 1, 8], s, T, ns="feed_ns", ew="feed_ew"),
        # The gaps between the runs: ember light while the institute is warm, dark while it is cold.
        prop([4, 2, 6], [12, 3, 8], s, T, ns="glow_ns", ew="glow_ew", light=9 if warm else None),
        prop([4, 4, 6], [12, 5, 8], s, T, ns="glow_ns", ew="glow_ew", light=9 if warm else None),
    ]
    if status == "stopped":
        # The board under a canvas sheet: the board's own top and its ledge are hidden, so they are left out.
        elements += [
            prop([1, 11, 2], [15, 12, 14], s, T, down="board_down", ns="board_edge", ew="board_edge_ew",
                 rotation=TILT),
            prop([0, 12, 1], [16, 14, 15], s, T, up="cover_top", down="cover_down", ns="cover_ns", ew="cover_ew",
                 rotation=TILT),
        ]
    else:
        top = "board_top_running" if status == "running" else "board_top_limited"
        elements += [
            prop([1, 11, 2], [15, 12, 14], s, T, up=top, down="board_down", ns="board_edge", ew="board_edge_ew",
                 rotation=TILT),
            prop([1, 11, 1], [15, 13, 2], s, T, ns="ledge_ns", ew="ledge_ew", down="ledge_down",
                 up="ledge_up_pencils" if status == "running" else "ledge_up", rotation=TILT),
        ]
    elements += beacon(13, 15, 12, status)
    textures = {"particle": ref("frostedheart", DIR, "research_institute_gear_warm"),
                "gear": ref("frostedheart", DIR, s.name), "lamp": LAMP_REF}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": textures,
            "elements": elements}


def models():
    return {core_model(NAME, st, w, HEATED): model(st, w) for st in STATUS for w in (True, False)}


def blockstate():
    return core_blockstate(NAME, HEATED)


TEXTURES = {"research_institute_gear_warm": WARM.draw, "research_institute_gear_cold": COLD.draw,
            "signal_lamp": LAMPS.draw}
