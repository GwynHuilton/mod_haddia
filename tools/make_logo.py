"""Логотип «РАЗЛОМ» для главного меню: пиксельные буквы медью с патиной, бирюзовый разлом."""
import random, sys
from PIL import Image, ImageDraw, ImageFont, ImageFilter
random.seed(11)
F = ImageFont.truetype(sys.argv[1], 220)
text = "РАЗЛОМ"
big = Image.new('L', (1500, 300), 0)
d = ImageDraw.Draw(big)
d.text((20, 10), text, font=F, fill=255)
big = big.crop(big.getbbox())
P = 7                                     # размер «пикселя» логотипа
w, h = big.width // P, big.height // P
mask = big.resize((w, h), Image.BOX).point(lambda v: 255 if v > 110 else 0)
pad = 3
W, H = w + pad * 2, h + pad * 2 + 4
out = Image.new('RGBA', (W, H), (0, 0, 0, 0))
m = mask.load(); o = out.load()
inside = lambda x, y: 0 <= x < w and 0 <= y < h and m[x, y] > 0
# трещина: ломаная сверху вниз между «З» и «Л», чуть правее середины
cx = int(w * 0.585); crack = {}
x = cx
for y in range(-2, h + 2):
    if random.random() < 0.45: x += random.choice((-1, 1))
    x = max(cx - 3, min(cx + 3, x)); crack[y] = x
for y in range(H):
    for x in range(W):
        lx, ly = x - pad, y - pad - 2
        if inside(lx, ly):
            t = ly / max(1, h - 1)
            # вертикальный градиент: светлая патина сверху, глубокая окисленная медь снизу
            r = int(170 * (1 - t) + 38 * t); g = int(236 * (1 - t) + 120 * t); b = int(214 * (1 - t) + 104 * t)
            if random.random() < 0.045: r, g, b = 176, 98, 58           # ржавые точки
            elif random.random() < 0.10: r, g, b = int(r * .82), int(g * .86), int(b * .86)
            if not inside(lx, ly - 1): r, g, b = min(255, r + 40), min(255, g + 25), min(255, b + 25)  # блик сверху
            if not inside(lx, ly + 1): r, g, b = int(r * .6), int(g * .6), int(b * .6)                  # тень снизу
            o[x, y] = (r, g, b, 255)
        else:
            near = any(inside(lx + dx, ly + dy) for dx in (-1, 0, 1) for dy in (-1, 0, 1))
            low = inside(lx - 1, ly - 2) or inside(lx, ly - 2) or inside(lx + 1, ly - 2)
            if near: o[x, y] = (10, 16, 18, 255)
            elif low: o[x, y] = (6, 10, 12, 200)                       # падающая тень
# раскол со светом
for ly, cxx in crack.items():
    for dx in (0,):
        x, y = cxx + pad + dx, ly + pad + 2
        if 0 <= x < W and 0 <= y < H and o[x, y][3] > 0:
            o[x, y] = (200, 255, 244, 255)
            for nx in (x - 1, x + 1):
                if o[nx, y][3] == 255 and o[nx, y][:3] != (200, 255, 244): o[nx, y] = (63, 224, 200, 255)
S = 4
img = out.resize((W * S, H * S), Image.NEAREST)
glow = Image.new('RGBA', img.size, (0, 0, 0, 0))
gl = glow.load(); src = img.load()
for y in range(img.height):
    for x in range(img.width):
        if src[x, y][:3] == (200, 255, 244): gl[x, y] = (63, 224, 200, 255)
glow = glow.filter(ImageFilter.GaussianBlur(10))
base = Image.new('RGBA', img.size, (0, 0, 0, 0))
base.alpha_composite(glow); base.alpha_composite(img)
base.save(sys.argv[2])
print(base.size)
