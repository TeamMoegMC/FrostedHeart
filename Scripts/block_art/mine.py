"""Mining camp: a heavy timber ore tub on a short section of track, heaped with stone, coal and ore, a pickaxe across
the load.

The rails run along x on three sleepers; the tub's long side, with its iron bands and a brass number plate, faces north.
Iron wheels stand just proud of the long sides so they read from the front and the back. The tub is centred in x and z,
so north and south share one elevation, as do west and east.

Rows of the elevations: sleepers y 0–1 (rows 30–31), rails y 1–2 (rows 28–29), chassis y 3.5–4.5 (rows 23–24),
tub y 4.5–10.5 (rows 11–22, row 11 behind the rim), rim y 10–11 (rows 10–11).
"""
import random

from kit import (SPRUCE, IRON, BRASS, STONE, COAL, ORE_IRON, ORE_GOLD, BLACK, Tex, Sheet, box, face, prop, planks,
                 grain, disc, hline, fill_region, ref, horizontal_blockstate, rgba)

# The tub's ironwork: darker than kit.IRON, so it reads as straps on the timber rather than a cage around it.
DARK = ["#1c1d1f", "#28292c", "#35373a", "#43454a", "#53565b", "#666a70", "#7c8086", "#959aa0"]

NAME = "mine"
DIR = "town"
PREVIEWS = [("mine", False)]

TUB_X = (2, 14)
TUB_Z = (3.5, 12.5)
TUB_Y = (4.5, 10.5)
RIM = ((1.5, 14.5), (10, 11), (3, 13))  # x, y, z
SLEEPERS = ((1, 3), (7, 9), (13, 15))
RAILS_Z = ((2.5, 3.5), (12.5, 13.5))


def px(v):
    return int(round(v * 2))


def col_n(x):
    """The column of a north face (seen from the north, x runs right to left)."""
    return int(round((16 - x) * 2))


def band(t, x0, y0, y1, w=2):
    """A vertical iron strap, w px wide, lit on the left, with a rivet at each end."""
    for y in range(y0, y1):
        t.set(x0, y, DARK[3])
        for x in range(x0 + 1, x0 + w - 1):
            t.set(x, y, DARK[2])
        t.set(x0 + w - 1, y, DARK[1])
    t.set(x0, y0 + 1, DARK[5])
    t.set(x0, y1 - 2, DARK[5])


def tub_planks(t, c0, c1, seed):
    """Three heavy boards across the tub's face, rows 11–22, with a dark iron foot band on row 22."""
    planks(t, c0, 11, c1, 23, seed, board=4, palette=SPRUCE, base=4)
    for x in range(c0, c1):
        t.set(x, 12, SPRUCE[2] if t.get(x, 12)[:3] == rgba(SPRUCE[5])[:3] else t.get(x, 12))
        t.set(x, 21, DARK[2])
        t.set(x, 22, DARK[1])
    for x in range(c0 + 2, c1 - 1, 4):
        t.set(x, 21, DARK[4])


def rim_row(t, c0, c1):
    """The iron-capped rim, rows 10–11."""
    for x in range(c0, c1):
        t.set(x, 10, DARK[4])
        t.set(x, 11, DARK[2])
    for x in range(c0 + 2, c1 - 1, 5):
        t.set(x, 11, DARK[4])


def chassis_row(t, c0, c1):
    for x in range(c0, c1):
        t.set(x, 23, DARK[3])
        t.set(x, 24, DARK[1])


def rail_head(t, c0, c1):
    for x in range(c0, c1):
        t.set(x, 28, IRON[4])
        t.set(x, 29, IRON[2])


