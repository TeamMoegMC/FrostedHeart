"""Hand-authored 16×16 item sprites: one character per pixel, '.' is empty, each sprite has its own palette.

Light comes from the top left, as on vanilla items: highlights on upper-left edges, the darkest outline on the
lower right.
"""
from PIL import Image

from pix import rgba

# ---------------------------------------------------------------- energy cores
IRON = {"o": "#231e1c", "1": "#45403b", "2": "#67615a", "3": "#8f887e", "4": "#c2baa9"}
COPPER = {"c": "#4e2412", "C": "#9a5028", "k": "#d98a52"}
GLOW = {"r": "#6b1a0f", "R": "#a82e17", "O": "#dc5a1b", "Y": "#f59a2c", "W": "#ffd36a", "w": "#fff6d0"}
DEAD = {"r": "#211a1d", "R": "#30262a", "O": "#403438", "Y": "#524448", "W": "#6a5a5d", "w": "#8c7b7b",
        "x": "#17100f", "e": "#7a2c14", "E": "#d0642a", "u": "#6a3a1e", "U": "#93582c"}

HANDHELD_CORE = [
    ".......oo.......",
    ".....ookCoo.....",
    "....oOYccORo....",
    "...oYWYkCYORo...",
    "..oYWwWccYOORo..",
    "..oOYWYkCYOORo..",
    ".oOOYYYc1YOORro.",
    "o343OYY31OOR232o",
    "o21233343332111o",
    ".oRO11121111Rro.",
    "..oROOO31ORcko..",
    "..oRROO31RckCo..",
    "...orRR31ck4co..",
    "....orr21cCco...",
    ".....oo21oo.....",
    ".......oo.......",
]

MAKESHIFT_CORE_BROKEN = [
    "................",
    ".....oo31oo.....",
    "....oOY2oYRo....",
    "...oYWYYxYORo...",
    "..oYWwWEeYOORo..",
    "..oOYWxeYYOORo..",
    ".oOOYxY2oYOORro.",
    "ou33OYY31OOR2u2o",
    "o2U2333o33u2111o",
    ".oRO11u21111Rro.",
    "..oROxO31OWo....",
    "..oRRxO31Wo.....",
    "...orRx31o......",
    "....orr21o......",
    ".....oo21o......",
    ".......oo.......",
]

# ---------------------------------------------------------------- broom
BROOM_PALETTE = {"o": "#3e2c0c", "1": "#5c4316", "2": "#86662a", "3": "#ad8b3c", "4": "#cfae56", "5": "#ead17f",
                 "6": "#f6e7ae",
                 "r": "#6e1f15", "R": "#a83624", "a": "#493615", "k": "#896727", "d": "#684e1e", "q": "#20180a",
                 "S": "#ffffff", "s": "#d7e6ef"}
SNOW_BROOM = [
    ".........34.....",
    "........1546....",
    "........1555S...",
    "........154354..",
    ".......1R42433s.",
    ".......14R431323",
    ".......124r1212o",
    "......R23311oo..",
    "......rR21oo....",
    ".....akrr.......",
    "....adq.........",
    "...akq..........",
    "..adq...........",
    ".akq............",
    ".qq.............",
    "................",
]

# ---------------------------------------------------------------- snow sacks
SACK = {"o": "#3a1a04", "1": "#4f2b10", "2": "#623220", "3": "#7d4034", "4": "#a6572c", "5": "#cd7b46",
        "6": "#e39a62", "t": "#8f6f45", "T": "#b79963", "L": "#dfc38d",
        "S": "#ffffff", "s": "#e6eff5", "n": "#bcd0de", "N": "#8fa9bd",
        "b": "#6e4c1c", "B": "#b78a3c", "g": "#ecd083"}

SNOW_SACK_MEDIUM = [
    "................",
    ".......sS.......",
    "......sSSsn.....",
    "....o5sSssn3o...",
    "....o54nsnN3o...",
    ".....o43432o....",
    ".....oLTTTto....",
    "...o56544433o...",
    "..o5665544332o..",
    "..o5664544332o..",
    "..o5554443322o..",
    "..o4544433221o..",
    "...o44333221o...",
    "...oo332221oo...",
    ".....oooooo.....",
    "................",
]

