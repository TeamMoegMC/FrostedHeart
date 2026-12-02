"""Research institute: a card-catalogue cabinet — an oak case of sixteen small drawers, each with a brass label holder
and a ring pull, on a walnut plinth under a top board — with one drawer pulled out on its index cards, and on top a
brass microscope and a stack of bound reports.

The front's grid is 26 × 22 px: pairs of 5 px drawers either side of a 2 px centre stile, four rows of 4 px. The case
is centred in x and z, so the two sides sample the same columns of their elevation texture.
"""
import random

from kit import (WOOD, WALNUT, BRASS, BLACK, CREAM, PAPER, RED, BLUE, GREEN, LEATHER, GOLD_LEAF, GLASS, INK,
                 Tex, Sheet, box, face, prop, planks, grain, hline, vline, fill_region, bevel_region, strip_region, ref,
                 horizontal_blockstate)

NAME = "research_institute"
DIR = "town"
PREVIEWS = [(NAME, False)]

CASE_X, CASE_Z = (1.5, 14.5), (2.5, 13.5)
BOARD_X, BOARD_Z = (1, 15), (2, 14)  # the top board and the plinth share a footprint
PLINTH_TOP, CASE_TOP, BOARD_TOP = 1, 12, 13
# Columns of the drawers on the front texture (x0 of each 5 px drawer) and rows (y0 of each 4 px drawer).
COLS = (4, 10, 17, 23)
ROWS = (9, 14, 19, 24)
PULLED = (2, 1)  # (column, row) of the drawer that is pulled out


def px(v):
    return int(round(v * 2))


def drawer_front(t, x0, y0, seed):
    """A 5 × 4 px drawer: a lit top-left bevel, a brass label holder with a card in it, a ring pull below."""
    rnd = random.Random(seed)
    t.rect(x0, y0, x0 + 5, y0 + 4, WOOD[5])
    for x in range(x0 + 1, x0 + 4):
        if rnd.random() < 0.3:
            t.set(x, y0 + 2, WOOD[4])
    hline(t, x0, x0 + 5, y0, WOOD[6])
    vline(t, x0, y0, y0 + 4, WOOD[6])
    hline(t, x0, x0 + 5, y0 + 3, WOOD[3])
    vline(t, x0 + 4, y0, y0 + 4, WOOD[3])
    t.set(x0 + 1, y0 + 1, BRASS[3])
    t.set(x0 + 2, y0 + 1, CREAM[3] if rnd.random() < 0.75 else CREAM[2])
    t.set(x0 + 3, y0 + 1, BRASS[2])
    t.set(x0 + 2, y0 + 2, BRASS[4])


def front():
    t = Tex()
    # Top board edge (rows 6–7) and the walnut plinth (rows 30–31), the full footprint wide.
    grain(t, 2, 6, 30, 8, 11, vertical=False, palette=WOOD, base=5)
    hline(t, 2, 30, 6, WOOD[7])
    hline(t, 2, 30, 7, WOOD[3])
    t.rect(13, 6, 19, 8, BRASS[3])
    hline(t, 13, 19, 6, BRASS[5])
    for x in (14, 15, 17):
        t.set(x, 7, BRASS[1])
    t.rect(2, 30, 30, 32, WALNUT[3])
    hline(t, 2, 30, 30, WALNUT[5])
    hline(t, 2, 30, 31, WALNUT[1])
    # The case front: a frame and stiles of a darker oak with the drawers set into it.
    x0, x1 = px(16 - CASE_X[1]), px(16 - CASE_X[0])
    t.rect(x0, 8, x1, 30, WOOD[3])
    hline(t, x0, x1, 8, WOOD[1])  # shadow under the board
    vline(t, x0, 8, 30, WOOD[4])
    vline(t, x1 - 1, 8, 30, WOOD[2])
    vline(t, 15, 9, 28, WOOD[4])
    vline(t, 16, 9, 28, WOOD[2])
    hline(t, x0, x1, 28, WOOD[4])
    hline(t, x0, x1, 29, WOOD[2])
    for c, cx in enumerate(COLS):
        for r, cy in enumerate(ROWS):
            if (c, r) == PULLED:
                t.rect(cx, cy, cx + 5, cy + 4, WOOD[0])  # the empty slot
                hline(t, cx, cx + 5, cy + 3, WOOD[1])
            else:
                drawer_front(t, cx, cy, c * 7 + r)
    return t


