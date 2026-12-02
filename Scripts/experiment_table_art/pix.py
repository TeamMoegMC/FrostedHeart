"""Small pixel-art helpers for 32×32 block textures (2 pixels per model unit)."""
import random

from PIL import Image

WOOD = ["#3f2913", "#54391f", "#5d4427", "#70522e", "#805d34", "#906b3e", "#a17d4a", "#b38d58"]  # dark → light
IRON = ["#3c3c3c", "#545454", "#696969", "#7b7b7b", "#878787", "#a1a1a1", "#afafaf", "#c8c8c8"]
SLATE = ["#1d2125", "#252a2f", "#2d3338", "#353c42", "#3f474e", "#4b545c", "#5b656e"]
TILE = ["#7d7a71", "#99958a", "#b1ada1", "#c4c0b4", "#d3cfc4", "#e0ddd3", "#ebe9e1"]
BRASS = ["#4a3212", "#6e4c1c", "#91672a", "#b78a3c", "#d6ad55", "#ecd083", "#f7e6b0"]
GLASS = ["#4f7f8c", "#6f9fac", "#93c3cf", "#b7dee6", "#d9f1f5", "#f3fcfd"]
GREEN = ["#1f4f2a", "#2f6e3a", "#46904f", "#69b06f", "#93d197"]
BLUE = ["#1e3a6b", "#2c5594", "#4374bb", "#6c9ad6"]
RED = ["#5e1d1a", "#862c26", "#ad4134", "#cf6550"]
PAPER = ["#9f9277", "#b9ad90", "#d0c6aa", "#e2dac3", "#efe9d7"]
LEATHER = ["#3b1610", "#5a241a", "#7a3324", "#984531"]
INK = "#3a2f27"
CHALK = ["#6f777e", "#8d959b", "#aab1b6"]


def rgba(color, alpha=255):
    if isinstance(color, tuple):
        return color if len(color) == 4 else color + (alpha,)
    return int(color[1:3], 16), int(color[3:5], 16), int(color[5:7], 16), alpha


class Tex:
    def __init__(self, size=32):
        self.size = size
        self.im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        self.px = self.im.load()

    def set(self, x, y, color):
        if 0 <= x < self.size and 0 <= y < self.size:
            self.px[x, y] = rgba(color)

    def get(self, x, y):
        return self.px[x, y]

    def rect(self, x0, y0, x1, y1, color):
        """Fills x0 ≤ x < x1, y0 ≤ y < y1."""
        for y in range(y0, y1):
            for x in range(x0, x1):
                self.set(x, y, color)

    def outline(self, x0, y0, x1, y1, light, dark):
        """A bevel: light along the top and left edge, dark along the bottom and right (x1, y1 exclusive)."""
        for x in range(x0, x1):
            self.set(x, y0, light)
            self.set(x, y1 - 1, dark)
        for y in range(y0, y1):
            self.set(x0, y, light)
            self.set(x1 - 1, y, dark)

    def save(self, path):
        self.im.save(path)


def planks(t, x0, y0, x1, y1, seed, board=8, vertical=False, palette=WOOD, base=4):
    """Oak boards with a dark seam between them, a light bevel on each board, streaky grain and staggered end joints."""
    rnd = random.Random(seed)
    w, h = x1 - x0, y1 - y0
    length, across = (h, w) if vertical else (w, h)

    def put(a, b, color):
        # a runs along the grain, b across it
        if vertical:
            t.set(x0 + b, y0 + a, color)
        else:
            t.set(x0 + a, y0 + b, color)

    b = 0
    index = 0
    while b < across:
        size = min(board, across - b)
        joint = rnd.randrange(4, max(5, length - 4)) if length > 10 else -1
        for k in range(size):
            row = b + k
            for a in range(length):
                if k == size - 1 and b + size < across:
                    color = palette[base - 3]  # seam
                elif k == 0:
                    color = palette[base + 1]  # bevel catching the light
                elif k == size - 2:
                    color = palette[base - 1]
                else:
                    color = palette[base]
                put(a, row, color)
            # grain: streaks along the board
            if 0 < k < size - 2:
                a = rnd.randrange(-6, length)
                while a < length:
                    run = rnd.randrange(2, 7)
                    shade = palette[base - 1] if rnd.random() < 0.65 else palette[base + 1]
                    for i in range(run):
                        if 0 <= a + i < length:
                            put(a + i, row, shade)
                    a += run + rnd.randrange(3, 9)
        if joint > 0:
            for k in range(size - 1):
                put(joint, b + k, palette[base - 2])
            put(joint + 1, b, palette[base + 1])
        b += size
        index += 1


def grain(t, x0, y0, x1, y1, seed, vertical=True, palette=WOOD, base=4):
    """A single piece of wood: no seams, a light edge and a dark edge across the grain, streaks along it."""
    rnd = random.Random(seed)
    w, h = x1 - x0, y1 - y0
    length, across = (h, w) if vertical else (w, h)
    for b in range(across):
        for a in range(length):
            color = palette[base + 1] if b == 0 else palette[base - 1] if b == across - 1 else palette[base]
            if vertical:
                t.set(x0 + b, y0 + a, color)
            else:
                t.set(x0 + a, y0 + b, color)
        if 0 < b < across - 1:
            a = rnd.randrange(-4, length)
            while a < length:
                run = rnd.randrange(2, 6)
                shade = palette[base - 1] if rnd.random() < 0.6 else palette[base + 1]
                for i in range(run):
                    if 0 <= a + i < length:
                        if vertical:
                            t.set(x0 + b, y0 + a + i, shade)
                        else:
                            t.set(x0 + a + i, y0 + b, shade)
                a += run + rnd.randrange(2, 7)


def rivet(t, x, y, palette=IRON):
    t.set(x, y, palette[7])
    t.set(x + 1, y + 1, palette[1])


def plate(t, x0, y0, x1, y1, palette=IRON, mid=4):
    """A flat metal plate with a bevel."""
    t.rect(x0, y0, x1, y1, palette[mid])
    t.outline(x0, y0, x1, y1, palette[mid + 2], palette[mid - 2])


def speckle(t, x0, y0, x1, y1, colors, chance, seed):
    rnd = random.Random(seed)
    for y in range(y0, y1):
        for x in range(x0, x1):
            if rnd.random() < chance:
                t.set(x, y, rnd.choice(colors))
