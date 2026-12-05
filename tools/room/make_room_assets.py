"""Draws the textures for the (deliberately messy) bedroom into game/src/main/resources/Textures/Room/.

Usage (from the project root):
    python3 tools/room/make_room_assets.py <path to Bangers font (.ttf or .woff)>

Author: Abdelrahman Samy - https://abdelrahmansamy.com
"""
import os, random, sys
from PIL import Image, ImageDraw, ImageFont

FONT = sys.argv[1]
OUT = "game/src/main/resources/Textures/Room"
os.makedirs(OUT, exist_ok=True)
INK = (25, 25, 32, 255)
RED = (214, 40, 40, 255)
CREAM = (250, 238, 210, 255)
YELLOW = (255, 206, 60, 255)
NAVY = (40, 44, 66, 255)


def f(size):
    return ImageFont.truetype(FONT, size)


def centred(d, box, text, font, fill, stroke=INK, sw=0):
    l, t, r, b = d.textbbox((0, 0), text, font=font, stroke_width=sw)
    x = box[0] + (box[2] - box[0] - (r - l)) / 2 - l
    y = box[1] + (box[3] - box[1] - (b - t)) / 2 - t
    d.text((x, y), text, font=font, fill=fill, stroke_width=sw, stroke_fill=stroke)


