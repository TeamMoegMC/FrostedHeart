"""Mine base: the pithead winch that runs the town's mines — two steel A-frames on a heavy timber platform, a rope drum
between their bearings with a crank on the east side, and a steel-banded oak bucket on the rope.

State: running hauls the bucket up under the drum, heaped with ore; limited (miners missing, the ground running out,
or ore lost yesterday) hauls it up half full; stopped (no usable mine or nobody to work) leaves it empty on the
platform, the rope paid out and a coil of it lying slack beside. The beacon on the west bearing gives the board's
status.
"""
import random

from kit import Sheet, prop
from style import (OAK, STEEL, STONE, SOOT, COPPER, boards, fill, STATUS, beacon, core_blockstate, core_model,
                   core_states, LAMPS, LAMP_REF, ref)

NAME = "mine_base"
DIR = "town"
HEATED = False
ITEM_MODEL = core_model(NAME, "running", True, HEATED)
STATES = core_states(NAME, HEATED)

IRON_ORE = ["#6a4a38", "#9a6c50", "#c49878"]
GOLD_ORE = ["#6b5420", "#9a7c30", "#c8a850"]
COAL = [SOOT[0], SOOT[2], "#3a3632"]
ROPE = ["#4e3f26", "#6e5a38", "#8f7a52", "#ad9668"]  # hemp, warm against the steel


def girder(t, x0, y0, x1, y1):
    """A steel post or leg: lit left edge, shaded right edge, a rivet every third pixel."""
    t.rect(x0, y0, x1, y1, STEEL[6])
    t.vline(x0, y0, y1, STEEL[8])
    if x1 - x0 > 1:
        t.vline(x1 - 1, y0, y1, STEEL[4])
    for y in range(y0 + 1, y1, 3):
        t.set(x0 + (x1 - x0) // 2 if x1 - x0 > 2 else x0, y, STEEL[9])


def plate_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, STEEL[5])
    t.set(x0, y0, STEEL[7])
    t.set(x1 - 1, y1 - 1, STEEL[3])


def disc(t, x0, y0, x1, y1):
    """A 5 px flange seen end on: a steel ring with its corners cut away and a dark axle bore."""
    t.rect(x0, y0, x1, y1, STEEL[5])
    t.hline(x0 + 1, x1 - 1, y0, STEEL[8])
    t.vline(x0, y0 + 1, y1 - 1, STEEL[7])
    t.hline(x0 + 1, x1 - 1, y1 - 1, STEEL[3])
    t.vline(x1 - 1, y0 + 1, y1 - 1, STEEL[3])
    for x, y in ((x0, y0), (x1 - 1, y0), (x0, y1 - 1), (x1 - 1, y1 - 1)):
        t.set(x, y, None)
    cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
    t.set(cx, cy, SOOT[0])
    t.set(cx - 1, cy - 1, STEEL[6])


