"""Labor dispatch agency: a dispatch clerk's walnut desk — two drawer pedestals around a kneehole, a brass nameplate on
the middle drawer, a green leather top — with a hutch along the back: pigeonholes of work orders above a rail of
numbered brass worker tags, some hooks empty because those workers are out on a job. On the desk: a service bell, a
rubber stamp and its ink pad, a spike of slips.

Everything below y 16 samples elevation textures with default uvs. Rows of the front: the hutch is y 9.5–16 (rows
0–12), the desk top's edge y 8.5–9.5 (rows 13–14), the pedestals y 0–8.5 (rows 15–31). The desk is centred in x and z;
the hutch sits at the back, so its sides take different columns of the side texture (21–29 west, 3–11 east).
"""
from kit import (WALNUT, BRASS, PAPER, PAINT_GREEN, GOLD_LEAF, STEEL, BLACK, INK, RED, CREAM, Tex, Sheet, box, face,
                 prop, grain, planks, hline, vline, fill_region, bevel_region, strip_region, ref, horizontal_blockstate)

NAME = "labor_dispatch"
DIR = "town"
PREVIEWS = [(NAME, False)]
W = WALNUT

TOP = (8.5, 9.5)  # the desk top's underside and top
HUTCH_Z = (10.5, 14.5)
HOOKS = (3, 5.5, 8, 10.5, 13)  # x of the tag hooks
TAGS = {3: 0, 5.5: 1, 10.5: 2}  # hooks with a tag on them, and which tag


def px(v):
    return int(round(v * 2))


def col(x):
    """The column of a north-face elevation at model x."""
    return int(round((16 - x) * 2))


def edge(t, x0, x1):
    """The desk top's edge, rows 13–14, and the shadow under it, row 15."""
    for x in range(x0, x1):
        t.set(x, 13, W[6])
        t.set(x, 14, W[4])
    t.set(x0, 13, W[7])
    t.set(x1 - 1, 14, W[2])


def drawer(t, x0, y0, x1, y1, seed):
    """A raised drawer front with a brass card holder and a pull under it."""
    grain(t, x0, y0, x1, y1, seed, vertical=False, palette=W, base=5)
    t.outline(x0, y0, x1, y1, W[7], W[2])
    cx = (x0 + x1) // 2
    t.set(cx - 1, y0 + 1, BRASS[3])
    t.set(cx, y0 + 1, CREAM[2])
    t.set(cx + 1, y0 + 1, BRASS[3])
    t.set(cx, y0 + 2, BRASS[4])


def pedestal_front(t, x0, x1, seed):
    """A pedestal, columns x0–x1, rows 15–31: three drawers in a dark gap, a recessed toe kick."""
    t.rect(x0, 15, x1, 32, W[1])
    vline(t, x0, 15, 30, W[4])
    vline(t, x1 - 1, 15, 30, W[2])
    for i, y0 in enumerate((16, 21, 26)):
        drawer(t, x0 + 1, y0, x1 - 1, y0 + 4, seed + i)
    hline(t, x0, x1, 30, W[0])
    hline(t, x0, x1, 31, W[1])


def front():
    t = Tex()
    hutch_front(t)
    edge(t, 1, 31)
    pedestal_front(t, col(15), col(10.5), 11)
    pedestal_front(t, col(5.5), col(1), 21)
    # Middle drawer with the agency's brass nameplate, rows 15–17.
    x0, x1 = col(10.5), col(5.5)
    t.rect(x0, 15, x1, 18, W[1])
    grain(t, x0 + 1, 15, x1 - 1, 18, 31, vertical=False, palette=W, base=5)
    hline(t, x0 + 1, x1 - 1, 15, W[2])  # under the top
    t.rect(x0 + 2, 16, x1 - 2, 18, BRASS[3])
    hline(t, x0 + 2, x1 - 2, 16, BRASS[5])
    for x in range(x0 + 3, x1 - 3):
        if x % 2:
            t.set(x, 17, BRASS[1])  # the engraving
    # The modesty panel at the back of the kneehole, in shadow.
    grain(t, x0, 18, x1, 31, 32, vertical=True, palette=W, base=2)
    hline(t, x0, x1, 18, W[0])
    return t


