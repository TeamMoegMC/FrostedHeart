"""House: a homely cherry sideboard on turned bun feet — a drawer row over two panelled doors, an overhanging top
board under a lace runner — with an enamel kettle, an oil lamp, a cup of tea and a framed photograph on top.

The carcass is centred in x and z, so opposite faces sample the same columns of their elevation texture.
Rows of the elevations: the top board is y 11.5–12.5 (rows 7–8), the carcass y 1.5–11.5 (rows 9–28).
"""
from kit import (CHERRY, WALNUT, BRASS, CLOTH, ENAMEL, CREAM, GLASS, BLACK, PAPER, STEEL, Tex, Sheet, box, face, prop,
                 grain, planks, hline, vline, lerp, fill_region, bevel_region, strip_region, ref, horizontal_blockstate)

NAME = "house"
DIR = "town"
PREVIEWS = [(NAME, False)]

CARCASS_X = (1, 15)
CARCASS_Z = (2.5, 13.5)
BOARD = (11.5, 12.5)  # the top board's underside and top
# Cherry darkened towards walnut: a deep red-brown rather than pink.
W = [lerp(c, w, 0.4) for c, w in zip(CHERRY, WALNUT)]


def px(v):
    return int(round(v * 2))


def board_edge(t, x0, x1):
    """The top board's moulded edge, rows 7–8, and the shadow it throws on the carcass, row 9."""
    for x in range(x0, x1):
        t.set(x, 7, W[6])
        t.set(x, 8, W[4])
    t.set(x0, 7, W[7])
    t.set(x1 - 1, 8, W[2])


def raised(t, x0, y0, x1, y1, seed, base=5, vertical=False):
    """A raised field: a dark recess line, a lit bevel top and left, a shaded one bottom and right, grain inside."""
    grain(t, x0, y0, x1, y1, seed, vertical=vertical, palette=W, base=base)
    t.outline(x0, y0, x1, y1, W[base + 2], W[base - 2])


def front():
    t = Tex()
    x0, x1 = px(CARCASS_X[0]), px(CARCASS_X[1])  # 2–30
    board_edge(t, 1, 31)
    # Carcass frame.
    grain(t, x0, 9, x1, 29, 11, vertical=True, palette=W, base=4)
    for x in range(x0, x1):
        t.set(x, 9, W[1])  # under the overhang
        t.set(x, 28, W[1])
    vline(t, x0, 10, 28, W[6])
    vline(t, x1 - 1, 10, 28, W[2])
    # Drawer row and doors, each a raised front in a dark gap.
    for dx0 in (5, 17):
        t.rect(dx0 - 1, 10, dx0 + 11, 16, W[1])
        raised(t, dx0, 11, dx0 + 10, 15, 20 + dx0, vertical=False)
        # A brass bail pull: two back plates and the bail hanging between them.
        cx = dx0 + 4
        t.set(cx - 1, 12, BRASS[5])
        t.set(cx + 2, 12, BRASS[5])
        for x in range(cx - 1, cx + 3):
            t.set(x, 13, BRASS[3])
        t.set(cx - 1, 13, BRASS[2])
        t.rect(dx0 - 1, 16, dx0 + 11, 27, W[1])
        raised(t, dx0, 17, dx0 + 10, 26, 30 + dx0, base=4, vertical=True)
        # The door's sunk panel: a recess shaded top and left, lit bottom and right, a plain field.
        t.outline(dx0 + 2, 19, dx0 + 8, 24, W[2], W[6])
        t.rect(dx0 + 3, 20, dx0 + 7, 23, W[5])
        vline(t, dx0 + 3, 20, 23, W[6])
    # Knobs where the doors meet, and a keyhole on the left door.
    for x in (13, 18):
        t.set(x, 21, BRASS[5])
        t.set(x, 22, BRASS[2])
    t.set(13, 23, BLACK[0])
    # The apron under the doors: a carved line and a little scallop in the middle.
    hline(t, x0 + 1, x1 - 1, 27, W[3])
    for x, y in ((14, 27), (15, 28), (16, 28), (17, 27)):
        t.set(x, y, W[0])
    return t