def side():
    """The case's side, a frame round a raised panel; the board edge above and the plinth below."""
    t = Tex()
    grain(t, px(BOARD_Z[0]), 6, px(BOARD_Z[1]), 8, 21, vertical=False, palette=WOOD, base=5)
    hline(t, px(BOARD_Z[0]), px(BOARD_Z[1]), 6, WOOD[7])
    hline(t, px(BOARD_Z[0]), px(BOARD_Z[1]), 7, WOOD[3])
    t.rect(px(BOARD_Z[0]), 30, px(BOARD_Z[1]), 32, WALNUT[3])
    hline(t, px(BOARD_Z[0]), px(BOARD_Z[1]), 30, WALNUT[5])
    hline(t, px(BOARD_Z[0]), px(BOARD_Z[1]), 31, WALNUT[1])
    x0, x1 = px(CASE_Z[0]), px(CASE_Z[1])
    t.rect(x0, 8, x1, 30, WOOD[4])
    hline(t, x0, x1, 8, WOOD[1])
    vline(t, x0, 8, 30, WOOD[5])
    vline(t, x1 - 1, 8, 30, WOOD[2])
    grain(t, x0 + 3, 11, x1 - 3, 27, 22, vertical=True, palette=WOOD, base=4)
    t.outline(x0 + 2, 10, x1 - 2, 28, WOOD[2], WOOD[6])  # the recess
    t.outline(x0 + 3, 11, x1 - 3, 27, WOOD[6], WOOD[3])  # the panel's raised field
    return t


def back():
    t = Tex()
    grain(t, 2, 6, 30, 8, 31, vertical=False, palette=WOOD, base=5)
    hline(t, 2, 30, 6, WOOD[7])
    hline(t, 2, 30, 7, WOOD[3])
    t.rect(2, 30, 30, 32, WALNUT[3])
    hline(t, 2, 30, 30, WALNUT[5])
    hline(t, 2, 30, 31, WALNUT[1])
    x0, x1 = px(CASE_X[0]), px(CASE_X[1])
    planks(t, x0, 8, x1, 30, 32, board=6, vertical=True, palette=WOOD, base=3)
    hline(t, x0, x1, 8, WOOD[1])
    return t


def top():
    t = Tex()
    x0, x1, z0, z1 = px(BOARD_X[0]), px(BOARD_X[1]), px(BOARD_Z[0]), px(BOARD_Z[1])
    planks(t, x0, z0, x1, z1, 41, board=8, palette=WOOD, base=5)
    t.outline(x0, z0, x1, z1, WOOD[7], WOOD[3])
    # A moulded lip just inside the edge.
    t.outline(x0 + 1, z0 + 1, x1 - 1, z1 - 1, WOOD[6], WOOD[4])
    return t


def bottom():
    t = Tex()
    planks(t, 0, 0, 32, 32, 51, board=8, palette=WALNUT, base=3)
    return t


# --- The gear sheet: the pulled drawer and its cards, the microscope, the reports. ---------------------------------

gear = Sheet("research_institute_gear")


def draw_pulled_front(t, x0, y0, x1, y1):
    drawer_front(t, x0, y0, 99)


def draw_drawer_side(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, WOOD[4])
    hline(t, x0, x1, y0, WOOD[6])
    hline(t, x0, x1, y1 - 1, WOOD[2])


def draw_drawer_top(t, x0, y0, x1, y1):
    """The open drawer from above, 5 × 4 px: its rim and the index cards' top edges packed inside."""
    t.rect(x0, y0, x1, y1, WOOD[5])
    for y in range(y0 + 1, y1):
        for x in range(x0 + 1, x1 - 1):
            t.set(x, y, CREAM[4] if (y - y0) % 2 else CREAM[2])