def long_side():
    """North and south: the rim, three boards between iron straps, a number plate, the chassis, a rail, sleeper ends."""
    t = Tex()
    c0, c1 = col_n(TUB_X[1]), col_n(TUB_X[0])  # 4, 28
    tub_planks(t, c0, c1, 11)
    for x0 in (c0, 15, c1 - 2):
        band(t, x0, 12, 21)
    # A small brass plate with the tub's number on one panel.
    t.rect(19, 14, 25, 18, BRASS[3])
    hline(t, 19, 25, 14, BRASS[4])
    hline(t, 19, 25, 17, BRASS[2])
    t.set(19, 15, BRASS[5])
    t.set(24, 15, BRASS[5])
    for x, y in ((21, 15), (22, 15), (22, 16), (21, 16)):
        t.set(x, y, BRASS[1])
    rim_row(t, col_n(RIM[0][1]), col_n(RIM[0][0]))
    chassis_row(t, col_n(13.5), col_n(2.5))
    rail_head(t, 1, 31)
    for a, b in SLEEPERS:
        x0, x1 = col_n(b), col_n(a)
        for x in range(x0, x1):
            t.set(x, 30, SPRUCE[3])
            t.set(x, 31, SPRUCE[1])
        t.set(x0, 30, SPRUCE[5])
        t.set(x0 + 1, 31, SPRUCE[2])
    return t


def end_side():
    """West and east: the tub's short end with straps at its corners, rail ends, the side of the sleepers."""
    t = Tex()
    c0, c1 = px(TUB_Z[0]), px(TUB_Z[1])  # 7, 25
    tub_planks(t, c0, c1, 21)
    band(t, c0, 12, 21)
    band(t, c1 - 3, 12, 21)
    rim_row(t, px(RIM[2][0]), px(RIM[2][1]))
    chassis_row(t, px(4), px(12))
    # Rail ends: a head over a thin web on a foot.
    for z0, _ in RAILS_Z:
        x = px(z0)
        t.set(x, 28, IRON[6])
        t.set(x + 1, 28, IRON[5])
        t.set(x, 29, IRON[2])
        t.set(x + 1, 29, IRON[1])
    # The long side of the sleeper under each end.
    for x in range(2, 30):
        t.set(x, 30, SPRUCE[4] if x % 7 else SPRUCE[3])
        t.set(x, 31, SPRUCE[2])
    return t


def top():
    """Plan of the track: sleepers with their spikes, polished rail heads."""
    t = Tex()
    for i, (a, b) in enumerate(SLEEPERS):
        grain(t, px(a), 2, px(b), 30, 31 + i, vertical=True, palette=SPRUCE, base=4)
        for z0, z1 in RAILS_Z:
            for y in (px(z0) - 1, px(z1)):
                t.set(px(a), y, IRON[2])
                t.set(px(b) - 1, y, IRON[2])
    for z0, _ in RAILS_Z:
        y = px(z0)
        hline(t, 1, 31, y, IRON[5])
        hline(t, 1, 31, y + 1, IRON[3])
    return t


def rim():
    """The rim seen from above: an iron-capped frame around the load, open in the middle."""
    t = Tex()
    (x0, x1), _, (z0, z1) = RIM
    a, b, c, d = px(x0), px(x1), px(z0), px(z1)
    for y in range(c, d):
        for x in range(a, b):
            if x < a + 2 or x >= b - 2 or y < c + 2 or y >= d - 2:
                edge_out = x == a or y == c
                edge_in = x == b - 1 or y == d - 1
                t.set(x, y, DARK[4] if edge_out else DARK[1] if edge_in else DARK[3])
    for x in range(a + 3, b - 2, 5):
        t.set(x, c + 1, DARK[5])
        t.set(x, d - 2, DARK[5])
    for y in (c + 1, d - 2):
        t.set(a + 1, y, DARK[5])
        t.set(b - 2, y, DARK[5])
    return t


