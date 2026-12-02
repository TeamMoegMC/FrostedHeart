"""Transport station: the freight sled the town hauls its goods on — two steel-shod oak runners curling up at the
front, steel stanchions under a bed of oak slats bound with steel straps, a drawbar with a T handle at the front, and
a lantern pole at the back corner carrying the beacon.

State is the load: running carries a crate under a lashed canvas tarp and an iron-hooped barrel; limited (goods were
turned away yesterday, or the crew is short) carries one small lashed crate; stopped (no workers, or output
disabled) is an empty bed with a coiled rope on it.
"""
from kit import Sheet, prop
from style import (OAK, STEEL, CANVAS, boards, fill, rivet, STATUS, beacon, core_blockstate, core_model,
                   core_states, LAMPS, LAMP_REF, ref)

NAME = "transport_station"
DIR = "town"
HEATED = False
ITEM_MODEL = core_model(NAME, "running", True, HEATED)
STATES = core_states(NAME, HEATED)
RUNNERS = (2, 12)  # model x of each runner's west side
ROPE = (CANVAS[1], CANVAS[3], CANVAS[4])  # shadow, body, light


def runner_side(t, x0, y0, x1, y1):
    """A runner seen from the side: oak on top, the steel shoe along the bottom."""
    t.hline(x0, x1, y0, OAK[5])
    for x in range(x0 + 2, x1, 4):
        t.set(x, y0, OAK[3])
    t.hline(x0, x1, y1 - 1, STEEL[5])
    for x in range(x0 + 1, x1, 5):
        rivet(t, x, y1 - 1)


def runner_end(t, x0, y0, x1, y1):
    t.hline(x0, x1, y0, OAK[4])
    t.hline(x0, x1, y1 - 1, STEEL[5])


def runner_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, OAK[4])
    t.vline(x0, y0, y1, OAK[6])


def bed_top(t, x0, y0, x1, y1):
    """Oak slats running front to back, with dark gaps, and two steel straps across them."""
    boards(t, x0, y0, x1, y1, seed=61, band=3, nails=False, vertical=True, base=4)
    for v in (y0 + 1, y1 - 3):
        t.hline(x0, x1, v, STEEL[5])
        t.hline(x0, x1, v + 1, STEEL[3])
        for x in range(x0 + 1, x1, 3):
            rivet(t, x, v)


def bed_edge(t, x0, y0, x1, y1):
    t.hline(x0, x1, y0, OAK[3])
    for x in range(x0 + 1, x1, 3):
        t.set(x, y0, OAK[1])