def bearing_end(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, STEEL[3])
    t.outline(x0, y0, x1, y1, STEEL[5], STEEL[1])
    t.set((x0 + x1) // 2, (y0 + y1) // 2, SOOT[0])


def rope_turns(t, x0, y0, x1, y1):
    """The drum: copper bands at both ends, rope wound between them one band per turn, its top row lit."""
    for x in range(x0, x1):
        end = x in (x0, x1 - 1)
        for y in range(y0, y1):
            t.set(x, y, COPPER[4] if end else ROPE[2] if (x - x0) % 2 == 0 else ROPE[1])
        t.set(x, y0, COPPER[6] if end else ROPE[3] if (x - x0) % 2 == 0 else ROPE[2])
        t.set(x, y1 - 1, COPPER[2] if end else ROPE[0])


def rope_strand(t, x0, y0, x1, y1):
    for y in range(y0, y1):
        t.set(x0, y, ROPE[2] if (y - y0) % 2 == 0 else ROPE[1])


def coil(t, x0, y0, x1, y1):
    """A coil of slack rope seen from above: a ring with a dark middle."""
    t.rect(x0, y0, x1, y1, ROPE[2])
    t.set(x0, y0, ROPE[3])
    t.set(x0 + 1, y0, ROPE[3])
    t.set((x0 + x1) // 2, (y0 + y1) // 2, OAK[0])
    t.set(x1 - 1, y1 - 1, ROPE[0])


def bucket_out(t, x0, y0, x1, y1):
    """The bucket seen from outside: oak staves under a steel band."""
    boards(t, x0, y0, x1, y1, seed=x1 + y0 * 3, band=2, nails=False, vertical=True, base=4)
    t.hline(x0, x1, y0 + 1, STEEL[4])
    t.set(x0, y0 + 1, STEEL[6])
    t.hline(x0, x1, y1 - 1, OAK[1])


def bucket_in(t, x0, y0, x1, y1):
    boards(t, x0, y0, x1, y1, seed=x0 + 9, band=2, nails=False, vertical=True, base=2)
    t.hline(x0, x1, y0, OAK[0])


def bucket_corner(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, STEEL[3])
    t.set(x0, y0 + 1, STEEL[7])


def ore(seed, kinds=(0.25, 0.5, 0.6)):
    """Broken rock in 2 px lumps over dark crevices: stone, coal, rusty iron, now and then gold.

    kinds: the cumulative chances of coal, iron and gold; the rest is grey stone.
    """
    coal, iron, gold = kinds

    def draw(t, x0, y0, x1, y1):
        rnd = random.Random(seed)
        t.rect(x0, y0, x1, y1, STONE[0])
        for y in range(y0, y1, 2):
            for x in range(x0 - rnd.randrange(0, 2), x1, 2):
                k = rnd.random()
                ramp = COAL if k < coal else IRON_ORE if k < iron else GOLD_ORE if k < gold else \
                    [STONE[1], STONE[3], STONE[5]]
                for dy in range(2):
                    for dx in range(2):
                        px, py = max(x0, x) + dx, y + dy
                        if px < x1 and py < y1:
                            t.set(px, py, ramp[2] if (dx, dy) == (0, 0) else ramp[0] if (dx, dy) == (1, 1)
                                  else ramp[1])
    return draw


def platform_top(t, x0, y0, x1, y1):
    """Heavy timber decking with steel plates bolted over its corners."""
    boards(t, x0, y0, x1, y1, seed=61, band=3, nails=True, base=3)
    for x, y in ((x0, y0), (x1 - 2, y0), (x0, y1 - 2), (x1 - 2, y1 - 2)):
        t.rect(x, y, x + 2, y + 2, STEEL[4])
        t.set(x, y, STEEL[7])


gear = Sheet("mine_base_gear")
gear.add("platform_top", 16, 14, platform_top)
gear.add("platform_ns", 16, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, OAK[2]),
                                                          [t.set(x, y0, STEEL[4]) for x in (x0, x0 + 1, x1 - 2, x1 - 1)]))
gear.add("platform_ew", 14, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, OAK[2]),
                                                          [t.set(x, y0, OAK[0]) for x in range(x0 + 2, x1, 3)]))
