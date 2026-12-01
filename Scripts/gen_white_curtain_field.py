"""Bake the repeating profile and drifting snow streaks for the wind-driven snow front (NumPy and Pillow)."""
from pathlib import Path

import numpy as np
from PIL import Image

SIZE = 128
rng = np.random.default_rng(52491)
v, u = (np.indices((SIZE, SIZE)) + 0.5) / SIZE


def noise(x, y, columns, rows):
    """Periodic smooth value noise, in [0, 1]."""
    grid = rng.random((rows, columns))
    fx, ix = np.modf((x % 1) * columns)
    fy, iy = np.modf((y % 1) * rows)
    ix, iy = ix.astype(int) % columns, iy.astype(int) % rows
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
    top = (1 - fx) * grid[iy, ix] + fx * grid[iy, (ix + 1) % columns]
    bottom = (1 - fx) * grid[(iy + 1) % rows, ix] + fx * grid[(iy + 1) % rows, (ix + 1) % columns]
    return (1 - fy) * top + fy * bottom


# R and G set the crest and leading edge across the wind. Short, torn sections break up its skyline.
x = u + 0.065 * (noise(u, v, 4, 4) - 0.5)
y = v + 0.09 * (noise(u, v, 5, 3) - 0.5)
crest = 0.55 * noise(x, y, 5, 3) + 0.30 * noise(x, y, 11, 4) + 0.15 * noise(x, y, 31, 8)
crest = 0.52 + 1.35 * (crest - 0.5)
nose = 0.66 * noise(x, y, 7, 3) + 0.34 * noise(x, y, 17, 6)

# B varies the amount of airborne snow in long sheets. A carries short bright filaments within them.
# Both tile in world space. The shader maps their long axis along the wind at ground level.
bend = 0.055 * (noise(u, v, 5, 4) - 0.5) + 0.018 * (noise(u, v, 13, 7) - 0.5)
layer = v + bend
sheets = 0.68 * noise(u, layer, 5, 17) + 0.32 * noise(u, layer, 10, 39)
thin = np.clip((noise(u, layer, 12, 51) - 0.49) * 2.8, 0.0, 1.0)
filaments = thin * (0.24 + 0.76 * noise(u, v, 7, 11))
channels = np.stack((crest, nose, sheets, filaments), axis=-1)
image = Image.fromarray(np.uint8(np.clip(channels, 0, 1) * 255 + 0.5))
image.save(Path(__file__).resolve().parents[1] / 'src/main/resources/assets/frostedheart/textures/environment/snow_front.png', optimize=True)