def draw_cards_front(t, x0, y0, x1, y1):
    """The front card of the stack standing proud of the drawer, with an index tab and a ruled line."""
    t.rect(x0, y0, x1, y1, CREAM[4])
    t.set(x0 + 1, y0, BLUE[2])


def draw_cards_top(t, x0, y0, x1, y1):
    for y in range(y0, y1):
        for x in range(x0, x1):
            t.set(x, y, CREAM[5] if (y - y0) % 2 == 0 else CREAM[1])
    t.set(x0 + 1, y0, BLUE[2])
    t.set(x1 - 2, y0 + 2, RED[2])


gear.add("pulled_front", 2.5, 2, draw_pulled_front)
gear.add("pulled_side", 2, 2, draw_drawer_side)
gear.add("pulled_top", 2.5, 2, draw_drawer_top)
gear.add("pulled_bottom", 2.5, 2, fill_region(WOOD[2]))
gear.add("cards_front", 2, 0.5, draw_cards_front)
gear.add("cards_side", 1.5, 0.5, fill_region(CREAM[2]))
gear.add("cards_top", 2, 1.5, draw_cards_top)


# The microscope: a black japanned foot and stage, a brass pillar, limb and tube, black knobs and eyepiece.
def draw_foot_top(t, x0, y0, x1, y1):
    """The horseshoe foot from above: black with a brass edge, open towards the front."""
    t.rect(x0, y0, x1, y1, BLACK[2])
    t.outline(x0, y0, x1, y1, BLACK[3], BLACK[0])
    for x in range(x0 + 2, x1 - 2):
        for y in range(y0, y0 + 3):
            t.set(x, y, (0, 0, 0, 0))
    t.set(x0 + 1, y1 - 2, BRASS[4])
    t.set(x1 - 2, y1 - 2, BRASS[4])


def draw_foot_front(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, BLACK[1])
    for x in range(x0 + 2, x1 - 2):
        t.set(x, y0, (0, 0, 0, 0))


gear.add("foot_top", 4, 4.5, draw_foot_top)
gear.add("foot_front", 4, 0.5, draw_foot_front)
gear.add("foot_side", 4.5, 0.5, fill_region(BLACK[1]))
gear.add("pillar", 1, 2.5, strip_region(BRASS, 3, vertical=True))
gear.add("pillar_top", 1, 1, fill_region(BRASS[4]))


def draw_stage_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, BLACK[2])
    t.outline(x0, y0, x1, y1, BLACK[3], BLACK[0])
    t.set(x0 + 2, y0 + 2, GLASS[4])  # the slide's aperture
    t.set(x0 + 1, y0 + 2, CREAM[5])  # a slide clipped across it
    t.set(x0 + 3, y0 + 2, CREAM[5])
    t.set(x0 + 4, y0 + 2, CREAM[4])


gear.add("stage_top", 3, 2.5, draw_stage_top)
gear.add("stage_edge", 3, 0.5, fill_region(BLACK[1]))
gear.add("stage_end", 2.5, 0.5, fill_region(BLACK[1]))
gear.add("limb", 1, 3, strip_region(BRASS, 2, vertical=True))
gear.add("limb_side", 1.5, 3, bevel_region(BRASS, 2, 1, 1))
gear.add("limb_top", 1, 1.5, fill_region(BRASS[3]))


def draw_tube(t, x0, y0, x1, y1):
    """The body tube, 2 × 9 px: lacquered brass with a highlight down one side and a draw-tube line near the top."""
    t.rect(x0, y0, x1, y1, BRASS[3])
    vline(t, x0, y0, y1, BRASS[5])
    vline(t, x1 - 1, y0, y1, BRASS[2])
    hline(t, x0, x1, y0 + 2, BRASS[1])