def side():
    t = Tex()
    z0, z1 = px(CARCASS_Z[0]), px(CARCASS_Z[1])  # 5–27
    board_edge(t, 4, 28)
    grain(t, z0, 9, z1, 29, 51, vertical=True, palette=W, base=4)
    for x in range(z0, z1):
        t.set(x, 9, W[1])
        t.set(x, 28, W[1])
    vline(t, z0, 10, 28, W[6])
    vline(t, z1 - 1, 10, 28, W[2])
    t.outline(z0 + 3, 11, z1 - 3, 26, W[2], W[6])
    grain(t, z0 + 4, 12, z1 - 4, 25, 52, vertical=True, palette=W, base=5)
    vline(t, z0 + 4, 12, 25, W[6])
    return t


def back():
    t = Tex()
    x0, x1 = px(CARCASS_X[0]), px(CARCASS_X[1])
    board_edge(t, 1, 31)
    planks(t, x0, 9, x1, 29, 61, board=7, vertical=True, palette=W, base=3)
    for x in range(x0, x1):
        t.set(x, 9, W[1])
        t.set(x, 28, W[0])
    return t


def top():
    t = Tex()
    # The board: grain along its length, a lit front edge, a shaded back one.
    grain(t, 1, 4, 31, 28, 71, vertical=False, palette=W, base=4)
    t.outline(1, 4, 31, 28, W[7], W[3])
    hline(t, 2, 30, 5, W[6])
    return t


def bottom():
    t = Tex()
    planks(t, 0, 0, 32, 32, 81, board=8, palette=W, base=2)
    return t


# --- The gear sheet. -------------------------------------------------------------------------------------------------

gear = Sheet("house_gear")


def draw_foot(t, x0, y0, x1, y1):
    """A turned bun foot, 3 px: a collar under the carcass, the bun, a narrow toe; corners cut away."""
    hline(t, x0, x1, y0, W[2])
    hline(t, x0, x1, y0 + 1, W[4])
    t.set(x0, y0 + 1, W[6])
    t.set(x1 - 1, y0 + 1, W[2])
    t.set(x0 + 1, y0 + 2, W[3])


gear.add("foot_side", 1.5, 1.5, draw_foot)
gear.add("foot_bottom", 1.5, 1.5, fill_region(W[2]))


def draw_lace_top(t, x0, y0, x1, y1):
    """The runner seen from above: cream lace, a scalloped border along both long edges, openwork showing the board."""
    t.rect(x0, y0, x1, y1, CLOTH[4])
    for x in range(x0, x1):
        for y in (y0, y1 - 1):
            if (x - x0) % 3 == 1:
                t.px[x, y] = (0, 0, 0, 0)  # the scallops' gaps
        t.set(x, y0 + 1, CLOTH[2])
        t.set(x, y1 - 2, CLOTH[2])
    # A faint diamond lattice of the lace's work.
    for y in range(y0 + 3, y1 - 3):
        for x in range(x0 + 1, x1 - 1):
            i, j = x - x0, y - y0
            if (i + j) % 4 == 0 and (i - j) % 4 == 0:
                t.set(x, y, CLOTH[3])
    # Shadows of the kettle and the lamp on the cloth.
    for x, y in ((x0 + 13, y0 + 9), (x0 + 13, y0 + 8), (x0 + 27, y0 + 8)):
        t.set(x, y, CLOTH[2])


def draw_lace_edge(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, CLOTH[3])