SNOW_SACK_LARGE = [
    ".......sS.......",
    ".....sSSSsn.....",
    "....sSssssnN....",
    "...o5sSsnsnN3o..",
    "...o54nNnNN32o..",
    "....o5343432o...",
    "....oLTTTTTto...",
    "..oo56554443oo..",
    ".o566555444332o.",
    ".o3333gBBb3322o.",
    ".o2222B12b2211o.",
    ".o1111Bbbb1111o.",
    ".o455444333221o.",
    ".o344433322211o.",
    "..oo23322211oo..",
    "....oooooooo....",
]

SNOW_SACK_HUGE = [
    "......sSSs......",
    "...sSnSSssNSs...",
    "..sSssNssnNssn..",
    ".o5snNnnnNNsnN3o",
    ".os65453543432o.",
    "..oLTtLTtLTtLo..",
    ".oo5665TL4433oo.",
    "o56665T54T43332o",
    "o56655t54t43322o",
    "o56655544t43322o",
    "o56554544433321o",
    "o45544444333221o",
    "o44443433332211o",
    ".o344333322211o.",
    "..oo23322211oo..",
    "....oooooooo....",
]

# A matching small sack, drawn for comparison only: snow_sack_small already has a texture, so build.py previews this
# one but installs it only with --install --with-optional.
SNOW_SACK_SMALL = [
    "................",
    "................",
    "................",
    "................",
    "................",
    ".......Ss.......",
    ".....o5sn3o.....",
    ".....oLTTto.....",
    "....o565443o....",
    "...o56654432o...",
    "...o56544332o...",
    "...o45443321o...",
    "...o34433221o...",
    "....o233221o....",
    ".....oooooo.....",
    "................",
]

# ---------------------------------------------------------------- freight route card
CARD = {"o": "#5a4f3c", "1": "#a89a78", "2": "#cdc19f", "3": "#e3d9bb", "4": "#f2ecd6",
        "c": "#6a3219", "C": "#b0602f", "k": "#e8a067", "i": "#4a3e30",
        "m": "#4a0c08", "M": "#7e1a10", "r": "#c8200f", "R": "#ff4a2a", "P": "#ffc0b0"}

FREIGHT_ROUTE_CARD = [
    ".......kC.......",
    "......k..c......",
    "......C..c......",
    ".....ooCooo.....",
    "....o44kc33o....",
    "...o44Cooc33o...",
    "...o444cc333o...",
    "...o444333Mmo...",
    "...o4433iimmo...",
    "...o4333i332o...",
    "...o4333i332o...",
    "...oMm33i322o...",
    "...ommiii222o...",
    "...o32222221o...",
    "....oooooooo....",
    "................",
]

# The same card once one terminal has been picked: its endpoint lights up and the route starts to glow.
FREIGHT_ROUTE_CARD_SELECTED = [
    ".......kC.......",
    "......k..c......",
    "......C..c......",
    ".....ooCooo.....",
    "....o44kc33o....",
    "...o44Cooc33o...",
    "...o444cc333o...",
    "...o444333Mmo...",
    "...o4433iimmo...",
    "...o4333i332o...",
    "...o4333r332o...",
    "...oPR33r322o...",
    "...oRrrrr222o...",
    "...o32222221o...",
    "....oooooooo....",
    "................",
]

SPRITES = {
    "handheld_core": (HANDHELD_CORE, {**IRON, **COPPER, **GLOW}),
    "handheld_core_broken": (MAKESHIFT_CORE_BROKEN, {**IRON, **COPPER, **DEAD}),
    "snow_broom": (SNOW_BROOM, BROOM_PALETTE),
    "snow_sack_medium": (SNOW_SACK_MEDIUM, SACK),
    "snow_sack_large": (SNOW_SACK_LARGE, SACK),
    "snow_sack_huge": (SNOW_SACK_HUGE, SACK),
    "freight_route_card": (FREIGHT_ROUTE_CARD, CARD),
    "freight_route_card_selected": (FREIGHT_ROUTE_CARD_SELECTED, CARD),
}
OPTIONAL = {"snow_sack_small": (SNOW_SACK_SMALL, SACK)}


def draw(rows, palette):
    assert len(rows) == 16, len(rows)
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = image.load()
    for y, row in enumerate(rows):
        assert len(row) == 16, (y, row, len(row))
        for x, key in enumerate(row):
            if key not in ". ":
                px[x, y] = rgba(palette[key])
    return image
