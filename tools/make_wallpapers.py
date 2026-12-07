#!/usr/bin/env python3
"""Generates Windroid's desktop wallpapers (original abstract designs, no third-party art) into
app/src/main/assets/wallpapers/wallpaper-N/ (image.jpg + config.json with "mode": "cover").
Deterministic: the same script always produces the same images."""
import json, math, os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app/src/main/assets/wallpapers")
W, H = 1920, 1080
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)


def rgb(h): return np.array([int(h[i:i + 2], 16) for i in (1, 3, 5)], np.float32)


def lerp(a, b, t): return a + (b - a) * t[..., None]


def vgrad(top, bottom, angle=0.0):
    """Linear gradient; angle in degrees (0 = top to bottom)."""
    a = math.radians(angle)
    t = ((xx - W / 2) * math.sin(a) + (yy - H / 2) * math.cos(a))
    t = (t - t.min()) / (t.max() - t.min())
    return lerp(rgb(top), rgb(bottom), t)


def glow(img, cx, cy, radius, color, strength):
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / radius
    t = np.clip(np.exp(-d * d) * strength, 0, 1)
    return lerp(img, np.broadcast_to(rgb(color), img.shape), t)


def to_image(arr): return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGB")


def overlay_shapes(base, draw_fn, blur):
    layer = Image.new("RGBA", base.size, (0, 0, 0, 0))
    draw_fn(ImageDraw.Draw(layer))
    if blur: layer = layer.filter(ImageFilter.GaussianBlur(blur))
    out = base.convert("RGBA"); out.alpha_composite(layer)
    return out.convert("RGB")


def petals():
    """Soft blue 'flower of light' in the centre - layered translucent ellipses."""
    img = vgrad("#0a1f4d", "#020a1e")
    img = glow(img, W * 0.5, H * 0.55, 700, "#1e63d6", 0.9)
    img = glow(img, W * 0.5, H * 0.55, 260, "#7fc1ff", 0.8)
    base = to_image(img)

    def draw(d):
        cx, cy = W * 0.5, H * 0.56
        for ring, (n, length, width, alpha, col) in enumerate([
                (10, 520, 150, 70, (40, 110, 230)), (10, 400, 120, 90, (70, 150, 250)),
                (8, 280, 95, 110, (130, 195, 255)), (6, 160, 70, 140, (210, 235, 255))]):
            for i in range(n):
                ang = math.tau * i / n + ring * 0.31
                petal = Image.new("RGBA", (int(length * 2), int(length * 2)), (0, 0, 0, 0))
                ImageDraw.Draw(petal).ellipse((length, length - width / 2, length * 2, length + width / 2), fill=col + (alpha,))
                petal = petal.rotate(-math.degrees(ang), resample=Image.BICUBIC)
                d._image.alpha_composite(petal, (int(cx - length), int(cy - length)))
    return overlay_shapes(base, draw, 6)


def waves(top, bottom, bands, glow_color):
    """Flowing ribbons of light."""
    img = vgrad(top, bottom, 20)
    img = glow(img, W * 0.7, H * 0.3, 900, glow_color, 0.35)
    for i, (amp, freq, phase, y0, width, color, strength) in enumerate(bands):
        centre = y0 * H + amp * np.sin(xx / W * math.tau * freq + phase) + 0.25 * amp * np.sin(xx / W * math.tau * freq * 2.3 + phase * 1.7)
        dist = np.abs(yy - centre) / width
        t = np.clip(np.exp(-dist * dist) * strength, 0, 1)
        img = lerp(img, np.broadcast_to(rgb(color), img.shape), t)
    return to_image(img).filter(ImageFilter.GaussianBlur(1.2))


