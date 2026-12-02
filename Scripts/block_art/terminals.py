"""The three P2P logistics terminals: shipping, receiving and bidirectional. Not a piece itself; see the three modules.

All are full blocks that can face any of six ways. The front shows the role — a goods chute with a blue arrow out
(shipping), an orange arrow in (receiving), or both (bidirectional) — under the signal lamp; the arrows glow while
goods are actually moving. Shipping and receiving terminals touch a container only through the face opposite the
front, which carries a port in the role's colour; the bidirectional terminal exposes its buffer on every face and has
no port.

visual_state → lamp: unbound dark, idle blue (bound, nothing to move), transferring green, redstone_paused red,
shortage amber, receiver_container_unavailable red, peer_unloaded amber, unavailable red.
"""
import devices
from kit import variants
from style import STEEL, SOOT, plate, lamp_patch, lamp_socket

DIR = devices.DIR
BLUE = ["#16304f", "#2c5d93", "#4a8fd0", "#a8d4ff"]
ORANGE = ["#4f2a0c", "#9a5316", "#e08a2a", "#ffd39a"]
LAMP = (7, 2)
STATE = {"unbound": "off", "idle": "blue", "transferring": "green", "redstone_paused": "red", "shortage": "amber",
         "receiver_container_unavailable": "red", "peer_unloaded": "amber", "unavailable": "red"}
ARROWS = (3, 6, 13, 13)  # the chute of the front texture, which glows while transferring


ARROW_6 = ["..XX..", ".XXXX.", "XXXXXX", "..XX..", "..XX..", "..XX.."]
ARROW_5 = ["..X..", ".XXX.", "XXXXX", "..X..", "..X..", "..X.."]


def arrow(t, x, y, shape, up, palette, lit):
    """An arrow with a triangular head, its top-left at (x, y); lit while goods move. The right edge is shaded."""
    rows = shape if up else shape[::-1]
    body, edge = (palette[3], palette[2]) if lit else (palette[2], palette[1])
    for j, row in enumerate(rows):
        last = row.rfind("X")
        for i, c in enumerate(row):
            if c == "X":
                t.set(x + i, y + j, edge if i == last and row.count("X") > 1 else body)


def front(role, lit):
    def draw():
        t = devices.panel(19)
        plate(t, 2, 5, 14, 14, seed=9, mid=3)
        t.rect(3, 6, 13, 13, SOOT[1])
        if role == "shipping":
            arrow(t, 5, 6, ARROW_6, True, BLUE, lit)
        elif role == "receiving":
            arrow(t, 5, 7, ARROW_6, False, ORANGE, lit)
        else:
            arrow(t, 3, 6, ARROW_5, True, BLUE, lit)
            arrow(t, 8, 7, ARROW_5, False, ORANGE, lit)
        # The rail across the top that holds the lamp.
        plate(t, 2, 2, 14, 5, seed=10, mid=4, rivets=True)
        lamp_socket(t, *LAMP)
        return t
    return draw


def port(palette):
    """The container face: a steel flange round a 6 × 6 opening framed in the role's colour."""
    def draw():
        t = devices.panel(23)
        plate(t, 4, 4, 12, 12, seed=11, mid=3)
        t.rect(5, 5, 11, 11, palette[2])
        t.outline(5, 5, 11, 11, palette[3], palette[1])
        t.rect(6, 6, 10, 10, SOOT[0])
        t.hline(6, 10, 6, SOOT[2])
        return t
    return draw


def textures(role):
    out = {**devices.TEXTURES, f"{role}_terminal_front": front(role, False),
           f"{role}_terminal_front_lit": front(role, True)}
    if role == "shipping":
        out["shipping_terminal_port"] = port(BLUE)
    elif role == "receiving":
        out["receiving_terminal_port"] = port(ORANGE)
    return out


def models(name, role):
    back = {"shipping": "shipping_terminal_port", "receiving": "receiving_terminal_port"}.get(role)
    out = {}
    for state, signal in STATE.items():
        moving = state == "transferring"
        patches = [lamp_patch(*LAMP, signal)]
        if moving:
            patches.append((*ARROWS, 9))
        out[f"{name}_{state}"] = devices.device_model(f"{role}_terminal_front" + ("_lit" if moving else ""),
                                                      back=back, patches=patches)
    out[name] = out[f"{name}_idle"]
    return out


def blockstate(name):
    return variants(lambda c: f"frostedheart:block/{name}_{c['visual_state']}", "all",
                    extra=[("visual_state", list(STATE))])


def states(name):
    return [(f"{name}_{s}", s) for s in STATE]
