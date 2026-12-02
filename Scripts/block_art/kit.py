"""方块美术的共用工具：调色板、贴图区域打包、模型元素构造、带深度缓冲的离线预览。

Shared tools for the block art: palettes, packing of texture regions, model element builders and an offline preview
with a depth buffer. The pixel helpers and base palettes come from Scripts/experiment_table_art/pix.py; everything is
drawn at 2 pixels per model unit (32 × 32 textures), as the experiment table is.
"""
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "experiment_table_art"))

from pix import (WOOD, IRON, SLATE, TILE, BRASS, GLASS, GREEN, BLUE, RED, PAPER, LEATHER, INK, CHALK,  # noqa: E402,F401
                 Tex, rgba, planks, grain, rivet, plate, speckle)

# More palettes, dark → light.
SPRUCE = ["#2b1d10", "#3a2716", "#4a331d", "#5a3f24", "#6b4c2c", "#7c5a35", "#8d6a40", "#9e7a4c"]
WALNUT = ["#24150c", "#311d11", "#3f2617", "#4d301d", "#5c3a24", "#6c462c", "#7d5335", "#8e6140"]
CHERRY = ["#3a1610", "#4f1f16", "#64291c", "#7a3322", "#8f3f2a", "#a24c33", "#b55c3e", "#c46f4c"]
CLOTH = ["#8c8574", "#a8a18e", "#c2bca8", "#d8d3c1", "#e9e5d6", "#f6f3ea"]
BURLAP = ["#5c4a2c", "#725d38", "#8a7246", "#a08756", "#b59c68", "#c9b27e"]
FUR = ["#2e2117", "#45321f", "#5e4528", "#7a5b35", "#957244", "#ad8a58", "#c4a26f", "#d8bb8c"]
COPPER = ["#4a2312", "#6e341a", "#93492a", "#b5613a", "#cf7d4f", "#e49a6a", "#f2bd94"]
ENAMEL = ["#1c3d4a", "#25566a", "#2f6e86", "#3f89a3", "#62a8bf", "#9ccbd8"]  # a blue-green enamel
PAINT_GREEN = ["#14241a", "#1c3324", "#24422e", "#2e5339", "#3a6646", "#4b7b56", "#609068"]
CREAM = ["#a89c80", "#c0b496", "#d3c9ad", "#e3dbc4", "#f0ead9", "#fbf8ee"]
STONE = ["#3a3a3c", "#4b4b4e", "#5c5c60", "#6e6e72", "#828287", "#97979c"]
COAL = ["#141416", "#1d1d21", "#28282d", "#35353b"]
ORE_IRON = ["#8a5b3c", "#b07c57", "#d4a582", "#e8c3a5"]
ORE_GOLD = ["#8f6a12", "#c79a22", "#efcb4a", "#fbe78a"]
ORE_COPPER = ["#7d4a2a", "#b46a3c", "#3f8f6e", "#6cc2a0"]
REDSTONE = ["#3d0805", "#5e0d08", "#8a130c", "#b51d12", "#e0301f", "#ff6a4d", "#ffb39e"]
GOLD_LEAF = ["#6b4a10", "#9c7018", "#c99a2a", "#e8c25a", "#f8e39a"]
BLACK = ["#121214", "#1b1b1e", "#25252a", "#303036"]


def lerp(c1, c2, f):
    a, b = rgba(c1), rgba(c2)
    return tuple(int(round(a[i] + (b[i] - a[i]) * f)) for i in range(3)) + (255,)