gear.add("tube", 1, 4.5, draw_tube)
gear.add("tube_end", 1, 1, fill_region(BRASS[4]))
gear.add("eyepiece", 1.5, 0.5, fill_region(BLACK[2]))
gear.add("eyepiece_top", 1.5, 1.5, bevel_region(BLACK, 1, 2, 1))
gear.add("nose", 0.5, 0.5, fill_region(BRASS[5]))
gear.add("knob_end", 1, 1, bevel_region(BLACK, 2, 1, 1))
gear.add("knob_edge", 0.5, 1, fill_region(BLACK[1]))


# Two bound reports lying one on the other.
def draw_cover(palette, style):
    """A board seen from above: cloth with a gilt rule inset round it, or leather with two gilt title bars."""

    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, palette[1])
        t.outline(x0, y0, x1, y1, palette[2], palette[0])
        if style == "rule":
            t.outline(x0 + 1, y0 + 1, x1 - 1, y1 - 1, GOLD_LEAF[2], GOLD_LEAF[1])
            t.rect(x0 + 2, y0 + 2, x1 - 2, y1 - 2, palette[1])
        else:
            hline(t, x0 + 2, x1 - 2, y0 + 2, GOLD_LEAF[3])
            hline(t, x0 + 3, x1 - 3, y0 + 4, GOLD_LEAF[2])

    return draw


def draw_spine(palette):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, palette[1])
        hline(t, x0, x1, y0, palette[2])
        for x in (x0 + 2, x1 - 3):
            vline(t, x, y0, y1, GOLD_LEAF[3])

    return draw


def draw_pages(cover):
    """Page edges between the boards, seen end on."""

    def draw(t, x0, y0, x1, y1):
        hline(t, x0, x1, y0, cover[1])
        for y in range(y0 + 1, y1 - 1):
            hline(t, x0, x1, y, PAPER[3])
        hline(t, x0, x1, y1 - 1, cover[0])

    return draw


gear.add("report_a_cover", 5, 6, draw_cover(GREEN, "rule"))
gear.add("report_a_spine", 6, 1.5, draw_spine(GREEN))
gear.add("report_a_pages_long", 6, 1.5, draw_pages(GREEN))
gear.add("report_a_pages_end", 5, 1.5, draw_pages(GREEN))
gear.add("report_b_cover", 4, 5, draw_cover(LEATHER, "title"))
gear.add("report_b_spine", 5, 1, draw_spine(LEATHER))
gear.add("report_b_pages_long", 5, 1, lambda t, x0, y0, x1, y1: (hline(t, x0, x1, y0, PAPER[3]),
                                                                 hline(t, x0, x1, y1 - 1, LEATHER[0])))
gear.add("report_b_pages_end", 4, 1, lambda t, x0, y0, x1, y1: (hline(t, x0, x1, y0, PAPER[3]),
                                                                hline(t, x0, x1, y1 - 1, LEATHER[0])))


