"""城镇方块的统一外观：输热管与培养箱那一套木板、深色钢框、铜管，加上表示工作状态的信号灯、炉火与结霜。

The town look, shared by every piece so that they read as one family: the oak boards with nail rows, the dark
bevelled steel frames and the copper of the heat pipe and the incubators, with three state cues on top —
the signal lamp, the ember glow of a heated building, and frost on a cold one.

Palettes are sampled from heat_pipe.png and the protein_incubator_* textures; keep new colours on these ramps.
"""
import random

from kit import Tex, lerp

# Dark → light.
OAK = ["#3f2913", "#54391f", "#5d4427", "#70522e", "#805d34", "#906b3e", "#a7844e", "#c79261"]
STEEL = ["#1e1e1e", "#262626", "#2c2c2c", "#363636", "#404040", "#484848", "#525252", "#5a5a5a", "#696969", "#7a7a7a"]
COPPER = ["#361e1b", "#472721", "#613326", "#7c4532", "#9c5638", "#b57043", "#c98a5c"]
EMBER = ["#28140a", "#3a1b0c", "#622c10", "#834418", "#b85a1c", "#e8842c", "#ffc060"]
STONE = ["#4a4a4a", "#555555", "#626262", "#6b6b6b", "#747474", "#7f7f7f", "#878787", "#8f8f8f"]
FROST = ["#7f97a6", "#a3bccb", "#c6dbe6", "#e4f1f7"]
SOOT = ["#151413", "#1c1a18", "#24211e", "#2e2a26"]
BRASS = ["#3d2f14", "#5c4720", "#7d6230", "#9c7d40", "#b99a55", "#d4b872"]
CANVAS = ["#3f3a2c", "#514a38", "#645b45", "#776d54", "#8b8065"]
PAPER = ["#6f6650", "#8c8268", "#a99e80", "#c2b796"]
GLASS = ["#1d2629", "#2a3639", "#3d4d52", "#5a6d72", "#86999d"]

# Signal lamp colours: (dark rim, body, hot spot). The lamp is the one cue every town block shares.
SIGNAL = {
    "off": (GLASS[0], GLASS[2], GLASS[3]),
    "green": ("#1d4a22", "#46b04f", "#c4f5c0"),
    "amber": ("#5c3208", "#f0a020", "#ffe9a8"),
    "red": ("#4a0c08", "#e0381f", "#ffc0a8"),
    "blue": ("#10304a", "#3d8fd6", "#c4e4ff"),
}