def crate_face(lashed, w, h):
    """A crate side: oak boards in a darker oak frame with steel corner plates; lashed adds the hemp rope round it."""
    def draw(t, x0, y0, x1, y1):
        boards(t, x0, y0, x1, y1, seed=x0 * 3 + y0, band=3, nails=False, base=4)
        t.outline(x0, y0, x1, y1, OAK[2], OAK[1])
        for x, y in ((x0, y0), (x1 - 1, y0), (x0, y1 - 1), (x1 - 1, y1 - 1)):
            t.set(x, y, STEEL[6])
        if lashed:
            t.hline(x0, x1, (y0 + y1) // 2, ROPE[0])
    return draw


def crate_top(lashed):
    def draw(t, x0, y0, x1, y1):
        boards(t, x0, y0, x1, y1, seed=x0 + y0 * 5, band=3, nails=True, base=4)
        t.outline(x0, y0, x1, y1, OAK[5], OAK[1])
        if lashed:
            t.hline(x0, x1, (y0 + y1) // 2, ROPE[1])
            t.vline((x0 + x1) // 2, y0, y1, ROPE[1])
    return draw


def tarped(t, x0, y0, x1, y1, ropes=()):
    """A crate under a canvas tarp: the canvas hangs to a ragged hem two rows above the bed, the crate's boards and steel
    corners show below it, and the lashing (at the given columns) runs down over both to the bed."""
    hem = y1 - 2
    boards(t, x0, hem, x1, y1, seed=x0 + 7, band=2, nails=False, base=4)
    t.set(x0, y1 - 1, STEEL[6])
    t.set(x1 - 1, y1 - 1, STEEL[6])
    t.rect(x0, y0, x1, hem, CANVAS[3])
    t.hline(x0, x1, y0, CANVAS[4])
    t.hline(x0, x1, hem - 1, CANVAS[2])
    for x in (x0 + 1, x1 - 2):
        t.set(x, hem, CANVAS[2])  # the hem sags over the crate in two places
    t.set(x0 + 3, y0 + 2, CANVAS[2])
    for u in ropes:
        t.vline(x0 + u, y0, y1, ROPE[0])


def tarp_top(t, x0, y0, x1, y1):
    """The tarp's top: canvas with a fold and the lashing across it at v 1 and 4."""
    t.rect(x0, y0, x1, y1, CANVAS[3])
    t.outline(x0, y0, x1, y1, CANVAS[4], CANVAS[2])
    t.set(x0 + 2, y0 + 2, CANVAS[2])
    t.set(x0 + 4, y0 + 3, CANVAS[4])
    for v in (1, 4):
        t.hline(x0, x1, y0 + v, ROPE[0])
        t.set(x0 + 2, y0 + v, ROPE[1])


def barrel_side(t, x0, y0, x1, y1):
    """Oak staves with two steel hoops."""
    for x in range(x0, x1):
        t.vline(x, y0, y1, OAK[5] if x == x0 else OAK[2] if x == x1 - 1 else OAK[4])
    for y in (y0 + 1, y1 - 2):
        t.hline(x0, x1, y, STEEL[5])
        t.set(x0, y, STEEL[7])


def barrel_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, OAK[4])
    t.outline(x0, y0, x1, y1, STEEL[5], STEEL[3])
    t.set(x0 + 1, y0 + 1, OAK[1])


def rope_coil(t, x0, y0, x1, y1):
    """A coil of hemp rope seen from above: a ring with a hole in the middle."""
    t.rect(x0, y0, x1, y1, ROPE[1])
    t.outline(x0, y0, x1, y1, ROPE[2], ROPE[0])
    t.rect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, None)


GEAR = Sheet("transport_station_gear")
GEAR.add("runner_side", 12, 2, runner_side)
GEAR.add("runner_end", 2, 2, runner_end)
GEAR.add("runner_top", 2, 12, runner_top)
GEAR.add("curl_front", 2, 2, runner_end)
GEAR.add("curl_side", 1, 2, runner_end)
GEAR.add("curl_top", 2, 1, fill(OAK[5]))
GEAR.add("curl_down", 2, 1, fill(STEEL[4]))
GEAR.add("post_ns", 2, 1, fill(STEEL[4]))
GEAR.add("post_ew", 1, 1, fill(STEEL[3]))
GEAR.add("bed_top", 14, 12, bed_top)
GEAR.add("bed_down", 14, 12, lambda t, x0, y0, x1, y1: boards(t, x0, y0, x1, y1, seed=62, band=3, nails=False,
                                                              vertical=True, base=2))
GEAR.add("bed_ns", 14, 1, bed_edge)
GEAR.add("bed_ew", 12, 1, bed_edge)
GEAR.add("handle_ns", 6, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, STEEL[5]), t.set(x0, y0, STEEL[7]),
                                                       t.set(x1 - 1, y0, STEEL[7])))
GEAR.add("handle_top", 6, 1, fill(STEEL[6]))
GEAR.add("handle_end", 1, 1, fill(STEEL[4]))
GEAR.add("drawbar_side", 2, 1, fill(OAK[3]))
GEAR.add("drawbar_top", 2, 2, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, OAK[5]), t.set(x0, y1 - 1, STEEL[6]),
                                                         t.set(x1 - 1, y1 - 1, STEEL[6])))