# --- posters -----------------------------------------------------------------------------------
def poster(name, bg, lines, accent):
    img = Image.new("RGBA", (512, 704), bg)
    d = ImageDraw.Draw(img)
    for i in range(0, 704, 22):                       # comic dot rows
        for j in range(0, 512, 22):
            d.ellipse([j + (i // 22 % 2) * 11 - 3, i - 3, j + (i // 22 % 2) * 11 + 3, i + 3], fill=accent)
    d.rectangle([0, 0, 511, 703], outline=INK, width=14)
    y = 80
    for text, size, colour in lines:
        h = size + 30
        centred(d, (30, y, 482, y + h), text, f(size), colour, sw=6)
        y += h
    img.save(f"{OUT}/{name}.png")


poster("poster_0", (214, 40, 40, 255), [("404", 210, CREAM), ("SLEEP", 110, YELLOW), ("NOT FOUND", 84, CREAM)], (190, 30, 30, 255))
poster("poster_1", (40, 44, 66, 255), [("IT WORKS", 92, CREAM), ("ON MY", 92, YELLOW), ("MACHINE", 92, CREAM), ("¯\\_(o_o)_/¯", 60, YELLOW)], (52, 58, 86, 255))
poster("poster_2", (255, 206, 60, 255), [("GIT PUSH", 96, RED), ("--FORCE", 96, NAVY), ("YOLO", 150, RED)], (240, 190, 40, 255))

# --- sticky notes ----------------------------------------------------------------------------
notes = [((255, 236, 120, 255), "EXAM\n9AM!!"), ((255, 160, 190, 255), "FIX\nBUG"), ((150, 220, 255, 255), "SLEEP?"),
         ((170, 240, 150, 255), "DUE\nTODAY")]
for i, (colour, text) in enumerate(notes):
    img = Image.new("RGBA", (128, 128), colour)
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, 127, 14], fill=tuple(max(0, c - 30) for c in colour[:3]) + (255,))
    d.multiline_text((12, 22), text, font=f(40), fill=INK, spacing=0)
    img.save(f"{OUT}/sticky_{i}.png")

# --- blanket: comic plaid that tiles ----------------------------------------------------------
img = Image.new("RGBA", (128, 128), (60, 90, 150, 255))
d = ImageDraw.Draw(img)
for k in (0, 64):
    d.rectangle([k, 0, k + 22, 127], fill=(80, 115, 180, 255))
    d.rectangle([0, k, 127, k + 22], fill=(80, 115, 180, 255))
for k in (32, 96):
    d.line([(k, 0), (k, 127)], fill=(230, 210, 120, 255), width=4)
    d.line([(0, k), (127, k)], fill=(230, 210, 120, 255), width=4)
img.save(f"{OUT}/blanket.png")

# --- exam sheets on the floor (graded, scribbled) --------------------------------------------
for i, grade in enumerate(["F", "D-", "?!", ""]):
    rnd = random.Random(i)
    img = Image.new("RGBA", (256, 362), (248, 246, 238, 255))
    d = ImageDraw.Draw(img)
    for y in range(70, 340, 20):
        d.line([(24, y), (232 - rnd.randint(0, 80), y)], fill=(130, 130, 140, 255), width=3)
    for _ in range(3):                                       # scribbles
        pts = [(rnd.randint(30, 220), rnd.randint(80, 330)) for _ in range(6)]
        d.line(pts, fill=(60, 60, 200, 255), width=3)
    if grade:
        d.ellipse([150, 8, 246, 96], outline=RED, width=7)
        centred(d, (150, 8, 246, 96), grade, f(60), RED)
    d.rectangle([0, 0, 255, 361], outline=(190, 190, 190, 255), width=3)
    img.save(f"{OUT}/sheet_{i}.png")

# --- pizza box lid ------------------------------------------------------------------------------
img = Image.new("RGBA", (256, 256), (196, 160, 110, 255))
d = ImageDraw.Draw(img)
d.ellipse([28, 28, 228, 228], outline=RED, width=10)
centred(d, (28, 70, 228, 190), "PIZZA", f(70), RED)
d.ellipse([60, 150, 110, 190], fill=(150, 110, 70, 255))    # grease stain
img.save(f"{OUT}/pizza_lid.png")

print("room textures written to", OUT)

# --- window view: Alexandria morning, sea and Corniche buildings ----------------------------
img = Image.new("RGBA", (512, 420), (0, 0, 0, 255))
d = ImageDraw.Draw(img)
for y in range(0, 260):                                    # sky gradient
    t = y / 260
    d.line([(0, y), (511, y)], fill=(int(120 + 120 * t), int(180 + 50 * t), int(240 - 10 * t), 255))
d.ellipse([360, 40, 440, 120], fill=(255, 236, 150, 255))   # morning sun
for y in range(260, 420):                                  # sea
    t = (y - 260) / 160
    d.line([(0, y), (511, y)], fill=(int(30 + 20 * t), int(110 + 30 * t), int(170 - 20 * t), 255))
for y in range(270, 420, 14):                              # little waves
    for x in range((y * 7) % 40, 512, 40):
        d.arc([x, y, x + 22, y + 8], 200, 340, fill=(200, 230, 245, 255), width=2)
rnd = random.Random(7)
x = 0
while x < 512:                                             # Corniche skyline on the horizon
    w = rnd.randint(26, 60); h = rnd.randint(40, 120)
    col = rnd.choice([(235, 225, 205), (220, 205, 185), (200, 205, 210), (240, 235, 220)])
    d.rectangle([x, 260 - h, x + w - 3, 262], fill=col + (255,))
    for wy in range(262 - h + 8, 256, 12):
        for wx in range(x + 5, x + w - 8, 9):
            d.rectangle([wx, wy, wx + 4, wy + 6], fill=(110, 130, 150, 255))
    x += w
img.save(f"{OUT}/window_view.png")

# --- wall calendar with exam day circled --------------------------------------------------------
img = Image.new("RGBA", (320, 400), (250, 250, 245, 255))
d = ImageDraw.Draw(img)
d.rectangle([0, 0, 319, 80], fill=RED)
centred(d, (0, 0, 320, 80), "DECEMBER", f(56), CREAM)
day = 1
for row in range(5):
    for col in range(7):
        if day > 31: break
        cx, cy = 22 + col * 44, 112 + row * 58
        d.text((cx - 10, cy - 18), str(day), font=f(34), fill=INK)
        if day == 6:
            d.ellipse([cx - 22, cy - 26, cx + 26, cy + 24], outline=RED, width=6)
            d.text((cx - 18, cy + 18), "EXAM!", font=f(20), fill=RED)
        if day < 6:
            d.line([(cx - 16, cy - 16), (cx + 18, cy + 18)], fill=RED, width=4)
        day += 1
d.rectangle([0, 0, 319, 399], outline=INK, width=6)
img.save(f"{OUT}/calendar.png")
print("window + calendar written")
