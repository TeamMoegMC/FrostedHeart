"""Labor dispatch: the agency's counter — oak boards in a dark steel frame, with a steel-framed tag board standing on its
back edge. Brass hooks along the board carry the worker tags; a brass desk bell and the ledger sit on the counter.

State lives on the board: running hangs a tag on every hook; limited (empty worker slots) leaves hooks bare; stopped
(the room is unfit, or nobody can be sent) takes every tag down, closes the ledger and hangs a red "closed" plate on
the middle hook. The beacon on the board's top corner gives the board's status.
"""
from kit import Sheet, prop
from style import (OAK, STEEL, BRASS, PAPER, SOOT, boards, frame, fill, bevel, rivet, STATUS, beacon,
                   core_blockstate, core_model, core_states, LAMPS, LAMP_REF, ref)

NAME = "labor_dispatch"
DIR = "town"
HEATED = False
ITEM_MODEL = core_model(NAME, "running", True, HEATED)
STATES = core_states(NAME, HEATED)
LEATHER = ["#2f120c", "#4a1d14", "#6a2c1e"]
RED = ["#3c0d09", "#7a1a12", "#b02a1c", "#d84a34"]
INK = "#2a2420"
# Model x of each hook on the board, west to east; a tag hangs from x to x + 2.
HOOKS = (3, 7, 11)
TAGS = {"running": HOOKS, "limited": (7,), "stopped": ()}


def framed(seed, band=3, mid=5, base=4):
    """Oak boards inside a one-pixel dark steel frame with a rivet in each corner."""
    def draw(t, x0, y0, x1, y1):
        boards(t, x0, y0, x1, y1, seed=seed, band=band, nails=True, base=base)
        frame(t, x0, y0, x1, y1, w=1, mid=mid)
        for x, y in ((x0, y0), (x1 - 1, y0), (x0, y1 - 1), (x1 - 1, y1 - 1)):
            rivet(t, x, y)
    return draw


def counter_front(t, x0, y0, x1, y1):
    framed(21)(t, x0, y0, x1, y1)
    # A steel kick plate along the floor and a brass nameplate under the counter top.
    t.hline(x0 + 1, x1 - 1, y1 - 2, STEEL[3])
    t.rect(x0 + 4, y0 + 2, x1 - 4, y0 + 4, BRASS[4])
    t.outline(x0 + 4, y0 + 2, x1 - 4, y0 + 4, BRASS[5], BRASS[1])
    for x in (x0 + 6, x0 + 7):
        t.set(x, y0 + 3, BRASS[2])


def counter_top(t, x0, y0, x1, y1):
    boards(t, x0, y0, x1, y1, seed=23, band=3, nails=False, vertical=False, base=4)
    # The worn steel edge at the front, where the elbows go.
    t.hline(x0, x1, y0, STEEL[6])
    t.set(x0, y0, STEEL[8])
    t.set(x1 - 1, y0, STEEL[8])


def board_front(hooks):
    """The tag board seen from the front, u 0 at its east end: a hook rail with a brass hook over each tag."""
    def draw(t, x0, y0, x1, y1):
        # A darker board, so the brass tags and the bare hooks stand out on it.
        framed(25, band=2, base=3)(t, x0, y0, x1, y1)
        t.hline(x0 + 1, x1 - 1, y0 + 1, STEEL[3])
        for hx in hooks:
            u = 15 - (hx + 2)  # the hook's left pixel on the face, seen from the north
            t.set(x0 + u, y0 + 1, BRASS[5])
            t.set(x0 + u + 1, y0 + 1, BRASS[3])
    return draw


def tag(t, x0, y0, x1, y1):
    """A worker tag: a brass plate on its ring, a stamped number."""
    t.rect(x0, y0, x1, y1, BRASS[5])
    t.hline(x0, x1, y0, BRASS[3])
    t.vline(x1 - 1, y0 + 1, y1, BRASS[3])
    t.set(x0, y1 - 1, INK)


def closed_plate(t, x0, y0, x1, y1):
    """A red painted plate with a white bar across it: closed."""
    t.rect(x0, y0, x1, y1, RED[2])
    t.outline(x0, y0, x1, y1, RED[3], RED[0])
    t.hline(x0 + 1, x1 - 1, y0 + 1, "#e8e2d4")
    t.set(x0 + 1, y0 + 1, "#fbf6ea")