def model():
    T = "#gear"
    cx0, cx1 = CASE_X
    cz0, cz1 = CASE_Z
    bx0, bx1 = BOARD_X
    bz0, bz1 = BOARD_Z
    # The pulled drawer: its slot on the front texture, converted to model units.
    col, row = PULLED
    dx1 = 16 - COLS[col] / 2
    dx0 = dx1 - 2.5
    dy1 = 16 - ROWS[row] / 2
    dy0 = dy1 - 2
    tilt = {"origin": [11.5, 16, 8.5], "axis": "x", "angle": -22.5}
    elements = [
        # Plinth, case, top board.
        box([bx0, 0, bz0], [bx1, PLINTH_TOP, bz1], {"north": face("#front"), "south": face("#back"),
                                                    "west": face("#side"), "east": face("#side"),
                                                    "up": face("#top"), "down": face("#bottom", cull="down")}),
        box([cx0, PLINTH_TOP, cz0], [cx1, CASE_TOP, cz1], {"north": face("#front"), "south": face("#back"),
                                                           "west": face("#side"), "east": face("#side")}),
        box([bx0, CASE_TOP, bz0], [bx1, BOARD_TOP, bz1], {"north": face("#front"), "south": face("#back"),
                                                          "west": face("#side"), "east": face("#side"),
                                                          "up": face("#top"), "down": face("#bottom")}),
        # The pulled drawer and the cards standing in it.
        prop([dx0, dy0, cz0 - 2], [dx1, dy1, cz0], gear, T, north="pulled_front", ew="pulled_side", up="pulled_top",
             down="pulled_bottom"),
        prop([dx0 + 0.25, dy1, cz0 - 1.5], [dx1 - 0.25, dy1 + 0.5, cz0], gear, T, north="cards_front",
             ew="cards_side", up="cards_top"),
        # Microscope: foot, pillar, stage, limb, then the tilted tube with its objective and eyepiece.
        prop([9.5, BOARD_TOP, 6], [13.5, BOARD_TOP + 0.5, 10.5], gear, T, north="foot_front", south="foot_front",
             ew="foot_side", up="foot_top"),
        prop([11, BOARD_TOP + 0.5, 9], [12, BOARD_TOP + 3, 10], gear, T, ns="pillar", ew="pillar", up="pillar_top"),
        prop([10, BOARD_TOP + 2.5, 6.5], [13, BOARD_TOP + 3, 9], gear, T, ns="stage_edge", ew="stage_end",
             up="stage_top", down="stage_top"),
        prop([11, BOARD_TOP + 3, 8.5], [12, BOARD_TOP + 6, 10], gear, T, ns="limb", ew="limb_side", up="limb_top",
             rotation=tilt),
        prop([10.5, BOARD_TOP + 4.5, 8.75], [11, BOARD_TOP + 5.5, 9.75], gear, T, west="knob_end", ns="knob_edge",
             rotation=tilt),
        prop([12, BOARD_TOP + 4.5, 8.75], [12.5, BOARD_TOP + 5.5, 9.75], gear, T, east="knob_end", ns="knob_edge",
             rotation=tilt),
        prop([11, BOARD_TOP + 3.5, 7.5], [12, BOARD_TOP + 8, 8.5], gear, T, ns="tube", ew="tube", down="tube_end",
             rotation=tilt),
        prop([11.25, BOARD_TOP + 3, 7.75], [11.75, BOARD_TOP + 3.5, 8.25], gear, T, ns="nose", ew="nose",
             rotation=tilt),
        prop([10.75, BOARD_TOP + 8, 7.25], [12.25, BOARD_TOP + 8.5, 8.75], gear, T, ns="eyepiece", ew="eyepiece",
             up="eyepiece_top", rotation=tilt),
        # Two bound reports, the upper one turned a little.
        prop([2, BOARD_TOP, 4.5], [7, BOARD_TOP + 1.5, 10.5], gear, T, up="report_a_cover", west="report_a_spine",
             east="report_a_pages_long", ns="report_a_pages_end"),
        prop([2.5, BOARD_TOP + 1.5, 5], [6.5, BOARD_TOP + 2.5, 10], gear, T, up="report_b_cover",
             west="report_b_spine", east="report_b_pages_long", ns="report_b_pages_end",
             rotation={"origin": [4.5, BOARD_TOP + 1.5, 7.5], "axis": "y", "angle": 22.5}),
    ]
    return {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": ref(DIR, "research_institute_side"), "front": ref(DIR, "research_institute_front"),
                     "back": ref(DIR, "research_institute_back"), "side": ref(DIR, "research_institute_side"),
                     "top": ref(DIR, "research_institute_top"), "bottom": ref(DIR, "research_institute_bottom"),
                     "gear": ref(DIR, "research_institute_gear")},
        "elements": elements,
    }


def models():
    return {NAME: model()}


def blockstate():
    return horizontal_blockstate(lambda c: "frostedheart:block/research_institute", legacy_vertical="south")


TEXTURES = {"research_institute_front": front, "research_institute_back": back, "research_institute_side": side,
            "research_institute_top": top, "research_institute_bottom": bottom,
            "research_institute_gear": gear.draw}
