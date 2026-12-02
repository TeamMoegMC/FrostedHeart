"""Experiment table: an oak lab desk with a slate top, a drawer pedestal, an open side with a book shelf, and glassware
on top — a retort stand holding a round flask, a rack of three test tubes and an open notebook.

The model faces north: the drawers and the nameplate are on the north side. Side faces are elevations sampled with
default uvs; the apparatus samples the gear sheet.
"""
from kit import Tex, Sheet, box, face, prop, variants
from style import (OAK, STEEL, BRASS, SLATE, LAB_GLASS, LIQUID, CHALK, PAPER, boards, steel, region, fill, bevel,
                   ref)

NAME = "experiment_table"
NAMESPACE = "frostedresearch"
DIR = "experiment"
LEATHER = ["#3b1610", "#5a241a", "#7a3324"]
BOOKS = {"red": ["#5e1d1a", "#9a3328"], "blue": ["#1e3a6b", "#3c64a8"], "brown": ["#4a2c16", "#7a4c2a"]}


def r(name):
    return ref(NAMESPACE, DIR, name)


def top():
    t = Tex()
    boards(t, 0, 0, 16, 16, seed=41, band=4, nails=False, base=4)
    t.rect(1, 1, 15, 15, SLATE[2])
    for x, y in ((3, 2), (9, 5), (12, 11), (5, 12), (2, 8), (11, 2), (7, 9)):
        t.set(x, y, SLATE[3])
    t.hline(1, 15, 1, SLATE[0])
    t.vline(1, 1, 15, SLATE[0])
    # Chalk: a formula and a scorched ring left by a hot flask.
    for x in (3, 4, 6, 7):
        t.set(x, 3, CHALK)
    for x in (3, 5, 6):
        t.set(x, 5, CHALK)
    for x, y in ((10, 12), (11, 12), (12, 13), (9, 13)):
        t.set(x, y, SLATE[0])
    for x, y in ((0, 0), (14, 0), (0, 14), (14, 14)):
        steel(t, x, y, x + 2, y + 2, mid=5, bevel=False)
        t.set(x + (x == 0), y + (y == 0), STEEL[7])
    return t


def edge(t, plaque=False):
    """The top board's edge, rows 0–2, with steel caps at the corners and, at the front, a brass nameplate."""
    boards(t, 0, 0, 16, 3, seed=43, band=3, nails=False, base=4)
    t.hline(0, 16, 0, OAK[6])
    t.hline(0, 16, 2, OAK[1])
    for x0 in (0, 14):
        steel(t, x0, 0, x0 + 2, 3, mid=5)
    if plaque:
        t.hline(6, 10, 1, BRASS[4])
        t.set(6, 1, BRASS[5])


def front():
    """Elevation of the front: the edge, the drawer pedestal (u 1–7) and the pencil drawer in the rail (u 7–13)."""
    t = Tex()
    edge(t, plaque=True)
    t.rect(1, 3, 7, 16, OAK[2])
    t.vline(1, 3, 16, OAK[4])
    for y0 in (4, 8, 12):
        t.rect(2, y0, 6, y0 + 3, OAK[4])
        t.hline(2, 6, y0, OAK[6])
        t.hline(2, 6, y0 + 2, OAK[3])
        t.hline(3, 5, y0 + 1, BRASS[4])
        t.hline(1, 7, y0 + 3, OAK[0])
    t.hline(1, 7, 15, STEEL[3])
    t.rect(7, 3, 13, 5, OAK[4])
    t.outline(7, 3, 13, 5, OAK[6], OAK[2])
    t.set(10, 4, BRASS[4])
    return t


def side():
    """Elevation of a side: the edge and the pedestal's framed side panel (u 1–15)."""
    t = Tex()
    edge(t)
    boards(t, 1, 3, 15, 16, seed=45, band=3, nails=False, vertical=True, base=3)
    t.outline(2, 4, 14, 15, OAK[1], OAK[5])
    t.outline(3, 5, 13, 14, OAK[5], OAK[2])
    t.hline(1, 15, 15, STEEL[3])
    return t


def leg():
    t = Tex()
    boards(t, 0, 0, 16, 16, seed=46, band=2, nails=False, vertical=True, base=4)
    steel(t, 0, 13, 16, 16, mid=4)
    return t


def panel():
    t = Tex()
    boards(t, 0, 0, 16, 16, seed=47, band=3, nails=False, vertical=True, base=3)
    return t


def under():
    t = Tex()
    boards(t, 0, 0, 16, 16, seed=48, band=4, nails=False, base=3)
    return t


gear = Sheet("table_gear")


def draw_pages(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, PAPER[3])
    t.outline(x0, y0, x1, y1, LEATHER[2], LEATHER[1])
    t.vline((x0 + x1) // 2, y0 + 1, y1 - 1, PAPER[1])
    t.set(x0 + 1, y0 + 1, PAPER[0])


gear.add("pages", 4, 3, draw_pages)
gear.add("cover_ns", 4, 1, fill(LEATHER[2]))
gear.add("cover_ew", 3, 1, fill(LEATHER[1]))


def draw_bulb(lit_top):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, LAB_GLASS[1])
        if not lit_top:
            t.rect(x0, y0 + 1, x1, y1, LIQUID["green"][1])
            t.hline(x0, x1, y1 - 1, LIQUID["green"][0])
        else:
            t.set(x0 + 1, y0 + 1, LIQUID["green"][1])
        t.set(x0, y0, LAB_GLASS[3])
    return draw