def boards(t, x0, y0, x1, y1, seed=0, band=4, nails=True, vertical=False, base=4):
    """Oak boards as on the incubator: bands `band` px wide, a lit edge, grain streaks, a dark seam, a nail row."""
    rnd = random.Random(seed)
    length, across = (y1 - y0, x1 - x0) if vertical else (x1 - x0, y1 - y0)

    def put(a, b, color):
        if vertical:
            t.set(x0 + b, y0 + a, color)
        else:
            t.set(x0 + a, y0 + b, color)

    for b in range(across):
        k = b % band
        row = [OAK[base + 1] if k == 0 else OAK[base - 3] if k == band - 1 else OAK[base]] * length
        if 0 < k < band - 1:
            a = rnd.randrange(-3, 3)
            while a < length:
                run = rnd.randrange(2, 5)
                shade = OAK[base - 1] if rnd.random() < 0.6 else OAK[base + 1]
                for i in range(run):
                    if 0 <= a + i < length:
                        row[a + i] = shade
                a += run + rnd.randrange(2, 5)
        for a, color in enumerate(row):
            put(a, b, color)
        if nails and k == band // 2 and band >= 3:
            for a in range(1 + (b // band) % 2, length - 1, 4):
                put(a, b, OAK[0])


WEATHERED = "#5e5850"  # the grey that old, frost-bleached wood drifts toward


def oak(f, grey=0.0):
    """A colour at position f on the OAK ramp, pulled toward weathered grey by `grey` (0–1).

    Both snap to coarse steps (half a ramp step, a quarter of grey) so the wood keeps crisp pixel-art colours rather
    than a blur of near-identical ones.
    """
    f = max(0.0, min(len(OAK) - 1.0, round(f * 2) / 2))
    grey = round(grey * 4) / 4
    i = int(f)
    c = lerp(OAK[i], OAK[min(len(OAK) - 1, i + 1)], f - i)
    return lerp(c, WEATHERED, grey) if grey else c


def _heights(rnd, across):
    """Board widths of 3–5 px that fill `across`, shuffled so no two neighbours repeat when it can be helped."""
    out, left = [], across
    while left > 5:
        h = rnd.choice((3, 4, 4, 5))
        if left - h in (1, 2):
            h = left - 3 if left - 3 >= 3 else left
        out.append(h)
        left -= h
    if left:
        if left < 3 and out:
            out[-1] += left
        else:
            out.append(left)
    return out


def planks(t, x0, y0, x1, y1, seed=0, nails=True, grime=True, vertical=False, base=4.2, nail_chance=0.8):
    """Salvaged oak planking for the large faces of full blocks, with the variation real boards have.

    Boards are 3–5 px wide and each has its own tone (now and then a greyer, older one); most carry a butt joint at
    a staggered place, the two lengths either side of it differing a little in tone; grain runs in long, low-contrast
    streaks; the top edge is worn in places and the seam under each board is not one flat line; a few boards carry a
    knot; iron nails sit either side of the joints, some weeping rust; grime gathers along the bottom.
    """
    rnd = random.Random(seed)
    length, across = (y1 - y0, x1 - x0) if vertical else (x1 - x0, y1 - y0)
    grid = [[None] * length for _ in range(across)]  # grid[b][a]: b across the boards, a along the grain

    def put(a, b, color):
        if 0 <= a < length and 0 <= b < across:
            grid[b][a] = color

    b0 = 0
    last_base, last_joint = None, None
    for h in _heights(rnd, across):
        tone = base + rnd.choice((-0.9, -0.5, -0.1, 0.3, 0.7))
        if last_base is not None and abs(tone - last_base) < 0.35:
            tone += 0.6 if tone < base else -0.6
        last_base = tone
        grey = rnd.choice((0.0, 0.0, 0.0, 0.15, 0.25))
        joint = None
        if length >= 9 and rnd.random() < 0.8:
            for _ in range(8):
                j = rnd.randrange(3, length - 3)
                if last_joint is None or abs(j - last_joint) >= 4:
                    joint = j
                    break
        last_joint = joint
        cuts = [0] + ([joint] if joint else []) + [length]
        for s in range(len(cuts) - 1):
            a0, a1 = cuts[s], cuts[s + 1]
            seg = tone + (rnd.choice((-0.45, 0.35)) if s else 0.0)
            seg_grey = min(0.4, grey + (rnd.choice((0.0, 0.12)) if s else 0.0))
            for k in range(h):
                for a in range(a0, a1):
                    if k == 0:  # the lit edge, worn back to the body colour here and there
                        c = oak(seg + 0.7, seg_grey) if rnd.random() > 0.25 else oak(seg + 0.25, seg_grey)
                    elif k == h - 1:  # the seam under the board, not one flat line
                        c = oak(seg - 2.7, seg_grey) if rnd.random() > 0.18 else oak(seg - 2.0, seg_grey)
                    else:
                        c = oak(seg, seg_grey)
                    put(a, b0 + k, c)
            # Grain: long, low-contrast streaks on the body rows, now and then stepping to the next row.
            for k in range(1, h - 1):
                a = a0 + rnd.randrange(-2, 3)
                while a < a1:
                    run = rnd.randrange(3, 8)
                    dark = rnd.random() < 0.62
                    c = oak(seg - (0.95 if dark else -0.55), seg_grey)
                    row = k
                    for i in range(run):
                        if a0 <= a + i < a1:
                            put(a + i, b0 + row, c)
                        if h > 3 and i == run // 2 and rnd.random() < 0.25:
                            row = max(1, min(h - 2, row + rnd.choice((-1, 1))))
                    a += run + rnd.randrange(2, 6)
            # A knot in a long enough length of board: a dark eye with the grain swelling round it.
            if h >= 4 and a1 - a0 >= 7 and rnd.random() < 0.3:
                ka, kb = rnd.randrange(a0 + 2, a1 - 2), b0 + rnd.randrange(1, h - 1)
                put(ka, kb, oak(seg - 2.3, seg_grey))
                put(ka + 1, kb, oak(seg - 1.4, seg_grey))
                put(ka - 1, kb, oak(seg - 0.9, seg_grey))
                for nb in (kb - 1, kb + 1):
                    if b0 < nb < b0 + h - 1:
                        put(ka, nb, oak(seg - 0.6, seg_grey))
        if joint:
            for k in range(h - 1):
                put(joint, b0 + k, oak(tone - 2.4, grey))
            put(joint + 1, b0, oak(tone + 1.3, grey))  # end grain catching the light
            # Butt joints are where boards get nailed: a nail each side, some weeping rust down the board.
            if nails and h >= 3:
                mid = b0 + (h - 1) // 2
                for na in (joint - 1, joint + 1):
                    if rnd.random() < nail_chance:
                        put(na, mid, STEEL[3])
                        if rnd.random() < 0.4 and mid + 1 < b0 + h - 1:
                            put(na, mid + 1, lerp(RUST[1], oak(tone, grey), 0.4))
        b0 += h
    if grime:
        for b in range(across):
            weight = max(0.0, (b - (across - 3)) / 3.0) * 0.2
            for a in range(length):
                if weight and grid[b][a] is not None:
                    grid[b][a] = lerp(grid[b][a], SOOT[2], round(weight * rnd.choice((0.7, 1.0, 1.3)) * 10) / 10)
    for b in range(across):
        for a in range(length):
            if grid[b][a] is not None:
                if vertical:
                    t.set(x0 + b, y0 + a, grid[b][a])
                else:
                    t.set(x0 + a, y0 + b, grid[b][a])


RUST = ["#3e2214", "#5e3420", "#7c4a2c"]


def iron_frame(t, x0, y0, x1, y1, seed=0, w=2, shadow=True):
    """A forged iron frame of separate straps round a face, for the big faces of full blocks.

    Each strap has forging runs along its length; its outer edge catches the light from the upper left and its far edge
    falls into shadow, both with breaks; raised rivets stand along it; a riveted plate covers each corner; rust
    gathers where water would, mostly on the bottom strap. With shadow, the straps cast a soft shadow on whatever is
    drawn inside them (draw that first).
    """
    rnd = random.Random(seed)
    tone = (4, 4, 5, 5, 5, 5, 6)

    def strap(cells, lit, dark):
        """cells: [[(x, y) across the strap, outer to inner] along it]; lit/dark: which across index is lit or dark."""
        run_left, c = 0, 5
        for column in cells:
            if run_left <= 0:
                c, run_left = rnd.choice(tone), rnd.randrange(2, 6)
            run_left -= 1
            for i, (x, y) in enumerate(column):
                v = c
                if i == lit:
                    v = 6 if rnd.random() > 0.2 else 5
                elif i == dark:
                    v = 2 if rnd.random() > 0.25 else 3
                t.set(x, y, STEEL[v])

    strap([[(x, y0 + i) for i in range(w)] for x in range(x0, x1)], 0, None)
    strap([[(x, y1 - w + i) for i in range(w)] for x in range(x0, x1)], None, w - 1)
    strap([[(x0 + i, y) for i in range(w)] for y in range(y0 + w, y1 - w)], 0, None)
    strap([[(x1 - w + i, y) for i in range(w)] for y in range(y0 + w, y1 - w)], None, w - 1)
    if shadow:
        for x in range(x0 + w, x1 - w):
            px = t.get(x, y0 + w)
            if px[3]:
                t.set(x, y0 + w, lerp(px[:3], SOOT[1], 0.38))
        for y in range(y0 + w + 1, y1 - w):
            px = t.get(x0 + w, y)
            if px[3]:
                t.set(x0 + w, y, lerp(px[:3], SOOT[1], 0.28))

    def rivet(x, y):
        t.set(x, y, STEEL[8])
        t.set(x + 1, y + 1, STEEL[3])

    for f in (0.36, 0.64):
        along = x0 + int(round((x1 - x0) * f)) + rnd.choice((-1, 0, 0, 1))
        rivet(along, y0)
        rivet(along, y1 - w)
        down = y0 + int(round((y1 - y0) * f)) + rnd.choice((-1, 0, 0, 1))
        rivet(x0, down)
        rivet(x1 - w, down)
    # Corner plates, three pixels square, each with its rivet and a little wear of its own.
    for cx, cy in ((x0, y0), (x1 - 3, y0), (x0, y1 - 3), (x1 - 3, y1 - 3)):
        t.rect(cx, cy, cx + 3, cy + 3, STEEL[5])
        t.hline(cx, cx + 3, cy, STEEL[7])
        t.vline(cx, cy, cy + 3, STEEL[7])
        t.hline(cx, cx + 3, cy + 2, STEEL[2])
        t.vline(cx + 2, cy, cy + 3, STEEL[2])
        t.set(cx + 1, cy + 1, STEEL[9])
    # Rust where water stands, along the bottom strap, and a couple of bright scratches along the top one.
    for _ in range(rnd.randrange(1, 4)):
        x = rnd.randrange(x0 + 3, x1 - 3)
        t.set(x, y1 - w + rnd.randrange(w), lerp(RUST[1], STEEL[4], 0.35 + rnd.random() * 0.3))
    if rnd.random() < 0.5:
        t.set(rnd.randrange(x0 + 4, x1 - 4), y0 + w - 1, STEEL[7])


def plate(t, x0, y0, x1, y1, seed=0, mid=4, rivets=False):
    """A forged iron plate: hammering marks in short runs along it, a lit top and left edge and a dark bottom and right
    edge, each with breaks, and if asked a raised rivet near each end."""
    rnd = random.Random(seed)
    for y in range(y0, y1):
        x = x0
        while x < x1:
            run = rnd.randrange(2, 6)
            t.hline(x, min(x1, x + run), y, STEEL[rnd.choice((mid - 1, mid, mid, mid, mid + 1))])
            x += run
    for x in range(x0, x1):
        if rnd.random() > 0.15:
            t.set(x, y0, STEEL[mid + 2])
        if rnd.random() > 0.15:
            t.set(x, y1 - 1, STEEL[mid - 2])
    for y in range(y0 + 1, y1 - 1):
        if rnd.random() > 0.15:
            t.set(x0, y, STEEL[mid + 1])
        if rnd.random() > 0.15:
            t.set(x1 - 1, y, STEEL[mid - 2])
    if rivets and x1 - x0 >= 6 and y1 - y0 >= 3:
        cy = y0 + (y1 - y0 - 1) // 2
        for x in (x0 + 1, x1 - 3):
            t.set(x, cy, STEEL[min(9, mid + 4)])
            t.set(x + 1, cy + 1, STEEL[mid - 2])


def steel(t, x0, y0, x1, y1, mid=5, bevel=True):
    """A flat steel plate with a one-pixel bevel."""
    t.rect(x0, y0, x1, y1, STEEL[mid])
    if bevel:
        t.outline(x0, y0, x1, y1, STEEL[mid + 2], STEEL[mid - 2])


def frame(t, x0, y0, x1, y1, w=2, mid=5):
    """A steel frame w px wide around (x0, y0)–(x1, y1), leaving its inside untouched."""
    for i in range(w):
        dark, light = (STEEL[mid - 2], STEEL[mid + 2]) if i == 0 else (STEEL[mid - 1], STEEL[mid + 1])
        for x in range(x0 + i, x1 - i):
            t.set(x, y0 + i, light if i == 0 else STEEL[mid])
            t.set(x, y1 - 1 - i, dark if i == 0 else STEEL[mid])
        for y in range(y0 + i, y1 - i):
            t.set(x0 + i, y, light if i == 0 else STEEL[mid])
            t.set(x1 - 1 - i, y, dark if i == 0 else STEEL[mid])
    # The inner lip, in shadow at the top and left, lit at the bottom and right.
    t.hline(x0 + w, x1 - w, y0 + w, STEEL[mid - 3]) if y1 - y0 > 2 * w else None
    t.vline(x0 + w, y0 + w, y1 - w, STEEL[mid - 3]) if x1 - x0 > 2 * w else None


def rivet(t, x, y):
    t.set(x, y, STEEL[8])


def copper_rows(t, x0, y0, x1, y1, vertical=False):
    """A copper pipe seen side on: a highlight, the body and a shadow across its width."""
    across = (x1 - x0) if vertical else (y1 - y0)
    ramp = {1: [COPPER[4]], 2: [COPPER[5], COPPER[3]], 3: [COPPER[5], COPPER[4], COPPER[2]],
            4: [COPPER[6], COPPER[5], COPPER[3], COPPER[2]]}.get(across)
    if ramp is None:
        ramp = [COPPER[6]] + [COPPER[5]] * (across - 3) + [COPPER[3], COPPER[2]]
    for i, color in enumerate(ramp):
        if vertical:
            t.vline(x0 + i, y0, y1, color)
        else:
            t.hline(x0, x1, y0 + i, color)


def copper_end(t, x0, y0, x1, y1):
    """A pipe seen end on: a copper ring with a dark bore."""
    t.rect(x0, y0, x1, y1, COPPER[4])
    t.outline(x0, y0, x1, y1, COPPER[6], COPPER[2])
    if x1 - x0 > 2 and y1 - y0 > 2:
        t.rect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, COPPER[1])


def collar(t, x0, y0, x1, y1, vertical=False):
    """A steel collar round a pipe."""
    steel(t, x0, y0, x1, y1, mid=4)


def frost(t, x0, y0, x1, y1, seed=0, top=2, density=0.55):
    """Rime along the top edge of an area and a few crystals below it, over whatever is drawn there."""
    rnd = random.Random(seed)
    for x in range(x0, x1):
        depth = top if rnd.random() < density else top - 1
        for i in range(depth):
            t.set(x, y0 + i, FROST[3] if i == 0 else FROST[1])
    for _ in range((x1 - x0) * (y1 - y0) // 24):
        t.set(rnd.randrange(x0, x1), rnd.randrange(y0 + top, y1), FROST[2])


def embers(t, x0, y0, x1, y1, lit, seed=0):
    """A grille slot: glowing coals when lit, cold dark ash when not."""
    rnd = random.Random(seed)
    for y in range(y0, y1):
        for x in range(x0, x1):
            depth = (y - y0) / max(1, y1 - y0 - 1)
            if lit:
                color = EMBER[6] if rnd.random() < 0.12 and depth > 0.4 else EMBER[5] if depth > 0.5 else EMBER[4]
                if rnd.random() < 0.15:
                    color = EMBER[3]
            else:
                color = SOOT[2] if rnd.random() < 0.7 else SOOT[1]
                if rnd.random() < 0.1:
                    color = EMBER[1]
            t.set(x, y, color)


def lamp_glass(signal):
    """Region drawer for the glass of a signal lamp: a rim, the body and a hot spot in the upper left."""
    rim, body, hot = SIGNAL[signal]

    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, body)
        if x1 - x0 >= 3 and y1 - y0 >= 3:
            t.outline(x0, y0, x1, y1, body, rim)
        t.set(x0, y0, hot) if (x1 - x0 < 3 or y1 - y0 < 3) else t.set(x0 + 1, y0 + 1, hot)
    return draw


def region(fn, *args, **kwargs):
    """Wraps a material function as a Sheet region drawer."""
    return lambda t, x0, y0, x1, y1: fn(t, x0, y0, x1, y1, *args, **kwargs)


def fill(color):
    return lambda t, x0, y0, x1, y1: t.rect(x0, y0, x1, y1, color)


def bevel(palette, mid, light=1, dark=1):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, palette[mid])
        if x1 - x0 >= 2 and y1 - y0 >= 2:
            t.outline(x0, y0, x1, y1, palette[min(len(palette) - 1, mid + light)], palette[max(0, mid - dark)])
    return draw