def hutch_front(t):
    """Rows 0–12: a top rail, five pigeonholes of work orders, a shelf, the rail of tag hooks."""
    x0, x1 = col(15), col(1)  # 2–30
    grain(t, x0, 0, x1, 13, 41, vertical=False, palette=W, base=4)
    hline(t, x0, x1, 0, W[6])
    hline(t, x0, x1, 12, W[1])  # foot of the hutch on the desk
    vline(t, x0, 0, 12, W[6])
    vline(t, x1 - 1, 0, 12, W[2])
    contents = ["stack", "rolls", "letter", "empty", "stack2"]
    for i in range(5):
        cx0 = 4 + i * 5
        cubby(t, cx0, 2, cx0 + 4, 7, contents[i])
    # The shelf under the pigeonholes.
    hline(t, x0 + 1, x1 - 1, 7, W[6])
    hline(t, x0 + 1, x1 - 1, 8, W[3])
    # The tag rail: a darker board with a brass hook at each place.
    t.rect(x0 + 2, 9, x1 - 2, 12, W[3])
    hline(t, x0 + 2, x1 - 2, 9, W[2])
    for x in HOOKS:
        c = col(x)
        t.set(c - 1, 9, BRASS[5])
        t.set(c - 1, 10, BRASS[3])
    return t


def cubby(t, x0, y0, x1, y1, what):
    """One pigeonhole, a dark recess shadowed under its top, holding papers lit from the front."""
    t.rect(x0, y0, x1, y1, W[1])
    hline(t, x0, x1, y0, BLACK[0])
    hline(t, x0, x1, y0 + 1, W[0])
    vline(t, x1 - 1, y0, y1, W[0])
    if what in ("stack", "stack2"):
        # Sheets lying flat, their edges in layers; the top one sticks out a little.
        top = y0 + 2 if what == "stack" else y0 + 3
        for y in range(top, y1):
            hline(t, x0, x1 - 1, y, PAPER[2] if (y - top) % 2 == 0 else PAPER[0])
        hline(t, x0, x1 - 1, top, PAPER[3])
        t.set(x1 - 1, top, PAPER[1])
        if what == "stack2":
            t.set(x0 + 1, top, RED[1])  # a red work order among them
            t.set(x0 + 2, top, RED[2])
    elif what == "rolls":
        for x, y in ((x0, y1 - 2), (x0 + 2, y1 - 2)):
            t.set(x, y, PAPER[3])
            t.set(x + 1, y, PAPER[2])
            t.set(x, y + 1, PAPER[1])
            t.set(x + 1, y + 1, PAPER[0])
        t.set(x0 + 1, y1 - 3, PAPER[2])
        t.set(x0 + 2, y1 - 3, PAPER[1])
    elif what == "letter":
        # An envelope standing on end, leaning on the wall.
        t.rect(x0 + 1, y0 + 2, x1 - 1, y1, PAPER[2])
        t.set(x0 + 1, y0 + 2, PAPER[3])
        t.set(x0 + 2, y0 + 3, PAPER[0])
        t.set(x0 + 2, y1 - 2, RED[1])  # sealing wax


def side():
    t = Tex()
    # Hutch sides in both places the two side faces sample.
    for c0, c1 in ((px(HUTCH_Z[0]), px(HUTCH_Z[1])), (32 - px(HUTCH_Z[1]), 32 - px(HUTCH_Z[0]))):
        grain(t, c0, 0, c1, 13, 51 + c0, vertical=True, palette=W, base=4)
        t.outline(c0, 0, c1, 13, W[6], W[2])
        t.outline(c0 + 2, 2, c1 - 2, 11, W[2], W[6])
    edge(t, 3, 29)
    # Pedestal side, z 2–14 (columns 4–28): a frame around a raised panel, the toe kick.
    grain(t, 4, 15, 28, 32, 52, vertical=True, palette=W, base=4)
    hline(t, 4, 28, 15, W[1])
    vline(t, 4, 15, 30, W[6])
    vline(t, 27, 15, 30, W[2])
    t.outline(7, 17, 25, 28, W[2], W[6])
    grain(t, 8, 18, 24, 27, 53, vertical=True, palette=W, base=5)
    vline(t, 8, 18, 27, W[6])
    hline(t, 4, 28, 30, W[0])
    hline(t, 4, 28, 31, W[1])
    return t


