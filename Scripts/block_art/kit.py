"""方块美术的共用工具：16 像素贴图、贴图区域打包、模型元素构造、带深度缓冲的离线预览。

Shared tools for the block art: 16 px textures at one pixel per model unit, packing of texture regions, model element
builders, blockstate builders and an offline preview with a depth buffer. The town look itself (palette, materials,
the status lamp) lives in style.py.

At one pixel per unit every element edge should sit on a whole unit; a half unit gives half-pixel texels next to whole
ones, which is what made the earlier 32 px art look foreign in a 16 px game.
"""
import math

import numpy as np
from PIL import Image


def rgba(color, alpha=255):
    if isinstance(color, tuple):
        return color if len(color) == 4 else color + (alpha,)
    return int(color[1:3], 16), int(color[3:5], 16), int(color[5:7], 16), alpha


def lerp(c1, c2, f):
    a, b = rgba(c1), rgba(c2)
    return tuple(int(round(a[i] + (b[i] - a[i]) * f)) for i in range(3)) + (255,)


class Tex:
    def __init__(self, size=16):
        self.size = size
        self.im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        self.px = self.im.load()

    def set(self, x, y, color):
        if 0 <= x < self.size and 0 <= y < self.size:
            self.px[x, y] = rgba(color) if color is not None else (0, 0, 0, 0)

    def get(self, x, y):
        return self.px[x, y]

    def rect(self, x0, y0, x1, y1, color):
        """Fills x0 ≤ x < x1, y0 ≤ y < y1."""
        for y in range(y0, y1):
            for x in range(x0, x1):
                self.set(x, y, color)

    def outline(self, x0, y0, x1, y1, light, dark):
        """A bevel: light along the top and left edge, dark along the bottom and right (x1, y1 exclusive)."""
        for x in range(x0, x1):
            self.set(x, y0, light)
            self.set(x, y1 - 1, dark)
        for y in range(y0, y1):
            self.set(x0, y, light)
            self.set(x1 - 1, y, dark)

    def hline(self, x0, x1, y, color):
        for x in range(x0, x1):
            self.set(x, y, color)

    def vline(self, x, y0, y1, color):
        for y in range(y0, y1):
            self.set(x, y, color)

    def save(self, path):
        self.im.save(path)


class Sheet:
    """A texture of packed regions, asked for in model units (one pixel each) and drawn by their own functions.

    Packing happens once, the first time a uv is read, so every region must be added before the model is built. A
    sheet that does not fit in 16 px grows to 32 and then 64; uvs scale with it, so the density stays one pixel per
    unit.
    """

    def __init__(self, name, size=16):
        self.name = name
        self.size = size
        self.regions = {}
        self.packed = False

    def add(self, key, w, h, draw):
        assert key not in self.regions, key
        assert float(w).is_integer() and float(h).is_integer(), f"{self.name}/{key}: {w}×{h} is not whole pixels"
        self.regions[key] = {"w": int(w), "h": int(h), "draw": draw, "rect": None}
        self.packed = False
        return key

    def _pack(self):
        if self.packed:
            return
        order = sorted(self.regions, key=lambda k: (-self.regions[k]["h"], -self.regions[k]["w"], k))
        for size in (self.size, self.size * 2, self.size * 4):
            sky = [0] * size
            placed = {}
            for key in order:
                r = self.regions[key]
                best = None
                for x in range(0, size - r["w"] + 1):
                    y = max(sky[x:x + r["w"]])
                    if y + r["h"] <= size and (best is None or y < best[1]):
                        best = (x, y)
                if best is None:
                    break
                x, y = best
                placed[key] = (x, y, x + r["w"], y + r["h"])
                for i in range(x, x + r["w"]):
                    sky[i] = y + r["h"]
            if len(placed) == len(order):
                for key, rect in placed.items():
                    self.regions[key]["rect"] = rect
                self.size = size
                self.packed = True
                return
        raise ValueError(f"sheet {self.name} does not fit in {self.size * 4} px")

    def uv(self, key, flip_u=False, flip_v=False):
        self._pack()
        r = self.regions[key]
        k = 16 / self.size
        x0, y0, x1, y1 = r["rect"]
        u = [x0 * k, x1 * k]
        v = [y0 * k, y1 * k]
        if flip_u:
            u.reverse()
        if flip_v:
            v.reverse()
        return [u[0], v[0], u[1], v[1]]

    def draw(self):
        self._pack()
        t = Tex(self.size)
        for key, r in self.regions.items():
            x0, y0, x1, y1 = r["rect"]
            r["draw"](t, x0, y0, x1, y1)
        return t


