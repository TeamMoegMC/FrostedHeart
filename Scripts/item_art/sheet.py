"""Previews of 16×16 item sprites: a magnified grid, inventory slots at GUI scale 1–3, and the item/generated extrusion.

The extrusion is built the way vanilla's item/generated builds it (a one-pixel-thick slab whose sides follow the
opaque pixels) and rendered by experiment_table_art/preview.py, so it shows roughly how the item sits in hand or on
the ground. Neither view has lighting or ambient occlusion beyond Minecraft's directional face shading.
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "experiment_table_art"))
import preview  # noqa: E402

SLOT = (139, 139, 139, 255)
SLOT_DARK = (55, 55, 55, 255)
SLOT_LIGHT = (255, 255, 255, 255)
PANEL = (198, 198, 198, 255)
BACKGROUND = (40, 42, 46, 255)


def checker(size, cell=8):
    image = Image.new("RGBA", size, (92, 94, 100, 255))
    draw = ImageDraw.Draw(image)
    for y in range(0, size[1], cell):
        for x in range(0, size[0], cell):
            if (x // cell + y // cell) % 2:
                draw.rectangle([x, y, x + cell - 1, y + cell - 1], fill=(112, 114, 120, 255))
    return image


def zoom(sprite, factor=12, grid=True):
    big = sprite.resize((16 * factor, 16 * factor), Image.NEAREST)
    canvas = checker(big.size, factor)
    canvas.alpha_composite(big)
    if grid:
        draw = ImageDraw.Draw(canvas)
        for i in range(0, 16 * factor, factor * 4):
            draw.line([(i, 0), (i, 16 * factor)], fill=(0, 0, 0, 40))
            draw.line([(0, i), (16 * factor, i)], fill=(0, 0, 0, 40))
    return canvas


def slot(sprite, scale):
    """A vanilla inventory slot (18×18 GUI pixels with its bevel) holding the sprite, at a GUI scale."""
    s = Image.new("RGBA", (18, 18), SLOT)
    draw = ImageDraw.Draw(s)
    draw.line([(0, 0), (16, 0)], fill=SLOT_DARK)
    draw.line([(0, 0), (0, 16)], fill=SLOT_DARK)
    draw.line([(1, 17), (17, 17)], fill=SLOT_LIGHT)
    draw.line([(17, 1), (17, 17)], fill=SLOT_LIGHT)
    s.alpha_composite(sprite, (1, 1))
    return s.resize((18 * scale, 18 * scale), Image.NEAREST)


def extrusion(sprite):
    """The item/generated slab: front and back faces of the whole sprite, edge faces wherever a pixel meets air."""
    elements = [{"from": [0, 0, 7.5], "to": [16, 16, 8.5],
                 "faces": {"north": {"texture": "#layer0", "uv": [16, 0, 0, 16]},
                           "south": {"texture": "#layer0", "uv": [0, 0, 16, 16]}}}]
    px = sprite.load()
    solid = lambda x, y: 0 <= x < 16 and 0 <= y < 16 and px[x, y][3] > 0
    for y in range(16):
        for x in range(16):
            if not solid(x, y):
                continue
            faces = {}
            uv = [x, y, x + 1, y + 1]
            if not solid(x, y - 1):
                faces["up"] = {"texture": "#layer0", "uv": uv}
            if not solid(x, y + 1):
                faces["down"] = {"texture": "#layer0", "uv": uv}
            if not solid(x - 1, y):
                faces["west"] = {"texture": "#layer0", "uv": uv}
            if not solid(x + 1, y):
                faces["east"] = {"texture": "#layer0", "uv": uv}
            if faces:
                elements.append({"from": [x, 15 - y, 7.5], "to": [x + 1, 16 - y, 8.5], "faces": faces})
    model = {"elements": elements}
    view = preview.render(model, {"#layer0": sprite}, view=(0.75, -0.45, -1), scale=11, size=(220, 220))
    return view


def contact_sheet(sprites, path, neighbours=()):
    """One row per sprite: magnified, extruded, and slots at GUI scale 1, 2 and 3. Neighbours go in a strip below."""
    row_h = 16 * 12 + 30
    width = 16 * 12 + 12 + 220 + 12 + 18 * 6 + 12 + 300
    strip = 18 * 3 + 30 if neighbours else 0
    sheet = Image.new("RGBA", (width, row_h * len(sprites) + strip + 8), BACKGROUND)
    draw = ImageDraw.Draw(sheet)
    for i, (name, sprite) in enumerate(sprites):
        y = i * row_h + 8
        sheet.alpha_composite(zoom(sprite), (8, y))
        sheet.alpha_composite(extrusion(sprite), (16 * 12 + 20, y - 10))
        x = 16 * 12 + 20 + 220 + 12
        panel = Image.new("RGBA", (18 * 6 + 20, 18 * 3 + 12), PANEL)
        panel.alpha_composite(slot(sprite, 1), (4, 4))
        panel.alpha_composite(slot(sprite, 2), (4 + 18 + 4, 4))
        panel.alpha_composite(slot(sprite, 3), (4 + 18 + 4 + 36 + 4, 4))
        sheet.alpha_composite(panel, (x, y + 40))
        draw.text((x, y + 4), name, fill=(235, 235, 235, 255))
    if neighbours:
        y = row_h * len(sprites) + 8
        draw.text((8, y), "in a row with related items (GUI scale 3):", fill=(200, 200, 200, 255))
        x = 8
        for _name, sprite in neighbours:
            sheet.alpha_composite(slot(sprite, 3), (x, y + 16))
            x += 18 * 3
    sheet.save(path)
    return path