def back():
    t = Tex()
    planks(t, 2, 0, 30, 32, 61, board=7, vertical=True, palette=W, base=3)
    edge(t, 1, 31)
    hline(t, 2, 30, 31, W[0])
    return t


def top():
    t = Tex()
    grain(t, 1, 3, 31, 30, 71, vertical=False, palette=W, base=5)
    t.outline(1, 3, 31, 29, W[7], W[3])
    # The green leather writing surface with a gilt tooled border.
    x0, x1, z0, z1 = px(4), px(12), px(2.5), px(9.5)
    t.rect(x0, z0, x1, z1, PAINT_GREEN[4])
    t.outline(x0, z0, x1, z1, PAINT_GREEN[2], PAINT_GREEN[5])  # set into the wood
    t.outline(x0 + 1, z0 + 1, x1 - 1, z1 - 1, GOLD_LEAF[2], GOLD_LEAF[1])
    for x, y in ((x0 + 3, z0 + 4), (x0 + 12, z0 + 9), (x0 + 6, z0 + 11)):
        t.set(x, y, PAINT_GREEN[3])
    # A work order on the leather, freshly stamped, and a second sheet under it.
    t.rect(x0 + 6, z0 + 4, x0 + 12, z0 + 11, PAPER[1])
    t.rect(x0 + 4, z0 + 3, x0 + 10, z0 + 11, PAPER[2])
    hline(t, x0 + 4, x0 + 10, z0 + 3, PAPER[3])
    vline(t, x0 + 9, z0 + 4, z0 + 11, PAPER[1])
    for y in range(z0 + 5, z0 + 10, 2):
        hline(t, x0 + 5, x0 + 9 - (y % 3 == 0), y, PAPER[0])
    t.set(x0 + 7, z0 + 9, "#5a3a68")  # the stamp, in the violet ink
    t.set(x0 + 8, z0 + 9, "#5a3a68")
    # The crown moulding's top, rows 20–29 (hidden under the hutch on the desk itself).
    grain(t, 1, 20, 31, 30, 72, vertical=False, palette=W, base=5)
    t.outline(1, 20, 31, 30, W[7], W[2])
    hline(t, 2, 30, 21, W[4])
    return t


def bottom():
    t = Tex()
    planks(t, 0, 0, 32, 32, 81, board=8, palette=W, base=2)
    return t


# --- The gear sheet. -------------------------------------------------------------------------------------------------

gear = Sheet("labor_dispatch_gear")

gear.add("crown_front", 15, 0.75, strip_region(W, 5))
gear.add("crown_end", 5, 0.75, strip_region(W, 4))


def draw_tag(kind):
    """A worker's brass tag, 3 × 4 px: a rounded top with the hole it hangs by, a stamped number under it."""
    marks = [((1, 3),), ((0, 3), (2, 3)), ((1, 2), (1, 3))][kind]

    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, BRASS[4])
        t.px[x0, y0] = (0, 0, 0, 0)
        t.px[x1 - 1, y0] = (0, 0, 0, 0)
        t.set(x0 + 1, y0, BRASS[5])
        t.set(x0 + 1, y0 + 1, BLACK[1])  # the hole
        vline(t, x0, y0 + 1, y1, BRASS[5])
        vline(t, x1 - 1, y0 + 1, y1, BRASS[2])
        for dx, dy in marks:
            t.set(x0 + dx, y0 + dy, BRASS[2])

    return draw


for k in range(3):
    gear.add(f"tag{k}", 1.5, 2, draw_tag(k))