GEAR.add("tarped_ns", 6, 6, lambda t, x0, y0, x1, y1: tarped(t, x0, y0, x1, y1))
GEAR.add("tarped_ew", 6, 6, lambda t, x0, y0, x1, y1: tarped(t, x0, y0, x1, y1, ropes=(1, 4)))
GEAR.add("tarped_top", 6, 6, tarp_top)
GEAR.add("barrel_side", 4, 5, barrel_side)
GEAR.add("barrel_top", 4, 4, barrel_top)
GEAR.add("small_crate", 5, 4, crate_face(True, 5, 4))
GEAR.add("small_crate_top", 5, 5, crate_top(True))
GEAR.add("coil_top", 4, 4, rope_coil)
GEAR.add("coil_side", 4, 1, lambda t, x0, y0, x1, y1: (t.hline(x0, x1, y0, ROPE[1]), t.set(x0 + 1, y0, ROPE[2])))
GEAR.add("pole", 1, 9, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, STEEL[5]), t.set(x0, y0, STEEL[7])))
GEAR.add("bracket_side", 2, 1, fill(STEEL[3]))
GEAR.add("bracket_down", 2, 2, fill(STEEL[2]))


def model(status):
    T = "#gear"
    s = GEAR
    elements = []
    for x in RUNNERS:
        elements += [
            # The runner, its steel-shod tip curling up in two steps, and two stanchions under the bed.
            prop([x, 0, 3], [x + 2, 2, 15], s, T, ns="runner_end", ew="runner_side", up="runner_top"),
            prop([x, 1, 2], [x + 2, 3, 3], s, T, north="curl_front", ew="curl_side", up="curl_top", down="curl_down"),
            prop([x, 2, 1], [x + 2, 4, 2], s, T, north="curl_front", ew="curl_side", up="curl_top", down="curl_down"),
            prop([x, 3, 0], [x + 2, 5, 1], s, T, north="curl_front", ew="curl_side", up="curl_top", down="curl_down"),
            prop([x, 2, 5], [x + 2, 3, 6], s, T, ns="post_ns", ew="post_ew"),
            prop([x, 2, 12], [x + 2, 3, 13], s, T, ns="post_ns", ew="post_ew"),
        ]
    elements += [
        prop([1, 3, 3], [15, 4, 15], s, T, up="bed_top", down="bed_down", ns="bed_ns", ew="bed_ew"),
        # The drawbar and its T handle at the front.
        prop([7, 3, 1], [9, 4, 3], s, T, ew="drawbar_side", up="drawbar_top", down="drawbar_top"),
        prop([5, 3, 0], [11, 4, 1], s, T, ns="handle_ns", ew="handle_end", up="handle_top", down="handle_top"),
        # The lantern pole at the back east corner, a bracket on it and the beacon on the bracket.
        prop([13, 4, 13], [14, 13, 14], s, T, ns="pole", ew="pole"),
        prop([12, 13, 12], [14, 14, 14], s, T, ns="bracket_side", ew="bracket_side", down="bracket_down"),
    ]
    if status == "running":
        elements += [
            prop([3, 4, 6], [9, 10, 12], s, T, ns="tarped_ns", ew="tarped_ew", up="tarped_top"),
            prop([10, 4, 7], [14, 9, 11], s, T, ns="barrel_side", ew="barrel_side", up="barrel_top"),
        ]
    elif status == "limited":
        elements.append(prop([4, 4, 7], [9, 8, 12], s, T, ns="small_crate", ew="small_crate", up="small_crate_top"))
    else:
        elements.append(prop([7, 4, 8], [11, 5, 12], s, T, ns="coil_side", ew="coil_side", up="coil_top"))
    elements += beacon(12, 14, 12, status)
    textures = {"particle": ref("frostedheart", DIR, "transport_station_gear"),
                "gear": ref("frostedheart", DIR, "transport_station_gear"), "lamp": LAMP_REF}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": textures,
            "elements": elements}


def models():
    return {core_model(NAME, st, False, HEATED): model(st) for st in STATUS}


def blockstate():
    return core_blockstate(NAME, HEATED)


TEXTURES = {"transport_station_gear": GEAR.draw, "signal_lamp": LAMPS.draw}