class Sheet:
    """A texture of packed regions. Regions are asked for in model units (2 px each) and drawn by their own function.

    Packing happens once, the first time a uv is read, so every region must be added before the model is built.
    """

    def __init__(self, name, size=32):
        self.name = name
        self.size = size
        self.regions = {}
        self.packed = False

    def add(self, key, w, h, draw):
        assert key not in self.regions, key
        self.regions[key] = {"w": w, "h": h, "draw": draw, "rect": None}
        self.packed = False
        return key

    def _pack(self):
        if self.packed:
            return
        # Skyline packing: tallest first, each region at the lowest, then leftmost, place it fits. A sheet that does
        # not fit in 32 px grows to 64; uvs scale with it, so every sheet keeps 2 px per model unit.
        order = sorted(self.regions, key=lambda k: (-math.ceil(self.regions[k]["h"] * 2),
                                                    -math.ceil(self.regions[k]["w"] * 2), k))
        for size in (self.size, self.size * 2):
            sky = [0] * size
            placed = {}
            for key in order:
                r = self.regions[key]
                pw, ph = math.ceil(r["w"] * 2), math.ceil(r["h"] * 2)
                best = None
                for x in range(0, size - pw + 1):
                    y = max(sky[x:x + pw])
                    if y + ph <= size and (best is None or y < best[1]):
                        best = (x, y)
                if best is None:
                    break
                x, y = best
                placed[key] = (x, y, x + pw, y + ph)
                for i in range(x, x + pw):
                    sky[i] = y + ph
            if len(placed) == len(order):
                for key, rect in placed.items():
                    self.regions[key]["rect"] = rect
                self.size = size
                self.packed = True
                return
        raise ValueError(f"sheet {self.name} does not fit in {self.size * 2} px")

    def uv(self, key, flip_u=False, flip_v=False):
        self._pack()
        r = self.regions[key]
        k = 16 / self.size  # uv units per pixel
        x0, y0 = r["rect"][0] * k, r["rect"][1] * k
        u = [x0, x0 + r["w"] * 2 * k]
        v = [y0, y0 + r["h"] * 2 * k]
        if flip_u:
            u.reverse()
        if flip_v:
            v.reverse()
        return [u[0], v[0], u[1], v[1]]

    def size_of(self, key):
        r = self.regions[key]
        return r["w"], r["h"]

    def draw(self):
        self._pack()
        t = Tex(self.size)
        for key, r in self.regions.items():
            x0, y0, x1, y1 = r["rect"]
            r["draw"](t, x0, y0, x1, y1)
        return t


def box(a, b, faces, **extra):
    return {"from": list(a), "to": list(b), "faces": faces, **extra}


def face(texture, uv=None, cull=None, rotation=None, light=None):
    f = {"texture": texture}
    if uv is not None:
        f["uv"] = list(uv)
    if cull:
        f["cullface"] = cull
    if rotation:
        f["rotation"] = rotation
    if light:
        f["forge_data"] = {"block_light": light, "sky_light": light}
    return f


SIDES = ("north", "south", "west", "east")
ALL = ("north", "south", "west", "east", "up", "down")


def faces_of(texture, which=ALL, cull=()):
    return {n: face(texture, cull=n if n in cull else None) for n in which}


def prop(a, b, sheet, texture, ns=None, ew=None, up=None, down=None, north=None, south=None, west=None, east=None,
         light=None, **extra):
    """A box whose faces sample named regions of a sheet; a face left as None is omitted.

    ns/ew set both opposite sides; north/south/west/east override one side.
    """
    keys = {"north": north or ns, "south": south or ns, "west": west or ew, "east": east or ew, "up": up,
            "down": down}
    faces = {}
    for name, key in keys.items():
        if key is None:
            continue
        flip = False
        if isinstance(key, tuple):
            key, flip = key
        faces[name] = face(texture, sheet.uv(key, flip_u=flip), light=light)
    return box(a, b, faces, **extra)


def check_density(model, scales):
    """Warns about faces whose uv region is not the face's own size (texels stretched or squashed).

    scales: {"#texture": its width / 32}, since a 64 px sheet keeps the density with half the uv span.
    """
    problems = []
    for i, e in enumerate(model["elements"]):
        (x1, y1, z1), (x2, y2, z2) = e["from"], e["to"]
        dims = {"north": (x2 - x1, y2 - y1), "south": (x2 - x1, y2 - y1), "west": (z2 - z1, y2 - y1),
                "east": (z2 - z1, y2 - y1), "up": (x2 - x1, z2 - z1), "down": (x2 - x1, z2 - z1)}
        for name, f in e["faces"].items():
            if "uv" not in f:
                continue
            u1, v1, u2, v2 = f["uv"]
            k = scales.get(f["texture"], 1)
            w, h = abs(u2 - u1) * k, abs(v2 - v1) * k
            if f.get("rotation", 0) in (90, 270):
                w, h = h, w
            fw, fh = dims[name]
            if abs(w - fw) > 0.01 or abs(h - fh) > 0.01:
                problems.append(f"element {i} {name}: face {fw}×{fh}, uv {w}×{h}")
    return problems