def rays():
    """Light beams from the top-left over a deep blue gradient."""
    img = vgrad("#0b3a8c", "#041633", 30)
    ox, oy = -W * 0.1, -H * 0.25
    ang = np.arctan2(yy - oy, xx - ox)
    dist = np.sqrt((xx - ox) ** 2 + (yy - oy) ** 2) / (W * 1.3)
    beams = np.zeros_like(ang)
    for k, (a0, w, s) in enumerate([(0.42, 0.035, 0.55), (0.55, 0.02, 0.45), (0.68, 0.05, 0.5), (0.83, 0.025, 0.4), (0.98, 0.04, 0.35)]):
        beams += s * np.exp(-((ang - a0) / w) ** 2)
    t = np.clip(beams * np.clip(1.15 - dist, 0, 1), 0, 1)
    img = lerp(img, np.broadcast_to(rgb("#9fd3ff"), img.shape), t * 0.8)
    img = glow(img, ox + W * 0.05, oy + H * 0.2, 500, "#e6f4ff", 0.6)
    return to_image(img)


def hills():
    """Layered hills at sunrise (landscape only)."""
    img = vgrad("#2f5fb3", "#ffb37a")
    img = glow(img, W * 0.62, H * 0.62, 420, "#fff1c9", 0.95)
    base = to_image(img)

    def draw(d):
        layers = [(0.62, 70, 1.3, 0.4, (112, 132, 190)), (0.70, 60, 1.8, 1.9, (80, 100, 160)),
                  (0.79, 55, 1.1, 3.1, (52, 70, 125)), (0.88, 45, 2.2, 0.7, (30, 44, 88))]
        for y0, amp, freq, phase, col in layers:
            pts = [(x, H * y0 + amp * math.sin(x / W * math.tau * freq + phase) + amp * 0.35 * math.sin(x / W * math.tau * freq * 2.7 + phase))
                   for x in range(0, W + 20, 20)]
            d.polygon(pts + [(W, H), (0, H)], fill=col + (255,))
    return overlay_shapes(base, draw, 0)


def soft_circles():
    """Light, calm: pastel gradient with large soft circles."""
    img = vgrad("#e8f1ff", "#c9dcff", 60)
    base = to_image(img)

    def draw(d):
        for cx, cy, r, col in [(0.2, 0.3, 380, (120, 170, 255, 90)), (0.75, 0.65, 460, (150, 120, 255, 70)),
                               (0.55, 0.2, 260, (90, 200, 255, 80)), (0.35, 0.85, 300, (255, 160, 200, 55))]:
            d.ellipse((cx * W - r, cy * H - r, cx * W + r, cy * H + r), fill=col)
    return overlay_shapes(base, draw, 60)


WALLPAPERS = {
    "wallpaper-4": petals,
    "wallpaper-5": lambda: waves("#06213f", "#0b4f8a", [
        (90, 1.0, 0.0, 0.55, 26, "#5ec8ff", 0.9), (70, 1.3, 1.2, 0.62, 18, "#a5e3ff", 0.8),
        (110, 0.8, 2.4, 0.7, 40, "#2d8de0", 0.7)], "#2b7cd3"),
    "wallpaper-6": rays,
    "wallpaper-7": hills,
    "wallpaper-8": soft_circles,
    "wallpaper-9": lambda: waves("#1b1035", "#3a1c6b", [
        (100, 0.9, 0.5, 0.5, 30, "#b07cff", 0.85), (80, 1.2, 2.0, 0.58, 20, "#ff9bd5", 0.7),
        (120, 0.7, 3.3, 0.68, 45, "#6a5cff", 0.6)], "#7d4be0"),
}

for wid, fn in WALLPAPERS.items():
    folder = os.path.join(OUT, wid); os.makedirs(folder, exist_ok=True)
    fn().save(os.path.join(folder, "image.jpg"), quality=88, optimize=True, progressive=True)
    with open(os.path.join(folder, "config.json"), "w") as f:
        json.dump({"mode": "cover", "image": "image.jpg"}, f, indent=4)
    print(wid, os.path.getsize(os.path.join(folder, "image.jpg")) // 1024, "KB")
