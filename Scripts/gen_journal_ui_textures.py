#!/usr/bin/env python3
"""Generate pixel-art textures for the Frosted Research journal & laboratory theme (JournalIcons).

    python3 Scripts/gen_journal_ui_textures.py [output_dir]

Writes PNGs to src/main/resources/assets/frostedresearch/textures/gui/journal/ by default.
Uses only Python standard library (struct + zlib) so it runs cleanly in any environment.
Every texture is deterministic (fixed seeds). Replacement art must preserve dimensions and
nine-slice margins documented in the table below (read by JournalIcons.java):

| file            | size   | nine-slice | content                                                         |
|-----------------|--------|------------|-----------------------------------------------------------------|
| cover.png       | 64x64  | 12         | dark walnut leather cover, stitching, gilded brass corner caps  |
| page.png        | 48x48  | 8          | warm rag-parchment page with subtle grain and stacked edges     |
| page_card.png   | 32x32  | 6          | crisp archival index card with sepia border and drop shadow     |
| page_recess.png | 32x32  | 6          | recessed parchment well for search, text inputs, and slots      |
| spine.png       | 24x32  | tile in Y  | open-book center gutter shadow and stitched linen threads       |
| blueprint.png   | 64x64  | 8          | Prussian-blue blueprint drafting well with walnut/brass rim     |
| desk_strip.png  | 48x32  | 6          | inlaid oak/walnut drafting strip for link tray and tools        |
| tab_top.png     | 96x24  | 4 (4x24w)  | top ledger tabs: tucked, hover, active page-merged, white-tint  |
| btn_primary.png | 72x20  | 5 (3x24w)  | verdigris-teal & brass primary button: normal, hover, disabled  |
| btn_paper.png   | 72x20  | 5 (3x24w)  | archival paper-tag secondary button: normal, hover, disabled    |
| btn_danger.png  | 72x20  | 5 (3x24w)  | antique crimson danger/confirm button: normal, hover, disabled  |
| stamp_rect.png  | 32x16  | 4          | white-ink archival rubber-stamp border (tinted in Java)         |
| bar.png         | 16x16  | 3 (2x8h)   | brass-rimmed gauge track (y 0..7) and white fill (y 8..15)      |
| slot.png        | 24x24  | 4          | recessed specimen mount with brass corner L-brackets            |
| pins.png        | 32x8   | - (4x8x8)  | four 8x8 pushpins: crimson, teal, brass, slate                  |
| emblems.png     | 128x32 | - (8x2x16) | 16 bespoke 16x16 emblems for kinds, subtypes, tools, labs       |
| mini_icons.png  | 96x12  | - (8x1x12) | 8 crisp 12x12 micro UI icons (search, filter, checks, site...)  |
"""
import math
import os
import random
import struct
import sys
import zlib

OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
    os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources',
    'assets', 'frostedresearch', 'textures', 'gui', 'journal')

# Palette: Winter Scholar's Brass-Bound Field Ledger
LEATHER_OUT = (30, 19, 12)
LEATHER_DARK = (46, 30, 20)
LEATHER_MID = (70, 47, 31)
LEATHER_LIGHT = (98, 68, 45)
LEATHER_STITCH = (152, 118, 76)

BRASS_OUT = (72, 50, 18)
BRASS_DARK = (130, 95, 38)
BRASS_MID = (188, 146, 66)
BRASS_HIGH = (238, 210, 130)

PAGE_BASE = (240, 231, 209)
PAGE_WARM = (232, 221, 195)
PAGE_EDGE = (180, 160, 126)
PAGE_STACK_1 = (218, 205, 176)
PAGE_STACK_2 = (192, 176, 144)
PAGE_SHADOW = (146, 126, 94)

CARD_BASE = (249, 244, 232)
CARD_EDGE = (184, 168, 138)
CARD_HILITE = (255, 252, 244)

WELL_BASE = (226, 215, 190)
WELL_TOP = (160, 142, 112)
WELL_BOT = (246, 240, 224)

BLUE_OUT = (16, 27, 35)
BLUE_DARK = (24, 41, 52)
BLUE_MID = (32, 54, 68)
BLUE_GRID = (47, 77, 96)

DESK_DARK = (52, 34, 20)
DESK_MID = (86, 58, 34)
DESK_LIGHT = (118, 82, 50)

TEAL_OUT = (20, 50, 46)
TEAL_DARK = (32, 78, 72)
TEAL_MID = (48, 112, 104)
TEAL_LIGHT = (70, 142, 132)

CRIMSON_OUT = (68, 22, 18)
CRIMSON_DARK = (118, 38, 30)
CRIMSON_MID = (158, 56, 46)
CRIMSON_LIGHT = (194, 84, 70)

INK = (40, 31, 22)
MUTED = (112, 96, 74)
GOLD = (214, 166, 64)
CYAN_GLASS = (166, 220, 226)
WHITE = (255, 255, 255)


def clamp(v):
    return max(0, min(255, int(round(v))))


def shade(color, delta):
    return (clamp(color[0] + delta), clamp(color[1] + delta), clamp(color[2] + delta))


def blend(c1, c2, t):
    return (
        clamp(c1[0] * (1 - t) + c2[0] * t),
        clamp(c1[1] * (1 - t) + c2[1] * t),
        clamp(c1[2] * (1 - t) + c2[2] * t),
    )


def periodic_noise(seed, px, py=None):
    py = py or px
    rng = random.Random(seed)
    grid = [[rng.uniform(-1.0, 1.0) for _ in range(px)] for _ in range(py)]
    return lambda x, y: grid[y % py][x % px]