gear.add("bulb_side", 3, 3, draw_bulb(False))
gear.add("bulb_top", 3, 3, draw_bulb(True))
gear.add("neck", 1, 2, fill(LAB_GLASS[2]))
gear.add("neck_top", 1, 1, fill(LAB_GLASS[0]))
gear.add("stand_base_top", 3, 3, bevel(STEEL, 4))
gear.add("stand_base_side", 3, 1, fill(STEEL[3]))
gear.add("rod", 1, 6, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, STEEL[6]), t.set(x0, y0, STEEL[8])))
gear.add("rod_top", 1, 1, fill(STEEL[7]))
gear.add("clamp_side", 2, 1, fill(STEEL[5]))
gear.add("clamp_end", 1, 1, fill(STEEL[4]))
gear.add("rack_ns", 4, 1, fill(OAK[5]))
gear.add("rack_ew", 2, 1, fill(OAK[3]))
gear.add("rack_top", 4, 2, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, OAK[5]),
                                                      [t.set(x, y0 + 1, OAK[0]) for x in range(x0, x1, 2)]))
for _c in LIQUID:
    gear.add(f"tube_{_c}", 1, 3, lambda t, x0, y0, x1, y1, c=_c: (t.rect(x0, y0, x1, y1, LIQUID[c][1]),
                                                                  t.set(x0, y0, LAB_GLASS[3])))
gear.add("tube_top", 1, 1, fill(LAB_GLASS[2]))
for _c, (_dark, _light) in BOOKS.items():
    gear.add(f"spine_{_c}", 1, 4, lambda t, x0, y0, x1, y1, d=_dark, l=_light: (
        t.rect(x0, y0, x1, y1, l), t.set(x0, y0 + 1, BRASS[4]), t.set(x0, y1 - 1, d)))
    gear.add(f"cover_{_c}", 3, 4, region(lambda t, x0, y0, x1, y1, d=_dark, l=_light: (
        t.rect(x0, y0, x1, y1, d), t.outline(x0, y0, x1, y1, l, d))))
gear.add("book_top", 1, 3, fill(PAPER[3]))


def models():
    T = "#gear"
    elements = [
        box([0, 13, 0], [16, 16, 16], {"up": face("#top", cull="up"), "down": face("#under"),
                                       "north": face("#front", cull="north"), "south": face("#side", cull="south"),
                                       "west": face("#side", cull="west"), "east": face("#side", cull="east")}),
        # Drawer pedestal.
        box([9, 0, 1], [15, 13, 15], {"north": face("#front"), "south": face("#panel"), "west": face("#side"),
                                      "east": face("#side"), "down": face("#under", cull="down")}),
        # Legs of the open side.
        box([1, 0, 1], [3, 13, 3], {**{n: face("#leg") for n in ("north", "south", "west", "east")},
                                    "down": face("#under", cull="down")}),
        box([1, 0, 13], [3, 13, 15], {**{n: face("#leg") for n in ("north", "south", "west", "east")},
                                      "down": face("#under", cull="down")}),
        # Back panel, the rail with its pencil drawer, the shelf.
        box([3, 4, 14], [9, 13, 15], {"north": face("#panel"), "south": face("#panel"), "down": face("#panel")}),
        box([3, 11, 1], [9, 13, 2], {"north": face("#front"), "south": face("#panel"), "down": face("#panel")}),
        box([3, 3, 2], [9, 4, 14], {"up": face("#under"), "down": face("#under"), "north": face("#panel")}),
        # Books on the shelf, spines out.
        prop([4, 4, 2], [5, 8, 5], gear, T, ns="spine_red", ew="cover_red", up="book_top"),
        prop([5, 4, 2], [6, 8, 5], gear, T, ns="spine_blue", ew="cover_blue", up="book_top"),
        prop([6, 4, 2], [7, 8, 5], gear, T, ns="spine_brown", ew="cover_brown", up="book_top"),
        # An open notebook, turned a little.
        prop([2, 16, 2], [6, 17, 5], gear, T, up="pages", ns="cover_ns", ew="cover_ew",
             rotation={"origin": [4, 16, 3.5], "axis": "y", "angle": 22.5}),
        # Retort stand: base, rod and clamp; the flask sits beside it on the slate.
        prop([2, 16, 10], [5, 17, 13], gear, T, up="stand_base_top", ns="stand_base_side", ew="stand_base_side"),
        prop([3, 17, 11], [4, 23, 12], gear, T, ns="rod", ew="rod", up="rod_top"),
        prop([4, 20, 11], [6, 21, 12], gear, T, ns="clamp_side", ew="clamp_end", up="clamp_side",
             down="clamp_side"),
        prop([5, 16, 10], [8, 19, 13], gear, T, ns="bulb_side", ew="bulb_side", up="bulb_top"),
        prop([6, 19, 11], [7, 21, 12], gear, T, ns="neck", ew="neck", up="neck_top"),
        # Test-tube rack and three tubes.
        prop([10, 16, 11], [14, 17, 13], gear, T, ns="rack_ns", ew="rack_ew", up="rack_top"),
        prop([10, 17, 11], [11, 20, 12], gear, T, ns="tube_blue", ew="tube_blue", up="tube_top"),
        prop([12, 17, 11], [13, 20, 12], gear, T, ns="tube_red", ew="tube_red", up="tube_top"),
    ]
    textures = {"particle": r("table_side"), "top": r("table_top"), "front": r("table_front"),
                "side": r("table_side"), "leg": r("table_leg"), "panel": r("table_panel"),
                "under": r("table_under"), "gear": r("table_gear")}
    return {NAME: {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": textures,
                   "elements": elements}}


def blockstate():
    return variants(lambda c: f"{NAMESPACE}:block/{NAME}", "horizontal")


TEXTURES = {"table_top": top, "table_front": front, "table_side": side, "table_leg": leg, "table_panel": panel,
            "table_under": under, "table_gear": gear.draw}