# --- Model elements. ------------------------------------------------------------------------------------------------

SIDES = ("north", "south", "west", "east")
ALL = ("north", "south", "west", "east", "up", "down")
OPPOSITE = {"north": "south", "south": "north", "west": "east", "east": "west", "up": "down", "down": "up"}


def box(a, b, faces, **extra):
    return {"from": list(a), "to": list(b), "faces": faces, **extra}


def face(texture, uv=None, cull=None, light=None):
    f = {"texture": texture}
    if uv is not None:
        f["uv"] = list(uv)
    if cull:
        f["cullface"] = cull
    if light:
        f["forge_data"] = {"block_light": light, "sky_light": light}
    return f


def cube(textures, light=None):
    """A full block, each face culled against its neighbour. textures: {face: "#key"}; light: {face: level}."""
    light = light or {}
    return box([0, 0, 0], [16, 16, 16], {n: face(textures[n], cull=n, light=light.get(n)) for n in ALL})


def prop(a, b, sheet, texture, ns=None, ew=None, up=None, down=None, north=None, south=None, west=None, east=None,
         light=None, cull=(), **extra):
    """A box whose faces sample named regions of a sheet; a face left as None is omitted.

    ns/ew set both opposite sides; north/south/west/east override one side. A key may be (key, True) to mirror it.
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
        faces[name] = face(texture, sheet.uv(key, flip_u=flip), cull=name if name in cull else None, light=light)
    return box(a, b, faces, **extra)


def check(model, scales):
    """Problems a model may have: uv regions not one pixel per unit, edges off the pixel grid, bad rotations.

    scales: {"#texture": its width / 16}, since a 32 px sheet keeps the density with half the uv span.
    """
    problems = []
    for i, e in enumerate(model["elements"]):
        (x1, y1, z1), (x2, y2, z2) = e["from"], e["to"]
        for c in e["from"] + e["to"]:
            if not float(c).is_integer():
                problems.append(f"element {i}: {e['from']}–{e['to']} is off the pixel grid")
                break
        r = e.get("rotation")
        if r and r["angle"] not in (-45, -22.5, 0, 22.5, 45):
            problems.append(f"element {i}: rotation {r['angle']} is not allowed")
        dims = {"north": (x2 - x1, y2 - y1), "south": (x2 - x1, y2 - y1), "west": (z2 - z1, y2 - y1),
                "east": (z2 - z1, y2 - y1), "up": (x2 - x1, z2 - z1), "down": (x2 - x1, z2 - z1)}
        for name, f in e["faces"].items():
            if "uv" not in f:
                continue
            u1, v1, u2, v2 = f["uv"]
            k = scales.get(f["texture"], 1)
            w, h = abs(u2 - u1) * k, abs(v2 - v1) * k
            fw, fh = dims[name]
            if abs(w - fw) > 0.01 or abs(h - fh) > 0.01:
                problems.append(f"element {i} {name}: face {fw}×{fh}, uv {w}×{h}")
    return problems


# --- Blockstates. ---------------------------------------------------------------------------------------------------

Y_ROT = {"north": 0, "east": 90, "south": 180, "west": 270}
# For six-way facing: the model's front looks north; up and down tilt it with x.
XY_ROT = {"north": (0, 0), "east": (0, 90), "south": (0, 180), "west": (0, 270), "up": (270, 0), "down": (90, 0)}


def variants(model_of, facing, extra=(), legacy=None):
    """Variants over facing × the extra properties.

    model_of(props) gives the model for the extra properties; facing is "horizontal" or "all". extra: list of
    (property, values). legacy: the facing whose rotation up and down borrow, for horizontal blocks whose facing
    property still allows them.
    """
    if facing == "all":
        rotations = dict(XY_ROT)
    else:
        rotations = {f: (0, y) for f, y in Y_ROT.items()}
        if legacy is not None:
            rotations["up"] = rotations["down"] = rotations[legacy]
    combos = [{}]
    for prop_name, values in extra:
        combos = [{**c, prop_name: v} for c in combos for v in values]
    out = {}
    for c in combos:
        for f, (x, y) in rotations.items():
            key = ",".join([f"facing={f}"] + [f"{k}={v}" for k, v in c.items()])
            v = {"model": model_of(c)}
            if x:
                v["x"] = x
            if y:
                v["y"] = y
            out[key] = v
    return {"variants": out}


# --- Preview: an orthographic depth-buffered rasteriser with default UVs and directional shading. --------------------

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


def _block_rotate(p, x_rot, y_rot):
    """The blockstate's rotation: x first, then y, both clockwise looking down the axis, about the block centre."""
    if x_rot:
        p = _rotate(p, {"origin": [8, 8, 8], "axis": "x", "angle": -x_rot})
    if y_rot:
        p = _rotate(p, {"origin": [8, 8, 8], "axis": "y", "angle": -y_rot})
    return p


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

    def quad(self, pts, texture, uv, shade):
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
        tx = np.clip(np.floor(u - np.sign(u2 - u1) * 1e-4), 0, tw - 1).astype(int)
        ty = np.clip(np.floor(v - np.sign(v2 - v1) * 1e-4), 0, th - 1).astype(int)
        texel = texture[ty, tx]
        mask = inside & (texel[..., 3] > 25)
        depth = tl[2] + s * ad + t * bd
        region = self.depth[y0:y1, x0:x1]
        mask &= depth < region
        if not mask.any():
            return
        region[mask] = depth[mask]
        self.rgb[y0:y1, x0:x1][mask] = texel[..., :3][mask] * shade

    def image(self):
        return Image.fromarray(np.clip(self.rgb, 0, 255).astype(np.uint8), "RGB").convert("RGBA")


