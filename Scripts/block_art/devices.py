"""The faces every warehouse and logistics device shares: salvaged oak planking in a forged iron frame, vertical planks
on top, an iron plate underneath.

These devices sit in walls and trade items or signals with whatever touches them, so they are all full blocks; the
front carries the function and the signal lamp, the rest is this common body. The sides and the back are drawn from
different seeds so that the faces of one block do not repeat each other. Not a piece itself.
"""
import random

from kit import Tex, full_block
from style import STEEL, planks, iron_frame, ref, LAMPS, LAMP_REF

DIR = "town"


def panel(seed=7):
    t = Tex()
    planks(t, 2, 2, 14, 14, seed=seed)
    iron_frame(t, 0, 0, 16, 16, seed=seed)
    return t


def top():
    t = Tex()
    planks(t, 2, 2, 14, 14, seed=13, vertical=True, grime=False, nail_chance=0.35)
    iron_frame(t, 0, 0, 16, 16, seed=13)
    return t


def bottom():
    """A forged iron plate, its hammering marks in runs, inside the same frame."""
    t = Tex()
    rnd = random.Random(5)
    for y in range(16):
        x = 0
        while x < 16:
            run = rnd.randrange(2, 6)
            t.hline(x, min(16, x + run), y, STEEL[rnd.choice((3, 4, 4, 4, 5))])
            x += run
    iron_frame(t, 0, 0, 16, 16, seed=5, shadow=False)
    return t


TEXTURES = {"device_panel": panel, "device_panel_back": lambda: panel(29), "device_top": top,
            "device_bottom": bottom, "signal_lamp": LAMPS.draw}


def tex(name):
    return ref("frostedheart", DIR, name)


def device_model(front, back=None, patches=None, back_patches=None):
    """A device block: its front texture on north, back on south (or the back panel), the common body elsewhere."""
    textures = {"front": tex(front), "back": tex(back or "device_panel_back"), "panel": tex("device_panel"),
                "top": tex("device_top"), "bottom": tex("device_bottom"), "lamp": LAMP_REF}
    elements = full_block({"north": "#front", "south": "#back", "west": "#panel", "east": "#panel", "up": "#top",
                           "down": "#bottom"}, {"north": patches or [], "south": back_patches or []})
    return {"parent": "minecraft:block/block", "textures": {"particle": textures["panel"], **textures},
            "elements": elements}