def horizontal_blockstate(model_of, extra=None, legacy_vertical=None):
    """Variants for a horizontal facing property; model_of(props) gives the model for the other properties.

    extra: list of (property, values) combined with facing. legacy_vertical: rotation for facing=up/down, for blocks
    whose facing property still allows them (states saved before placement turned horizontal).
    """
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    facings = list(rot)
    if legacy_vertical is not None:
        facings += ["up", "down"]
    combos = [{}]
    for prop_name, values in (extra or []):
        combos = [{**c, prop_name: v} for c in combos for v in values]
    variants = {}
    for c in combos:
        for f in facings:
            key = ",".join([f"facing={f}"] + [f"{k}={v}" for k, v in c.items()])
            y = rot.get(f, rot.get(legacy_vertical, 0))
            v = {"model": model_of(c)}
            if y:
                v["y"] = y
            variants[key] = v
    return {"variants": variants}


# ---------------------------------------------------------------------------------------------------------------------
# Preview: an orthographic depth-buffered rasteriser with Minecraft's default UVs and directional shading.

SHADE = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "west": 0.6, "east": 0.6}
NORMALS = {"up": (0, 1, 0), "down": (0, -1, 0), "north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0),
           "east": (1, 0, 0)}


def corners(name, a, b):
    x1, y1, z1 = a
    x2, y2, z2 = b
    return {
        "north": [(x2, y2, z1), (x1, y2, z1), (x1, y1, z1), (x2, y1, z1)],
        "south": [(x1, y2, z2), (x2, y2, z2), (x2, y1, z2), (x1, y1, z2)],
        "west": [(x1, y2, z1), (x1, y2, z2), (x1, y1, z2), (x1, y1, z1)],
        "east": [(x2, y2, z2), (x2, y2, z1), (x2, y1, z1), (x2, y1, z2)],
        "up": [(x1, y2, z1), (x2, y2, z1), (x2, y2, z2), (x1, y2, z2)],
        "down": [(x1, y1, z2), (x2, y1, z2), (x2, y1, z1), (x1, y1, z1)],
    }[name]


def default_uv(name, a, b):
    x1, y1, z1 = a
    x2, y2, z2 = b
    return {
        "down": [x1, 16 - z2, x2, 16 - z1], "up": [x1, z1, x2, z2],
        "north": [16 - x2, 16 - y2, 16 - x1, 16 - y1], "south": [x1, 16 - y2, x2, 16 - y1],
        "west": [z1, 16 - y2, z2, 16 - y1], "east": [16 - z2, 16 - y2, 16 - z1, 16 - y1],
    }[name]


def _rotate(p, rotation):
    if not rotation:
        return p
    ox, oy, oz = rotation["origin"]
    ang = math.radians(rotation["angle"])
    x, y, z = p[0] - ox, p[1] - oy, p[2] - oz
    c, s = math.cos(ang), math.sin(ang)
    axis = rotation["axis"]
    if axis == "y":
        x, z = x * c + z * s, -x * s + z * c
    elif axis == "x":
        y, z = y * c - z * s, y * s + z * c
    else:
        x, y = x * c - y * s, x * s + y * c
    return x + ox, y + oy, z + oz


def _norm(v):
    n = math.sqrt(sum(c * c for c in v))
    return tuple(c / n for c in v)


def _cross(a, b):
    return a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]


def _dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def _nearest(normal):
    return max(NORMALS, key=lambda n: _dot(NORMALS[n], normal))