def draw_drape(t, x0, y0, x1, y1):
    """The runner's end hanging over the board: lace with a scalloped hem and a little tassel row."""
    t.rect(x0, y0, x1, y1, CLOTH[4])
    hline(t, x0, x1, y0, CLOTH[5])
    for y in range(y0 + 1, y1 - 1):
        for x in range(x0, x1):
            i, j = x - x0, y - y0
            if (i + j) % 4 == 0 and (i - j) % 4 == 0 and j > 1:
                t.set(x, y, CLOTH[3])
    for x in range(x0, x1):
        if (x - x0) % 3 == 1:
            t.px[x, y1 - 1] = (0, 0, 0, 0)
        else:
            t.set(x, y1 - 1, CLOTH[2])


gear.add("lace_top", 15, 6, draw_lace_top)
gear.add("lace_edge", 15, 0.5, draw_lace_edge)
gear.add("drape", 6, 3, draw_drape)
gear.add("drape_edge", 0.5, 3, fill_region(CLOTH[3]))
gear.add("drape_top", 0.5, 6, fill_region(CLOTH[4]))


def draw_kettle_side(t, x0, y0, x1, y1):
    """Blue-green enamel: a lit shoulder, a pale band, a dark foot, a chip of black iron showing through."""
    t.rect(x0, y0, x1, y1, ENAMEL[3])
    hline(t, x0, x1, y0, ENAMEL[5])
    hline(t, x0, x1, y0 + 1, ENAMEL[4])
    hline(t, x0, x1, y1 - 2, ENAMEL[2])
    hline(t, x0, x1, y1 - 1, ENAMEL[1])
    vline(t, x0, y0 + 1, y1 - 1, ENAMEL[4])
    vline(t, x1 - 1, y0 + 1, y1 - 1, ENAMEL[2])
    t.set(x0 + 5, y0 + 2, BLACK[1])


gear.add("kettle_side", 4, 2, draw_kettle_side)
gear.add("kettle_top", 4, 4, bevel_region(ENAMEL, 3, 1, 1))
gear.add("kettle_bottom", 4, 4, fill_region(ENAMEL[1]))
gear.add("shoulder_side", 3, 0.75, strip_region(ENAMEL, 3))
gear.add("shoulder_top", 3, 3, bevel_region(ENAMEL, 4, 1, 2))
gear.add("knob_side", 1, 0.5, fill_region(ENAMEL[1]))
gear.add("knob_top", 1, 1, fill_region(ENAMEL[2]))
gear.add("spout_ns", 2, 1, strip_region(ENAMEL, 3))
gear.add("spout_ew", 1, 1, fill_region(ENAMEL[1]))
gear.add("spout_tb", 2, 1, fill_region(ENAMEL[4]))
gear.add("wire", 0.5, 1.5, fill_region(STEEL[6]))
gear.add("grip", 2, 0.5, strip_region(WALNUT, 5))
gear.add("grip_end", 0.5, 0.5, fill_region(WALNUT[4]))


def draw_font(t, x0, y0, x1, y1):
    """The lamp's brass oil font: a lit band, a pressed rib, a dark foot."""
    t.rect(x0, y0, x1, y1, BRASS[3])
    hline(t, x0, x1, y0, BRASS[5])
    hline(t, x0, x1, y0 + 2, BRASS[4])
    hline(t, x0, x1, y1 - 1, BRASS[1])
    vline(t, x0, y0, y1 - 1, BRASS[5])


def draw_chimney_bulb(t, x0, y0, x1, y1):
    """The chimney's bulb, 4 × 3 px: pale glass with the flame standing in its middle."""
    t.rect(x0, y0, x1, y1, GLASS[3])
    vline(t, x0, y0, y1, GLASS[5])
    vline(t, x1 - 1, y0, y1, GLASS[1])
    cx = x0 + (x1 - x0) // 2 - 1
    t.set(cx, y1 - 1, "#f2a23a")
    t.set(cx + 1, y1 - 1, "#f2a23a")
    t.set(cx, y1 - 2, "#ffe58a")
    t.set(cx + 1, y1 - 2, "#ffd25a")
    t.set(cx, y1 - 3, "#ffd25a")


def draw_chimney_neck(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, GLASS[2])
    vline(t, x0, y0, y1, GLASS[4])
    hline(t, x0, x1, y0, GLASS[4])