def ref(namespace, folder, name):
    return f"{namespace}:block/{folder}/{name}"


def planks_floor():
    """The preview's floor: vertical oak boards."""
    t = Tex()
    boards(t, 0, 0, 16, 16, seed=3, band=4, nails=False, vertical=True, base=3)
    return t.im


def wall_block():
    """The preview's neighbouring wall blocks: plain stone bricks, so wall devices can be judged in place."""
    t = Tex()
    t.rect(0, 0, 16, 16, STONE[4])
    for y in (3, 7, 11, 15):
        t.hline(0, 16, y, STONE[1])
    for row, y0 in enumerate((0, 4, 8, 12)):
        for x in ((7, 15) if row % 2 == 0 else (3, 11)):
            t.vline(x, y0, y0 + 3, STONE[1])
        t.hline(0, 16, y0, STONE[6])
    return t.im


# --- The signal lamp. Every town block shows its state through the same lamp, sampled from one small sheet. ---------

from kit import Sheet  # noqa: E402

LAMPS = Sheet("signal_lamp")
for _signal in SIGNAL:
    LAMPS.add(_signal, 2, 2, lamp_glass(_signal))
    LAMPS.add(_signal + "_3", 3, 3, lamp_glass(_signal))


def _redstone(on):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, REDSTONE_ON if on else REDSTONE_OFF)
        t.set(x0, y0, "#ffc2b0" if on else "#7a2018")
        t.set(x1 - 1, y1 - 1, "#a01810" if on else "#2a0806")
    return draw