class Canvas:
    def __init__(self, w, h, fill=(0, 0, 0, 0)):
        self.w = w
        self.h = h
        self.data = bytearray(w * h * 4)
        if fill != (0, 0, 0, 0):
            r, g, b, a = fill
            row = bytes([r, g, b, a]) * w
            for y in range(h):
                self.data[y * w * 4:(y + 1) * w * 4] = row

    def put(self, x, y, color, alpha=255):
        if 0 <= x < self.w and 0 <= y < self.h:
            i = (y * self.w + x) * 4
            if len(color) == 4:
                r, g, b, a = color
            else:
                r, g, b = color
                a = alpha
            self.data[i] = clamp(r)
            self.data[i + 1] = clamp(g)
            self.data[i + 2] = clamp(b)
            self.data[i + 3] = clamp(a)

    def over(self, x, y, color, alpha=255):
        if not (0 <= x < self.w and 0 <= y < self.h):
            return
        i = (y * self.w + x) * 4
        sr, sg, sb = color[:3]
        sa = (color[3] if len(color) == 4 else alpha) / 255.0
        dr, dg, db, da = self.data[i], self.data[i + 1], self.data[i + 2], self.data[i + 3] / 255.0
        oa = sa + da * (1.0 - sa)
        if oa <= 1e-6:
            return
        self.data[i] = clamp((sr * sa + dr * da * (1.0 - sa)) / oa)
        self.data[i + 1] = clamp((sg * sa + dg * da * (1.0 - sa)) / oa)
        self.data[i + 2] = clamp((sb * sa + db * da * (1.0 - sa)) / oa)
        self.data[i + 3] = clamp(oa * 255.0)

    def rect(self, x, y, w, h, color, alpha=255):
        for yy in range(y, y + h):
            for xx in range(x, x + w):
                self.put(xx, yy, color, alpha)

    def hline(self, x, y, w, color, alpha=255):
        for xx in range(x, x + w):
            self.put(xx, y, color, alpha)

    def vline(self, x, y, h, color, alpha=255):
        for yy in range(y, y + h):
            self.put(x, yy, color, alpha)

    def frame(self, x, y, w, h, color, alpha=255):
        self.hline(x, y, w, color, alpha)
        self.hline(x, y + h - 1, w, color, alpha)
        self.vline(x, y, h, color, alpha)
        self.vline(x + w - 1, y, h, color, alpha)

    def draw_glyph(self, ox, oy, rows, palette):
        for dy, line in enumerate(rows):
            for dx, ch in enumerate(line):
                if ch in palette:
                    self.put(ox + dx, oy + dy, palette[ch])

    def save_png(self, path):
        def chunk(tag, payload):
            return struct.pack('!I', len(payload)) + tag + payload + struct.pack('!I',
                                                                                 zlib.crc32(tag + payload) & 0xFFFFFFFF)

        raw = bytearray()
        stride = self.w * 4
        for y in range(self.h):
            raw.append(0)
            raw.extend(self.data[y * stride:(y + 1) * stride])
        ihdr = struct.pack('!IIBBBBB', self.w, self.h, 8, 6, 0, 0, 0)
        png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', ihdr) + chunk(b'IDAT', zlib.compress(bytes(raw), 9)) + chunk(
            b'IEND', b'')
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, 'wb') as f:
            f.write(png)


def save(canvas, name):
    path = os.path.join(OUT, name)
    canvas.save_png(path)
    print(f'wrote {name} ({canvas.w}x{canvas.h})')


def brass_corner(c, cx, cy, sx, sy):
    """Draw an 11x11 gilded brass L-corner protector anchored at outer corner (cx, cy) growing inward by (sx, sy)."""
    # L-bracket thickness 4px along arms, 6x6 solid cap at corner with diagonal inner chamfer
    for dy in range(10):
        for dx in range(10):
            in_arm = dx < 4 or dy < 4 or (dx + dy < 9)
            if not in_arm:
                continue
            x = cx + dx * sx
            y = cy + dy * sy
            outer_edge = dx == 0 or dy == 0
            inner_edge = (dx == 3 and dy >= 4) or (dy == 3 and dx >= 4) or (
                        dx + dy == 8 and dx >= 3 and dy >= 3) or dx == 9 or dy == 9
            if outer_edge:
                col = BRASS_OUT
            elif inner_edge:
                col = BRASS_OUT
            elif dx == 1 or dy == 1:
                col = BRASS_HIGH if (sx > 0 or sy > 0) else BRASS_MID
            elif dx == 2 or dy == 2:
                col = BRASS_MID
            else:
                col = BRASS_DARK
            c.put(x, y, col)
    # Corner bevel & rivet
    c.put(cx, cy, (0, 0, 0, 0))
    c.put(cx + sx, cy + sy, BRASS_OUT)
    # Rivet dot at (3, 3) inward
    rx, ry = cx + 3 * sx, cy + 3 * sy
    c.put(rx, ry, BRASS_HIGH)
    c.put(rx + sx, ry + sy, BRASS_OUT)
    # Small rivets near tips
    c.put(cx + 7 * sx, cy + 2 * sy, BRASS_HIGH)
    c.put(cx + 2 * sx, cy + 7 * sy, BRASS_HIGH)


