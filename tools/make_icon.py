#!/usr/bin/env python3
"""Generates the launcher icon resources from tools/icon/windroid-icon.png (transparent background).
Adaptive icon: white background + foreground (art inside the safe zone) + monochrome (themed icons)."""
import os
from PIL import Image, ImageChops

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res")
src = Image.open(os.path.join(ROOT, "tools/icon/windroid-icon.png")).convert("RGBA")
art = src.crop(src.getchannel("A").point(lambda a: 255 if a > 8 else 0).getbbox())

DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}

def place(canvas_px, fraction, image):
    """Centers [image] scaled so its longer side is [fraction] of the canvas."""
    out = Image.new("RGBA", (canvas_px, canvas_px), (0, 0, 0, 0))
    side = round(canvas_px * fraction)
    w, h = image.size
    s = side / max(w, h)
    img = image.resize((max(1, round(w * s)), max(1, round(h * s))), Image.LANCZOS)
    out.alpha_composite(img, ((canvas_px - img.width) // 2, (canvas_px - img.height) // 2))
    return out

# Monochrome: keep the coloured/dark parts, drop the white parts (they read as holes, like the original).
r, g, b, a = art.split()
whiteness = ImageChops.darker(ImageChops.darker(r, g), b)        # min(r,g,b): high only for white/light grey
mono_alpha = ImageChops.multiply(a, whiteness.point(lambda v: 255 if v < 200 else 0))
mono = Image.new("RGBA", art.size, (255, 255, 255, 0)); mono.putalpha(mono_alpha)

for name, d in DENSITIES.items():
    folder = os.path.join(RES, f"mipmap-{name}"); os.makedirs(folder, exist_ok=True)
    fg = round(108 * d)
    place(fg, 0.58, art).save(os.path.join(folder, "ic_launcher_foreground.png"), optimize=True)
    place(fg, 0.58, mono).save(os.path.join(folder, "ic_launcher_monochrome.png"), optimize=True)
    # Legacy / non-adaptive uses (about dialog, shortcuts): art on a white rounded square.
    px = round(48 * d)
    legacy = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    from PIL import ImageDraw
    ImageDraw.Draw(legacy).rounded_rectangle((0, 0, px - 1, px - 1), radius=px * 0.22, fill=(255, 255, 255, 255))
    legacy.alpha_composite(place(px, 0.84, art))
    legacy.save(os.path.join(folder, "ic_launcher.png"), optimize=True)
print("ok")
