"""Draws the comic-style art for the start screen into game/src/main/resources/Interface/Title/.

Usage (from the project root):
    python3 tools/title/make_title_assets.py <path to Bangers font (.ttf or .woff)> <path to logo.png>

Bangers is an Open Font License comic font (Google Fonts / @fontsource/bangers).
Author: Abdelrahman Samy - https://abdelrahmansamy.com
"""
import math, os, random, shutil, sys
from PIL import Image, ImageDraw, ImageFont

FONT, LOGO = sys.argv[1], sys.argv[2]
OUT = "game/src/main/resources/Interface/Title"
os.makedirs(OUT, exist_ok=True)

INK = (20, 20, 28, 255)
RED = (214, 40, 40, 255)
RED_HOT = (240, 70, 60, 255)
CREAM = (250, 238, 210, 255)
YELLOW = (255, 206, 60, 255)
NAVY = (40, 44, 66, 255)
WHITE = (255, 255, 255, 255)


def font(size):
    return ImageFont.truetype(FONT, size)


def outlined_text(draw, xy, text, f, fill, stroke, stroke_w, shadow=None, shadow_off=(6, 6)):
    x, y = xy
    if shadow:
        draw.text((x + shadow_off[0], y + shadow_off[1]), text, font=f, fill=shadow, stroke_width=stroke_w, stroke_fill=shadow)
    draw.text((x, y), text, font=f, fill=fill, stroke_width=stroke_w, stroke_fill=stroke)


def centred(draw, box, text, f, **kw):
    l, t, r, b = draw.textbbox((0, 0), text, font=f, stroke_width=kw.get("stroke_w", 0))
    w, h = r - l, b - t
    x = box[0] + (box[2] - box[0] - w) / 2 - l
    y = box[1] + (box[3] - box[1] - h) / 2 - t
    outlined_text(draw, (x, y), text, f, **kw)


# --- buttons: slanted comic panels -----------------------------------------------------------
def button(name, label, panel, w=600, h=180):
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    slant = 34
    shadow = [(slant + 14, 22), (w - 6, 22), (w - slant - 6, h - 6), (14, h - 6)]
    body = [(slant, 8), (w - 20, 8), (w - slant - 20, h - 20), (0 + 2, h - 20)]
    d.polygon(shadow, fill=INK)
    d.polygon(body, fill=panel, outline=INK)
    d.line(body + [body[0]], fill=INK, width=10, joint="curve")
    # little speed streaks on the left
    for i, yy in enumerate((48, 82, 116)):
        d.line([(slant + 18, yy), (slant + 70 - i * 10, yy)], fill=(255, 255, 255, 140), width=6)
    centred(d, (20, 4, w - 40, h - 20), label, font(118), fill=CREAM, stroke=INK, stroke_w=7, shadow=INK, shadow_off=(5, 6))
    img.save(f"{OUT}/{name}.png")


button("start", "START", RED)
button("start_hover", "START", RED_HOT if False else YELLOW)
button("quit", "QUIT", NAVY, w=440, h=150)
button("quit_hover", "QUIT", YELLOW, w=440, h=150)

# --- burst stickers ("POW!") -------------------------------------------------------------------
WORDS = ["POW!", "BAM!", "8:00 AM!", "DEADLINE!", "EXAM!", "OH NO!", "ZZZ...", "RUN!"]
for i, word in enumerate(WORDS):
    rnd = random.Random(100 + i)
    w, h = 460, 320
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy, spikes = w / 2, h / 2, 16
    pts = []
    for k in range(spikes * 2):
        a = math.pi * k / spikes + rnd.uniform(-0.06, 0.06)
        r = (rnd.uniform(0.92, 1.0) if k % 2 == 0 else rnd.uniform(0.62, 0.7))
        pts.append((cx + math.cos(a) * r * (w / 2 - 10), cy + math.sin(a) * r * (h / 2 - 10)))
    d.polygon([(x + 8, y + 10) for x, y in pts], fill=INK)                 # drop shadow
    d.polygon(pts, fill=YELLOW if i % 3 else (255, 255, 255, 255))
    d.line(pts + [pts[0]], fill=INK, width=9, joint="curve")
    size = 96 if len(word) <= 5 else 70
    centred(d, (40, 30, w - 40, h - 30), word, font(size), fill=RED, stroke=INK, stroke_w=6, shadow=INK, shadow_off=(4, 5))
    img.save(f"{OUT}/burst_{i}.png")

# --- flying exam papers ------------------------------------------------------------------------
for i in range(3):
    rnd = random.Random(200 + i)
    w, h = 150, 190
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.polygon([(6, 6), (w - 34, 6), (w - 6, 34), (w - 6, h - 6), (6, h - 6)], fill=CREAM, outline=INK)
    d.line([(6, 6), (w - 34, 6), (w - 6, 34), (w - 6, h - 6), (6, h - 6), (6, 6)], fill=INK, width=5)
    d.polygon([(w - 34, 6), (w - 34, 34), (w - 6, 34)], fill=(220, 205, 170, 255), outline=INK)
    for y in range(44, h - 20, 16):
        d.line([(20, y), (w - 20 - rnd.randint(0, 40), y)], fill=(120, 120, 130, 255), width=4)
    if i == 0:
        outlined_text(d, (22, 12), "F", font(40), fill=RED, stroke=INK, stroke_w=2)
    img.save(f"{OUT}/paper_{i}.png")

# --- halftone dot tile (tinted and scrolled in game) -----------------------------------------
tile = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
d = ImageDraw.Draw(tile)
for (x, y) in [(16, 16), (48, 48)]:
    d.ellipse([x - 9, y - 9, x + 9, y + 9], fill=WHITE)
tile.save(f"{OUT}/halftone.png")

# --- key hint ------------------------------------------------------------------------------
img = Image.new("RGBA", (760, 90), (0, 0, 0, 0))
d = ImageDraw.Draw(img)
centred(d, (0, 0, 760, 90), "PRESS ENTER TO START", font(70), fill=CREAM, stroke=INK, stroke_w=6, shadow=INK, shadow_off=(4, 4))
img.save(f"{OUT}/press_enter.png")

# --- the logo itself, untouched --------------------------------------------------------------
shutil.copyfile(LOGO, f"{OUT}/logo.png")
print("title assets written to", OUT)
