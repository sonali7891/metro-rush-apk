"""
Metro Rush - Procedural Stylized Textures & Android Launcher Icons
Run:
  python tools/generate_textures.py
"""
import os
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "app", "src", "main"))
TEX_DIR = os.path.join(ROOT, "assets", "textures")
RES_DIR = os.path.join(ROOT, "res")
os.makedirs(TEX_DIR, exist_ok=True)


def make_track_texture():
    """Tileable 3-lane subway track bed: warm gravel ballast, wooden sleepers, shiny twin rails per lane."""
    W, H = 1024, 512
    rng = np.random.default_rng(42)
    # Warm sunlit gravel base
    noise = rng.integers(-18, 19, size=(H, W, 1), dtype=np.int16)
    coarse = np.array(Image.fromarray(rng.integers(0, 255, size=(64, 128), dtype=np.uint8)).resize((W, H), Image.BILINEAR))[:, :, None].astype(np.int16) - 128
    base = np.zeros((H, W, 3), dtype=np.int16)
    base[:, :, 0] = 152 + noise[:, :, 0] + coarse[:, :, 0] // 8
    base[:, :, 1] = 136 + noise[:, :, 0] + coarse[:, :, 0] // 8
    base[:, :, 2] = 118 + noise[:, :, 0] + coarse[:, :, 0] // 10

    img = Image.fromarray(np.clip(base, 0, 255).astype(np.uint8), "RGB")
    draw = ImageDraw.Draw(img)

    # Outer concrete walkways on left/right margins (outside lanes!)
    walk_color = (196, 190, 178)
    walk_edge = (248, 200, 56)  # bright yellow safety stripe!
    draw.rectangle([0, 0, 72, H], fill=walk_color)
    draw.rectangle([W - 72, 0, W, H], fill=walk_color)
    draw.rectangle([72, 0, 88, H], fill=walk_edge)
    draw.rectangle([W - 88, 0, W - 72, H], fill=walk_edge)

    # Subtle dividing curb lines between the 3 lanes
    for sep_x in (int(W * 0.35), int(W * 0.65)):
        draw.rectangle([sep_x - 8, 0, sep_x + 8, H], fill=(116, 104, 92))
        for dy in range(0, H, 64):
            draw.rectangle([sep_x - 3, dy + 10, sep_x + 3, dy + 38], fill=(210, 198, 178))

    # 3 track centers mapping UV x in [0,1] -> world x in [-4.0, +4.0] (width 8.0m)
    # Lane centers: -2.4, 0.0, +2.4 -> u = 0.20, 0.50, 0.80
    lane_centers = [int(W * 0.20), int(W * 0.50), int(W * 0.80)]
    rail_offset = int(W * (0.68 / 8.0))  # gauge ~1.36m

    for cx in lane_centers:
        # Slightly darker gravel trench under rails
        draw.rectangle([cx - rail_offset - 26, 0, cx + rail_offset + 26, H], fill=(118, 106, 94))
        # Wooden sleepers (8 evenly spaced so tiling is seamless!)
        for i in range(8):
            sy = i * (H // 8) + 12
            shade = 96 + (i % 2) * 8
            draw.rectangle([cx - rail_offset - 34, sy, cx + rail_offset + 34, sy + 28], fill=(shade, int(shade * 0.70), int(shade * 0.45)))
            draw.rectangle([cx - rail_offset - 34, sy, cx + rail_offset + 34, sy + 5], fill=(shade + 22, int((shade + 22) * 0.72), int((shade + 22) * 0.48)))
            # Rail bolts
            for rx in (cx - rail_offset, cx + rail_offset):
                draw.rectangle([rx - 10, sy + 6, rx + 10, sy + 22], fill=(64, 68, 76))
        # Shiny twin steel rails
        for rx in (cx - rail_offset, cx + rail_offset):
            draw.rectangle([rx - 11, 0, rx + 11, H], fill=(70, 78, 92))
            draw.rectangle([rx - 6, 0, rx + 6, H], fill=(168, 180, 196))
            draw.rectangle([rx - 2, 0, rx + 2, H], fill=(238, 244, 255))

    # Re-add subtle crisp gravel grain only inside ballast
    img.save(os.path.join(TEX_DIR, "track_bed.png"))
    print("[TEX] track_bed.png saved")


def make_station_wall_texture():
    """Vibrant sunlit brick station wall with colorful street-art geometric graffiti panels!"""
    W, H = 512, 512
    rng = np.random.default_rng(7)
    img = Image.new("RGB", (W, H), (192, 108, 82))
    draw = ImageDraw.Draw(img)

    # Brick grid
    bh, bw = 32, 64
    for row in range(H // bh + 1):
        y = row * bh
        offset = (bw // 2) if row % 2 else 0
        for col in range(-1, W // bw + 2):
            x = col * bw + offset
            tint = int(rng.integers(-18, 18))
            col_rgb = (max(0, min(255, 194 + tint)), max(0, min(255, 106 + tint // 2)), max(0, min(255, 78 + tint // 2)))
            draw.rectangle([x + 2, y + 2, x + bw - 2, y + bh - 2], fill=col_rgb)

    # Concrete upper cornice & lower curb plinth
    draw.rectangle([0, 0, W, 54], fill=(226, 218, 206))
    draw.rectangle([0, 54, W, 68], fill=(176, 166, 152))
    draw.rectangle([0, H - 74, W, H], fill=(138, 134, 128))
    draw.rectangle([0, H - 84, W, H - 74], fill=(248, 202, 56))

    # Colorful vibrant geometric mural panel in the middle (Subway-Surfers street vibe!)
    panel = [28, 118, W - 28, H - 120]
    draw.rounded_rectangle(panel, radius=22, fill=(28, 42, 74), outline=(255, 255, 255), width=6)
    draw.polygon([(38, H - 130), (195, 140), (310, H - 130)], fill=(0, 212, 255))
    draw.polygon([(170, H - 130), (320, 165), (468, H - 130)], fill=(255, 72, 132))
    draw.ellipse([190, 165, 315, 290], fill=(255, 212, 59), outline=(255, 255, 255), width=5)
    # Diagonal street stripes
    for i in range(4):
        sx = 60 + i * 28
        draw.line([(sx, 145), (sx + 55, 240)], fill=(102, 255, 122), width=10)

    img.save(os.path.join(TEX_DIR, "station_wall.png"))
    print("[TEX] station_wall.png saved")


def make_building_texture():
    """Stylized colorful city skyline facade with warm glowing & sky-reflecting windows."""
    W, H = 256, 512
    img = Image.new("RGB", (W, H), (225, 232, 244))
    draw = ImageDraw.Draw(img)
    # Subtle horizontal floor bands
    for y in range(0, H, 64):
        draw.rectangle([0, y, W, y + 6], fill=(195, 206, 224))
    rng = np.random.default_rng(19)
    for row in range(8):
        for col in range(4):
            x0 = 18 + col * 58
            y0 = 14 + row * 64
            lit = rng.random()
            if lit > 0.72:
                wcol = (255, 236, 158)
            elif lit > 0.35:
                wcol = (108, 174, 235)
            else:
                wcol = (64, 108, 164)
            draw.rounded_rectangle([x0, y0, x0 + 40, y0 + 42], radius=4, fill=wcol, outline=(245, 248, 255), width=2)
            # Gloss diagonal reflection
            draw.polygon([(x0 + 4, y0 + 36), (x0 + 18, y0 + 4), (x0 + 26, y0 + 4), (x0 + 12, y0 + 36)], fill=(190, 228, 255) if lit <= 0.72 else (255, 250, 220))
    img.save(os.path.join(TEX_DIR, "building_windows.png"))
    print("[TEX] building_windows.png saved")


def make_blob_shadow_and_glow():
    """Soft radial shadow blob & additive spark glow sprite."""
    S = 128
    yy, xx = np.mgrid[0:S, 0:S]
    dx = (xx - S / 2.0 + 0.5) / (S / 2.0)
    dy = (yy - S / 2.0 + 0.5) / (S / 2.0)
    r = np.sqrt(dx * dx + dy * dy)
    alpha = np.clip((1.0 - r) * 1.35, 0.0, 1.0) ** 1.8
    rgba = np.zeros((S, S, 4), dtype=np.uint8)
    rgba[:, :, 0] = 20
    rgba[:, :, 1] = 26
    rgba[:, :, 2] = 44
    rgba[:, :, 3] = (alpha * 165).astype(np.uint8)
    Image.fromarray(rgba, "RGBA").save(os.path.join(TEX_DIR, "shadow_blob.png"))

    g_alpha = np.clip((1.0 - r), 0.0, 1.0) ** 2.2
    g = np.zeros((S, S, 4), dtype=np.uint8)
    g[:, :, 0:3] = 255
    g[:, :, 3] = (g_alpha * 255).astype(np.uint8)
    Image.fromarray(g, "RGBA").save(os.path.join(TEX_DIR, "glow_dot.png"))
    print("[TEX] shadow_blob.png + glow_dot.png saved")


def make_launcher_icons():
    """Vibrant Subway-Surfers-inspired Metro Rush app icon at all Android mipmap densities."""
    S = 512
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    # Rounded vibrant sky->orange arcade background gradient
    grad = np.zeros((S, S, 4), dtype=np.uint8)
    for y in range(S):
        t = y / (S - 1)
        # Sky cyan top -> bright royal blue mid -> energetic sunset orange bottom
        if t < 0.6:
            u = t / 0.6
            r = int(20 + u * 22)
            g = int(162 - u * 44)
            b = int(255 - u * 15)
        else:
            u = (t - 0.6) / 0.4
            r = int(42 + u * 213)
            g = int(118 + u * 24)
            b = int(240 - u * 190)
        grad[y, :, :] = (r, g, b, 255)
    bg = Image.fromarray(grad, "RGBA")
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle([18, 18, S - 18, S - 18], radius=108, fill=255)
    img.paste(bg, (0, 0), mask)

    # Sunburst rays (alpha-composited cleanly onto opaque background!)
    rays = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    rdraw = ImageDraw.Draw(rays)
    cx, cy = S // 2, int(S * 0.46)
    for i in range(12):
        a0 = i * (math.tau / 12)
        a1 = a0 + math.tau / 28
        p1 = (cx + math.cos(a0) * 320, cy + math.sin(a0) * 320)
        p2 = (cx + math.cos(a1) * 320, cy + math.sin(a1) * 320)
        rdraw.polygon([(cx, cy), p1, p2], fill=(255, 255, 255, 42))
    img = Image.alpha_composite(img, rays)
    draw = ImageDraw.Draw(img)
    # Outer glossy white/yellow badge border
    draw.rounded_rectangle([24, 24, S - 24, S - 24], radius=104, outline=(255, 224, 70, 255), width=16)

    # Stylized speeding subway train coming straight out of frame!
    # Perspective rails
    draw.polygon([(140, 488), (225, 320), (242, 320), (186, 488)], fill=(230, 238, 250, 220))
    draw.polygon([(372, 488), (287, 320), (270, 320), (326, 488)], fill=(230, 238, 250, 220))
    # Train body
    draw.rounded_rectangle([126, 128, 386, 376], radius=48, fill=(230, 52, 72, 255), outline=(255, 255, 255, 255), width=10)
    # Windshield
    draw.rounded_rectangle([156, 174, 356, 266], radius=22, fill=(24, 48, 80, 255))
    draw.polygon([(172, 256), (228, 184), (264, 184), (208, 256)], fill=(102, 198, 255, 200))
    # Yellow speed stripe
    draw.rectangle([136, 286, 376, 314], fill=(255, 212, 59, 255))
    # Glowing twin headlights
    draw.ellipse([156, 324, 204, 360], fill=(255, 250, 170, 255))
    draw.ellipse([308, 324, 356, 360], fill=(255, 250, 170, 255))
    # Top glowing golden coin!
    draw.ellipse([212, 68, 300, 156], fill=(245, 160, 0, 255), outline=(255, 255, 255, 255), width=7)
    draw.ellipse([226, 82, 286, 142], fill=(255, 222, 68, 255))
    draw.polygon([(256, 94), (274, 112), (256, 130), (238, 112)], fill=(255, 250, 210, 255))

    # Re-mask cleanly
    final = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    final.paste(img, (0, 0), mask)

    densities = {
        "mipmap-mdpi": 48,
        "mipmap-hdpi": 72,
        "mipmap-xhdpi": 96,
        "mipmap-xxhdpi": 144,
        "mipmap-xxxhdpi": 192,
    }
    for folder, size in densities.items():
        d = os.path.join(RES_DIR, folder)
        os.makedirs(d, exist_ok=True)
        final.resize((size, size), Image.LANCZOS).save(os.path.join(d, "ic_launcher.png"))
        final.resize((size, size), Image.LANCZOS).save(os.path.join(d, "ic_launcher_round.png"))
    print("[ICON] Launcher icons generated at all 5 mipmap densities")


if __name__ == "__main__":
    make_track_texture()
    make_station_wall_texture()
    make_building_texture()
    make_blob_shadow_and_glow()
    make_launcher_icons()
    print("ALL TEXTURES GENERATED ->", TEX_DIR)
