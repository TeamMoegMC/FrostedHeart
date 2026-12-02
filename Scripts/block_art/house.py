"""House: the steam radiator a home is gathered round — cast-iron fins on copper manifolds fed by the heat network, a
handwheel valve, a brick footing, and an oak shelf on top.

State: warm (lit, the house draws heat) glows ember-red between the fins; cold has frost on every top. The shelf shows
how the home is doing: bare when stopped, a kettle when held back, the kettle and wool socks drying when it runs. The
beacon on the shelf gives the board's status.
"""
from kit import Sheet, prop
from style import (OAK, STEEL, COPPER, EMBER, STONE, FROST, SOOT, boards, copper_rows, bevel, fill, frost,
                   STATUS, beacon, core_blockstate, core_model, core_states, LAMPS, LAMP_REF, ref)

NAME = "house"
DIR = "town"
HEATED = True
ITEM_MODEL = core_model(NAME, "running", True, HEATED)
STATES = core_states(NAME, HEATED)
FINS = (2, 5, 8, 11)
WOOL = {"red": ["#5c1a16", "#8f2e26", "#b8473a"], "blue": ["#1f3150", "#35507e", "#5373a8"]}


def iron(cold):
    """A radiator fin face: cast iron with a lit left edge and, when cold, rime along its top."""
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, STEEL[4])
        t.vline(x0, y0, y1, STEEL[6])
        t.vline(x1 - 1, y0, y1, STEEL[3]) if x1 - x0 > 2 else None
        for y in range(y0 + 2, y1 - 1, 3):
            t.hline(x0, x1, y, STEEL[3])
        t.hline(x0, x1, y0, STEEL[7])
        if cold:
            frost(t, x0, y0, x1, y1, seed=x0 * 7 + y0, top=2)
    return draw


def fin_top(cold):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, FROST[2] if cold else STEEL[6])
        t.set(x0, y0, FROST[3] if cold else STEEL[8])
    return draw


def glow(warm):
    def draw(t, x0, y0, x1, y1):
        for y in range(y0, y1):
            for x in range(x0, x1):
                t.set(x, y, (EMBER[5] if (x + y) % 3 else EMBER[6]) if warm else SOOT[1])
    return draw


def brick(cold):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, STONE[2])
        for x in range(x0, x1, 4):
            t.set(x, y0 + (x // 4) % 2 if y1 - y0 > 1 else y0, STONE[0])
        t.hline(x0, x1, y0, STONE[4])
        if cold:
            for x in range(x0, x1, 3):
                t.set(x, y0, FROST[3])
    return draw


def shelf_top(cold):
    def draw(t, x0, y0, x1, y1):
        boards(t, x0, y0, x1, y1, seed=5, band=4, nails=True, base=4)
        if cold:
            frost(t, x0, y0, x1, y1, seed=9, top=1, density=0.4)
    return draw


def kettle(cold):
    def draw(t, x0, y0, x1, y1):
        copper_rows(t, x0, y0, x1, y1, vertical=True)
        t.hline(x0, x1, y1 - 1, COPPER[1])
        if cold:
            t.hline(x0, x1, y0, FROST[3])
    return draw


def sheet(cold):
    s = Sheet("house_gear_cold" if cold else "house_gear_warm")
    s.add("fin_ns", 2, 9, iron(cold))
    s.add("fin_ew", 4, 9, iron(cold))
    s.add("fin_top", 2, 4, fin_top(cold))
    s.add("glow_ns", 1, 5, glow(not cold))
    s.add("glow_ew", 4, 5, glow(not cold))
    s.add("pipe_side", 14, 1, lambda t, x0, y0, x1, y1: copper_rows(t, x0, y0, x1, y1))
    s.add("pipe_end", 2, 1, fill(COPPER[4]))
    s.add("pipe_top", 14, 2, lambda t, x0, y0, x1, y1: copper_rows(t, x0, y0, x1, y1))
    s.add("wheel", 4, 3, lambda t, x0, y0, x1, y1: (
        t.rect(x0, y0, x1, y1, "#8f2e26"), t.outline(x0, y0, x1, y1, "#b8473a", "#5c1a16"),
        t.set(x0 + 1, y0 + 1, STEEL[8]), t.set(x0 + 2, y0 + 1, STEEL[4])))
    s.add("wheel_edge", 1, 3, fill("#5c1a16"))
    s.add("wheel_top", 1, 4, fill("#8f2e26"))
    s.add("brick_ns", 14, 1, brick(cold))
    s.add("brick_ew", 10, 1, brick(cold))
    s.add("brick_top", 14, 10, lambda t, x0, y0, x1, y1: (brick(cold)(t, x0, y0, x1, y1),
                                                          [t.hline(x0, x1, y, STONE[0]) for y in range(y0 + 3, y1, 4)]))
    s.add("shelf_top", 14, 8, shelf_top(cold))
    s.add("shelf_ns", 14, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, OAK[5]),))
    s.add("shelf_ew", 8, 1, fill(OAK[3]))
    s.add("shelf_down", 14, 8, lambda t, x0, y0, x1, y1: boards(t, x0, y0, x1, y1, seed=6, band=4, nails=False, base=2))
    s.add("kettle_side", 3, 3, kettle(cold))
    s.add("kettle_top", 3, 3, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, FROST[2] if cold else COPPER[5]),
                                                         t.set(x0 + 1, y0 + 1, COPPER[2])))
    s.add("knob", 1, 1, fill(STEEL[2]))
    s.add("spout", 1, 1, fill(COPPER[3]))
    for colour, ramp in WOOL.items():
        s.add(f"sock_{colour}", 2, 5, lambda t, x0, y0, x1, y1, r=ramp: (
            t.rect(x0, y0, x1, y1, r[1]), t.hline(x0, x1, y0, "#d8d2c0"), t.hline(x0, x1, y0 + 1, "#d8d2c0"),
            t.set(x0, y1 - 1, None), t.set(x1 - 1, y1 - 2, r[2])))
        s.add(f"sock_{colour}_edge", 1, 5, fill(ramp[0]))
    return s


