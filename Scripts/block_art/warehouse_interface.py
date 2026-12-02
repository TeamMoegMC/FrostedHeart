"""Warehouse interface: a full block set into a wall, through which pipes and hoppers reach the town's warehouse stock.

The front is a goods hatch under the signal lamp. While goods can move (active, or throttled by short transport
capacity) the shutter is rolled up on a dark bay with a crate on the rollers; while they cannot (disabled, no
warehouse) it is down. Lamp: green active, amber short of capacity, dark disabled, red no warehouse.
"""
import random

import devices
from kit import variants
from style import OAK, STEEL, SOOT, RUST, plate, lamp_patch, lamp_socket

NAME = "warehouse_interface"
DIR = devices.DIR
WALL = True
# transport_state → (model suffix, shutter open, lamp)
STATE = {"active": ("", True, "green"), "shortage": ("_shortage", True, "amber"),
         "disabled": ("_disabled", False, "off"), "unavailable": ("_unavailable", False, "red")}
STATES = [(NAME + s, k) for k, (s, _, _) in STATE.items()]
LAMP = (7, 2)


def front(open_):
    def draw():
        t = devices.panel(11)
        # The lintel under the lamp and the hatch's steel surround, across the whole inside of the frame.
        plate(t, 2, 2, 14, 5, seed=3, mid=4, rivets=True)
        plate(t, 2, 5, 14, 14, seed=4, mid=3)
        t.outline(2, 5, 14, 14, STEEL[2], STEEL[5])  # the hatch is set into the face
        if open_:
            # A dark bay, the shutter rolled up under the lintel, a crate on the rollers.
            t.rect(3, 6, 13, 13, SOOT[1])
            t.hline(3, 13, 6, STEEL[6])
            t.hline(3, 13, 7, STEEL[4])
            t.rect(4, 9, 9, 13, OAK[4])
            t.outline(4, 9, 9, 13, OAK[6], OAK[1])
            t.set(4, 9, STEEL[6])
            t.set(8, 9, STEEL[6])
            t.hline(5, 8, 11, OAK[2])
            for x in range(3, 13):
                t.set(x, 13, STEEL[7] if x % 2 == 0 else STEEL[3])
        else:
            # Shutter slats down to the sill, each a little different, dented here and there, with a pull handle.
            rnd = random.Random(17)
            for y in range(6, 14):
                lit = y % 2 == 0
                for x in range(3, 13):
                    v = (6 if rnd.random() > 0.18 else 5) if lit else (4 if rnd.random() > 0.2 else 3)
                    t.set(x, y, STEEL[v])
            for x, y in ((5, 9), (10, 7), (9, 11)):
                t.set(x, y, STEEL[2])
            t.set(11, 12, RUST[1])
            t.hline(3, 13, 13, STEEL[3])
            t.hline(7, 9, 11, STEEL[8])
            t.hline(7, 9, 12, STEEL[2])
        lamp_socket(t, *LAMP)
        return t
    return draw


TEXTURES = {**devices.TEXTURES, "warehouse_interface_open": front(True), "warehouse_interface_shut": front(False)}


def models():
    return {NAME + suffix: devices.device_model("warehouse_interface_open" if open_ else "warehouse_interface_shut",
                                                patches=[lamp_patch(*LAMP, signal)])
            for suffix, open_, signal in STATE.values()}


def blockstate():
    return variants(lambda c: f"frostedheart:block/{NAME}{STATE[c['transport_state']][0]}", "horizontal",
                    extra=[("transport_state", list(STATE))])
