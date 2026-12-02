"""Warehouse: the town's stock on a steel-banded pallet — oak crates with steel corner brackets, a canvas sack.

State: running stacks two tiers of crates and a sack; limited (the town's storage nearly full, or food running short)
piles it higher with another crate and a barrel; stopped (the room does not count) leaves the stock lashed under a
tarp. The beacon on the topmost load gives the board's status.
"""
from kit import Sheet, prop
from style import (OAK, STEEL, CANVAS, SOOT, boards, fill, STATUS, beacon, core_blockstate, core_model, core_states,
                   LAMPS, LAMP_REF, ref)

NAME = "warehouse"
DIR = "town"
HEATED = False
ITEM_MODEL = core_model(NAME, "running", True, HEATED)
STATES = core_states(NAME, HEATED)


def crate(seed, mark=False):
    """Oak boards with a dark edge and steel corner brackets; mark adds a stencilled shipper's diamond."""
    def draw(t, x0, y0, x1, y1):
        boards(t, x0, y0, x1, y1, seed=seed, band=3, nails=False, base=4)
        t.outline(x0, y0, x1, y1, OAK[5], OAK[1])
        for x, y in ((x0, y0), (x1 - 1, y0), (x0, y1 - 1), (x1 - 1, y1 - 1)):
            t.set(x, y, STEEL[6])
        if x1 - x0 >= 6 and y1 - y0 >= 6:
            for x, y in ((x0 + 1, y0), (x0, y0 + 1), (x1 - 2, y0), (x1 - 1, y0 + 1)):
                t.set(x, y, STEEL[4])
        if mark and x1 - x0 >= 5 and y1 - y0 >= 5:
            cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
            for dx, dy in ((0, -1), (-1, 0), (1, 0), (0, 1)):
                t.set(cx + dx, cy + dy, SOOT[2])
    return draw


def sack(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, CANVAS[2])
    t.hline(x0, x1, y0, CANVAS[4])
    t.vline(x0, y0, y1, CANVAS[3])
    t.hline(x0, x1, y1 - 1, CANVAS[0])
    t.set(x0 + 2, y0 + 2, CANVAS[1])
    t.set(x0 + 3, y0 + 3, CANVAS[1]) if x1 - x0 > 3 else None


def tarp(t, x0, y0, x1, y1):
    """Canvas pulled over the stack, a lashing rope across it every few pixels."""
    t.rect(x0, y0, x1, y1, CANVAS[2])
    for x in range(x0, x1, 3):
        t.vline(x, y0, y1, CANVAS[1])
    t.hline(x0, x1, y0, CANVAS[3])
    for y in range(y0 + 2, y1, 4):
        t.hline(x0, x1, y, OAK[1])
    t.hline(x0, x1, y1 - 1, CANVAS[0])


def pallet_side(t, x0, y0, x1, y1):
    """The pallet seen side on: a deck board over three blocks with dark gaps between them."""
    t.hline(x0, x1, y0, OAK[5])
    t.rect(x0, y0 + 1, x1, y1, SOOT[1])
    w = x1 - x0
    for bx in (x0, x0 + w // 2 - 1, x1 - 2):
        t.rect(bx, y0 + 1, bx + 2, y1, OAK[3])
        t.set(bx, y0 + 1, STEEL[5])


def barrel(t, x0, y0, x1, y1):
    boards(t, x0, y0, x1, y1, seed=3, band=1, nails=False, vertical=True, base=3)
    for y in (y0 + 1, y1 - 2):
        t.hline(x0, x1, y, STEEL[4])


gear = Sheet("warehouse_gear")
gear.add("pallet_top", 14, 14, lambda t, x0, y0, x1, y1: (
    boards(t, x0, y0, x1, y1, seed=21, band=3, nails=True, base=4),
    [t.hline(x0, x1, y, SOOT[1]) for y in range(y0 + 2, y1, 3)],
    t.vline(x0, y0, y1, STEEL[4]), t.vline(x1 - 1, y0, y1, STEEL[4])))
gear.add("pallet_side", 14, 2, pallet_side)
gear.add("a_ns", 7, 7, crate(31, mark=True))
gear.add("a_ew", 7, 7, crate(32))
gear.add("a_top", 7, 7, crate(33))
gear.add("b_side", 5, 4, crate(34))
gear.add("b_top", 5, 5, crate(35))
gear.add("c_side", 5, 4, crate(36))
gear.add("c_top", 5, 5, crate(37))
gear.add("d_side", 4, 4, crate(38))
gear.add("d_top", 4, 4, crate(39))
gear.add("sack_side", 5, 5, sack)
gear.add("sack_top", 5, 5, lambda t, x0, y0, x1, y1: (sack(t, x0, y0, x1, y1), t.set(x0 + 2, y0 + 2, OAK[2])))
gear.add("tie", 1, 1, fill(OAK[2]))
gear.add("barrel_side", 4, 6, barrel)
gear.add("barrel_top", 4, 4, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, OAK[3]),
                                                        t.outline(x0, y0, x1, y1, STEEL[4], STEEL[3])))
gear.add("tarp_side", 12, 7, tarp)
gear.add("tarp_top", 12, 12, tarp)


def model(status):
    T = "#gear"
    e = [prop([1, 0, 1], [15, 2, 15], gear, T, ns="pallet_side", ew="pallet_side", up="pallet_top")]
    if status == "stopped":
        e.append(prop([2, 2, 2], [14, 9, 14], gear, T, ns="tarp_side", ew="tarp_side", up="tarp_top"))
        top = (7, 9, 7)
    else:
        e += [
            prop([2, 2, 2], [9, 9, 9], gear, T, ns="a_ns", ew="a_ew", up="a_top"),
            prop([9, 2, 3], [14, 6, 8], gear, T, ns="b_side", ew="b_side", up="b_top"),
            prop([9, 2, 9], [14, 7, 14], gear, T, ns="sack_side", ew="sack_side", up="sack_top"),
            prop([11, 7, 11], [12, 8, 12], gear, T, ns="tie", ew="tie", up="tie"),
            prop([3, 9, 3], [8, 13, 8], gear, T, ns="c_side", ew="c_side", up="c_top"),
        ]
        top = (4, 13, 4)
        if status == "limited":
            e += [
                prop([10, 6, 4], [14, 10, 8], gear, T, ns="d_side", ew="d_side", up="d_top"),
                prop([2, 2, 10], [6, 8, 14], gear, T, ns="barrel_side", ew="barrel_side", up="barrel_top"),
            ]
    e += beacon(*top, status)
    gear_ref = ref("frostedheart", DIR, "warehouse_gear")
    textures = {"particle": gear_ref, "gear": gear_ref, "lamp": LAMP_REF}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": textures, "elements": e}


def models():
    return {core_model(NAME, st, True, HEATED): model(st) for st in STATUS}


def blockstate():
    return core_blockstate(NAME, HEATED)


TEXTURES = {"warehouse_gear": gear.draw, "signal_lamp": LAMPS.draw}
