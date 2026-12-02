"""实验台与实验桌的像素贴图和方块模型：用 Pillow 逐像素绘制，模型 JSON 由代码生成，另附离线预览。

Pixel textures and block models of the experiment table and the experiment bench, drawn pixel by pixel with Pillow;
the model JSON is generated alongside. Run with a Python environment containing Pillow:

    python3 Scripts/experiment_table_art/build.py            # draw into build/art-preview/ and render previews
    python3 Scripts/experiment_table_art/build.py --install  # also write the textures and models into the mod

The side textures are elevations (what the piece looks like from the side, aligned with model coordinates), so each
box samples its own pixels through Minecraft's default UVs; the apparatus on the table uses explicit UVs into a gear
sheet. The palette comes from the drawing desk (escritoire) textures. Previews are orthographic with Minecraft's
directional face shading but no ambient occlusion or lighting, so the result still needs a look in game.

Modules: pix (palette and drawing helpers), bench, table (textures and model of each piece), preview (the renderer).
"""
import json
import shutil
import sys
from pathlib import Path

from PIL import Image

import bench
import preview
import table

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
OUT = ROOT / "build" / "art-preview"
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "frostedresearch"
PIECES = {"experiment_bench": bench, "experiment_table": table}


def textures_of(model, folder):
    images = {}
    for key, ref in model["textures"].items():
        name = ref.split("/")[-1]
        images["#" + key] = Image.open(folder / f"{name}.png").convert("RGBA")
    return images


def main():
    (OUT / "textures").mkdir(parents=True, exist_ok=True)
    (OUT / "models").mkdir(parents=True, exist_ok=True)
    for name, piece in PIECES.items():
        for texture, draw in piece.TEXTURES.items():
            draw().save(OUT / "textures" / f"{texture}.png")
        model = piece.model()
        (OUT / "models" / f"{name}.json").write_text(json.dumps(model, indent=2) + "\n", encoding="utf-8")
        images = textures_of(model, OUT / "textures")
        angles = getattr(piece, "VIEWS", [(1, -0.75, 1), (-1, -0.75, -1), (1, -0.35, 0.25), (0.6, 0.9, 0.5)])
        views = [preview.render(model, images, view=angle, scale=getattr(piece, "SCALE", 14)) for angle in angles]
        tex = [Image.open(OUT / "textures" / f"{t}.png").resize((192, 192), Image.NEAREST) for t in piece.TEXTURES]
        width = max(420 * len(views), 200 * len(tex))
        sheet = Image.new("RGBA", (width, 420 + 200), (40, 42, 46, 255))
        for i, view in enumerate(views):
            sheet.paste(view, (i * 420, 0))
        for i, image in enumerate(tex):
            sheet.paste(image, (i * 200 + 4, 424), image)
        sheet.save(OUT / f"{name}-sheet.png")
        print(OUT / f"{name}-sheet.png")
    if "--install" in sys.argv:
        for name, piece in PIECES.items():
            for texture in piece.TEXTURES:
                shutil.copyfile(OUT / "textures" / f"{texture}.png", ASSETS / "textures" / "block" / f"{texture}.png")
            shutil.copyfile(OUT / "models" / f"{name}.json", ASSETS / "models" / "block" / f"{name}.json")
        print(f"installed into {ASSETS.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