# The redstone lamp of signal-giving devices: red means "giving a signal" there, not "fault".
REDSTONE_ON, REDSTONE_OFF = "#ff3b26", "#4a0f0a"
for _size in (2, 3):
    LAMPS.add(f"redstone_on_{_size}", _size, _size, _redstone(True))
    LAMPS.add(f"redstone_off_{_size}", _size, _size, _redstone(False))
# The beacon every town core carries: a steel foot, a 2 × 2 glass and a cap, its glass sampled from the swatches above.
LAMPS.add("beacon_steel_side", 2, 1,
          lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, STEEL[3]), t.set(x0, y0, STEEL[6])))
LAMPS.add("beacon_steel_top", 2, 2,
          lambda t, x0, y0, x1, y1: (t.rect(x0, y0, x1, y1, STEEL[4]), t.set(x0, y0, STEEL[7]),
                                     t.set(x1 - 1, y1 - 1, STEEL[2])))
LAMP_REF = "frostedheart:block/town/signal_lamp"
# Every region of the lamp sheet must be added above: a region added later would repack the sheet under uvs that
# models have already taken.
LIT = {"off": 0, "green": 12, "amber": 12, "red": 12, "blue": 12, "redstone_on": 9, "redstone_off": 0}


def lamp_patch(u0, v0, signal, size=2):
    """A full block's lamp: a patch of a face, size × size pixels at (u0, v0), sampling the lamp sheet."""
    key = (f"{signal}_{size}" if signal.startswith("redstone") or size != 2 else signal)
    return (u0, v0, u0 + size, v0 + size, LIT[signal], "#lamp", LAMPS.uv(key))


