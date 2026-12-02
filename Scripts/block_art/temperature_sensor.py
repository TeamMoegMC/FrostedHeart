"""Temperature sensor: a thermostat on a cast-iron plinth — a steel case with a round dial, a mercury thermometer and a
red indicator lamp on top that lights while the sensor gives a signal, a set-point knob and, at the back, the copper
coil of the sensing bulb.

The case is centred in both x and z so that opposite faces sample the same columns of their elevation texture.
"""
import math

from kit import (STEEL, IRON, BRASS, COPPER, CREAM, GLASS, RED, BLUE, REDSTONE, BLACK, INK, Tex, Sheet, box, face,
                 prop, plate, rivet, disc, line, hline, vline, tread, fill_region, bevel_region, strip_region, ref,
                 horizontal_blockstate, lerp)

NAME = "temperature_sensor"
DIR = "temperature_sensor"
PREVIEWS = [("temperature_sensor", False), ("temperature_sensor_on", True)]

# Rows of the elevation textures: the plinth is y 0–1.5 (rows 29–31), the case y 1.5–12 (rows 8–28).
CASE_X = (2.5, 13.5)
CASE_Z = (4.5, 11.5)
CASE_TOP = 12


def px(v):
    return int(round(v * 2))


def plinth_edge(t):
    """The plinth's edge, rows 29–31, across the whole width."""
    for x in range(2, 30):
        t.set(x, 29, STEEL[4])
        t.set(x, 30, STEEL[2])
        t.set(x, 31, STEEL[1])
    t.set(2, 29, STEEL[5])
    t.set(29, 30, STEEL[1])


def case_panel(t, x0, x1):
    """The case's sheet steel between columns x0 and x1, rows 8–28: a lit top edge, a shaded foot, corner rivets."""
    t.rect(x0, 8, x1, 29, STEEL[4])
    for x in range(x0, x1):
        t.set(x, 8, STEEL[6])
        t.set(x, 9, STEEL[5])
        t.set(x, 27, STEEL[3])
        t.set(x, 28, STEEL[1])
    for y in range(8, 29):
        t.set(x0, y, STEEL[6])
        t.set(x1 - 1, y, STEEL[2])
    # A brass band around the case just above its foot.
    for x in range(x0, x1):
        t.set(x, 25, BRASS[4])
        t.set(x, 26, BRASS[2])
    for x, y in ((x0 + 1, 10), (x1 - 3, 10), (x0 + 1, 23), (x1 - 3, 23)):
        rivet(t, x, y, STEEL)


def front():
    t = Tex()
    plinth_edge(t)
    # A small brass plate on the plinth's edge, under the dial.
    plate(t, 12, 29, 20, 32, palette=BRASS, mid=3)
    for x in (14, 15, 17, 18):
        t.set(x, 30, BRASS[1])
    case_panel(t, px(CASE_X[0]), px(CASE_X[1]))
    return t


def side():
    t = Tex()
    plinth_edge(t)
    x0, x1 = px(CASE_Z[0]), px(CASE_Z[1])
    case_panel(t, x0, x1)
    # Louvres: dark slots with a lit lip under each.
    for y in (12, 15, 18, 21):
        for x in range(x0 + 3, x1 - 3):
            t.set(x, y, STEEL[0])
            t.set(x, y + 1, STEEL[6])
    return t


def back():
    t = Tex()
    plinth_edge(t)
    x0, x1 = px(CASE_X[0]), px(CASE_X[1])
    case_panel(t, x0, x1)
    # A screwed inspection plate behind the coil.
    plate(t, x0 + 4, 11, x1 - 4, 23, palette=STEEL, mid=3)
    for x, y in ((x0 + 5, 12), (x1 - 6, 12), (x0 + 5, 21), (x1 - 6, 21)):
        t.set(x, y, STEEL[7])
    return t


def top():
    t = Tex()
    # The plinth: diamond tread plate, a bevel and four bolts.
    tread(t, 2, 2, 30, 30, STEEL, base=2)
    t.outline(2, 2, 30, 30, STEEL[4], STEEL[1])
    for x, y in ((3, 3), (27, 3), (3, 27), (27, 27)):
        t.rect(x, y, x + 2, y + 2, STEEL[4])
        t.set(x, y, STEEL[6])
        t.set(x + 1, y + 1, STEEL[1])
    # The case's lid, with a raised seam across it and the brass band showing at its edge.
    x0, x1, z0, z1 = px(CASE_X[0]), px(CASE_X[1]), px(CASE_Z[0]), px(CASE_Z[1])
    t.rect(x0, z0, x1, z1, STEEL[5])
    t.outline(x0, z0, x1, z1, STEEL[7], STEEL[2])
    for x in range(x0 + 1, x1 - 1):
        t.set(x, 16, STEEL[3])
        t.set(x, 17, STEEL[6])
    # Shadows the case throws on the plinth, towards the south and east.
    for x in range(x0, x1 + 1):
        t.set(x, z1, STEEL[0])
    for z in range(z0 + 1, z1 + 1):
        t.set(x1, z, STEEL[0])
    return t