gear.add("tag_edge", 0.5, 2, fill_region(BRASS[2]))
gear.add("tag_rim", 1.5, 0.5, fill_region(BRASS[3]))

# Service bell: a black base, a brass dome in two steps, the plunger.
gear.add("bell_base_side", 2, 0.5, fill_region(BLACK[2]))
gear.add("bell_base_top", 2, 2, bevel_region(BLACK, 2, 1, 1))
gear.add("dome1_side", 1.5, 0.5, strip_region(BRASS, 4))
gear.add("dome1_top", 1.5, 1.5, bevel_region(BRASS, 4, 2, 2))
gear.add("dome2_side", 1, 0.5, strip_region(BRASS, 5))
gear.add("dome2_top", 1, 1, fill_region(BRASS[6]))
gear.add("plunger", 0.5, 0.5, fill_region(STEEL[6]))


def draw_ink_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, STEEL[4])
    t.outline(x0, y0, x1, y1, STEEL[6], STEEL[2])
    t.rect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, "#3b2346")  # violet ink
    t.set(x0 + 1, y0 + 1, "#5a3a68")


gear.add("ink_side", 2.5, 0.5, strip_region(STEEL, 4))
gear.add("ink_end", 2, 0.5, strip_region(STEEL, 3))
gear.add("ink_top", 2.5, 2, draw_ink_top)
# Rubber stamp: a brass mount on a rubber foot, a wooden shaft and knob.
gear.add("stamp_base_side", 1.5, 0.5, lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, BRASS[3]),
                                                                 hline(t, x0, x1, y1 - 1, "#3b2346")))
gear.add("stamp_base_top", 1.5, 1.5, bevel_region(BRASS, 3))
gear.add("stamp_shaft", 0.5, 1.25, fill_region(W[5]))
gear.add("stamp_knob_side", 1, 0.75, strip_region(W, 5))
gear.add("stamp_knob_top", 1, 1, fill_region(W[6]))


def draw_slips_side(t, x0, y0, x1, y1):
    """Slips stuck on the spike, seen edge on: paper edges with dark gaps between them."""
    t.rect(x0, y0, x1, y1, PAPER[3])
    hline(t, x0, x1, y0, PAPER[4])
    hline(t, x0 + 1, x1, y0 + 1, PAPER[1])


def draw_slips_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, PAPER[3])
    t.outline(x0, y0, x1, y1, PAPER[4], PAPER[1])
    hline(t, x0 + 1, x1 - 1, y0 + 2, INK)
    t.set(x0 + 1, y0 + 1, RED[2])


gear.add("spike_base_side", 1.5, 0.5, fill_region(STEEL[2]))
gear.add("spike_base_top", 1.5, 1.5, bevel_region(STEEL, 3))
gear.add("slips_side", 2, 1, draw_slips_side)
gear.add("slips_top", 2, 2, draw_slips_top)
gear.add("spike", 0.5, 1.5, strip_region(STEEL, 5, vertical=True))
gear.add("spike_tip", 0.5, 0.5, fill_region(STEEL[7]))


