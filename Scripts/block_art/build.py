"""方块的像素贴图与模型（16 像素）：城镇建筑核心、物流与仓库设备、温度传感器、实验台与实验桌。逐像素绘制，JSON 由代码生成。

Pixel textures and block models, 16 px at one pixel per model unit: the town building cores, the warehouse and
logistics devices, the temperature sensor, and the frostedresearch experiment table and bench. Textures are drawn
pixel by pixel with Pillow; the model, blockstate and item model JSON is generated alongside:

    python3 Scripts/block_art/build.py              # every piece, plus overview.png, into build/art-preview/block_art/
    python3 Scripts/block_art/build.py house mine   # only these pieces
    python3 Scripts/block_art/build.py --install    # also write the assets into the mod (a full run prunes stale ones)

Each piece is a module here with NAME, DIR, TEXTURES, models() and blockstate(), and optionally NAMESPACE (default
frostedheart), ITEM_MODEL, STATES (the models shown in the state strip, with captions) and WALL (preview it set in a
wall rather than standing on a floor). kit.py has the tools, style.py the shared town look. Every model faces north;
the blockstates turn it. Previews are orthographic with Minecraft's face shading and no ambient occlusion, so the
result still wants a look in game.
"""
import importlib
import json
import shutil
import sys
from pathlib import Path

from PIL import Image, ImageDraw

import kit
import style

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
OUT = ROOT / "build" / "art-preview" / "block_art"
RESOURCES = ROOT / "src" / "main" / "resources" / "assets"
NOT_PIECES = {"kit", "build", "style"}

# Front-left, front-right, back-right and nearly straight-on; the model faces north.
VIEWS = [(1, -0.75, 1), (-1, -0.75, 1), (-1, -0.75, -1), (0.2, -0.5, 1)]
BG = (40, 42, 46, 255)


def namespace(piece):
    return getattr(piece, "NAMESPACE", "frostedheart")


def pieces(names):
    found = sorted(p.stem for p in HERE.glob("*.py") if p.stem not in NOT_PIECES)
    for name in names or found:
        module = importlib.import_module(name)
        if hasattr(module, "NAME"):
            yield module


def texture_file(ref):
    ns, path = ref.split(":")
    return OUT / "textures" / ns / (path.removeprefix("block/") + ".png")


def textures_of(model):
    return {"#" + k: Image.open(texture_file(r)).convert("RGBA") for k, r in model["textures"].items()
            if not r.startswith("#")}


def views_of(piece, model, scale, size, which=VIEWS):
    images = textures_of(model)
    wall = getattr(piece, "WALL", False)
    floor = None if wall else style.planks_floor()
    neighbours = style.wall_block() if wall else None
    return [kit.render(model, images, view=v, scale=scale, size=size, floor=floor, neighbours=neighbours, lit=True)
            for v in which]