gear.add("leg", 2, 13, girder)
gear.add("leg_end", 2, 2, plate_top)
gear.add("brace_side", 6, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, STEEL[4]), t.set(x0 + 3, y0, STEEL[8])))
gear.add("brace_top", 2, 6, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, STEEL[5]), t.vline(x0, y0, y1, STEEL[7])))
gear.add("bearing_side", 2, 3, girder)
gear.add("bearing_end", 3, 3, bearing_end)
gear.add("bearing_top", 2, 3, plate_top)
gear.add("flange", 5, 5, disc)
gear.add("flange_rim", 1, 5, fill(STEEL[4]))
gear.add("flange_cap", 1, 5, fill(STEEL[6]))
gear.add("rope_turns", 8, 3, rope_turns)
gear.add("crank", 1, 4, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, STEEL[5]), t.set(x0, y0, STEEL[8])))
gear.add("crank_top", 1, 1, fill(STEEL[6]))
gear.add("grip_side", 2, 1, fill(OAK[5]))
gear.add("grip_end", 1, 1, fill(OAK[3]))
gear.add("grip_top", 1, 2, fill(OAK[6]))
gear.add("spill_top", 3, 3, ore(75))
gear.add("spill_side", 3, 1, ore(76))
gear.add("spill_lump", 1, 1, fill(IRON_ORE[2]))
gear.add("rope_long", 1, 3, rope_strand)
gear.add("coil_top", 3, 3, coil)
gear.add("coil_side", 3, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, ROPE[1]), t.set(x0, y0, ROPE[2])))
gear.add("bucket_ns", 5, 3, bucket_out)
gear.add("bucket_ew", 3, 3, bucket_out)
gear.add("bucket_in", 3, 3, bucket_in)
gear.add("bucket_corner", 1, 3, bucket_corner)
gear.add("bucket_rim_ns", 5, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, STEEL[5]), t.set(x0, y0, STEEL[7])))
gear.add("bucket_rim_ew", 1, 3, fill(STEEL[5]))
gear.add("bucket_floor", 5, 5, lambda t, x0, y0, x1, y1: (boards(t, x0, y0, x1, y1, seed=67, band=2, nails=False,
                                                                 base=2), t.set(x0 + 2, y0 + 2, SOOT[2])))
gear.add("bucket_floor_side", 5, 1, fill(STEEL[3]))
gear.add("bucket_down", 5, 5, fill(STEEL[2]))
# What the haul shows above the rim is picked rich, so a few pixels still say "ore" from across a room.
gear.add("ore_top", 3, 3, ore(71, kinds=(0.3, 0.75, 0.95)))
gear.add("ore_side", 3, 4, ore(72, kinds=(0.3, 0.75, 0.95)))
gear.add("ore_low", 3, 3, ore(73))
gear.add("ore_low_side", 3, 2, ore(74))
gear.add("bail_post", 1, 2, fill(STEEL[5]))
gear.add("bail_side", 5, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, STEEL[5]), t.set(x0 + 2, y0, STEEL[8])))
gear.add("bail_end", 1, 1, fill(STEEL[4]))


def frame(x):
    """One A-frame at x … x + 2: two legs leaning together, a brace across them, the drum's bearing on top."""
    T = "#gear"
    return [
        prop([x, 1, 2], [x + 2, 14, 4], gear, T, ns="leg", ew="leg", down="leg_end",
             rotation={"origin": [x + 1, 1, 3], "axis": "x", "angle": 22.5}),
        prop([x, 1, 12], [x + 2, 14, 14], gear, T, ns="leg", ew="leg", down="leg_end",
             rotation={"origin": [x + 1, 1, 13], "axis": "x", "angle": -22.5}),
        prop([x, 6, 5], [x + 2, 7, 11], gear, T, ew="brace_side", up="brace_top", down="brace_top"),
        prop([x, 11, 7], [x + 2, 14, 10], gear, T, ns="bearing_side", ew="bearing_end", up="bearing_top",
             down="bearing_top"),
    ]


def drum():
    T = "#gear"
    return [
        # Flanges at both ends (their rims hidden against the bearings), the drum between them, then the crank
        # outside the east bearing: an arm down from the axle and a wooden grip.
        prop([3, 10, 6], [4, 15, 11], gear, T, ew="flange", ns="flange_rim", up="flange_cap", down="flange_cap"),
        prop([12, 10, 6], [13, 15, 11], gear, T, ew="flange", ns="flange_rim", up="flange_cap", down="flange_cap"),
        prop([4, 11, 7], [12, 14, 10], gear, T, ns="rope_turns", up="rope_turns", down="rope_turns"),
        prop([15, 9, 8], [16, 13, 9], gear, T, ns="crank", ew="crank", up="crank_top", down="crank_top"),
        prop([15, 9, 9], [16, 10, 11], gear, T, ew="grip_side", ns="grip_end", up="grip_top"),
    ]


