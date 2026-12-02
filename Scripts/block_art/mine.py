"""Mine (mining camp): the ore cart of a dig site, standing on a short length of track — two steel rails along x on oak
sleepers, a heavy oak tub with dark steel straps, corner plates and a steel rim, four steel wheels on the long sides.

State: running heaps ore above the rim; limited (the ground holds under a fifth of its ore) leaves a low load below
the rim; stopped (no base works this mine, or the ground is dug out) leaves the tub empty and dark, a pickaxe dropped
across it. The beacon on the rim's back corner gives the board's status.
"""
import random

from kit import Sheet, prop
from style import (OAK, STEEL, STONE, SOOT, BRASS, boards, fill, STATUS, beacon, core_blockstate, core_model,
                   core_states, LAMPS, LAMP_REF, ref)

NAME = "mine"
DIR = "town"
HEATED = False
ITEM_MODEL = core_model(NAME, "running", True, HEATED)
STATES = core_states(NAME, HEATED)

# Ore lumps, muted to sit with the town palette: dark → light.
IRON_ORE = ["#6a4a38", "#9a6c50", "#c49878"]
GOLD_ORE = ["#6b5420", "#9a7c30", "#c8a850"]
COAL = [SOOT[0], SOOT[2], "#3a3632"]


def lump(t, x, y, ramp, x1, y1):
    """A 2 × 2 lump: lit on its upper left, shaded on its lower right."""
    for dy in range(2):
        for dx in range(2):
            if x + dx < x1 and y + dy < y1:
                t.set(x + dx, y + dy, ramp[2] if (dx, dy) == (0, 0) else ramp[0] if (dx, dy) == (1, 1) else ramp[1])


def ore(seed, kinds=(0.25, 0.42, 0.48)):
    """Broken rock in 2 px lumps on dark crevices: grey stone, black coal, rusty iron and a rare gold one.

    kinds: the cumulative chances of coal, iron and gold; the rest is stone.
    """
    coal, iron, gold = kinds

    def draw(t, x0, y0, x1, y1):
        rnd = random.Random(seed)
        t.rect(x0, y0, x1, y1, STONE[0])
        for y in range(y0, y1, 2):
            shift = rnd.randrange(0, 2)
            for x in range(x0 - shift, x1, 2):
                k = rnd.random()
                ramp = COAL if k < coal else IRON_ORE if k < iron else GOLD_ORE if k < gold else \
                    [STONE[1], STONE[3], STONE[5]]
                lump(t, max(x0, x), y, ramp, x1, y1)
    return draw