def render(model, textures, view=(1, -0.75, 1), scale=12, size=(360, 360), floor=None, lit=False, rot=(0, 0),
           neighbours=None):
    """model: parsed JSON; textures: {"#key": PIL image}; floor: a PIL texture laid out around the block; rot: the
    blockstate's (x, y); neighbours: a PIL texture for full blocks standing west and east of it (a wall)."""
    cv = Canvas(view, scale, size)
    if floor is not None:
        f = np.asarray(floor.convert("RGBA"), dtype=np.float32)
        for bx in range(-1, 2):
            for bz in range(-1, 2):
                x0, z0 = bx * 16, bz * 16
                pts = [(x0, -0.001, z0), (x0 + 16, -0.001, z0), (x0 + 16, -0.001, z0 + 16), (x0, -0.001, z0 + 16)]
                cv.quad(pts, f, [0, 0, 16, 16], 0.85 if (bx, bz) != (0, 0) else 0.8)
    if neighbours is not None:
        n = np.asarray(neighbours.convert("RGBA"), dtype=np.float32)
        for dx in (-16, 16):
            for name in ALL:
                pts = [(p[0] + dx, p[1], p[2]) for p in corners(name, (0, 0, 0), (16, 16, 16))]
                tl, tr, _br, bl = pts
                normal = _cross(tuple(q - r for q, r in zip(bl, tl)), tuple(q - r for q, r in zip(tr, tl)))
                if _dot(normal, cv.forward) < 0:
                    cv.quad(pts, n, [0, 0, 16, 16], SHADE[name])
    cache = {k: np.asarray(v.convert("RGBA"), dtype=np.float32) for k, v in textures.items()}
    for element in model["elements"]:
        a, b = element["from"], element["to"]
        for name, f in element["faces"].items():
            pts = [_block_rotate(_rotate(p, element.get("rotation")), *rot) for p in corners(name, a, b)]
            tl, tr, _br, bl = pts
            normal = _cross(tuple(q - r for q, r in zip(bl, tl)), tuple(q - r for q, r in zip(tr, tl)))
            if _dot(normal, cv.forward) >= 0:
                continue
            ref = f["texture"]
            uv = f.get("uv", default_uv(name, a, b))
            emissive = lit and "forge_data" in f
            shade = 1.0 if emissive or not element.get("shade", True) else SHADE[_nearest(normal)]
            cv.quad(pts, cache[ref], uv, shade)
    return cv.image()


