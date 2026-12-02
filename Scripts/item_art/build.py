"""物品贴图：逐像素手绘的 16×16 精灵，附放大网格、物品栏格子和 item/generated 挤出预览。

Hand-drawn 16×16 item sprites (character grids in sprites.py) with previews. Run with a Python environment
containing Pillow:

    python3 Scripts/item_art/build.py            # draw into build/art-preview/items/ and render the contact sheet
    python3 Scripts/item_art/build.py --install  # also write the textures into the mod
    python3 Scripts/item_art/build.py --install --with-optional  # and the optional redraws (OPTIONAL in sprites.py)

The palettes and the pixel helpers come from Scripts/experiment_table_art (pix.py), and the extrusion preview uses
its model renderer (preview.py). The item models already point at these textures and are left alone.
"""
import shutil
import sys
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "experiment_table_art"))

import sheet  # noqa: E402
import sprites  # noqa: E402

ROOT = HERE.parents[1]
OUT = ROOT / "build" / "art-preview" / "items"
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "frostedheart" / "textures" / "item"
# Items already in the game that the new sprites should sit well beside, shown in a strip under the sheet.
NEIGHBOURS = ["energy_core", "steam_core", "snow_shovel", "snow_sack_small", "mayors_seal", "leather_water_bag"]


def main():
    (OUT / "textures").mkdir(parents=True, exist_ok=True)
    drawn = []
    for name, (rows, palette) in {**sprites.SPRITES, **sprites.OPTIONAL}.items():
        image = sprites.draw(rows, palette)
        image.save(OUT / "textures" / f"{name}.png")
        drawn.append((name + (" (optional, not installed by --install)" if name in sprites.OPTIONAL else ""), image))
    neighbours = [(n, Image.open(ASSETS / f"{n}.png").convert("RGBA")) for n in NEIGHBOURS if
                  (ASSETS / f"{n}.png").exists()]
    print(sheet.contact_sheet(drawn, OUT / "items-sheet.png", neighbours + drawn))
    if "--install" in sys.argv:
        names = list(sprites.SPRITES) + (list(sprites.OPTIONAL) if "--with-optional" in sys.argv else [])
        for name in names:
            shutil.copyfile(OUT / "textures" / f"{name}.png", ASSETS / f"{name}.png")
        print(f"installed {len(names)} textures into {ASSETS.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