def wall_out(t, x0, y0, x1, y1):
    """A tub side seen from outside: two oak boards, steel straps, steel corner plates, a brass number plate."""
    boards(t, x0, y0, x1, y1, seed=x1 * 3 + y0, band=2, nails=False, base=4)
    w = x1 - x0
    for x in ((x0 + w // 3, x0 + w - 1 - w // 3) if w > 8 else (x0 + w // 2,)):
        t.vline(x, y0, y1, STEEL[3])
        t.set(x, y0 + 1, STEEL[6])
    if w > 8:
        t.hline(x0 + w // 2 - 1, x0 + w // 2 + 1, y0 + 1, BRASS[4])
        t.hline(x0 + w // 2 - 1, x0 + w // 2 + 1, y0 + 2, BRASS[2])
    t.hline(x0, x1, y1 - 1, OAK[1])


def wall_in(t, x0, y0, x1, y1):
    """Inside the tub: the same boards, scuffed dark by the ore."""
    boards(t, x0, y0, x1, y1, seed=x0 + y1, band=2, nails=False, base=3)
    for x in range(x0, x1):
        if (x * 5 + y0) % 3 == 0:
            t.set(x, y1 - 1, SOOT[2])
    t.hline(x0, x1, y0, OAK[0])


def corner(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, STEEL[4])
    t.vline(x0, y0, y1, STEEL[6])
    t.set(x0, y0 + 1, STEEL[8])


def rim_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, STEEL[5])
    t.hline(x0, x1, y0, STEEL[7])
    for x in range(x0 + 1, x1 - 1, 4):
        t.set(x, y0 + (y1 - y0) // 2 if y1 - y0 > 1 else y0, STEEL[8])


def rim_top_v(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, STEEL[5])
    t.vline(x0, y0, y1, STEEL[7])


def wheel(t, x0, y0, x1, y1):
    """A 4 px cast wheel seen side on: a tyre lit on its upper left round a two-tone hub, its corners cut away."""
    t.rect(x0, y0, x1, y1, STEEL[3])
    t.hline(x0 + 1, x1 - 1, y0, STEEL[6])
    t.vline(x0, y0 + 1, y1 - 1, STEEL[5])
    t.hline(x0 + 1, x1 - 1, y1 - 1, STEEL[1])
    t.vline(x1 - 1, y0 + 1, y1 - 1, STEEL[2])
    t.set(x0 + 1, y0 + 1, STEEL[8])
    t.set(x0 + 2, y0 + 2, STEEL[1])
    t.set(x0 + 2, y0 + 1, STEEL[5])
    t.set(x0 + 1, y0 + 2, STEEL[5])
    for x, y in ((x0, y0), (x1 - 1, y0), (x0, y1 - 1), (x1 - 1, y1 - 1)):
        t.set(x, y, None)


def floor_top(t, x0, y0, x1, y1):
    """The tub's floor: dark boards under a film of rock dust."""
    boards(t, x0, y0, x1, y1, seed=17, band=2, nails=False, base=3)
    rnd = random.Random(3)
    for _ in range((x1 - x0) * (y1 - y0) // 5):
        t.set(rnd.randrange(x0, x1), rnd.randrange(y0, y1), rnd.choice((SOOT[2], SOOT[3], STONE[1])))


gear = Sheet("mine_gear")
gear.add("rail_top", 16, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, STEEL[8]),
                                                       [t.set(x, y0, STEEL[9]) for x in range(x0 + 2, x1, 5)]))
gear.add("rail_side", 16, 1, fill(STEEL[4]))
gear.add("rail_end", 1, 1, fill(STEEL[6]))
gear.add("sleeper_top", 2, 12, lambda t, x0, y0, x1, y1: boards(t, x0, y0, x1, y1, seed=x0 + 41, band=2,
                                                                nails=False, vertical=True, base=3))
gear.add("sleeper_ns", 2, 1, fill(OAK[2]))
gear.add("sleeper_ew", 12, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, OAK[3]),
                                                         [t.set(x, y0, OAK[1]) for x in range(x0 + 3, x1, 4)]))
gear.add("wheel", 4, 4, wheel)
gear.add("wheel_rim_v", 1, 4, fill(STEEL[2]))
gear.add("wheel_rim_h", 4, 1, fill(STEEL[2]))
gear.add("floor_top", 12, 8, floor_top)
gear.add("floor_ns", 12, 1, fill(STEEL[3]))
gear.add("floor_ew", 8, 1, fill(STEEL[3]))
gear.add("floor_down", 12, 8, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, STEEL[3]),
                                                         [t.vline(x, y0, y1, STEEL[2]) for x in (x0 + 2, x1 - 3)]))
gear.add("wall_out_ns", 12, 4, wall_out)
gear.add("wall_out_ew", 6, 4, wall_out)
gear.add("wall_in_ns", 10, 4, wall_in)
gear.add("wall_in_ew", 6, 4, wall_in)
gear.add("corner", 1, 4, corner)
gear.add("rim_top_ns", 14, 2, rim_top)
gear.add("rim_side_ns", 14, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, STEEL[4]),
                                                          [t.set(x, y0, STEEL[8]) for x in (x0 + 1, x1 - 2)]))
gear.add("rim_end", 2, 1, fill(STEEL[3]))
gear.add("rim_top_ew", 2, 6, rim_top_v)
gear.add("rim_side_ew", 6, 1, fill(STEEL[4]))
gear.add("rim_down_ns", 14, 2, fill(STEEL[2]))
gear.add("rim_down_ew", 2, 6, fill(STEEL[2]))
gear.add("load_top", 10, 6, ore(5))
gear.add("load_ns", 10, 6, ore(6))
gear.add("load_ew", 6, 6, ore(7))
gear.add("low_top", 10, 6, ore(8, kinds=(0.3, 0.4, 0.4)))
gear.add("lump_coal", 3, 3, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, COAL[1]), t.set(x0, y0, COAL[2]),
                                                       t.set(x0 + 1, y0, COAL[2]), t.set(x1 - 1, y1 - 1, COAL[0])))
gear.add("lump_coal_side", 3, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, COAL[1]), t.set(x0, y0, COAL[2])))
gear.add("lump_iron", 3, 3, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, IRON_ORE[1]),
                                                       t.set(x0, y0, IRON_ORE[2]), t.set(x0 + 1, y0, IRON_ORE[2]),
                                                       t.set(x1 - 1, y1 - 1, IRON_ORE[0]),
                                                       t.set(x0 + 1, y0 + 1, GOLD_ORE[2])))
gear.add("lump_iron_side", 3, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, IRON_ORE[1]),
                                                            t.set(x0, y0, IRON_ORE[2])))
gear.add("handle_side", 11, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, OAK[5]),
                                                          [t.set(x, y0, OAK[3]) for x in range(x0 + 1, x1, 3)]))
