"""Experiment table: an oak lab desk with a slate top, a drawer pedestal, an open shelf side, and apparatus on top.

The model faces north: the drawers and the nameplate are on the north side. The blockstate turns it to face the player.
"""
import random

from pix import WOOD, IRON, SLATE, BRASS, GLASS, GREEN, BLUE, RED, PAPER, LEATHER, INK, CHALK, Tex, planks, grain, \
    rivet, plate, speckle

NS = "frostedresearch:block/"
# Front-left, front-right, back and straight-on views (the model faces north).
VIEWS = [(1, -0.75, 1), (-1, -0.75, 1), (-1, -0.75, -1), (0.15, -0.45, 1)]
SCALE = 12


def brass_cap(t, x0, y0, w=3, h=3):
    plate(t, x0, y0, x0 + w, y0 + h, palette=BRASS, mid=3)
    t.set(x0 + 1, y0 + 1, BRASS[6])


def top():
    t = Tex()
    grain(t, 0, 0, 32, 3, 41, vertical=False, base=4)
    grain(t, 0, 29, 32, 32, 42, vertical=False, base=4)
    grain(t, 0, 0, 3, 32, 43, vertical=True, base=4)
    grain(t, 29, 0, 32, 32, 44, vertical=True, base=4)
    for i in range(3):
        t.set(i, i, WOOD[2]);
        t.set(31 - i, i, WOOD[2]);
        t.set(i, 31 - i, WOOD[2]);
        t.set(31 - i, 31 - i, WOOD[2])
    # The slate work surface, set into the rim.
    t.rect(3, 3, 29, 29, SLATE[3])
    speckle(t, 3, 3, 29, 29, [SLATE[2], SLATE[4]], 0.28, 45)
    speckle(t, 3, 3, 29, 29, [SLATE[1], SLATE[5]], 0.05, 46)
    for i in range(3, 29):
        t.set(i, 3, SLATE[1]);
        t.set(3, i, SLATE[1]);
        t.set(i, 28, SLATE[5]);
        t.set(28, i, SLATE[5])
    # Chalk: a formula, a little curve and a ring left by a hot flask.
    for x, y in [(6, 6), (7, 6), (8, 6), (10, 6), (11, 6), (13, 6), (14, 6), (15, 6), (6, 8), (7, 8), (9, 8), (10, 8),
                 (11, 8)]:
        t.set(x, y, CHALK[1])
    for x, y in [(18, 23), (19, 22), (20, 22), (21, 22), (22, 23), (23, 24), (24, 24), (25, 23)]:
        t.set(x, y, CHALK[0])
    for x, y in [(22, 8), (23, 7), (24, 7), (25, 8), (25, 9), (24, 10), (23, 10), (22, 9)]:
        t.set(x, y, SLATE[0])
    for cx, cy in [(0, 0), (29, 0), (0, 29), (29, 29)]:
        brass_cap(t, cx, cy)
    return t


def edge_row(t, seed, plaque=False):
    """The top board's edge, rows 0–5, with brass caps at the corners and, at the front, a nameplate."""
    grain(t, 0, 0, 32, 6, seed, vertical=False, base=4)
    for x in range(32):
        t.set(x, 0, WOOD[6]);
        t.set(x, 5, WOOD[1])
    for x0 in (0, 29):
        brass_cap(t, x0, 0, 3, 6)
    if plaque:
        plate(t, 11, 1, 21, 5, palette=BRASS, mid=3)
        for x in range(13, 19):
            if x != 16:
                t.set(x, 3, BRASS[1])
        t.set(12, 2, BRASS[6]);
        t.set(19, 2, BRASS[6])


