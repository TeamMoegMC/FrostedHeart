"""Temperature sensor: a full block in the device family that gives a redstone signal when its temperature passes the
set mark (or falls under it, inverted).

The front is a mercury thermometer on an enamel scale plate under the redstone lamp: while the sensor gives its signal
(powered=true) the lamp glows and the mercury stands high; while it does not, the lamp is dark and the mercury low.
A full block, so that redstone dust and other blocks meet it on every side; its body is the logistics devices' one.
"""
import devices
from kit import variants
from style import STEEL, PAPER, GLASS, REDSTONE_ON, plate, lamp_socket, lamp_patch

NAME = "temperature_sensor"
DIR = devices.DIR
WALL = True
STATES = [(NAME, "off"), (NAME + "_on", "on (signal)")]
LAMP = (7, 2)
INK = "#2a2420"
COLD, HOT = "#3c64a8", "#c0301e"


def front(on):
    def draw():
        t = devices.panel(29)
        plate(t, 2, 2, 14, 5, seed=5, mid=4, rivets=True)
        # The enamel scale plate in a steel rim, cold mark low on the left, hot mark high on the right.
        t.rect(4, 5, 12, 14, STEEL[2])
        t.rect(5, 6, 11, 13, PAPER[3])
        t.hline(5, 11, 6, PAPER[2])
        for y in range(7, 12, 2):
            t.set(6, y, INK)
            t.set(9, y, INK)
        t.set(5, 11, COLD)
        t.set(10, 7, HOT)
        # The tube, its mercury, and the bulb at its foot.
        t.rect(7, 6, 9, 12, GLASS[3])
        t.vline(8, 6, 12, GLASS[2])
        top = 7 if on else 10
        t.rect(7, top, 9, 12, REDSTONE_ON if on else "#a8483a")
        t.rect(6, 11, 10, 13, REDSTONE_ON if on else "#a8483a")
        t.set(6, 11, "#ffb39e")
        lamp_socket(t, *LAMP)
        return t
    return draw


TEXTURES = {**devices.TEXTURES, "temperature_sensor_off": front(False), "temperature_sensor_on": front(True)}


def models():
    return {NAME: devices.device_model(NAME + "_off", patches=[lamp_patch(*LAMP, "redstone_off")]),
            NAME + "_on": devices.device_model(NAME + "_on", patches=[lamp_patch(*LAMP, "redstone_on")])}


def blockstate():
    return variants(lambda c: f"frostedheart:block/{NAME}" + ("_on" if c["powered"] == "true" else ""),
                    "horizontal", extra=[("powered", ["false", "true"])])