def gen_cover():
    c = Canvas(64, 64)
    pebble = periodic_noise(101, 40, 40)
    grain = periodic_noise(102, 20, 20)
    for y in range(64):
        for x in range(64):
            v = pebble((x - 12) % 40, (y - 12) % 40) * 6 + grain((x - 12) % 20, (y - 12) % 20) * 4
            col = shade(LEATHER_MID, v)
            # Subtle inner darkening near borders
            dist = min(x, y, 63 - x, 63 - y)
            if dist == 0:
                col = LEATHER_OUT
            elif dist == 1:
                col = LEATHER_DARK
            elif dist == 2:
                col = LEATHER_LIGHT if (x == 2 or y == 2) else LEATHER_DARK
            elif dist == 3:
                col = shade(col, 6 if (x == 3 or y == 3) else -8)
            c.put(x, y, col)

    # Gold-linen saddle stitching along x/y = 5 and 58 (skipping brass corners)
    for i in range(12, 52):
        if i % 4 in (0, 1):
            c.put(i, 5, LEATHER_STITCH)
            c.put(i, 58, LEATHER_STITCH)
            c.put(5, i, LEATHER_STITCH)
            c.put(58, i, LEATHER_STITCH)
        elif i % 4 == 2:
            c.put(i, 5, LEATHER_DARK)
            c.put(i, 58, LEATHER_DARK)
            c.put(5, i, LEATHER_DARK)
            c.put(58, i, LEATHER_DARK)

    # Inner recessed bed where the open parchment pages sit (subtle dark rim at dist 8..9)
    for i in range(9, 55):
        c.put(i, 9, LEATHER_DARK)
        c.put(i, 54, LEATHER_LIGHT)
        c.put(9, i, LEATHER_DARK)
        c.put(54, i, LEATHER_LIGHT)

    # Gilded brass corners
    brass_corner(c, 0, 0, 1, 1)
    brass_corner(c, 63, 0, -1, 1)
    brass_corner(c, 0, 63, 1, -1)
    brass_corner(c, 63, 63, -1, -1)
    save(c, 'cover.png')


def gen_page():
    c = Canvas(48, 48)
    fiber = periodic_noise(201, 32, 32)
    warmth = periodic_noise(202, 16, 16)
    for y in range(48):
        for x in range(48):
            v = fiber((x - 8) % 32, (y - 8) % 32) * 3.5 + warmth((x - 8) % 16, (y - 8) % 16) * 2.5
            col = shade(PAGE_BASE, v)
            # Layered page stack on left, right, and bottom
            if x == 0 or x == 47 or y == 0 or y == 47:
                col = PAGE_SHADOW
            elif y == 46:
                col = PAGE_STACK_2
            elif y == 45:
                col = PAGE_STACK_1
            elif x == 1 or x == 46:
                col = PAGE_STACK_2
            elif x == 2 or x == 45:
                col = PAGE_STACK_1
            elif x == 3 or x == 44 or y == 1 or y == 44:
                col = PAGE_EDGE
            elif y == 2:
                col = shade(col, 6)
            elif x == 4 or x == 43 or y == 43:
                col = shade(col, -5)
            c.put(x, y, col)
    # Soft corner notch
    for cx, cy in ((0, 0), (47, 0), (0, 47), (47, 47)):
        c.put(cx, cy, (0, 0, 0, 0))
    save(c, 'page.png')


def gen_page_card():
    c = Canvas(32, 32)
    grain = periodic_noise(211, 20, 20)
    # Outer 1px bottom/right drop shadow occupies x=31, y=31
    for y in range(31):
        for x in range(31):
            v = grain((x - 6) % 20, (y - 6) % 20) * 2.5
            col = shade(CARD_BASE, v)
            if x == 0 or y == 0 or x == 30 or y == 30:
                col = CARD_EDGE
            elif x == 1 or y == 1:
                col = CARD_HILITE
            elif x == 29 or y == 29:
                col = shade(CARD_BASE, -8)
            c.put(x, y, col)
    # Drop shadow
    for x in range(2, 32):
        c.put(x, 31, (64, 50, 32, 90))
    for y in range(2, 31):
        c.put(31, y, (64, 50, 32, 90))
    # Subtle cut top-left/top-right corners
    c.put(0, 0, (0, 0, 0, 0))
    c.put(30, 0, (0, 0, 0, 0))
    c.put(0, 30, (0, 0, 0, 0))
    save(c, 'page_card.png')


def gen_page_recess():
    c = Canvas(32, 32)
    grain = periodic_noise(221, 20, 20)
    for y in range(32):
        for x in range(32):
            v = grain((x - 6) % 20, (y - 6) % 20) * 2.5
            col = shade(WELL_BASE, v)
            if x == 0 or y == 0:
                col = WELL_TOP
            elif x == 31 or y == 31:
                col = WELL_BOT
            elif x == 1 or y == 1:
                col = shade(WELL_BASE, -16)
            elif x == 30 or y == 30:
                col = shade(WELL_BASE, 10)
            c.put(x, y, col)
    save(c, 'page_recess.png')


def gen_spine():
    c = Canvas(24, 32)
    # Center gutter crease around x=11..12, soft page curve gradient fading smoothly to alpha=0 at x=0 and x=23
    for y in range(32):
        for x in range(24):
            dist = abs(x - 11.5)
            # Smooth bell curve shadow
            if dist <= 1.0:
                alpha = 185
                col = (54, 40, 26)
            elif dist <= 2.5:
                alpha = 128
                col = (88, 68, 44)
            elif dist <= 5.0:
                t = (dist - 2.5) / 2.5
                alpha = int(round(105 * (1 - t) + 42 * t))
                col = (118, 96, 66)
            elif dist <= 10.5:
                t = (dist - 5.0) / 5.5
                alpha = int(round(42 * (1 - t) * (1 - t)))
                col = (138, 118, 86)
            else:
                alpha = 0
                col = (0, 0, 0)
            if alpha > 0:
                c.put(x, y, col, alpha)
    # Linen binding thread stitches at y = 6..9 and y = 22..25
    for sy in (6, 22):
        for dy in range(4):
            c.put(11, sy + dy, (212, 198, 168), 210 if dy in (1, 2) else 150)
            c.put(12, sy + dy, (172, 154, 122), 200 if dy in (1, 2) else 140)
        c.put(11, sy - 1, (44, 30, 18), 180)
        c.put(12, sy + 4, (44, 30, 18), 180)
    save(c, 'spine.png')