def front():
    """Elevation of the front: the edge, the drawer pedestal (u 1–7.5) and the pencil drawer in the rail (u 7.5–13)."""
    t = Tex()
    edge_row(t, 51, plaque=True)
    # Pedestal carcass, cols 2–14, rows 6–31.
    grain(t, 2, 6, 15, 32, 52, vertical=True, base=3)
    for y in range(6, 32):
        t.set(2, y, WOOD[5]);
        t.set(14, y, WOOD[1])
    for x in range(2, 15):
        t.set(x, 6, WOOD[1])
    # Three drawers, each a raised front with a brass pull.
    for y0 in (8, 16, 24):
        grain(t, 4, y0, 13, y0 + 6, 53 + y0, vertical=False, base=4)
        t.outline(4, y0, 13, y0 + 6, WOOD[6], WOOD[1])
        for x in range(4, 13):
            t.set(x, y0 + 6, WOOD[0])  # the gap under each drawer
        plate(t, 7, y0 + 2, 10, y0 + 4, palette=BRASS, mid=3)
        t.set(7, y0 + 2, BRASS[6])
    for x in range(2, 15):
        t.set(x, 31, WOOD[0]);
        t.set(x, 30, WOOD[2])  # plinth
    # Iron brackets at the carcass' top corners.
    for x0, step in ((3, 1), (13, -1)):
        for i in range(3):
            t.set(x0 + step * i, 7, IRON[5]);
            t.set(x0, 7 + i, IRON[5])
        t.set(x0, 7, IRON[7])
    # The rail under the top on the open side, with a pencil drawer, cols 15–25, rows 6–8.
    grain(t, 15, 6, 26, 9, 57, vertical=False, base=4)
    t.outline(16, 6, 25, 9, WOOD[6], WOOD[1])
    plate(t, 19, 7, 22, 8, palette=BRASS, mid=4)
    return t


def side():
    """Elevation of a side: the edge and the pedestal's panelled side (u 1–15, rows 6–31)."""
    t = Tex()
    edge_row(t, 61)
    grain(t, 2, 6, 30, 32, 62, vertical=True, base=3)
    # Stiles and rails around a raised panel.
    t.rect(2, 6, 30, 9, WOOD[4]);
    t.rect(2, 27, 30, 30, WOOD[4])
    t.rect(2, 6, 5, 30, WOOD[4]);
    t.rect(27, 6, 30, 30, WOOD[4])
    grain(t, 6, 10, 26, 26, 63, vertical=True, base=4)
    t.outline(5, 9, 27, 27, WOOD[1], WOOD[6])  # the recess
    t.outline(6, 10, 26, 26, WOOD[6], WOOD[2])  # the panel's raised field
    for x in range(2, 30):
        t.set(x, 6, WOOD[1]);
        t.set(x, 31, WOOD[0]);
        t.set(x, 30, WOOD[2])
    for y in range(6, 32):
        t.set(2, y, WOOD[5]);
        t.set(29, y, WOOD[1])
    for x0, step in ((3, 1), (28, -1)):
        for i in range(4):
            t.set(x0 + step * i, 7, IRON[5]);
            t.set(x0, 7 + i, IRON[5])
        rivet(t, x0 + step, 8) if step == 1 else rivet(t, x0 - 2, 8)
    return t


def leg():
    t = Tex()
    for x0 in range(0, 32, 4):
        grain(t, x0, 0, x0 + 4, 32, 70 + x0, vertical=True, base=4)
    for x in range(32):
        t.set(x, 25, IRON[1])
    plate(t, 0, 26, 32, 32, mid=3)
    for x in range(1, 32, 4):
        t.set(x, 27, IRON[6])
    return t


def panel():
    t = Tex()
    planks(t, 0, 0, 32, 32, 81, board=6, vertical=True, base=3)
    return t


def under():
    t = Tex()
    planks(t, 0, 0, 32, 32, 91, board=8, base=3)
    for x0, y0 in [(2, 2), (2, 26)]:
        plate(t, x0, y0, x0 + 4, y0 + 4, mid=3)
    return t


# Where each piece of apparatus sits on the gear sheet, in model units (2 px each).
GEAR = {
    "pages": [0, 0, 5, 4.5], "cover_ns": [0, 4.5, 5, 5], "cover_ew": [5, 4.5, 9.5, 5],
    "iron_top": [6, 0, 10, 3.5], "iron_rod": [15, 0, 16, 8.5], "iron_side": [6, 3.5, 10, 4],
    "rod_top": [15, 8.5, 16, 9.5], "clamp": [10, 0, 12.5, 1],
    "burner_side": [10, 1.5, 12, 3], "burner_top": [12, 1.5, 14, 3.5],
    "bulb_side": [0, 6, 3, 9], "bulb_top": [3, 6, 6, 9], "neck_side": [6, 6, 7, 8.5], "neck_top": [7, 6, 8, 7],
    "rack_ns": [0, 10, 5, 11.5], "rack_ew": [5, 10, 7, 11.5], "rack_top": [0, 11.5, 5, 13.5],
    "tube_blue": [8, 6, 9, 9], "tube_red": [9, 6, 10, 9], "tube_green": [10, 6, 11, 9], "tube_top": [11, 6, 12, 7],
    "spine_red": [12, 6, 13, 10.5], "spine_blue": [13, 6, 14, 10.5], "spine_brown": [14, 6, 15, 10.5],
    "cover_red": [8, 10, 10, 12.5], "cover_blue": [10, 10, 12, 12.5], "cover_brown": [12, 10, 14, 12.5],
    "book_top": [14, 10.5, 15, 12.5],
}