def bottom():
    t = Tex()
    t.rect(0, 0, 32, 32, IRON[2])
    t.rect(2, 2, 30, 30, IRON[3])
    t.outline(2, 2, 30, 30, IRON[1], IRON[4])
    return t


# --- The gear sheet: dial, lamp, thermometer, knob, coil, terminal. -------------------------------------------------

gear = Sheet("gear")


def draw_dial(t, x0, y0, x1, y1):
    """An 18 px dial: brass bezel, cream face, a cold-to-hot band, ticks, a needle and a red set-point mark."""
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    disc(t, cx, cy, 9.0, BRASS[2])
    disc(t, cx - 0.4, cy - 0.4, 8.4, BRASS[4])
    disc(t, cx, cy, 8.0, BRASS[3])
    disc(t, cx, cy, 7.0, CREAM[1])
    disc(t, cx, cy, 6.6, CREAM[4])
    # The band runs from 220° (cold, lower left) over the top to −40° (hot, lower right).
    for step in range(0, 61):
        ang = math.radians(220 - step * 260 / 60)
        f = step / 60
        color = lerp(BLUE[2], "#d9d2b8", f * 2) if f < 0.5 else lerp("#d9d2b8", RED[2], (f - 0.5) * 2)
        for r in (5.2, 5.8):
            t.set(int(cx + math.cos(ang) * r), int(cy - math.sin(ang) * r), color)
    for step in range(0, 7):
        ang = math.radians(220 - step * 260 / 6)
        t.set(int(cx + math.cos(ang) * 4.4), int(cy - math.sin(ang) * 4.4), INK)
    # Set point at 115°, needle at 60°.
    ang = math.radians(115)
    t.set(int(cx + math.cos(ang) * 6.3), int(cy - math.sin(ang) * 6.3), REDSTONE[4])
    t.set(int(cx + math.cos(ang) * 5.4), int(cy - math.sin(ang) * 5.4), REDSTONE[3])
    ang = math.radians(60)
    line(t, cx - 0.5, cy - 0.5, cx - 0.5 + math.cos(ang) * 5.2, cy - 0.5 - math.sin(ang) * 5.2, BLACK[0])
    t.rect(int(cx) - 1, int(cy) - 1, int(cx) + 1, int(cy) + 1, BRASS[5])
    t.set(int(cx), int(cy), BRASS[1])
    # Glare on the glass.
    for x, y in ((x0 + 5, y0 + 4), (x0 + 4, y0 + 5), (x0 + 6, y0 + 4)):
        t.set(x, y, CREAM[5])


gear.add("dial", 9, 9, draw_dial)
for n in (9, 7, 5):
    gear.add(f"rim_h{n}", n, 1, strip_region(BRASS, 3))
    gear.add(f"rim_v{n}", 1, n, strip_region(BRASS, 3, vertical=True))


def draw_jewel(lit, top=False):
    """The pilot lamp's red lens: lit, a glowing core with a pale hot spot; dark, a deep red with one glint."""

    def draw(t, x0, y0, x1, y1):
        if lit:
            t.rect(x0, y0, x1, y1, "#ff3324")
            t.set(x0, y0, "#ffd0c4")
            if top:
                t.set(x0 + 1, y0 + 1, "#ff8a70")
        else:
            t.rect(x0, y0, x1, y1, REDSTONE[2])
            t.set(x0, y0, REDSTONE[4])
            t.set(x1 - 1, y1 - 1, REDSTONE[0])

    return draw


gear.add("jewel_side_off", 1.5, 1, draw_jewel(False))
gear.add("jewel_side_on", 1.5, 1, draw_jewel(True))
gear.add("jewel_top_off", 1.5, 1.5, draw_jewel(False, True))
gear.add("jewel_top_on", 1.5, 1.5, draw_jewel(True, True))
gear.add("socket_side", 2, 0.5, fill_region(BRASS[2]))
gear.add("bezel_side", 2.5, 0.75, strip_region(BRASS, 4))
gear.add("bezel_top", 2.5, 2.5, bevel_region(BRASS, 3))