gear.add("handle_top", 11, 1, fill(OAK[6]))
gear.add("handle_end", 1, 1, fill(OAK[2]))
gear.add("head_side", 7, 2, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, STEEL[5]),
                                                       t.hline(x0, x1, y0, STEEL[7]), t.set(x0, y1 - 1, STEEL[8]),
                                                       t.set(x1 - 1, y1 - 1, STEEL[8]), t.set(x0 + 3, y0, STEEL[3])))
gear.add("head_top", 1, 7, lambda t, x0, y0, x1, y1: (t.vline(x0, y0, y1, STEEL[7]), t.set(x0, y0 + 3, STEEL[3])))
gear.add("head_end", 1, 2, fill(STEEL[6]))


def track():
    out = []
    for x in (1, 7, 13):
        out.append(prop([x, 0, 2], [x + 2, 1, 14], gear, "#gear", up="sleeper_top", ns="sleeper_ns", ew="sleeper_ew"))
    for z in (3, 12):
        out.append(prop([0, 1, z], [16, 2, z + 1], gear, "#gear", up="rail_top", ns="rail_side", ew="rail_end",
                        cull=("west", "east")))
    return out


def tub():
    T = "#gear"
    out = [
        # Floor, walls (the long ones run the full length and show their ends as steel corner plates), rim.
        prop([2, 3, 4], [14, 4, 12], gear, T, up="floor_top", ns="floor_ns", ew="floor_ew", down="floor_down"),
        prop([2, 4, 4], [14, 8, 5], gear, T, north="wall_out_ns", ew="corner"),
        prop([2, 4, 11], [14, 8, 12], gear, T, south="wall_out_ns", ew="corner"),
        prop([3, 4, 5], [13, 8, 5], gear, T, south="wall_in_ns"),
        prop([3, 4, 11], [13, 8, 11], gear, T, north="wall_in_ns"),
        prop([2, 4, 5], [3, 8, 11], gear, T, west="wall_out_ew", east="wall_in_ew"),
        prop([13, 4, 5], [14, 8, 11], gear, T, east="wall_out_ew", west="wall_in_ew"),
        prop([1, 8, 3], [15, 9, 5], gear, T, up="rim_top_ns", ns="rim_side_ns", ew="rim_end", down="rim_down_ns"),
        prop([1, 8, 11], [15, 9, 13], gear, T, up="rim_top_ns", ns="rim_side_ns", ew="rim_end", down="rim_down_ns"),
        prop([1, 8, 5], [3, 9, 11], gear, T, up="rim_top_ew", ew="rim_side_ew", down="rim_down_ew"),
        prop([13, 8, 5], [15, 9, 11], gear, T, up="rim_top_ew", ew="rim_side_ew", down="rim_down_ew"),
    ]
    # Wheels just proud of the long sides, standing on the rails.
    for x in (3, 9):
        out.append(prop([x, 2, 3], [x + 4, 6, 4], gear, T, north="wheel", ew="wheel_rim_v", up="wheel_rim_h",
                        down="wheel_rim_h"))
        out.append(prop([x, 2, 12], [x + 4, 6, 13], gear, T, south="wheel", ew="wheel_rim_v", up="wheel_rim_h",
                        down="wheel_rim_h"))
    return out


def load(status):
    T = "#gear"
    if status == "running":
        return [prop([3, 4, 5], [13, 10, 11], gear, T, up="load_top", ns="load_ns", ew="load_ew"),
                prop([4, 10, 6], [7, 11, 9], gear, T, up="lump_coal", ns="lump_coal_side", ew="lump_coal_side"),
                prop([8, 10, 7], [11, 11, 10], gear, T, up="lump_iron", ns="lump_iron_side", ew="lump_iron_side")]
    if status == "limited":
        return [prop([3, 4, 5], [13, 6, 11], gear, T, up="low_top")]
    # Stopped: nothing in the tub, a pickaxe dropped across the rim.
    turn = {"origin": [8, 9, 8], "axis": "y", "angle": 45}
    return [prop([3, 9, 8], [14, 10, 9], gear, T, ns="handle_side", up="handle_top", ew="handle_end",
                 rotation=turn),
            prop([3, 9, 5], [4, 11, 12], gear, T, ew="head_side", up="head_top", ns="head_end", rotation=turn)]


def model(status):
    elements = track() + tub() + load(status) + beacon(13, 9, 11, status)
    textures = {"particle": ref("frostedheart", DIR, "mine_gear"), "gear": ref("frostedheart", DIR, "mine_gear"),
                "lamp": LAMP_REF}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": textures,
            "elements": elements}


def models():
    return {core_model(NAME, st, False, HEATED): model(st) for st in STATUS}


def blockstate():
    return core_blockstate(NAME, HEATED)


TEXTURES = {"mine_gear": gear.draw, "signal_lamp": LAMPS.draw}