class Canvas:
    def __init__(self, view, scale, size, center=(8, 8, 8), background=(52, 56, 60)):
        self.forward = _norm(view)
        self.right = _norm(_cross(self.forward, (0, 1, 0)))
        self.up = _cross(self.right, self.forward)
        self.scale, self.size, self.center = scale, size, center
        w, h = size
        self.rgb = np.zeros((h, w, 3), dtype=np.float32)
        self.rgb[:] = background
        self.depth = np.full((h, w), np.inf, dtype=np.float32)

    def project(self, p):
        d = tuple(p[i] - self.center[i] for i in range(3))
        return (_dot(d, self.right) * self.scale + self.size[0] / 2,
                -_dot(d, self.up) * self.scale + self.size[1] / 2,
                _dot(p, self.forward))

    def quad(self, pts, texture, uv, shade, bias=0.0):
        """pts: tl, tr, br, bl in world space; texture: RGBA numpy array; uv in 0–16 units of that texture."""
        tl, tr, _br, bl = [self.project(p) for p in pts]
        ax, ay, ad = tr[0] - tl[0], tr[1] - tl[1], tr[2] - tl[2]
        bx, by, bd = bl[0] - tl[0], bl[1] - tl[1], bl[2] - tl[2]
        det = ax * by - bx * ay
        if abs(det) < 1e-9:
            return
        xs = [tl[0], tr[0], bl[0], tr[0] + bx]
        ys = [tl[1], tr[1], bl[1], tr[1] + by]
        x0, x1 = max(0, int(math.floor(min(xs)))), min(self.size[0], int(math.ceil(max(xs))) + 1)
        y0, y1 = max(0, int(math.floor(min(ys)))), min(self.size[1], int(math.ceil(max(ys))) + 1)
        if x0 >= x1 or y0 >= y1:
            return
        gx, gy = np.meshgrid(np.arange(x0, x1) + 0.5, np.arange(y0, y1) + 0.5)
        dx, dy = gx - tl[0], gy - tl[1]
        s = (dx * by - dy * bx) / det
        t = (ax * dy - ay * dx) / det
        inside = (s >= 0) & (s < 1) & (t >= 0) & (t < 1)
        if not inside.any():
            return
        th, tw = texture.shape[:2]
        k = tw / 16
        u1, v1, u2, v2 = uv
        u = (u1 + s * (u2 - u1)) * k
        v = (v1 + t * (v2 - v1)) * k
        # Sample just inside the texel the face is moving through, so that exact edges do not pick up a neighbour.
        tx = np.clip(np.floor(u - np.sign(u2 - u1) * 1e-4), 0, tw - 1).astype(int)
        ty = np.clip(np.floor(v - np.sign(v2 - v1) * 1e-4), 0, th - 1).astype(int)
        texel = texture[ty, tx]
        mask = inside & (texel[..., 3] > 25)
        depth = tl[2] + s * ad + t * bd - bias
        region = self.depth[y0:y1, x0:x1]
        mask &= depth < region
        if not mask.any():
            return
        region[mask] = depth[mask]
        self.rgb[y0:y1, x0:x1][mask] = texel[..., :3][mask] * shade

    def image(self):
        return Image.fromarray(np.clip(self.rgb, 0, 255).astype(np.uint8), "RGB").convert("RGBA")