gear.add("lamp_base_side", 3, 0.5, fill_region(BRASS[2]))
gear.add("lamp_base_top", 3, 3, bevel_region(BRASS, 3))
gear.add("font_side", 2, 2, draw_font)
gear.add("collar_side", 1.5, 0.5, fill_region(BRASS[1]))
gear.add("bulb_side", 2, 1.5, draw_chimney_bulb)
gear.add("bulb_top", 2, 2, bevel_region(GLASS, 2, 2, 1))
gear.add("neck_side", 1, 2, draw_chimney_neck)
gear.add("neck_top", 1, 1, fill_region(GLASS[0]))  # looking down the chimney


def draw_cup_side(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, CREAM[4])
    hline(t, x0, x1, y0, ENAMEL[2])
    vline(t, x0, y0 + 1, y1, CREAM[5])
    vline(t, x1 - 1, y0 + 1, y1, CREAM[2])


def draw_cup_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, ENAMEL[2])
    t.rect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, "#6b3d1e")  # tea
    t.set(x0 + 1, y0 + 1, "#8a5a32")


gear.add("cup_side", 1.5, 1.5, draw_cup_side)
gear.add("cup_top", 1.5, 1.5, draw_cup_top)
gear.add("cup_handle", 0.5, 1, fill_region(CREAM[3]))


def draw_photo(t, x0, y0, x1, y1):
    """A sepia portrait of two people in a dark frame with a gilt slip."""
    t.rect(x0, y0, x1, y1, WALNUT[2])
    t.outline(x0, y0, x1, y1, WALNUT[4], WALNUT[0])
    t.rect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, BRASS[3])
    sepia = ["#3e2c1c", "#5e4730", "#8a7050", "#b39a74", "#cdb894"]
    t.rect(x0 + 2, y0 + 2, x1 - 2, y1 - 2, sepia[3])
    hline(t, x0 + 2, x1 - 2, y0 + 2, sepia[4])
    # Two heads and shoulders, the taller on the left.
    t.set(x0 + 2, y0 + 3, sepia[1])
    t.rect(x0 + 2, y0 + 4, x0 + 3, y1 - 2, sepia[0])
    t.set(x1 - 3, y0 + 4, sepia[1])
    t.rect(x1 - 3, y0 + 5, x1 - 2, y1 - 2, sepia[1])
    hline(t, x0 + 2, x1 - 2, y1 - 3, sepia[2])


def draw_photo_back(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, PAPER[0])
    t.outline(x0, y0, x1, y1, WALNUT[3], WALNUT[1])


gear.add("photo", 3, 4, draw_photo)
gear.add("photo_back", 3, 4, draw_photo_back)
gear.add("photo_edge", 0.5, 4, fill_region(WALNUT[3]))
gear.add("photo_top", 3, 0.5, fill_region(WALNUT[4]))


