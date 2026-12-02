"""Orthographic previews of block-model JSON with Minecraft's default face UVs and directional shading."""
import math

from PIL import Image, ImageEnhance

SHADE = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "west": 0.6, "east": 0.6}
NORMAL = {"up": (0, 1, 0), "down": (0, -1, 0), "north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0),
          "east": (1, 0, 0)}


def corners(face, a, b):
    x1, y1, z1 = a
    x2, y2, z2 = b
    return {
        "north": [(x2, y2, z1), (x1, y2, z1), (x1, y1, z1), (x2, y1, z1)],
        "south": [(x1, y2, z2), (x2, y2, z2), (x2, y1, z2), (x1, y1, z2)],
        "west": [(x1, y2, z1), (x1, y2, z2), (x1, y1, z2), (x1, y1, z1)],
        "east": [(x2, y2, z2), (x2, y2, z1), (x2, y1, z1), (x2, y1, z2)],
        "up": [(x1, y2, z1), (x2, y2, z1), (x2, y2, z2), (x1, y2, z2)],
        "down": [(x1, y1, z2), (x2, y1, z2), (x2, y1, z1), (x1, y1, z1)],
    }[face]


def default_uv(face, a, b):
    x1, y1, z1 = a
    x2, y2, z2 = b
    return {
        "down": [x1, 16 - z2, x2, 16 - z1], "up": [x1, z1, x2, z2],
        "north": [16 - x2, 16 - y2, 16 - x1, 16 - y1], "south": [x1, 16 - y2, x2, 16 - y1],
        "west": [z1, 16 - y2, z2, 16 - y1], "east": [16 - z2, 16 - y2, 16 - z1, 16 - y1],
    }[face]


def rotate(point, rotation):
    if not rotation:
        return point
    ox, oy, oz = rotation["origin"]
    angle = math.radians(rotation["angle"])
    x, y, z = point[0] - ox, point[1] - oy, point[2] - oz
    c, s = math.cos(angle), math.sin(angle)
    axis = rotation["axis"]
    if axis == "y":
        x, z = x * c + z * s, -x * s + z * c
    elif axis == "x":
        y, z = y * c - z * s, y * s + z * c
    else:
        x, y = x * c - y * s, x * s + y * c
    return x + ox, y + oy, z + oz


def normalize(v):
    n = math.sqrt(sum(c * c for c in v))
    return tuple(c / n for c in v)


def cross(a, b):
    return a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def render(model, textures, view=(1, -0.8, 1), scale=14, size=(420, 420), y_rot=0):
    """model: parsed JSON; textures: {"#name": PIL image}; view: the direction the camera looks along."""
    forward = normalize(view)
    right = normalize(cross(forward, (0, 1, 0)))
    up = cross(right, forward)
    center = (8, 8, 8)
    canvas = Image.new("RGBA", size, (52, 56, 60, 255))
    faces = []
    block_rotation = {"origin": [8, 8, 8], "axis": "y", "angle": -y_rot} if y_rot else None
    for element in model["elements"]:
        a, b = element["from"], element["to"]
        for name, face in element["faces"].items():
            pts = [rotate(rotate(p, element.get("rotation")), block_rotation) for p in corners(name, a, b)]
            tl, tr, _br, bl = pts
            normal = cross(tuple(q - r for q, r in zip(bl, tl)), tuple(q - r for q, r in zip(tr, tl)))
            if dot(normal, forward) >= 0:
                continue
            mid = tuple(sum(p[i] for p in pts) / 4 for i in range(3))
            faces.append((dot(mid, forward), name, face, pts, element))
    faces.sort(key=lambda f: -f[0])
    for _depth, name, face, pts, element in faces:
        texture = textures[face["texture"]]
        k = texture.size[0] / 16
        u1, v1, u2, v2 = face.get("uv", default_uv(name, element["from"], element["to"]))
        crop = texture.crop((int(round(min(u1, u2) * k)), int(round(min(v1, v2) * k)),
                             max(1, int(round(max(u1, u2) * k))), max(1, int(round(max(v1, v2) * k)))))
        if u1 > u2:
            crop = crop.transpose(Image.FLIP_LEFT_RIGHT)
        if v1 > v2:
            crop = crop.transpose(Image.FLIP_TOP_BOTTOM)
        turn = face.get("rotation", 0)
        if turn:
            pts = pts[turn // 90:] + pts[:turn // 90]
        shade = SHADE[name] if element.get("shade", True) else 1.0
        rgb, alpha = crop.convert("RGB"), crop.getchannel("A")
        rgb = ImageEnhance.Brightness(rgb).enhance(shade)
        crop = rgb.convert("RGBA")
        crop.putalpha(alpha)
        screen = [((dot(p, right) - dot(center, right)) * scale + size[0] / 2,
                   -(dot(p, up) - dot(center, up)) * scale + size[1] / 2) for p in pts]
        (x0, y0), (x1, y1), _, (x3, y3) = screen
        w, h = crop.size
        # screen = P0 + s·(P1 − P0) + t·(P3 − P0), with s = u / w and t = v / h; invert for the affine map
        ax, ay = (x1 - x0) / w, (y1 - y0) / w
        bx, by = (x3 - x0) / h, (y3 - y0) / h
        det = ax * by - bx * ay
        if abs(det) < 1e-9:
            continue
        ia, ib, ic, id_ = by / det, -bx / det, -ay / det, ax / det
        data = (ia, ib, -(ia * x0 + ib * y0), ic, id_, -(ic * x0 + id_ * y0))
        layer = crop.transform(size, Image.AFFINE, data, resample=Image.NEAREST)
        canvas.alpha_composite(layer)
    return canvas