def gen_blueprint():
    c = Canvas(64, 64)
    noise = periodic_noise(301, 48, 48)
    for y in range(64):
        for x in range(64):
            v = noise((x - 8) % 48, (y - 8) % 48) * 3.0
            col = shade(BLUE_MID, v)
            # Subtle 16px drafting grid inside the 48x48 center tile
            gx = (x - 8) % 16
            gy = (y - 8) % 16
            if gx == 0 or gy == 0:
                col = blend(col, BLUE_GRID, 0.55)
            # Frame borders (0..4)
            dist = min(x, y, 63 - x, 63 - y)
            if dist == 0:
                col = LEATHER_OUT
            elif dist == 1:
                col = BRASS_DARK if (x == 1 or y == 1) else LEATHER_DARK
            elif dist == 2:
                col = BLUE_OUT
            elif dist == 3:
                col = BLUE_DARK if (x == 3 or y == 3) else shade(BLUE_MID, 8)
            c.put(x, y, col)
    # Brass corner ticks inside the blueprint border
    for cx, cy, sx, sy in ((2, 2, 1, 1), (61, 2, -1, 1), (2, 61, 1, -1), (61, 61, -1, -1)):
        for i in range(5):
            c.put(cx + i * sx, cy, BRASS_MID)
            c.put(cx, cy + i * sy, BRASS_MID)
        c.put(cx + sx, cy + sy, BRASS_HIGH)
    save(c, 'blueprint.png')


def gen_desk_strip():
    c = Canvas(48, 32)
    grain = periodic_noise(401, 36, 20)
    for y in range(32):
        for x in range(48):
            v = grain((x - 6) % 36, (y - 6) % 20) * 7 + math.sin(((x - 6) / 36.0) * math.pi * 4 + y * 0.4) * 3
            col = shade(DESK_MID, v)
            if y == 0 or x == 0 or x == 47 or y == 31:
                col = DESK_DARK
            elif y == 1:
                col = (38, 24, 14)
            elif y == 2 or x == 1:
                col = shade(DESK_MID, -16)
            elif y == 30 or x == 46:
                col = DESK_LIGHT
            c.put(x, y, col)
    # Four tiny brass corner studs
    for rx, ry in ((3, 3), (44, 3), (3, 28), (44, 28)):
        c.put(rx, ry, BRASS_HIGH)
        c.put(rx + 1, ry + 1, BRASS_OUT)
    save(c, 'desk_strip.png')


def gen_tab_top():
    # 4 variants side by side, each 24x24, 9-slice margin 4:
    # 0: tucked inactive tab (darker bottom seam)
    # 1: hovered tucked tab
    # 2: active raised tab (merges cleanly into PAGE_BASE at bottom!)
    # 3: white tintable ribbon cap (top 4px white bar for colored ribbon strips, rest transparent)
    c = Canvas(96, 24)
    grain = periodic_noise(501, 16, 16)
    configs = [
        (0, (206, 192, 162), (144, 126, 98), (222, 210, 184), True),
        (24, (226, 214, 188), (154, 134, 102), (242, 234, 214), True),
        (48, PAGE_BASE, PAGE_EDGE, CARD_HILITE, False),
    ]
    for ox, base, border, hi, tucked in configs:
        for y in range(24):
            for x in range(24):
                # Rounded top corners (2px cut)
                if (x == 0 and y < 2) or (x == 23 and y < 2) or (y == 0 and (x == 1 or x == 22)):
                    continue
                v = grain((x - 4) % 16, (y - 4) % 16) * 2.5
                col = shade(base, v)
                is_top = (y == 0) or (y == 1 and (x == 1 or x == 22))
                is_side = (x == 0 and y >= 2) or (x == 23 and y >= 2)
                if is_top or is_side:
                    col = border
                elif y == 1 or (y == 2 and (x == 1 or x == 22)):
                    col = hi
                elif x == 1:
                    col = shade(col, 6)
                elif x == 22:
                    col = shade(col, -8)
                if tucked:
                    if y == 23:
                        col = (118, 100, 74)
                    elif y == 22:
                        col = shade(col, -16)
                c.put(ox + x, y, col)
    # Slot 3 (x=72..95): white tintable bookmark ribbon (clean beveled top band, used tinted on top of tabs)
    for y in range(24):
        for x in range(24):
            if (x == 0 and y < 2) or (x == 23 and y < 2) or (y == 0 and (x == 1 or x == 22)):
                continue
            if y < 5 and 1 <= x <= 22:
                col = (255, 255, 255) if y == 1 else (232, 232, 232) if y in (2, 3) else (196, 196, 196)
                c.put(72 + x, y, col)
    save(c, 'tab_top.png')