def lamp_socket(t, u0, v0, size=2):
    """The dark steel ring a lamp sits in, drawn on the face texture round the patch."""
    t.rect(u0 - 1, v0 - 1, u0 + size + 1, v0 + size + 1, STEEL[2])
    t.set(u0 - 1, v0 - 1, STEEL[6])
    t.set(u0 + size, v0 + size, STEEL[1])


# --- Laboratory materials (experiment table and bench). ------------------------------------------------------------

SLATE = ["#1d2125", "#252a2f", "#2d3338", "#353c42", "#3f474e", "#4b545c"]
TILE = ["#7a776f", "#94918a", "#aeaba2", "#c6c3b9", "#d9d7cf"]
LAB_GLASS = ["#5d8f9a", "#86b6c0", "#b4dde4", "#e2f6f8"]
LIQUID = {"green": ["#2a6b32", "#4caa52"], "blue": ["#2b4f8f", "#4c7fd0"], "red": ["#8a2a22", "#cc4a38"]}
CHALK = "#a7aeb3"


# --- Town core status. ------------------------------------------------------------------------------------------------

STATUS = ("stopped", "limited", "running")
STATUS_SIGNAL = {"stopped": "red", "limited": "amber", "running": "green"}


def beacon(x, y, z, status, sheet_key="#lamp"):
    """The status beacon of a town core, standing on (x, y, z): 2 px of glowing glass under a steel cap.

    Its glass glows red when the building has stopped, amber when it works but is held back, green when it runs —
    the same stamp the building's board shows in its header.
    """
    from kit import prop
    signal = STATUS_SIGNAL[status]
    return [
        prop([x, y, z], [x + 2, y + 2, z + 2], LAMPS, sheet_key, ns=signal, ew=signal, light=LIT[signal]),
        prop([x, y + 2, z], [x + 2, y + 3, z + 2], LAMPS, sheet_key, ns="beacon_steel_side", ew="beacon_steel_side",
             up="beacon_steel_top"),
    ]


def core_blockstate(name, heated):
    """facing × status (× lit for the buildings the heat network warms); up and down borrow south, the old default."""
    from kit import variants
    extra = [("status", list(STATUS))] + ([("lit", ["false", "true"])] if heated else [])
    return variants(lambda c: f"frostedheart:block/{core_model(name, c['status'], c.get('lit') == 'true', heated)}",
                    "horizontal", extra=extra, legacy="south")


def core_model(name, status, warm, heated):
    return f"{name}_{status}" + (("_warm" if warm else "_cold") if heated else "")


def core_states(name, heated):
    """The state strip of a core's preview sheet: every status, and warm and cold for heated buildings."""
    out = []
    for status in STATUS:
        for warm in ((True, False) if heated else (False,)):
            caption = status + ((" warm" if warm else " cold") if heated else "")
            out.append((core_model(name, status, warm, heated), caption))
    return out