def gear():
    t = Tex()
    px = lambda key: [int(v * 2) for v in GEAR[key]]
    # Open notebook: two cream pages, ink lines, a leather border and the gutter.
    x0, y0, x1, y1 = px("pages")
    t.rect(x0, y0, x1, y1, PAPER[3])
    t.outline(x0, y0, x1, y1, LEATHER[2], LEATHER[1])
    for x in range(x0 + 1, x1 - 1):
        t.set(x, y0 + 1, PAPER[4])
    for y in range(y0 + 1, y1 - 1):
        t.set(x0 + 5, y, PAPER[1])
    for y in (y0 + 3, y0 + 5, y0 + 7):
        for x in range(x0 + 2, x0 + 5):
            t.set(x, y, INK)
        for x in range(x0 + 6, x1 - 2):
            if (x + y) % 3:
                t.set(x, y, PAPER[0])
    for key in ("cover_ns", "cover_ew"):
        x0, y0, x1, y1 = px(key)
        t.rect(x0, y0, x1, y1, LEATHER[2])
    # Iron for the retort stand.
    x0, y0, x1, y1 = px("iron_top");
    plate(t, x0, y0, x1, y1, mid=3)
    t.set(x0 + 3, y0 + 3, IRON[1])
    x0, y0, x1, y1 = px("iron_side");
    t.rect(x0, y0, x1, y1, IRON[2])
    x0, y0, x1, y1 = px("iron_rod");
    t.rect(x0, y0, x1, y1, IRON[4])
    for y in range(y0, y1):
        t.set(x0, y, IRON[6]);
        t.set(x1 - 1, y, IRON[2])
    x0, y0, x1, y1 = px("clamp");
    t.rect(x0, y0, x1, y1, IRON[3]);
    t.set(x1 - 1, y0, IRON[6])
    x0, y0, x1, y1 = px("rod_top");
    t.rect(x0, y0, x1, y1, IRON[5])
    # Brass spirit burner with a dark wick.
    x0, y0, x1, y1 = px("burner_side");
    plate(t, x0, y0, x1, y1, palette=BRASS, mid=3)
    x0, y0, x1, y1 = px("burner_top");
    plate(t, x0, y0, x1, y1, palette=BRASS, mid=4)
    t.set(x0 + 1, y0 + 1, WOOD[0]);
    t.set(x0 + 2, y0 + 1, WOOD[0]);
    t.set(x0 + 1, y0 + 2, WOOD[0]);
    t.set(x0 + 2, y0 + 2, WOOD[0])
    # Round-bottomed flask: a rounded silhouette, green liquid in its lower half, a glint.
    x0, y0, x1, y1 = px("bulb_side")
    for y in range(y0, y1):
        for x in range(x0, x1):
            dx, dy = x - (x0 + 2.5), y - (y0 + 2.5)
            if dx * dx + dy * dy <= 9.6:
                t.set(x, y, GREEN[2] if y >= y0 + 3 else GLASS[2])
    t.set(x0 + 1, y0 + 1, GLASS[5]);
    t.set(x0 + 1, y0 + 2, GLASS[4])
    for x in range(x0 + 1, x1 - 1):
        t.set(x, y0 + 3, GREEN[4])
    t.set(x0 + 4, y0 + 4, GREEN[1])
    x0, y0, x1, y1 = px("bulb_top")
    for y in range(y0, y1):
        for x in range(x0, x1):
            dx, dy = x - (x0 + 2.5), y - (y0 + 2.5)
            if dx * dx + dy * dy <= 9.6:
                t.set(x, y, GLASS[3])
    t.set(x0 + 2, y0 + 2, GREEN[2]);
    t.set(x0 + 3, y0 + 2, GREEN[2]);
    t.set(x0 + 2, y0 + 3, GREEN[2]);
    t.set(x0 + 3, y0 + 3, GREEN[2])
    t.set(x0 + 1, y0 + 1, GLASS[5])
    x0, y0, x1, y1 = px("neck_side")
    for y in range(y0, y1):
        t.set(x0, y, GLASS[4]);
        t.set(x0 + 1, y, GLASS[2])
    t.set(x0, y0, GLASS[5]);
    t.set(x0 + 1, y0, GLASS[3])
    x0, y0, x1, y1 = px("neck_top");
    t.rect(x0, y0, x1, y1, GLASS[1])
    # Test-tube rack and tubes of three liquids.
    x0, y0, x1, y1 = px("rack_ns");
    grain(t, x0, y0, x1, y1, 101, vertical=False, base=4)
    for x in (x0 + 2, x0 + 5, x0 + 8):
        t.set(x, y0 + 1, WOOD[1])
    x0, y0, x1, y1 = px("rack_ew");
    grain(t, x0, y0, x1, y1, 102, vertical=False, base=3)
    x0, y0, x1, y1 = px("rack_top");
    grain(t, x0, y0, x1, y1, 103, vertical=False, base=5)
    for hx in (x0 + 1, x0 + 4, x0 + 7):
        t.rect(hx, y0 + 1, hx + 2, y0 + 3, WOOD[0])
    for key, liquid in (("tube_blue", BLUE), ("tube_red", RED), ("tube_green", GREEN)):
        x0, y0, x1, y1 = px(key)
        for y in range(y0, y1):
            filled = y >= y0 + 3
            t.set(x0, y, liquid[3] if filled else GLASS[4])
            t.set(x0 + 1, y, liquid[1] if filled else GLASS[2])
        t.set(x0, y0, GLASS[5])
    x0, y0, x1, y1 = px("tube_top");
    t.rect(x0, y0, x1, y1, GLASS[3]);
    t.set(x0, y0, GLASS[5])
    # Books on the shelf: spines with gilt bands, plain covers, page edges.
    for key, cover, palette in (
    ("spine_red", "cover_red", RED), ("spine_blue", "cover_blue", BLUE), ("spine_brown", "cover_brown", LEATHER)):
        x0, y0, x1, y1 = px(key)
        for y in range(y0, y1):
            t.set(x0, y, palette[2]);
            t.set(x0 + 1, y, palette[1])
        for y in (y0 + 1, y1 - 2):
            t.set(x0, y, BRASS[4]);
            t.set(x0 + 1, y, BRASS[3])
        x0, y0, x1, y1 = px(cover)
        t.rect(x0, y0, x1, y1, palette[1])
        t.outline(x0, y0, x1, y1, palette[2], palette[0])
    x0, y0, x1, y1 = px("book_top");
    t.rect(x0, y0, x1, y1, PAPER[3])
    return t


