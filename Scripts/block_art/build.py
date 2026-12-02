"""Frosted Heart 方块的像素贴图与模型：温度传感器和城镇建筑核心方块。用 Pillow 逐像素绘制，模型 JSON 由代码生成。

Pixel textures and block models of Frosted Heart blocks — the temperature sensor and the town building cores — drawn
pixel by pixel with Pillow, with the model, blockstate and item model JSON generated alongside:

    python3 Scripts/block_art/build.py              # every piece and overview.png into build/art-preview/block_art/
    python3 Scripts/block_art/build.py house mine   # only these pieces
    python3 Scripts/block_art/build.py --install    # also write the assets into the mod

Each piece is a module here with NAME, DIR, TEXTURES, models() and blockstate(); see kit.py for the shared tools and
temperature_sensor.py for an example. Every model faces north; the blockstates turn it to the facing property. Previews
are orthographic with Minecraft's directional face shading and no ambient occlusion, on a spruce floor, so the result
still wants a look in game.
"""
import importlib
import json
import shutil
import sys
from pathlib import Path

from PIL import Image, ImageDraw

import kit

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
OUT = ROOT / "build" / "art-preview" / "block_art"
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "frostedheart"
NOT_PIECES = {"kit", "build"}

# Front-left, front-right, back-right and nearly straight-on; the model faces north.
VIEWS = [(1, -0.75, 1), (-1, -0.75, 1), (-1, -0.75, -1), (0.2, -0.5, 1)]


def pieces(names):
    found = sorted(p.stem for p in HERE.glob("*.py") if p.stem not in NOT_PIECES)
    for name in names or found:
        module = importlib.import_module(name)
        if hasattr(module, "NAME"):
            yield module


def textures_of(model, folder):
    images = {}
    for key, ref in model["textures"].items():
        if ref.startswith("#"):
            continue
        images["#" + key] = Image.open(folder / (ref.split(":")[1].removeprefix("block/") + ".png")).convert("RGBA")
    return images


def build(piece):
    tex_dir = OUT / "textures" / piece.DIR
    tex_dir.mkdir(parents=True, exist_ok=True)
    (OUT / "models").mkdir(parents=True, exist_ok=True)
    for texture, draw in piece.TEXTURES.items():
        draw().save(tex_dir / f"{texture}.png")
    models = piece.models()
    for name, model in models.items():
        scales = {k: v.size[0] / 32 for k, v in textures_of(model, OUT / "textures").items()}
        for problem in kit.check_density(model, scales):
            print(f"  {name}: {problem}")
        (OUT / "models" / f"{name}.json").write_text(json.dumps(model, indent=2) + "\n", encoding="utf-8")
    floor = kit.floor_texture()
    rows = []
    for name, lit in getattr(piece, "PREVIEWS", [(piece.NAME, False)]):
        model = models[name]
        images = textures_of(model, OUT / "textures")
        views = [kit.render(model, images, view=v, scale=12, size=(360, 360), floor=floor, lit=lit) for v in VIEWS]
        # How it reads from a few blocks away: small, then blown back up without smoothing.
        far = kit.render(model, images, view=VIEWS[0], scale=3, size=(90, 90), floor=floor, lit=lit)
        views.append(far.resize((180, 180), Image.NEAREST))
        rows.append(views)
    tex = [Image.open(tex_dir / f"{t}.png").resize((160, 160), Image.NEAREST) for t in piece.TEXTURES]
    width = max(360 * 4 + 190, 170 * len(tex))
    sheet = Image.new("RGBA", (width, 360 * len(rows) + 190), (40, 42, 46, 255))
    for r, views in enumerate(rows):
        for i, view in enumerate(views):
            sheet.paste(view, (i * 360, r * 360))
    draw = ImageDraw.Draw(sheet)
    for i, (image, texture) in enumerate(zip(tex, piece.TEXTURES)):
        sheet.paste(image, (i * 170 + 4, 360 * len(rows) + 4), image)
        draw.text((i * 170 + 4, 360 * len(rows) + 168), texture[-24:], fill=(200, 200, 200, 255))
    sheet.save(OUT / f"{piece.NAME}-sheet.png")
    print(OUT / f"{piece.NAME}-sheet.png")
    return models


def install(piece, models):
    tex_dir = ASSETS / "textures" / "block" / piece.DIR
    tex_dir.mkdir(parents=True, exist_ok=True)
    for texture in piece.TEXTURES:
        shutil.copyfile(OUT / "textures" / piece.DIR / f"{texture}.png", tex_dir / f"{texture}.png")
    for name in models:
        shutil.copyfile(OUT / "models" / f"{name}.json", ASSETS / "models" / "block" / f"{name}.json")
    state = json.dumps(piece.blockstate(), indent=2) + "\n"
    (ASSETS / "blockstates" / f"{piece.NAME}.json").write_text(state, encoding="utf-8")
    item = {"parent": f"frostedheart:block/{getattr(piece, 'ITEM_MODEL', piece.NAME)}"}
    (ASSETS / "models" / "item" / f"{piece.NAME}.json").write_text(json.dumps(item, indent=2) + "\n",
                                                                   encoding="utf-8")


def overview(built):
    """Every piece from the front left and from the back right, side by side, to compare them as one family."""
    floor = kit.floor_texture()
    cells = []
    for piece, models in built:
        model = models[piece.NAME]
        images = textures_of(model, OUT / "textures")
        cells.append((piece.NAME, [kit.render(model, images, view=v, scale=9, size=(270, 270), floor=floor)
                                   for v in (VIEWS[0], VIEWS[2])]))
    sheet = Image.new("RGBA", (270 * len(cells), 270 * 2 + 18), (40, 42, 46, 255))
    draw = ImageDraw.Draw(sheet)
    for i, (name, views) in enumerate(cells):
        for j, view in enumerate(views):
            sheet.paste(view, (i * 270, j * 270))
        draw.text((i * 270 + 6, 270 * 2 + 3), name, fill=(220, 220, 220, 255))
    sheet.save(OUT / "overview.png")
    print(OUT / "overview.png")


def main():
    names = [a for a in sys.argv[1:] if not a.startswith("--")]
    built = []
    for piece in pieces(names):
        models = build(piece)
        built.append((piece, models))
        if "--install" in sys.argv:
            install(piece, models)
    if len(built) > 1:
        overview(built)
    if "--install" in sys.argv:
        print(f"installed into {ASSETS.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