WARM, COLD = sheet(False), sheet(True)


def model(status, warm):
    s = WARM if warm else COLD
    T = "#gear"
    elements = [
        prop([1, 0, 3], [15, 1, 13], s, T, ns="brick_ns", ew="brick_ew", up="brick_top", cull=()),
        # Copper manifolds through the fins, sticking out at both ends; the valve's handwheel on the east end.
        prop([1, 2, 7], [15, 3, 9], s, T, ns="pipe_side", ew="pipe_end", up="pipe_top", down="pipe_top"),
        prop([1, 8, 7], [15, 9, 9], s, T, ns="pipe_side", ew="pipe_end", up="pipe_top", down="pipe_top"),
        prop([15, 6, 6], [16, 9, 10], s, T, east="wheel", west="wheel", ns="wheel_edge", up="wheel_top",
             down="wheel_top"),
    ]
    for x in FINS:
        elements.append(prop([x, 1, 6], [x + 2, 10, 10], s, T, ns="fin_ns", ew="fin_ew", up="fin_top"))
    # The gaps between the fins: ember light while the house is warm, dark iron while it is cold.
    for x in (4, 7, 10):
        elements.append(prop([x, 3, 6], [x + 1, 8, 10], s, T, ns="glow_ns", ew="glow_ew", light=9 if warm else None))
    elements.append(prop([1, 10, 4], [15, 11, 12], s, T, up="shelf_top", down="shelf_down", ns="shelf_ns",
                         ew="shelf_ew"))
    if status != "stopped":
        elements += [
            prop([3, 11, 6], [6, 14, 9], s, T, ns="kettle_side", ew="kettle_side", up="kettle_top"),
            prop([4, 14, 7], [5, 15, 8], s, T, ns="knob", ew="knob", up="knob"),
            prop([2, 12, 7], [3, 13, 8], s, T, ns="spout", ew="spout", up="spout"),
        ]
    if status == "running":
        elements += [
            prop([6, 6, 3], [8, 11, 4], s, T, ns="sock_red", ew="sock_red_edge"),
            prop([9, 7, 3], [11, 12, 4], s, T, ns="sock_blue", ew="sock_blue_edge"),
        ]
    elements += beacon(12, 11, 9, status)
    textures = {"particle": ref("frostedheart", DIR, "house_gear_warm"),
                "gear": ref("frostedheart", DIR, s.name), "lamp": LAMP_REF}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": textures,
            "elements": elements}


def models():
    return {core_model(NAME, st, w, HEATED): model(st, w) for st in STATUS for w in (True, False)}


def blockstate():
    return core_blockstate(NAME, HEATED)


TEXTURES = {"house_gear_warm": WARM.draw, "house_gear_cold": COLD.draw, "signal_lamp": LAMPS.draw}