def model():
    G = "#gear"
    cx0, cx1 = CARCASS_X
    cz0, cz1 = CARCASS_Z
    by0, by1 = BOARD
    body = {"north": face("#front"), "south": face("#back"), "west": face("#side"), "east": face("#side")}
    elements = [
        box([cx0, 1.5, cz0], [cx1, by0, cz1], {**body, "down": face("#bottom")}),
        box([0.5, by0, 2], [15.5, by1, 14], {**body, "up": face("#top"), "down": face("#bottom")}),
    ]
    for x in (1.5, 13):
        for z in (3, 11.5):
            elements.append(prop([x, 0, z], [x + 1.5, 1.5, z + 1.5], gear, G, ns="foot_side", ew="foot_side"))
            elements[-1]["faces"]["down"] = face(G, gear.uv("foot_bottom"), cull="down")
    elements += [
        # The lace runner along the board, its ends hanging over.
        prop([0.5, by1, 5], [15.5, by1 + 0.5, 11], gear, G, up="lace_top", ns="lace_edge"),
        prop([0, 10, 5], [0.5, by1 + 0.5, 11], gear, G, west="drape", ns="drape_edge", up="drape_top",
             down="drape_top"),
        prop([15.5, 10, 5], [16, by1 + 0.5, 11], gear, G, east="drape", ns="drape_edge", up="drape_top",
             down="drape_top"),
    ]
    y = by1 + 0.5  # the runner's top
    elements += [
        # Enamel kettle: body, shoulder, lid knob, a spout cocked upwards, a wire bail with a wooden grip.
        prop([2, y, 6], [6, y + 2, 10], gear, G, ns="kettle_side", ew="kettle_side", up="kettle_top"),
        prop([2.5, y + 2, 6.5], [5.5, y + 2.75, 9.5], gear, G, ns="shoulder_side", ew="shoulder_side",
             up="shoulder_top"),
        prop([3.5, y + 2.75, 7.5], [4.5, y + 3.25, 8.5], gear, G, ns="knob_side", ew="knob_side", up="knob_top"),
        prop([5.75, y + 0.75, 7.5], [7.75, y + 1.75, 8.5], gear, G, ns="spout_ns", ew="spout_ew", up="spout_tb",
             down="spout_tb", rotation={"origin": [6, y + 1.25, 8], "axis": "z", "angle": 45}),
        prop([2.5, y + 2.75, 7.75], [3, y + 4.25, 8.25], gear, G, ns="wire", ew="wire"),
        prop([5, y + 2.75, 7.75], [5.5, y + 4.25, 8.25], gear, G, ns="wire", ew="wire"),
        prop([3, y + 3.75, 7.75], [5, y + 4.25, 8.25], gear, G, ns="grip", ew="grip_end", up="grip", down="grip"),
        # Oil lamp: brass base and font, a collar, a glass chimney with the flame in its bulb.
        prop([10.5, y, 6.5], [13.5, y + 0.5, 9.5], gear, G, ns="lamp_base_side", ew="lamp_base_side",
             up="lamp_base_top"),
        prop([11, y + 0.5, 7], [13, y + 2.5, 9], gear, G, ns="font_side", ew="font_side"),
        prop([11.25, y + 2.5, 7.25], [12.75, y + 3, 8.75], gear, G, ns="collar_side", ew="collar_side"),
        prop([11, y + 3, 7], [13, y + 4.5, 9], gear, G, ns="bulb_side", ew="bulb_side", up="bulb_top",
             down="bulb_top"),
        prop([11.5, y + 4.5, 7.5], [12.5, y + 6.5, 8.5], gear, G, ns="neck_side", ew="neck_side", up="neck_top"),
        # A cup of tea.
        prop([8, y, 5.5], [9.5, y + 1.5, 7], gear, G, ns="cup_side", ew="cup_side", up="cup_top"),
        prop([9.5, y + 0.25, 6], [10, y + 1.25, 6.5], gear, G, ns="cup_handle", east="cup_handle"),
        # A framed photograph leaning against the wall behind.
        prop([7, by1, 11.25], [10, by1 + 4, 11.75], gear, G, north="photo", south="photo_back", ew="photo_edge",
             up="photo_top", rotation={"origin": [8.5, by1, 11.5], "axis": "x", "angle": 22.5}),
    ]
    return {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": ref(DIR, "house_side"), "front": ref(DIR, "house_front"),
                     "side": ref(DIR, "house_side"), "back": ref(DIR, "house_back"), "top": ref(DIR, "house_top"),
                     "bottom": ref(DIR, "house_bottom"), "gear": ref(DIR, "house_gear")},
        "elements": elements,
    }


def models():
    return {NAME: model()}


def blockstate():
    return horizontal_blockstate(lambda c: "frostedheart:block/house", legacy_vertical="south")


TEXTURES = {"house_front": front, "house_side": side, "house_back": back, "house_top": top, "house_bottom": bottom,
            "house_gear": gear.draw}