def draw_scale(t, x0, y0, x1, y1):
    """The thermometer's scale board: cream enamel, ticks down both edges, a brass rim."""
    t.rect(x0, y0, x1, y1, CREAM[4])
    t.outline(x0, y0, x1, y1, BRASS[4], BRASS[2])
    for y in range(y0 + 2, y1 - 1, 2):
        t.set(x0 + 1, y, INK)
        t.set(x1 - 2, y, INK)


gear.add("scale", 2, 4.5, draw_scale)
gear.add("scale_edge", 0.5, 4.5, fill_region(BRASS[2]))
gear.add("scale_top", 2, 0.5, fill_region(BRASS[4]))


def draw_tube(t, x0, y0, x1, y1):
    """The thermometer's glass, 1 unit wide and 3.5 tall: a red column below row 3, a scale on the left pixel."""
    for y in range(y0, y1):
        filled = y >= y0 + 3
        t.set(x0, y, GLASS[4])
        t.set(x0 + 1, y, REDSTONE[4] if filled else GLASS[2])
    t.set(x0 + 1, y0 + 3, REDSTONE[5])
    for y in range(y0 + 1, y1 - 1, 2):
        t.set(x0, y, GLASS[1])


gear.add("tube", 1, 3.5, draw_tube)
gear.add("tube_top", 1, 1, fill_region(GLASS[3]))
gear.add("bulb", 1.5, 1, fill_region(REDSTONE[3]))
gear.add("bulb_top", 1.5, 1.5, fill_region(REDSTONE[4]))
gear.add("foot_side", 2, 0.5, fill_region(BRASS[2]))
gear.add("foot_top", 2, 2, bevel_region(BRASS, 3))
gear.add("tcap_side", 1.5, 0.5, fill_region(BRASS[4]))
gear.add("tcap_top", 1.5, 1.5, bevel_region(BRASS, 4, 1, 1))


def draw_knob_face(t, x0, y0, x1, y1):
    """The set-point knob seen end on: knurled brass, a white index line."""
    t.rect(x0, y0, x1, y1, BRASS[3])
    t.outline(x0, y0, x1, y1, BRASS[5], BRASS[1])
    t.set(x0 + 1, y0 + 1, CREAM[5])
    t.set(x0 + 2, y0 + 1, CREAM[5])


def draw_knurl(t, x0, y0, x1, y1):
    for y in range(y0, y1):
        for x in range(x0, x1):
            t.set(x, y, BRASS[4] if (x + y) % 2 else BRASS[2])


gear.add("knob_face", 2, 2, draw_knob_face)
gear.add("knurl_v", 1, 2, draw_knurl)


def draw_coil(t, x0, y0, x1, y1):
    """The capillary coil: four copper turns with daylight between them, joined at alternate ends."""
    for i in range(4):
        y = y0 + 1 + i * 3
        hline(t, x0 + 1, x1 - 1, y, COPPER[5])
        hline(t, x0 + 1, x1 - 1, y + 1, COPPER[3])
        end = x1 - 2 if i % 2 == 0 else x0 + 1
        if i < 3:
            vline(t, end, y + 1, y + 4, COPPER[4])
    # The clamps holding it to the case.
    for x in (x0 + 3, x1 - 4):
        vline(t, x, y0, y1, STEEL[5])


gear.add("coil", 8, 6.5, draw_coil)
gear.add("coil_edge", 8, 0.5, fill_region(COPPER[2]))
gear.add("coil_end", 0.5, 6.5, fill_region(COPPER[2]))


def draw_terminal(t, x0, y0, x1, y1):
    """The output terminal: a black block, two brass screws, a red lead leaving downwards."""
    t.rect(x0, y0, x1, y1, BLACK[2])
    t.outline(x0, y0, x1, y1, BLACK[3], BLACK[0])
    hline(t, x0 + 1, x1 - 1, y0 + 2, BLACK[1])


gear.add("terminal", 3, 2, draw_terminal)
gear.add("terminal_edge", 1, 2, fill_region(BLACK[1]))


def draw_terminal_top(t, x0, y0, x1, y1):
    t.rect(x0, y0, x1, y1, BLACK[3])
    t.set(x0, y0 + 1, BRASS[5])
    t.set(x0 + 1, y0 + 1, BRASS[3])
    t.set(x0, y1 - 2, BRASS[5])
    t.set(x0 + 1, y1 - 2, BRASS[3])


gear.add("terminal_top", 1, 3, draw_terminal_top)
gear.add("lead", 1, 1.5, strip_region(REDSTONE, 3, vertical=True))
gear.add("lead_end", 1, 1, fill_region(REDSTONE[2]))