def _face_quad(side, u0, v0, u1, v1):
    """The model-space box of a zero-thickness quad covering texture pixels u0–u1, v0–v1 of a full block's face."""
    return {
        "north": ([16 - u1, 16 - v1, 0], [16 - u0, 16 - v0, 0]),
        "south": ([u0, 16 - v1, 16], [u1, 16 - v0, 16]),
        "west": ([0, 16 - v1, u0], [0, 16 - v0, u1]),
        "east": ([16, 16 - v1, 16 - u1], [16, 16 - v0, 16 - u0]),
        "up": ([u0, 16, v0], [u1, 16, v1]),
        "down": ([u0, 0, 16 - v1], [u1, 0, 16 - v0]),
    }[side]


def full_block(textures, lights=None):
    """A full block whose faces may carry glowing or swapped patches without leaving the block's outline.

    textures: {face: "#key"}. lights: {face: [(u0, v0, u1, v1, level[, texture, uv]), ...]} in that face's texture
    pixels; a patch may sample another texture (e.g. the shared signal lamp sheet) instead of the face's own. A face
    with patches is split into flat quads lying on the block's surface — the patches and the rest around them — so
    only the patches glow; every quad is culled against the neighbour as the face it belongs to.
    """
    lights = lights or {}
    plain = {n: face(textures[n], cull=n) for n in ALL if not lights.get(n)}
    elements = [box([0, 0, 0], [16, 16, 16], plain)] if plain else []
    for side, patches in lights.items():
        if not patches:
            continue
        us = sorted({0, 16, *[p[0] for p in patches], *[p[2] for p in patches]})
        vs = sorted({0, 16, *[p[1] for p in patches], *[p[3] for p in patches]})

        def patch_at(u, v):
            for p in patches:
                if p[0] <= u < p[2] and p[1] <= v < p[3]:
                    return p
            return None

        for j in range(len(vs) - 1):
            run = None
            for i in range(len(us) - 1):
                p = patch_at(us[i], vs[j])
                if p is None and run and run[2] is None:
                    run[1] = us[i + 1]
                    continue
                if run:
                    elements.append(_quad(side, textures[side], run, vs[j], vs[j + 1]))
                run = [us[i], us[i + 1], p]
            elements.append(_quad(side, textures[side], run, vs[j], vs[j + 1]))
    return elements


def _quad(side, texture, run, v0, v1):
    u0, u1, p = run
    a, b = _face_quad(side, u0, v0, u1, v1)
    if p is None:
        return box(a, b, {side: face(texture, cull=side)})
    level = p[4] or None
    if len(p) > 5:
        # The patch samples its own texture: map this quad's share of the patch into the patch's uv.
        tex, (pu0, pv0, pu1, pv1) = p[5], p[6]
        fu = lambda u: pu0 + (u - p[0]) / (p[2] - p[0]) * (pu1 - pu0)
        fv = lambda v: pv0 + (v - p[1]) / (p[3] - p[1]) * (pv1 - pv0)
        return box(a, b, {side: face(tex, uv=[fu(u0), fv(v0), fu(u1), fv(v1)], cull=side, light=level)})
    return box(a, b, {side: face(texture, cull=side, light=level)})
