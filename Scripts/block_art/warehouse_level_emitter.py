"""Warehouse level emitter: a full block that gives a redstone signal when the town's stock of one item passes a mark.

The front shows the watched stock — a crate over a level bar with a red threshold notch — under the redstone lamp:
while the emitter gives its signal (powered=true) the lamp glows and the bar runs past the notch; while it does not,
the lamp is dark and the bar stops short, so the two states differ even by day.
"""
import devices
from kit import variants
from style import OAK, STEEL, SOOT, REDSTONE_ON, plate, lamp_socket, lamp_patch

NAME = "warehouse_level_emitter"
DIR = devices.DIR
WALL = True
STATES = [(NAME, "off"), (NAME + "_on", "on (signal)")]
LAMP = (7, 2)
AMBER = ["#5c3a0e", "#b8781e", "#f0b040"]


def front(on):
    def draw():
        t = devices.panel(17)
        plate(t, 2, 2, 14, 5, seed=7, mid=4, rivets=True)
        plate(t, 3, 5, 13, 14, seed=8, mid=3)
        # The watched stock: a small crate.
        t.rect(5, 6, 11, 10, OAK[4])
        t.outline(5, 6, 11, 10, OAK[6], OAK[1])
        t.hline(6, 10, 8, OAK[2])
        t.set(5, 6, STEEL[6])
        t.set(10, 6, STEEL[6])
        # Its level: eight segments, lit past the threshold notch while the emitter gives its signal.
        t.rect(4, 11, 12, 13, SOOT[1])
        lit = 7 if on else 3
        for i in range(8):
            if i < lit:
                t.set(4 + i, 11, AMBER[2] if i < lit - 1 else AMBER[1])
                t.set(4 + i, 12, AMBER[1])
        t.vline(9, 10, 13, REDSTONE_ON)
        lamp_socket(t, *LAMP)
        return t
    return draw


TEXTURES = {**devices.TEXTURES, "warehouse_level_emitter_on": front(True), "warehouse_level_emitter_off": front(False)}


def models():
    return {NAME: devices.device_model(NAME + "_off", patches=[lamp_patch(*LAMP, "redstone_off")]),
            NAME + "_on": devices.device_model(NAME + "_on", patches=[lamp_patch(*LAMP, "redstone_on")])}


def blockstate():
    return variants(lambda c: f"frostedheart:block/{NAME}" + ("_on" if c["powered"] == "true" else ""),
                    "horizontal", extra=[("powered", ["false", "true"])])