def gen_button_sheet(name, states, seed):
    """3 states x 24x20 side-by-side (72x20), 9-slice margin 5."""
    c = Canvas(72, 20)
    noise = periodic_noise(seed, 14, 10)
    for idx, (border, top_hi, body, bot_sh, brass_dots) in enumerate(states):
        ox = idx * 24
        for y in range(20):
            for x in range(24):
                # 1px chamfered corners
                if (x in (0, 23)) and (y in (0, 19)):
                    continue
                v = noise((x - 5) % 14, (y - 5) % 10) * 2.5
                col = shade(body, v)
                if x == 0 or x == 23 or y == 0 or y == 19:
                    col = border
                elif (x in (1, 22)) and (y in (1, 18)):
                    col = border
                elif y == 1:
                    col = top_hi
                elif y == 18:
                    col = bot_sh
                elif x == 1:
                    col = blend(col, top_hi, 0.5)
                elif x == 22:
                    col = blend(col, bot_sh, 0.5)
                c.put(ox + x, y, col)
        if brass_dots:
            for dx, dy in ((2, 2), (21, 2), (2, 17), (21, 17)):
                c.put(ox + dx, dy, brass_dots)
    save(c, name)


def gen_buttons():
    # Primary: Verdigris-teal & brass rivets
    gen_button_sheet('btn_primary.png', [
        (TEAL_OUT, TEAL_LIGHT, TEAL_MID, TEAL_DARK, BRASS_MID),
        (TEAL_OUT, (108, 176, 166), (62, 134, 124), TEAL_DARK, BRASS_HIGH),
        ((126, 118, 102), (186, 178, 160), (170, 162, 144), (146, 138, 122), None),
    ], 601)
    # Secondary Paper Tag: warm archival off-white card button
    gen_button_sheet('btn_paper.png', [
        (CARD_EDGE, CARD_HILITE, (246, 239, 222), (214, 200, 172), (194, 178, 146)),
        (BRASS_DARK, (255, 252, 245), (252, 246, 232), (222, 206, 174), BRASS_MID),
        ((186, 176, 154), (228, 220, 202), (222, 214, 194), (204, 194, 174), None),
    ], 602)
    # Danger / Confirm: Antique wax crimson
    gen_button_sheet('btn_danger.png', [
        (CRIMSON_OUT, CRIMSON_LIGHT, CRIMSON_MID, CRIMSON_DARK, BRASS_MID),
        (CRIMSON_OUT, (220, 114, 98), (182, 68, 56), CRIMSON_DARK, BRASS_HIGH),
        ((130, 114, 106), (186, 172, 164), (172, 158, 150), (148, 134, 126), None),
    ], 603)


def gen_stamp_rect():
    c = Canvas(32, 16)
    rng = random.Random(701)
    for y in range(16):
        for x in range(32):
            if (x in (0, 31)) and (y in (0, 15)):
                continue
            outer = x == 0 or x == 31 or y == 0 or y == 15
            inner = ((x == 2 or x == 29) and 2 <= y <= 13) or ((y == 2 or y == 13) and 2 <= x <= 29)
            if outer:
                # Crisp archival rubber-stamp outer frame with subtle organic dry-ink variation
                alpha = rng.randint(195, 245) if rng.random() > 0.06 else 140
                c.put(x, y, WHITE, alpha)
            elif inner:
                # Crisp double-rule inner hairline frame
                alpha = rng.randint(130, 175) if rng.random() > 0.08 else 90
                c.put(x, y, WHITE, alpha)
            elif 3 <= x <= 28 and 3 <= y <= 12:
                # Subtle translucent ink wash inside the stamp box
                c.put(x, y, WHITE, 18)
    save(c, 'stamp_rect.png')


def gen_bar():
    c = Canvas(16, 16)
    # Top half (y=0..7): Brass-rimmed recessed gauge track
    for y in range(8):
        for x in range(16):
            if (x in (0, 15)) and (y in (0, 7)):
                continue
            if y == 0 or x == 0:
                col = (114, 96, 68)
            elif y == 7 or x == 15:
                col = (232, 222, 198)
            elif y == 1:
                col = (176, 160, 132)
            elif y == 6:
                col = (214, 202, 176)
            else:
                col = (196, 184, 156)
            c.put(x, y, col)
    # Bottom half (y=8..15): White tintable glossy bar fill
    for y in range(8, 16):
        for x in range(16):
            if (x in (0, 15)) and (y in (8, 15)):
                continue
            ry = y - 8
            if ry == 0 or ry == 7 or x == 0 or x == 15:
                col = (185, 185, 185)
            elif ry == 1 or ry == 2:
                col = (255, 255, 255)
            elif ry == 6:
                col = (205, 205, 205)
            else:
                col = (234, 234, 234)
            c.put(x, y, col)
    save(c, 'bar.png')


def gen_slot():
    c = Canvas(24, 24)
    grain = periodic_noise(801, 16, 16)
    for y in range(24):
        for x in range(24):
            v = grain((x - 4) % 16, (y - 4) % 16) * 2.5
            col = shade(WELL_BASE, v)
            if x == 0 or y == 0:
                col = WELL_TOP
            elif x == 23 or y == 23:
                col = WELL_BOT
            elif x == 1 or y == 1:
                col = shade(WELL_BASE, -18)
            elif x == 22 or y == 22:
                col = shade(WELL_BASE, 10)
            c.put(x, y, col)
    # Gilded brass corner photo-mount L-brackets (3px)
    for cx, cy, sx, sy in ((0, 0, 1, 1), (23, 0, -1, 1), (0, 23, 1, -1), (23, 23, -1, -1)):
        for i in range(4):
            c.put(cx + i * sx, cy, BRASS_DARK if i == 3 else BRASS_MID)
            c.put(cx, cy + i * sy, BRASS_DARK if i == 3 else BRASS_MID)
        c.put(cx, cy, BRASS_OUT)
        c.put(cx + sx, cy + sy, BRASS_HIGH)
    save(c, 'slot.png')