def load():
    """The load: rounded lumps of stone and coal, a few flecked with ore, dark gaps between them."""
    t = Tex()
    rnd = random.Random(7)
    t.rect(0, 0, 32, 32, STONE[0])
    kinds = [STONE] * 8 + [COAL + [COAL[3]]] * 3 + ["iron", "iron", "gold"]
    spots = []
    for y in range(0, 32, 3):
        for x in range((y // 3) % 2 * 2, 32, 4):
            spots.append((x + rnd.randrange(-1, 2), y + rnd.randrange(0, 2)))
    for x, y in spots:
        kind = rnd.choice(kinds)
        pal = STONE if kind in ("iron", "gold") else kind
        w, h = rnd.choice(((3, 2), (3, 3), (2, 2), (4, 3)))
        for j in range(h):
            for i in range(w):
                if (i in (0, w - 1)) and (j in (0, h - 1)) and w > 2:
                    continue
                shade = 3 if i + j < 2 else 1 if i + j >= w + h - 3 else 2
                t.set((x + i) % 32, (y + j) % 32, pal[min(shade, len(pal) - 1)])
        if kind == "iron":
            t.set((x + 1) % 32, (y + 1) % 32, ORE_IRON[2])
        elif kind == "gold":
            t.set((x + 1) % 32, (y + 1) % 32, ORE_GOLD[2])
            t.set((x + 2) % 32, y % 32, ORE_GOLD[3])
    return t


def under():
    t = Tex()
    planks(t, 0, 0, 32, 32, 41, board=8, palette=SPRUCE, base=2)
    return t


# --- Gear: wheels, lumps, pickaxe, buffers. ---------------------------------------------------------------------------

gear = Sheet("mine_gear")


def draw_wheel(t, x0, y0, x1, y1):
    """A 7 px cast-iron wheel face: a dark tyre, a lit upper rim, a web with four lightening holes, a bright hub."""
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    disc(t, cx, cy, 3.6, BLACK[2])
    disc(t, cx, cy, 2.7, IRON[2])
    # Spokes in a cross, dark between them, a lit hub.
    for dx, dy in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        t.set(int(cx) + dx, int(cy) + dy, BLACK[0])
    t.set(int(cx), int(cy), IRON[4])
    for x, y in ((x0 + 1, y0 + 2), (x0 + 2, y0 + 1), (x0 + 3, y0)):
        t.set(x, y, IRON[3])


gear.add("wheel", 3.5, 3.5, draw_wheel)
for key, w, h in (("a", 3.5, 1.5), ("b", 2.5, 2.5), ("c", 1.5, 3.5)):
    gear.add(f"tyre_{key}_h", w, 1, fill_region(IRON[1]))
    gear.add(f"tyre_{key}_v", 1, h, fill_region(BLACK[2]))


def lump(palette, fleck=None, seed=0):
    """A lump of ore: shaded body, a lit corner, a few flecks of its ore."""

    def draw(t, x0, y0, x1, y1):
        rnd = random.Random(seed + x0 * 31 + y0)
        t.rect(x0, y0, x1, y1, palette[2])
        t.outline(x0, y0, x1, y1, palette[3], palette[1])
        if fleck:
            for _ in range(max(1, (x1 - x0) * (y1 - y0) // 5)):
                t.set(rnd.randrange(x0 + 1, max(x0 + 2, x1 - 1)), rnd.randrange(y0, y1), rnd.choice(fleck))

    return draw


LUMPS = {
    "coal": (COAL + ["#43434a"], None),
    "gold": (STONE, [ORE_GOLD[2], ORE_GOLD[3]]),
    "iron": (STONE, [ORE_IRON[1], ORE_IRON[2]]),
    "stone": (STONE, None),
}
for name, (pal, fl) in LUMPS.items():
    for size in (1.5, 2, 2.5):
        gear.add(f"{name}_{size}", size, size, lump(pal, fl, hash(name) % 97))
gear.add("stone_2.5x1.5", 2.5, 1.5, lump(STONE, None, 9))
gear.add("coal_2x1.5", 2, 1.5, lump(COAL + ["#43434a"], None, 3))
gear.add("gold_2.5x1.5", 2.5, 1.5, lump(STONE, [ORE_GOLD[2], ORE_GOLD[3]], 5))


def draw_handle(t, x0, y0, x1, y1):
    grain(t, x0, y0, x1, y1, 61, vertical=False, palette=SPRUCE, base=5)
    # A wrapped grip near the end.
    for x in range(x0, x0 + 4):
        t.set(x, y0, SPRUCE[2] if x % 2 else SPRUCE[3])
        t.set(x, y1 - 1, SPRUCE[1])


gear.add("handle", 9, 1, draw_handle)
gear.add("handle_end", 1, 1, fill_region(SPRUCE[3]))


def draw_head(t, x0, y0, x1, y1):
    """The pick's head seen side on or from above: 14 px long, full depth in the middle, tapering to the points."""
    n = x1 - x0
    for i in range(n):
        x = x0 + i
        taper = min(i, n - 1 - i)
        for y in range(y0, y1):
            if taper == 0 and y != y0 + (y1 - y0) - 1:
                continue
            t.set(x, y, IRON[6] if y == y0 and taper > 0 else IRON[4] if taper > 2 else IRON[3])
    t.set(x0 + n // 2, y0, IRON[7])


gear.add("head", 7, 1, draw_head)


def draw_head_top(t, x0, y0, x1, y1):
    """The head from above: the same taper, running down the region."""
    n = y1 - y0
    for j in range(n):
        taper = min(j, n - 1 - j)
        for x in range(x0, x1):
            if taper == 0 and x != x0:
                continue
            t.set(x, y0 + j, IRON[6] if x == x0 and taper > 0 else IRON[4] if taper > 2 else IRON[3])


gear.add("head_top", 1, 7, draw_head_top)
gear.add("head_end", 1, 1, fill_region(IRON[2]))
gear.add("eye", 1.5, 1.5, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, IRON[3]),
                                                     t.set(x0, y0, IRON[5]), t.set(x1 - 1, y1 - 1, IRON[1])))
gear.add("buffer_end", 5, 1.5, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, DARK[2]),
                                                          hline(t, x0, x1, y0, DARK[4]),
                                                          t.set(x0 + 1, y0 + 1, DARK[6]),
                                                          t.set(x1 - 2, y0 + 1, DARK[6])))
gear.add("buffer_h", 1, 5, fill_region(DARK[3]))
gear.add("buffer_v", 1, 1.5, fill_region(DARK[1]))
gear.add("hook", 1, 1, fill_region(DARK[4]))
gear.add("hook_s", 0.5, 1, fill_region(DARK[2]))


def wheel(x0, front):
    """A wheel at x0–x0+3.5, y 2–5.5: a face plane flush with a stepped tyre, round from any side."""
    z0, z1 = (2.5, 3.5) if front else (12.5, 13.5)
    zf = z0 if front else z1
    T = "#gear"
    side = "north" if front else "south"
    els = [box([x0, 2, zf], [x0 + 3.5, 5.5, zf], {side: face(T, gear.uv("wheel"))})]
    for key, (dx, dy) in (("a", (0, 1)), ("b", (0.5, 0.5)), ("c", (1, 0))):
        a = [x0 + dx, 2 + dy, z0]
        b = [x0 + 3.5 - dx, 5.5 - dy, z1]
        els.append(prop(a, b, gear, T, up=f"tyre_{key}_h", down=None if key == "c" else f"tyre_{key}_h",
                        ew=f"tyre_{key}_v"))
    return els


def lump_box(kind, size, x, y, z, h=None, angle=None):
    h = h or size
    key = f"{kind}_{size}"
    side = key if h == size else f"{kind}_{size}x{h}"
    extra = {}
    if angle:
        extra["rotation"] = {"origin": [x + size / 2, y, z + size / 2], "axis": "y", "angle": angle}
    return prop([x, y, z], [x + size, y + h, z + size], gear, "#gear", ns=side, ew=side, up=key, **extra)


def model():
    T = "#gear"
    (tx0, tx1), (tz0, tz1), (ty0, ty1) = TUB_X, TUB_Z, TUB_Y
    (rx0, rx1), (ry0, ry1), (rz0, rz1) = RIM
    elements = []
    # Track: three sleepers and two rails.
    for a, b in SLEEPERS:
        elements.append(box([a, 0, 1], [b, 1, 15], {"north": face("#long"), "south": face("#long"),
                                                    "west": face("#end"), "east": face("#end"),
                                                    "up": face("#top"), "down": face("#under", cull="down")}))
    for z0, z1 in RAILS_Z:
        elements.append(box([0.5, 1, z0], [15.5, 2, z1], {"north": face("#long"), "south": face("#long"),
                                                          "west": face("#end"), "east": face("#end"),
                                                          "up": face("#top")}))
    # Chassis, tub, rim and the load.
    elements += [
        box([2.5, 3.5, 4], [13.5, 4.5, 12], {"north": face("#long"), "south": face("#long"), "west": face("#end"),
                                             "east": face("#end"), "down": face("#under")}),
        box([tx0, ty0, tz0], [tx1, ty1, tz1], {"north": face("#long"), "south": face("#long"), "west": face("#end"),
                                               "east": face("#end"), "up": face("#load"),
                                               "down": face("#under")}),
        box([rx0, ry0, rz0], [rx1, ry1, rz1], {"north": face("#long"), "south": face("#long"), "west": face("#end"),
                                               "east": face("#end"), "up": face("#rim"), "down": face("#rim")}),
        # The heap: a broad mound and a smaller one on it, the same lumpy load all over.
        box([3, ty1, 4.5], [13, 12, 11.5], {n: face("#load") for n in ("north", "south", "west", "east", "up")}),
        box([4.5, 12, 5.5], [11.5, 13, 10.5], {n: face("#load") for n in ("north", "south", "west", "east", "up")}),
    ]
    # Lumps sitting in the heap, a few turned; the pick rests on the coal and the stone.
    elements += [
        lump_box("coal", 2, 3.5, 11.5, 9.5, h=1.5, angle=22.5),
        lump_box("gold", 2, 3.5, 11.5, 5, angle=-22.5),
        lump_box("iron", 1.5, 5.5, 12.5, 6),
        lump_box("stone", 2.5, 8.5, 12.25, 9, h=1.5, angle=22.5),
        lump_box("stone", 1.5, 11.25, 11.75, 9.5),
        lump_box("iron", 2, 6.5, 11.5, 4.75),
        lump_box("coal", 1.5, 7, 12.75, 8.75),
    ]
    # Wheels, two on each long side.
    for x0 in (3, 9.5):
        elements += wheel(x0, True) + wheel(x0, False)
    # Buffers with a coupling hook at each end.
    for x0, x1, hx0, hx1, hook_side in ((1, 2, 0.5, 1, "west"), (14, 15, 15, 15.5, "east")):
        elements.append(prop([x0, 5, 5.5], [x1, 6.5, 10.5], gear, T, west="buffer_end", east="buffer_end",
                             ns="buffer_v", up="buffer_h", down="buffer_h"))
        elements.append(prop([hx0, 5.25, 7.5], [hx1, 6.25, 8.5], gear, T, ew="hook", ns="hook_s", up="hook_s",
                             down="hook_s"))
    # The pickaxe, lying across the load.
    pick = {"origin": [8, 13, 8], "axis": "y", "angle": 22.5}
    elements += [
        prop([2.5, 13, 7.5], [11.5, 14, 8.5], gear, T, ns="handle", up="handle", down="handle", ew="handle_end",
             rotation=pick),
        prop([11.5, 13, 4.5], [12.5, 14, 11.5], gear, T, ew="head", up="head_top", ns="head_end",
             rotation=pick),
        prop([11.25, 12.75, 7.25], [12.75, 14.25, 8.75], gear, T, ns="eye", ew="eye", up="eye", rotation=pick),
    ]
    return {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": ref(DIR, "mine_long"), "long": ref(DIR, "mine_long"), "end": ref(DIR, "mine_end"),
                     "top": ref(DIR, "mine_top"), "rim": ref(DIR, "mine_rim"), "load": ref(DIR, "mine_load"),
                     "under": ref(DIR, "mine_under"), "gear": ref(DIR, "mine_gear")},
        "elements": elements,
    }


def models():
    return {"mine": model()}


def blockstate():
    return horizontal_blockstate(lambda c: "frostedheart:block/mine", legacy_vertical="south")


TEXTURES = {"mine_long": long_side, "mine_end": end_side, "mine_top": top, "mine_rim": rim, "mine_load": load,
            "mine_under": under, "mine_gear": gear.draw}