def model():
    G = "#gear"
    t0, t1 = TOP
    hz0, hz1 = HUTCH_Z
    sides = {"north": face("#front"), "south": face("#back"), "west": face("#side"), "east": face("#side")}
    elements = [
        # Desk top, two drawer pedestals, the middle drawer over the kneehole, the modesty panel at its back.
        box([0.5, t0, 1.5], [15.5, t1, 14.5], {**sides, "up": face("#top"), "down": face("#bottom")}),
        box([1, 0, 2], [5.5, t0, 14], {**sides, "down": face("#bottom", cull="down")}),
        box([10.5, 0, 2], [15, t0, 14], {**sides, "down": face("#bottom", cull="down")}),
        box([5.5, 7, 2], [10.5, t0, 14], {"north": face("#front"), "south": face("#back"), "down": face("#bottom")}),
        box([5.5, 0.5, 12.5], [10.5, 7, 13.5], {"north": face("#front"), "south": face("#back")}),
        # The hutch and its crown moulding.
        box([1, t1, hz0], [15, 16, hz1], sides),
        box([0.5, 16, hz0 - 0.5], [15.5, 16.75, hz1 + 0.5],
            {"up": face("#top"), "down": face("#top"), "north": face(G, gear.uv("crown_front")),
             "south": face(G, gear.uv("crown_front")), "west": face(G, gear.uv("crown_end")),
             "east": face(G, gear.uv("crown_end"))}),
    ]
    # Worker tags hanging on the rail; the hooks left bare are workers out on a job.
    for x, kind in TAGS.items():
        tag = prop([x - 0.75, 9.75, hz0 - 0.5], [x + 0.75, 11.75, hz0], gear, G, north=f"tag{kind}", ew="tag_edge",
                   up="tag_rim", down="tag_rim")
        if kind == 1:
            tag["rotation"] = {"origin": [x, 11.5, hz0 - 0.25], "axis": "z", "angle": -22.5}
        elements.append(tag)
    y = t1
    elements += [
        # Service bell.
        prop([12.5, y, 3], [14.5, y + 0.5, 5], gear, G, ns="bell_base_side", ew="bell_base_side",
             up="bell_base_top"),
        prop([12.75, y + 0.5, 3.25], [14.25, y + 1, 4.75], gear, G, ns="dome1_side", ew="dome1_side",
             up="dome1_top"),
        prop([13, y + 1, 3.5], [14, y + 1.5, 4.5], gear, G, ns="dome2_side", ew="dome2_side", up="dome2_top"),
        prop([13.25, y + 1.5, 3.75], [13.75, y + 2, 4.25], gear, G, ns="plunger", ew="plunger", up="plunger"),
        # Ink pad and the rubber stamp beside it.
        prop([1.25, y, 2.75], [3.75, y + 0.5, 4.75], gear, G, ns="ink_side", ew="ink_end", up="ink_top"),
        prop([1.5, y, 5.5], [3, y + 0.5, 7], gear, G, ns="stamp_base_side", ew="stamp_base_side",
             up="stamp_base_top"),
        prop([2, y + 0.5, 6], [2.5, y + 1.75, 6.5], gear, G, ns="stamp_shaft", ew="stamp_shaft"),
        prop([1.75, y + 1.75, 5.75], [2.75, y + 2.5, 6.75], gear, G, ns="stamp_knob_side", ew="stamp_knob_side",
             up="stamp_knob_top"),
        # The spike of slips.
        prop([12.75, y, 6.75], [14.25, y + 0.5, 8.25], gear, G, ns="spike_base_side", ew="spike_base_side",
             up="spike_base_top"),
        prop([12.5, y + 0.5, 6.5], [14.5, y + 1.5, 8.5], gear, G, ns="slips_side", ew="slips_side", up="slips_top",
             rotation={"origin": [13.5, y, 7.5], "axis": "y", "angle": 22.5}),
        prop([13.25, y + 1.5, 7.25], [13.75, y + 3, 7.75], gear, G, ns="spike", ew="spike", up="spike_tip"),
    ]
    return {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": ref(DIR, "labor_dispatch_side"), "front": ref(DIR, "labor_dispatch_front"),
                     "side": ref(DIR, "labor_dispatch_side"), "back": ref(DIR, "labor_dispatch_back"),
                     "top": ref(DIR, "labor_dispatch_top"), "bottom": ref(DIR, "labor_dispatch_bottom"),
                     "gear": ref(DIR, "labor_dispatch_gear")},
        "elements": elements,
    }


def models():
    return {NAME: model()}


def blockstate():
    return horizontal_blockstate(lambda c: "frostedheart:block/labor_dispatch", legacy_vertical="south")


TEXTURES = {"labor_dispatch_front": front, "labor_dispatch_side": side, "labor_dispatch_back": back,
            "labor_dispatch_top": top, "labor_dispatch_bottom": bottom, "labor_dispatch_gear": gear.draw}