def model(lit):
    T = "#gear"
    on = "on" if lit else "off"
    light = 15 if lit else None
    cx0, cx1 = CASE_X
    cz0, cz1 = CASE_Z
    elements = [
        # Plinth and case.
        box([1, 0, 1], [15, 1.5, 15], {"north": face("#front"), "south": face("#back"), "west": face("#side"),
                                       "east": face("#side"), "up": face("#top"),
                                       "down": face("#bottom", cull="down")}),
        box([cx0, 1.5, cz0], [cx1, CASE_TOP, cz1], {"north": face("#front"), "south": face("#back"),
                                                    "west": face("#side"), "east": face("#side"),
                                                    "up": face("#top")}),
        # The dial: a face set flush with the front of a stepped brass rim, which reads as round from any side.
        box([3.5, 2.5, 3.5], [12.5, 11.5, 3.5], {"north": face(T, gear.uv("dial"))}),
        prop([3.5, 4.5, 3.5], [12.5, 9.5, 4.5], gear, T, up="rim_h9", down="rim_h9", west="rim_v5", east="rim_v5"),
        prop([4.5, 3.5, 3.5], [11.5, 10.5, 4.5], gear, T, up="rim_h7", down="rim_h7", west="rim_v7", east="rim_v7"),
        prop([5.5, 2.5, 3.5], [10.5, 11.5, 4.5], gear, T, up="rim_h5", down="rim_h5", west="rim_v9", east="rim_v9"),
        # Pilot lamp: a brass socket and bezel holding a red lens.
        prop([4.5, CASE_TOP, 7], [6.5, CASE_TOP + 0.5, 9], gear, T, ns="socket_side", ew="socket_side"),
        prop([4.25, CASE_TOP + 0.5, 6.75], [6.75, CASE_TOP + 1.25, 9.25], gear, T, ns="bezel_side", ew="bezel_side",
             up="bezel_top"),
        prop([4.75, CASE_TOP + 1.25, 7.25], [6.25, CASE_TOP + 2.25, 8.75], gear, T, ns=f"jewel_side_{on}",
             ew=f"jewel_side_{on}", up=f"jewel_top_{on}", light=light),
        # Thermometer: brass foot, scale board, red bulb, glass tube, brass cap.
        prop([9.5, CASE_TOP, 7], [11.5, CASE_TOP + 0.5, 9], gear, T, ns="foot_side", ew="foot_side", up="foot_top"),
        prop([9.5, CASE_TOP + 0.5, 8.5], [11.5, CASE_TOP + 5, 9], gear, T, ns="scale", ew="scale_edge",
             up="scale_top"),
        prop([9.75, CASE_TOP + 0.5, 7.25], [11.25, CASE_TOP + 1.5, 8.75], gear, T, ns="bulb", ew="bulb",
             up="bulb_top"),
        prop([10, CASE_TOP + 1.5, 7.5], [11, CASE_TOP + 5, 8.5], gear, T, ns="tube", ew="tube"),
        prop([9.75, CASE_TOP + 5, 7.25], [11.25, CASE_TOP + 5.5, 8.75], gear, T, ns="tcap_side", ew="tcap_side",
             up="tcap_top", down="tcap_top"),
        # Set-point knob on the east side, output terminal and its lead on the west.
        prop([cx1, 6, 7], [cx1 + 1, 8, 9], gear, T, east="knob_face", ns="knurl_v", up="knurl_v", down="knurl_v"),
        prop([cx0 - 1, 3, 6.5], [cx0, 5, 9.5], gear, T, west="terminal", ns="terminal_edge", up="terminal_top"),
        prop([cx0 - 1, 1.5, 8.5], [cx0, 3, 9.5], gear, T, west="lead", ns="lead"),
        # Sensing coil on the back.
        prop([4, 3, cz1], [12, 9.5, cz1 + 0.5], gear, T, south="coil", up="coil_edge", down="coil_edge",
             ew="coil_end"),
    ]
    return {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": ref(DIR, "side"), "front": ref(DIR, "front"), "side": ref(DIR, "side"),
                     "back": ref(DIR, "back"), "top": ref(DIR, "top"), "bottom": ref(DIR, "bottom"),
                     "gear": ref(DIR, "gear")},
        "elements": elements,
    }


def models():
    return {"temperature_sensor": model(False), "temperature_sensor_on": model(True)}


def blockstate():
    return horizontal_blockstate(lambda c: "frostedheart:block/temperature_sensor" + (
        "_on" if c["powered"] == "true" else ""), extra=[("powered", ["false", "true"])])


TEXTURES = {"front": front, "side": side, "back": back, "top": top, "bottom": bottom, "gear": gear.draw}