def build(piece):
    ns = namespace(piece)
    tex_dir = OUT / "textures" / ns / piece.DIR
    tex_dir.mkdir(parents=True, exist_ok=True)
    (OUT / "models" / ns).mkdir(parents=True, exist_ok=True)
    for texture, draw in piece.TEXTURES.items():
        draw().save(tex_dir / f"{texture}.png")
    models = piece.models()
    for name, model in models.items():
        scales = {k: v.size[0] / 16 for k, v in textures_of(model).items()}
        for problem in kit.check(model, scales):
            print(f"  {name}: {problem}")
        (OUT / "models" / ns / f"{name}.json").write_text(json.dumps(model, indent=2) + "\n", encoding="utf-8")

    main_model = models[getattr(piece, "ITEM_MODEL", piece.NAME)]
    views = views_of(piece, main_model, 14, (360, 360))
    # How it reads from a few blocks away: small, then blown back up without smoothing.
    far = views_of(piece, main_model, 3, (90, 90), [VIEWS[0]])[0].resize((180, 180), Image.NEAREST)
    states = getattr(piece, "STATES", [])
    strip = [(caption, views_of(piece, models[name], 9, (240, 240), [VIEWS[0]])[0]) for name, caption in states]
    tex = [(t, Image.open(tex_dir / f"{t}.png")) for t in piece.TEXTURES]
    tex = [(t, im.resize((im.size[0] * (128 // im.size[0] if im.size[0] <= 32 else 2),) * 2, Image.NEAREST))
           for t, im in tex]

    per_row = 7
    strip_rows = (len(strip) + per_row - 1) // per_row
    tex_h = max([im.size[1] for _, im in tex] + [0]) + 20
    width = max(360 * 4 + 190, 250 * min(per_row, max(1, len(strip))), sum(im.size[0] + 8 for _, im in tex))
    height = 360 + strip_rows * 258 + tex_h
    sheet = Image.new("RGBA", (width, height), BG)
    draw = ImageDraw.Draw(sheet)
    for i, view in enumerate(views + [far]):
        sheet.paste(view, (i * 360, 0))
    for i, (caption, view) in enumerate(strip):
        x, y = (i % per_row) * 250, 360 + (i // per_row) * 258
        sheet.paste(view, (x, y))
        draw.text((x + 4, y + 242), caption, fill=(220, 220, 220, 255))
    x = 0
    y = 360 + strip_rows * 258
    for name, im in tex:
        sheet.paste(im, (x + 4, y + 2), im)
        draw.text((x + 4, y + im.size[1] + 4), name[-30:], fill=(200, 200, 200, 255))
        x += im.size[0] + 8
    sheet.save(OUT / f"{piece.NAME}-sheet.png")
    print(OUT / f"{piece.NAME}-sheet.png")
    return models


def install(piece, models):
    ns = namespace(piece)
    assets = RESOURCES / ns
    tex_dir = assets / "textures" / "block" / piece.DIR
    tex_dir.mkdir(parents=True, exist_ok=True)
    for texture in piece.TEXTURES:
        shutil.copyfile(OUT / "textures" / ns / piece.DIR / f"{texture}.png", tex_dir / f"{texture}.png")
    for name in models:
        shutil.copyfile(OUT / "models" / ns / f"{name}.json", assets / "models" / "block" / f"{name}.json")
    state = json.dumps(piece.blockstate(), indent=2) + "\n"
    (assets / "blockstates" / f"{piece.NAME}.json").write_text(state, encoding="utf-8")
    item = {"parent": f"{ns}:block/{getattr(piece, 'ITEM_MODEL', piece.NAME)}"}
    (assets / "models" / "item" / f"{piece.NAME}.json").write_text(json.dumps(item, indent=2) + "\n",
                                                                   encoding="utf-8")


def prune(built):
    """After a full install, drops textures in the pieces' folders that no piece draws any more."""
    keep = {}
    for piece, _ in built:
        keep.setdefault((namespace(piece), piece.DIR), set()).update(f"{t}.png" for t in piece.TEXTURES)
    for (ns, folder), names in keep.items():
        if not folder:
            continue
        for path in (RESOURCES / ns / "textures" / "block" / folder).glob("*.png"):
            if path.name not in names:
                path.unlink()
                print(f"removed stale {path.relative_to(ROOT)}")


def overview(built):
    """Every piece from the front left and from the back right, side by side, to compare them as one family."""
    cells = []
    for piece, models in built:
        model = models[getattr(piece, "ITEM_MODEL", piece.NAME)]
        cells.append((piece.NAME, views_of(piece, model, 9, (240, 240), [VIEWS[0], VIEWS[2]])))
    per_row = 9
    rows = (len(cells) + per_row - 1) // per_row
    sheet = Image.new("RGBA", (240 * min(per_row, len(cells)), rows * (480 + 18)), BG)
    draw = ImageDraw.Draw(sheet)
    for i, (name, views) in enumerate(cells):
        x, y = (i % per_row) * 240, (i // per_row) * 498
        for j, view in enumerate(views):
            sheet.paste(view, (x, y + j * 240))
        draw.text((x + 6, y + 483), name, fill=(220, 220, 220, 255))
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
        if not names:
            prune(built)
        print(f"installed into {RESOURCES.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