def ledger_open(t, x0, y0, x1, y1):
    """An open ledger: two cream pages with a shaded gutter, the cover showing at both ends, a few lines of entries."""
    t.rect(x0, y0, x1, y1, PAPER[3])
    t.vline(x0, y0, y1, LEATHER[2])
    t.vline(x1 - 1, y0, y1, LEATHER[1])
    t.vline((x0 + x1) // 2, y0, y1, PAPER[1])
    for x, y in ((x0 + 1, y0 + 1), (x0 + 2, y0 + 2), (x0 + 4, y0 + 1), (x0 + 4, y0 + 3)):
        t.set(x, y, PAPER[0])


def ledger_shut(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, LEATHER[2])
    t.outline(x0, y0, x1, y1, LEATHER[2], LEATHER[0])
    t.set(x0, y0, BRASS[4])
    t.set(x1 - 1, y0, BRASS[4])
    t.hline(x0 + 1, x1 - 1, (y0 + y1) // 2, LEATHER[1])


GEAR = Sheet("labor_dispatch_gear")
GEAR.add("counter_front", 14, 9, counter_front)
GEAR.add("counter_back", 14, 9, framed(27))
GEAR.add("counter_side", 9, 9, framed(29))
GEAR.add("counter_top", 14, 9, counter_top)
for _state, _hooks in TAGS.items():
    GEAR.add(f"board_front_{_state}", 14, 7, board_front(HOOKS))
GEAR.add("board_back", 14, 7, framed(31, band=2))
GEAR.add("board_edge", 2, 7, bevel(STEEL, 4))
GEAR.add("board_top", 14, 2, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, STEEL[5]), t.hline(x0, x1, y0, STEEL[7])))
GEAR.add("tag", 2, 3, tag)
GEAR.add("tag_edge", 1, 3, fill(BRASS[2]))
GEAR.add("tag_top", 2, 1, fill(BRASS[3]))
GEAR.add("plate", 6, 3, closed_plate)
GEAR.add("plate_edge", 1, 3, fill(RED[1]))
GEAR.add("plate_top", 6, 1, fill(RED[1]))
GEAR.add("ledger_open", 6, 4, ledger_open)
GEAR.add("ledger_shut", 6, 4, ledger_shut)
GEAR.add("ledger_ns", 6, 1, fill(LEATHER[1]))
GEAR.add("ledger_ew", 4, 1, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, PAPER[1]), t.set(x0, y0, LEATHER[1])))
GEAR.add("bell_side", 2, 1, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, BRASS[4]), t.set(x1 - 1, y0, BRASS[2])))
GEAR.add("bell_top", 2, 2, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, BRASS[5]), t.set(x1 - 1, y1 - 1, BRASS[3])))
GEAR.add("plunger", 1, 1, fill(STEEL[7]))


def model(status):
    T = "#gear"
    s = GEAR
    elements = [
        # The counter, and the tag board standing on its back edge.
        prop([1, 0, 3], [15, 9, 12], s, T, north="counter_front", south="counter_back", ew="counter_side",
             up="counter_top"),
        prop([1, 9, 10], [15, 16, 12], s, T, north=f"board_front_{status}", south="board_back", ew="board_edge",
             up="board_top"),
        # The ledger: open while the agency works, shut when it has stopped; the desk bell beside it.
        prop([7, 9, 4], [13, 10, 8], s, T, up="ledger_shut" if status == "stopped" else "ledger_open",
             ns="ledger_ns", ew="ledger_ew"),
        prop([3, 9, 5], [5, 10, 7], s, T, ns="bell_side", ew="bell_side", up="bell_top"),
        prop([3, 10, 5], [4, 11, 6], s, T, ns="plunger", ew="plunger", up="plunger"),
    ]
    # Worker tags hang a pixel proud of the board; their backs lie against it and are left out.
    for hx in TAGS[status]:
        elements.append(prop([hx, 11, 9], [hx + 2, 14, 10], s, T, north="tag", ew="tag_edge", up="tag_top",
                             down="tag_top"))
    if status == "stopped":
        elements.append(prop([5, 11, 9], [11, 14, 10], s, T, north="plate", ew="plate_edge", up="plate_top",
                             down="plate_top"))
    elements += beacon(13, 16, 10, status)
    textures = {"particle": ref("frostedheart", DIR, "labor_dispatch_gear"),
                "gear": ref("frostedheart", DIR, "labor_dispatch_gear"), "lamp": LAMP_REF}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": textures,
            "elements": elements}


def models():
    return {core_model(NAME, st, False, HEATED): model(st) for st in STATUS}


def blockstate():
    return core_blockstate(NAME, HEATED)


TEXTURES = {"labor_dispatch_gear": GEAR.draw, "signal_lamp": LAMPS.draw}