def bucket(b, fill_level):
    """The bucket with its floor at y = b: 5 × 5, 4 tall, staves 1 px thick round a 3 × 3 hold, a bail over it."""
    T = "#gear"
    out = [
        prop([6, b, 6], [11, b + 1, 11], gear, T, up="bucket_floor", ns="bucket_floor_side",
             ew="bucket_floor_side", down="bucket_down"),
        prop([6, b + 1, 6], [11, b + 4, 7], gear, T, north="bucket_ns", ew="bucket_corner", up="bucket_rim_ns"),
        prop([6, b + 1, 10], [11, b + 4, 11], gear, T, south="bucket_ns", ew="bucket_corner", up="bucket_rim_ns"),
        prop([7, b + 1, 7], [10, b + 4, 7], gear, T, south="bucket_in"),
        prop([7, b + 1, 10], [10, b + 4, 10], gear, T, north="bucket_in"),
        prop([6, b + 1, 7], [7, b + 4, 10], gear, T, west="bucket_ew", east="bucket_in", up="bucket_rim_ew"),
        prop([10, b + 1, 7], [11, b + 4, 10], gear, T, east="bucket_ew", west="bucket_in", up="bucket_rim_ew"),
        prop([6, b + 4, 8], [7, b + 6, 9], gear, T, ns="bail_post", ew="bail_post"),
        prop([10, b + 4, 8], [11, b + 6, 9], gear, T, ns="bail_post", ew="bail_post"),
        prop([6, b + 6, 8], [11, b + 7, 9], gear, T, ns="bail_side", ew="bail_end", up="bail_side", down="bail_side"),
    ]
    if fill_level == "full":
        out.append(prop([7, b + 1, 7], [10, b + 5, 10], gear, T, up="ore_top", ns="ore_side", ew="ore_side"))
    elif fill_level == "half":
        out.append(prop([7, b + 1, 7], [10, b + 3, 10], gear, T, up="ore_low", ns="ore_low_side",
                        ew="ore_low_side"))
    return out


def model(status):
    T = "#gear"
    elements = [prop([0, 0, 1], [16, 1, 15], gear, T, up="platform_top", ns="platform_ns", ew="platform_ew",
                     cull=("west", "east"))]
    elements += frame(1) + frame(13) + drum()
    if status == "stopped":
        # Paid out: the bucket stands empty on the platform, the rope hangs to it and lies coiled beside it.
        elements += bucket(1, "empty")
        elements.append(prop([8, 8, 8], [9, 11, 9], gear, T, ns="rope_long", ew="rope_long"))
        elements.append(prop([10, 1, 11], [13, 2, 14], gear, T, up="coil_top", ns="coil_side", ew="coil_side"))
    else:
        # Hauled right up: the bail sits under the drum.
        elements += bucket(4, "full" if status == "running" else "half")
    if status == "running":
        # Ore spilled on the deck from the last haul.
        elements.append(prop([9, 1, 2], [12, 2, 5], gear, T, up="spill_top", ns="spill_side", ew="spill_side"))
        elements.append(prop([10, 2, 3], [11, 3, 4], gear, T, up="spill_lump", ns="spill_lump", ew="spill_lump"))
    elements += beacon(1, 14, 8, status)
    textures = {"particle": ref("frostedheart", DIR, "mine_base_gear"),
                "gear": ref("frostedheart", DIR, "mine_base_gear"), "lamp": LAMP_REF}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": textures,
            "elements": elements}


def models():
    return {core_model(NAME, st, False, HEATED): model(st) for st in STATUS}


def blockstate():
    return core_blockstate(NAME, HEATED)


TEXTURES = {"mine_base_gear": gear.draw, "signal_lamp": LAMPS.draw}