def model():
    def uv(key):
        return list(GEAR[key])

    def box(a, b, faces, **extra):
        return {"from": a, "to": b, "faces": faces, **extra}

    def all_sides(texture, cull=()):
        return {name: ({"texture": texture, "cullface": name} if name in cull else {"texture": texture})
                for name in ("north", "south", "west", "east")}

    def gear_box(a, b, side_ns, side_ew, top_key, bottom=False, **extra):
        faces = {"north": {"texture": "#gear", "uv": uv(side_ns)}, "south": {"texture": "#gear", "uv": uv(side_ns)},
                 "west": {"texture": "#gear", "uv": uv(side_ew)}, "east": {"texture": "#gear", "uv": uv(side_ew)},
                 "up": {"texture": "#gear", "uv": uv(top_key)}}
        if bottom:
            faces["down"] = {"texture": "#gear", "uv": uv(top_key)}
        return box(a, b, faces, **extra)

    elements = [
        # The top board: slate surface, nameplate on the front edge.
        box([0, 13, 0], [16, 16, 16], {"up": {"texture": "#top", "cullface": "up"}, "down": {"texture": "#under"},
                                       "north": {"texture": "#front", "cullface": "north"},
                                       "south": {"texture": "#side", "cullface": "south"},
                                       "west": {"texture": "#side", "cullface": "west"},
                                       "east": {"texture": "#side", "cullface": "east"}}),
        # Drawer pedestal.
        box([8.5, 0, 1], [15, 13, 15],
            {"north": {"texture": "#front"}, "south": {"texture": "#panel"}, "west": {"texture": "#side"},
             "east": {"texture": "#side"}, "down": {"texture": "#under", "cullface": "down"}}),
        # Legs of the open side.
        box([1, 0, 1], [3, 13, 3], {**all_sides("#leg"), "down": {"texture": "#under", "cullface": "down"}}),
        box([1, 0, 13], [3, 13, 15], {**all_sides("#leg"), "down": {"texture": "#under", "cullface": "down"}}),
        # Back panel and the rail with its pencil drawer.
        box([3, 4, 14], [8.5, 13, 15],
            {"north": {"texture": "#panel"}, "south": {"texture": "#panel"}, "down": {"texture": "#panel"}}),
        box([3, 11.5, 1], [8.5, 13, 2],
            {"north": {"texture": "#front"}, "south": {"texture": "#panel"}, "down": {"texture": "#panel"}}),
        # Shelf.
        box([3, 3, 1.5], [8.5, 4, 14],
            {"up": {"texture": "#under"}, "down": {"texture": "#under"}, "north": {"texture": "#panel"}}),
        # Books on the shelf, spines out.
        gear_box([3.5, 4, 2], [4.5, 8.5, 6], "spine_red", "cover_red", "book_top"),
        gear_box([4.5, 4, 2], [5.5, 7.5, 5.5], "spine_blue", "cover_blue", "book_top"),
        gear_box([5.5, 4, 2.5], [6.5, 8, 6], "spine_brown", "cover_brown", "book_top"),
        # An open notebook, turned a little.
        box([2, 16, 2], [7, 16.5, 6.5],
            {"up": {"texture": "#gear", "uv": uv("pages")}, "north": {"texture": "#gear", "uv": uv("cover_ns")},
             "south": {"texture": "#gear", "uv": uv("cover_ns")}, "west": {"texture": "#gear", "uv": uv("cover_ew")},
             "east": {"texture": "#gear", "uv": uv("cover_ew")}},
            rotation={"origin": [4.5, 16, 4.25], "axis": "y", "angle": 22.5}),
        # Retort stand: base, rod and clamp.
        gear_box([1.5, 16, 9.5], [5.5, 16.5, 13], "iron_side", "iron_side", "iron_top"),
        gear_box([3, 16.5, 10.5], [4, 25, 11.5], "iron_rod", "iron_rod", "rod_top"),
        gear_box([4, 21.5, 10.5], [6.5, 22.5, 11.5], "clamp", "clamp", "clamp", bottom=True),
        # Spirit burner under the flask.
        gear_box([5.5, 16, 10], [7.5, 17.5, 12], "burner_side", "burner_side", "burner_top"),
        # Round-bottomed flask with a green liquid.
        gear_box([5, 17.5, 9.5], [8, 20.5, 12.5], "bulb_side", "bulb_side", "bulb_top", bottom=True),
        gear_box([6, 20.5, 10.5], [7, 23, 11.5], "neck_side", "neck_side", "neck_top"),
        # Test-tube rack and three tubes.
        gear_box([9.5, 16, 11], [14.5, 17.5, 13], "rack_ns", "rack_ew", "rack_top"),
        gear_box([10, 16.5, 11.5], [11, 19.5, 12.5], "tube_blue", "tube_blue", "tube_top"),
        gear_box([11.5, 16.5, 11.5], [12.5, 19, 12.5], "tube_red", "tube_red", "tube_top"),
        gear_box([13, 16.5, 11.5], [14, 19.5, 12.5], "tube_green", "tube_green", "tube_top"),
    ]
    return {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": NS + "experiment_table_side", "top": NS + "experiment_table_top",
                     "front": NS + "experiment_table_front",
                     "side": NS + "experiment_table_side", "leg": NS + "experiment_table_leg",
                     "panel": NS + "experiment_table_panel",
                     "under": NS + "experiment_table_under", "gear": NS + "experiment_table_gear"},
        "elements": elements,
    }


TEXTURES = {"experiment_table_top": top, "experiment_table_front": front, "experiment_table_side": side,
            "experiment_table_leg": leg,
            "experiment_table_panel": panel, "experiment_table_under": under, "experiment_table_gear": gear}