def gen_pins():
    c = Canvas(32, 8)
    colors = [
        (CRIMSON_OUT, CRIMSON_MID, (236, 140, 128)),
        (TEAL_OUT, TEAL_MID, (132, 206, 196)),
        (BRASS_OUT, BRASS_MID, BRASS_HIGH),
        (BLUE_OUT, (64, 114, 152), (144, 194, 228)),
    ]
    for idx, (dark, mid, hi) in enumerate(colors):
        ox = idx * 8
        # Drop shadow
        c.put(ox + 4, 6, (40, 28, 16, 120))
        c.put(ox + 5, 5, (40, 28, 16, 120))
        c.put(ox + 5, 6, (40, 28, 16, 90))
        # Pin head 5x5 centered at (3,3)
        for dy in range(-2, 3):
            for dx in range(-2, 3):
                if abs(dx) == 2 and abs(dy) == 2:
                    continue
                x, y = ox + 3 + dx, 3 + dy
                if abs(dx) == 2 or abs(dy) == 2:
                    c.put(x, y, dark)
                elif dx == -1 and dy == -1:
                    c.put(x, y, hi)
                else:
                    c.put(x, y, mid)
        c.put(ox + 2, 2, WHITE, 220)
    save(c, 'pins.png')


def gen_emblems():
    """16 bespoke 16x16 pixel emblems on a 128x32 atlas (8 columns x 2 rows)."""
    c = Canvas(128, 32)
    P = {
        'o': INK,
        'b': BRASS_DARK,
        'B': BRASS_MID,
        'H': BRASS_HIGH,
        't': TEAL_DARK,
        'T': TEAL_MID,
        'L': TEAL_LIGHT,
        'c': CRIMSON_DARK,
        'C': CRIMSON_MID,
        'R': CRIMSON_LIGHT,
        'p': PAGE_EDGE,
        'P': PAGE_BASE,
        'W': CARD_HILITE,
        'g': CYAN_GLASS,
        'G': (102, 168, 182),
        'w': LEATHER_MID,
        'd': LEATHER_DARK,
        'y': (244, 204, 88),
        'Y': (255, 240, 170),
        's': (112, 120, 128),
        'S': (168, 176, 184),
    }

    # 0: Observation - Brass Magnifying Lens
    obs = [
        "....bbbb........",
        "..bbBBBBbb......",
        ".bBHGGGGHBb.....",
        ".bBGWgggGBb.....",
        "bBGWgGGggGBb....",
        "bBGggGGGgGBb....",
        "bBGGGGgggGBb....",
        ".bBGGGGGGbb.....",
        ".bBHBBBBBb......",
        "..bbBBBBbb......",
        "....bbbb.bBb....",
        "..........bBb...",
        "...........dwd..",
        "............dwd.",
        ".............dd.",
        "................",
    ]
    # 1: Idea - Radiant Lantern Spark + Quill Tip
    idea = [
        ".......Y........",
        "....y..y..y.....",
        ".....y.Y.y......",
        "......bHb.......",
        "....bbYHYbb.....",
        "...bBYWWWYBb....",
        "...bBYWYWYBb....",
        "...bBYyYyYBb....",
        "....bByyyBb.....",
        ".....bBBBb......",
        ".....bTTTb......",
        "....bBTTTBb.....",
        ".....bBBBb......",
        "......bbb.......",
        ".......o........",
        "................",
    ]
    # 2: Result - Wax-Sealed Archival Scroll
    result = [
        "....pppppppppp..",
        "...pWWWWWWWWWWp.",
        "..pWPPPPPPPPPPWp",
        "..pWPtttttPPPWp.",
        "..pWPPPPPPPPPPp.",
        "..pWPttttttPPp..",
        "..pWPPPPPPPPp...",
        "..pWPPccCPPPp...",
        "..pWPCcRCPPp....",
        "..pWPPcCCPPp....",
        "..pWPPc.cPPp....",
        "..pWPPc..cp.....",
        ".pWWPPPPPPp.....",
        ".pPPPPPPpp......",
        "..pppppp........",
        "................",
    ]
    # 3: Research - Brass-Bound Research Folio
    research = [
        "..ddddddddddd...",
        ".dBwwwwwwwwwBd..",
        ".dwwwWWWWWwwwd..",
        ".dwwWPPPPPWwwd..",
        ".dwwWPtttPWwwd..",
        ".dwwWPPPPPWwwd..",
        ".dwwWPPBPPWwwd..",
        ".dwwWPBHBPWwwd..",
        ".dwwWPPBPPWwwd..",
        ".dwwWPPPPPWwwd..",
        ".dwwwWWWWWwwwd..",
        ".dBwwwwwwwwwBd..",
        ".ddPPPPPPPPPPd..",
        "..dppppppppppd..",
        "...dddddddddd...",
        "................",
    ]
    # 4: Hint - Golden Crescent & Inkwell Feather
    hint = [
        ".........yy.....",
        ".......yyYY.....",
        "......yYY.......",
        ".....yYY........",
        ".....yY.....W...",
        ".....yY....WW...",
        ".....yYY..WPP...",
        "......yYYWPp....",
        ".......yypp.....",
        "........pp.y....",
        ".......pp.......",
        "......bBb.......",
        ".....bTTBb......",
        ".....bTTBb......",
        "......bbb.......",
        "................",
    ]
    # 5: Link - Interlocking Brass Rings
    link = [
        "................",
        "................",
        "....bbbb........",
        "..bbBHHBbb......",
        ".bBHbbbbHBb.....",
        ".bBb....bBb.....",
        ".bBb..bbBHHBbb..",
        ".bBHbbBHbbbbHBb.",
        "..bbBHHBb...bBb.",
        "....bbbb....bBb.",
        "......bBHbbbHBb.",
        ".......bbBHHBbb.",
        ".........bbbb...",
        "................",
        "................",
        "................",
    ]
    # 6: Tools (抄录台) - Quill & Paper
    tools = [
        "...........WW...",
        "..........WWP...",
        "..pppppp.WPP....",
        ".pWWWWWWWPp.....",
        ".pWPPPPPPp......",
        ".pWPttttPp......",
        ".pWPPPPppP......",
        ".pWPttppPP......",
        ".pWPPppPPP......",
        ".pWPpoPPPP......",
        ".pWPPPPPPP......",
        ".pWPPttttP......",
        ".pWPPPPPPP......",
        "..pppppppp......",
        "................",
        "................",
    ]
    # 7: Drawing Desk (绘图台) - Compass & Set Square
    desk = [
        ".......bB.......",
        "......bHBb......",
        ".......bB.......",
        "......bBBb......",
        ".....bB..Bb.....",
        ".....bB..Bb.....",
        "....bBbbbbBb....",
        "....bB....Bb....",
        "...bB..TT..Bb...",
        "...bB..T.T.Bb...",
        "..bB...T..T.Bb..",
        "..s....T...T.s..",
        "..s....TTTTTTs..",
        "................",
        "................",
        "................",
    ]
    # 8: Finding - Compass Rose Star
    finding = [
        ".......b........",
        "......bHb.......",
        "......bHb.......",
        ".....bBHBb......",
        "...s.bBHBb.s....",
        "....sbBHBbs.....",
        "..bbbBHWBBbbb...",
        ".bHHHHWWWHHHHb..",
        "..bbbBHWBBbbb...",
        "....sbBHBbs.....",
        "...s.bBHBb.s....",
        ".....bBHBb......",
        "......bBb.......",
        "......bBb.......",
        ".......b........",
        "................",
    ]
    # 9: Design - Blueprint Square & Line
    design = [
        ".tttttttttttttt.",
        ".tLLGGGGGGGGLLt.",
        ".tLGBBBBBBGGGLt.",
        ".tLGBWWWWBBGGLt.",
        ".tLGBWGGWBBGGLt.",
        ".tLGBWGGWBBGGLt.",
        ".tLGBWWWWBBGGLt.",
        ".tLGBBBBBBGGGLt.",
        ".tLGGGGGGGBGGLt.",
        ".tLGGWWWGGGBGLt.",
        ".tLGGGGGGGGGBLt.",
        ".tLLGGGGGGGGLLt.",
        ".tttttttttttttt.",
        "................",
        "................",
        "................",
    ]
    # 10: Construction - Masonry Arch
    construction = [
        "................",
        ".....ssSSss.....",
        "...ssSBBBBSSs...",
        "..sSSbBHHBbSSs..",
        ".sSSsbbBBbbsSSs.",
        ".sSss......ssSs.",
        ".sSSs......sSSs.",
        ".sSss......ssSs.",
        ".sSSs......sSSs.",
        ".sSss......ssSs.",
        ".sSSs......sSSs.",
        "sSSSSs....sSSSSs",
        "sdddds....sdddds",
        "................",
        "................",
        "................",
    ]
    # 11: Procedure - Brass Gear
    procedure = [
        "......bBBb......",
        "......bHHb......",
        "..bb..bBBb..bb..",
        ".bHBbbBBBBbbBHb.",
        "..bBBBBHHBBBBb..",
        "...bBBbbbbBBb...",
        "bb.bBb....bBb.bb",
        "bHBbBb....bBbBHb",
        "bb.bBb....bBb.bb",
        "...bBBbbbbBBb...",
        "..bBBBBBBBBBBb..",
        ".bHBbbBBBBbbBHb.",
        "..bb..bBBb..bb..",
        "......bBBb......",
        "......bbbb......",
        "................",
    ]
    # 12: Prototype - Calibrated Gauge / Alembic
    prototype = [
        ".....bbbbbb.....",
        "...bbBHHHHBbb...",
        "..bBHWWWWWWBbb..",
        ".bBHWPPPPPPWBbb.",
        ".bBWPPRPPPPPWBb.",
        ".bBWPPPRPPPPWBb.",
        ".bBWPPPPRPPPWBb.",
        ".bBWPPPPBPPPWBb.",
        ".bBWPPPPPPPPWBb.",
        "..bBHWWWWWWBbb..",
        "...bbBBBBBBbb...",
        ".....bbbbbb.....",
        "......bBBb......",
        "....bbbBBbbb....",
        "................",
        "................",
    ]
    # 13: Locked / Unknown - Brass Padlock
    locked = [
        ".....ssssss.....",
        "....sSssssSs....",
        "....sS....Ss....",
        "....sS....Ss....",
        "....sS....Ss....",
        "..bbBBBBBBBBbb..",
        ".bBHHHHHHHHHHBb.",
        ".bBHHHHHHHHHHBb.",
        ".bBBBBbooBBBBBb.",
        ".bBBBBbooBBBBBb.",
        ".bBBBBbooBBBBBb.",
        ".bBBBBboBBBBBBb.",
        ".bBBBBBBBBBBBBb.",
        "..bbbbbbbbbbbb..",
        "................",
        "................",
    ]
    # 14: Experiment - Laboratory Flask
    experiment = [
        ".....bbbbbb.....",
        "......sSSs......",
        "......sWWs......",
        "......sWWs......",
        ".....sWggWs.....",
        "....sWggggWs....",
        "...sWggLLggWs...",
        "..sWgLLLLLLgWs..",
        ".sWgLLTLLTLLgWs.",
        ".sWgTTTTTTTTgWs.",
        ".sWgTTTTTTTTgWs.",
        "..sWTTTTTTTTWs..",
        "...sSSSSSSSSs...",
        "....ssssssss....",
        "................",
        "................",
    ]
    # 15: Institute / Labor - Clockwork & Quill Seal
    institute = [
        "......pppp......",
        "....ppWWWWpp....",
        "...pWWBBBBWWp...",
        "..pWBbPPPPbBWp..",
        "..pWBPPBBPPBWp..",
        ".pWWBPPBBPPBWWp.",
        ".pWWBPPBBPPBWWp.",
        ".pWWBPPBBBBBWp..",
        "..pWBPPPPPPBWp..",
        "..pWWBBBBBBWWp..",
        "...pWWWWWWWWp...",
        "....ppWWWWpp....",
        "......pppp......",
        "................",
        "................",
        "................",
    ]

    grid = [
        obs, idea, result, research, hint, link, tools, desk,
        finding, design, construction, procedure, prototype, locked, experiment, institute,
    ]
    for idx, glyph in enumerate(grid):
        ox = (idx % 8) * 16
        oy = (idx // 8) * 16
        c.draw_glyph(ox, oy, glyph, P)
    save(c, 'emblems.png')


def gen_mini_icons():
    """8 crisp 12x12 micro UI icons on a 96x12 strip."""
    c = Canvas(96, 12)
    P = {
        'o': INK,
        'm': MUTED,
        'b': BRASS_DARK,
        'B': BRASS_MID,
        'H': BRASS_HIGH,
        't': TEAL_MID,
        'g': (47, 118, 62),
        'p': PAGE_BASE,
        'W': CARD_HILITE,
    }
    # 0: Search magnifier
    search = [
        "............",
        "...mmm......",
        "..mWWWm.....",
        ".mWWpWWm....",
        ".mWpppWm....",
        ".mWWpWWm....",
        "..mWWWm.....",
        "...mmmm.....",
        "......mm....",
        ".......mm...",
        "........m...",
        "............",
    ]
    # 1: Filter funnel
    funnel = [
        "............",
        ".mmmmmmmmmm.",
        ".mWWWWWWWWm.",
        "..mmWWWWmm..",
        "...mmWWmm...",
        "....mWWm....",
        "....mWWm....",
        "....mWWm....",
        "....mWWm....",
        ".....mm.....",
        "............",
        "............",
    ]
    # 2: Checkbox empty
    chk_off = [
        "............",
        ".bbbbbbbbbb.",
        ".bWWWWWWWWb.",
        ".bWppppppWb.",
        ".bWppppppWb.",
        ".bWppppppWb.",
        ".bWppppppWb.",
        ".bWppppppWb.",
        ".bWppppppWb.",
        ".bWWWWWWWWb.",
        ".bbbbbbbbbb.",
        "............",
    ]
    # 3: Checkbox checked
    chk_on = [
        "............",
        ".bbbbbbbbbb.",
        ".bWWWWWWWWb.",
        ".bWpppppggb.",
        ".bWppppggWb.",
        ".bWggpggpWb.",
        ".bWpgGgpWWb.",
        ".bWppggppWb.",
        ".bWppppppWb.",
        ".bWWWWWWWWb.",
        ".bbbbbbbbbb.",
        "............",
    ]
    # 4: Stack / Folder group icon
    stack = [
        "............",
        "..bbbbbb....",
        ".bBBBBBBbbb.",
        ".bHHHHHHHHb.",
        ".bBBBBBBBBb.",
        ".bBBBBBBBBb.",
        ".bBBBBBBBBb.",
        ".bBBBBBBBBb.",
        ".bBBBBBBBBb.",
        "..bbbbbbbb..",
        "............",
        "............",
    ]
    # 5: Fit graph brackets
    fit = [
        "............",
        ".mmmm..mmmm.",
        ".m........m.",
        ".m..m..m..m.",
        ".m........m.",
        "............",
        "............",
        ".m........m.",
        ".m..m..m..m.",
        ".m........m.",
        ".mmmm..mmmm.",
        "............",
    ]
    # 6: History hourglass
    history = [
        "............",
        "..bbbbbbbb..",
        "...mWWWWm...",
        "...mWBBWm...",
        "....mBBm....",
        ".....mm.....",
        "....mWWm....",
        "...mWBBWm...",
        "...mBBBBm...",
        "..bbbbbbbb..",
        "............",
        "............",
    ]
    # 7: Experiment site 3D cube outline
    cube = [
        "............",
        "....mmmm....",
        "..mm....mm..",
        ".m..mmmm..m.",
        ".m.m....m.m.",
        ".m.m.tt.m.m.",
        ".m.m.tt.m.m.",
        ".m.m....m.m.",
        ".m..mmmm..m.",
        "..mm....mm..",
        "....mmmm....",
        "............",
    ]
    P['G'] = (72, 154, 88)
    for idx, glyph in enumerate([search, funnel, chk_off, chk_on, stack, fit, history, cube]):
        c.draw_glyph(idx * 12, 0, glyph, P)
    save(c, 'mini_icons.png')


def main():
    gen_cover()
    gen_page()
    gen_page_card()
    gen_page_recess()
    gen_spine()
    gen_blueprint()
    gen_desk_strip()
    gen_tab_top()
    gen_buttons()
    gen_stamp_rect()
    gen_bar()
    gen_slot()
    gen_pins()
    gen_emblems()
    gen_mini_icons()


if __name__ == '__main__':
    main()