def render(model, textures, view=(1, -0.75, 1), scale=12, size=(360, 360), floor=None, lit=False):
    """model: parsed JSON; textures: {"#key": PIL image}; floor: an optional PIL texture laid out around the block."""
    cv = Canvas(view, scale, size)
    if floor is not None:
        f = np.asarray(floor.convert("RGBA"), dtype=np.float32)
        for bx in range(-1, 2):
            for bz in range(-1, 2):
                x0, z0 = bx * 16, bz * 16
                pts = [(x0, -0.001, z0), (x0 + 16, -0.001, z0), (x0 + 16, -0.001, z0 + 16), (x0, -0.001, z0 + 16)]
                cv.quad(pts, f, [0, 0, 16, 16], 0.85 if (bx, bz) != (0, 0) else 0.8)
    cache = {k: np.asarray(v.convert("RGBA"), dtype=np.float32) for k, v in textures.items()}
    for element in model["elements"]:
        a, b = element["from"], element["to"]
        for name, f in element["faces"].items():
            pts = [_rotate(p, element.get("rotation")) for p in corners(name, a, b)]
            tl, tr, _br, bl = pts
            normal = _cross(tuple(q - r for q, r in zip(bl, tl)), tuple(q - r for q, r in zip(tr, tl)))
            if _dot(normal, cv.forward) >= 0:
                continue
            ref = f["texture"]
            while ref.startswith("#") and ref[1:] in model["textures"] and model["textures"][ref[1:]].startswith("#"):
                ref = model["textures"][ref[1:]]
            uv = f.get("uv", default_uv(name, a, b))
            turn = f.get("rotation", 0)
            if turn:
                pts = pts[turn // 90:] + pts[:turn // 90]
            emissive = lit and "forge_data" in f
            shade = 1.0 if emissive or not element.get("shade", True) else SHADE[_nearest(normal)]
            cv.quad(pts, cache[ref], uv, shade)
    return cv.image()


def floor_texture():
    t = Tex()
    planks(t, 0, 0, 32, 32, 5, board=8, palette=SPRUCE, base=4)
    return t.im


# ---------------------------------------------------------------------------------------------------------------------
# More drawing helpers.

STEEL = ["#1f2327", "#2a2f34", "#363c42", "#434a51", "#525a62", "#636c75", "#78818a", "#929ba3"]


def disc(t, cx, cy, r, color, x0=None, y0=None, x1=None, y1=None):
    """Fills pixels whose centres lie within r of (cx, cy)."""
    for y in range(int(math.floor(cy - r)) - 1, int(math.ceil(cy + r)) + 1):
        for x in range(int(math.floor(cx - r)) - 1, int(math.ceil(cx + r)) + 1):
            if (x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2 <= r * r:
                if x0 is None or (x0 <= x < x1 and y0 <= y < y1):
                    t.set(x, y, color)


def line(t, x0, y0, x1, y1, color):
    """A one-pixel line between pixel centres."""
    n = max(abs(x1 - x0), abs(y1 - y0), 1)
    for i in range(int(round(n)) + 1):
        f = i / max(1, round(n))
        t.set(int(round(x0 + (x1 - x0) * f)), int(round(y0 + (y1 - y0) * f)), color)


def hline(t, x0, x1, y, color):
    for x in range(x0, x1):
        t.set(x, y, color)


def vline(t, x, y0, y1, color):
    for y in range(y0, y1):
        t.set(x, y, color)


def tread(t, x0, y0, x1, y1, palette, base=3):
    """Diamond tread plate."""
    t.rect(x0, y0, x1, y1, palette[base])
    for y in range(y0, y1):
        for x in range(x0, x1):
            i, j = x - x0, y - y0
            if (i + 2 * (j // 2)) % 4 == 0 and j % 2 == 0:
                t.set(x, y, palette[base + 2])
            elif (i + 2 * (j // 2)) % 4 == 1 and j % 2 == 1:
                t.set(x, y, palette[base - 1])


def fill_region(color):
    return lambda t, x0, y0, x1, y1: t.rect(x0, y0, x1, y1, color)


def bevel_region(palette, mid, light=2, dark=2):
    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, palette[mid])
        t.outline(x0, y0, x1, y1, palette[min(len(palette) - 1, mid + light)], palette[max(0, mid - dark)])

    return draw


def strip_region(palette, mid, vertical=False):
    """A strip lit along its first edge and shaded along its last (a rod or a rail seen side on)."""

    def draw(t, x0, y0, x1, y1):
        t.rect(x0, y0, x1, y1, palette[mid])
        if vertical:
            if x1 - x0 > 1:
                vline(t, x0, y0, y1, palette[min(len(palette) - 1, mid + 2)])
                vline(t, x1 - 1, y0, y1, palette[max(0, mid - 2)])
        else:
            if y1 - y0 > 1:
                hline(t, x0, x1, y0, palette[min(len(palette) - 1, mid + 2)])
                hline(t, x0, x1, y1 - 1, palette[max(0, mid - 2)])

    return draw


def ref(folder, name):
    return f"frostedheart:block/{folder}/{name}"
