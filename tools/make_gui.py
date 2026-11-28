"""Интерфейс некрополя: свои спрайты виджетов, фоны меню, хотбар; контейнеры — перекраска по ролям в палитру патины.
Запуск: python3 -I tools/make_gui.py <neoforge-client-extra-resources.jar> <src/main/resources>
Спрайты виджетов и хотбар рисуются с нуля. Из ванильного jar берутся только размеры, .mcmeta (9-slice)
и раскладка контейнеров (пиксели перекрашиваются по яркости в свою палитру)."""
import io, json, os, random, sys, zipfile
from PIL import Image

JAR, RES = sys.argv[1], sys.argv[2]
z = zipfile.ZipFile(JAR)
OUT = os.path.join(RES, 'assets/minecraft/textures/gui')
random.seed(5)

def hx(c, a=255):
    c = c.lstrip('#'); return (int(c[0:2], 16), int(c[2:4], 16), int(c[4:6], 16), a)

def save(rel, im):
    p = os.path.join(OUT, rel); os.makedirs(os.path.dirname(p), exist_ok=True); im.save(p)
    try:
        meta = z.read('assets/minecraft/textures/gui/' + rel + '.mcmeta')
        open(p + '.mcmeta', 'wb').write(meta)          # только параметры 9-slice
    except KeyError:
        pass

def rect(im, x0, y0, x1, y1, c):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1): im.putpixel((x, y), c)

def frame(im, x0, y0, x1, y1, c):
    for x in range(x0, x1 + 1): im.putpixel((x, y0), c); im.putpixel((x, y1), c)
    for y in range(y0, y1 + 1): im.putpixel((x0, y), c); im.putpixel((x1, y), c)

def lerp(a, b, t): return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(4))

def vgrad(im, x0, y0, x1, y1, top, bot):
    for y in range(y0, y1 + 1):
        t = (y - y0) / max(1, y1 - y0)
        for x in range(x0, x1 + 1): im.putpixel((x, y), lerp(top, bot, t))

def grain(im, x0, y0, x1, y1, amt=4):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            r, g, b, a = im.getpixel((x, y)); d = random.randint(-amt, amt)
            im.putpixel((x, y), (max(0, min(255, r + d)), max(0, min(255, g + d)), max(0, min(255, b + d)), a))

OUTL, TEAL, TEAL_D, PALE = hx('070A0B'), hx('3FE0C8'), hx('2A9C8C'), hx('C8FFF4')

# ---------------------------------------------------------------- кнопки 200x20 (9-slice, рамка 3)
def button(kind):
    im = Image.new('RGBA', (200, 20))
    if kind == 'normal':
        vgrad(im, 0, 0, 199, 19, hx('263134'), hx('182023')); grain(im, 1, 1, 198, 18, 3)
        frame(im, 0, 0, 199, 19, OUTL)
        for x in range(1, 199): im.putpixel((x, 1), hx('34433F')); im.putpixel((x, 18), hx('2C5C55'))
    elif kind == 'hi':
        vgrad(im, 0, 0, 199, 19, hx('22403C'), hx('15292A')); grain(im, 1, 1, 198, 18, 3)
        frame(im, 0, 0, 199, 19, TEAL)
        for x in range(1, 199): im.putpixel((x, 1), hx('3B7A70')); im.putpixel((x, 18), hx('2A9C8C'))
    else:
        rect(im, 0, 0, 199, 19, hx('131718')); frame(im, 0, 0, 199, 19, hx('0B0E0F'))
        for x in range(1, 199): im.putpixel((x, 1), hx('1B2122'))
    return im
save('sprites/widget/button.png', button('normal'))
save('sprites/widget/button_highlighted.png', button('hi'))
save('sprites/widget/button_disabled.png', button('off'))

# ---------------------------------------------------------------- поле ввода и слайдер (рамка 1)
def field(border):
    im = Image.new('RGBA', (200, 20)); rect(im, 0, 0, 199, 19, hx('0A0E0F')); frame(im, 0, 0, 199, 19, border); return im
save('sprites/widget/text_field.png', field(hx('2C3A3A')))
save('sprites/widget/text_field_highlighted.png', field(TEAL))
def track(border):
    im = Image.new('RGBA', (200, 20)); vgrad(im, 0, 0, 199, 19, hx('0C1112'), hx('141B1D')); frame(im, 0, 0, 199, 19, border); return im
save('sprites/widget/slider.png', track(hx('2A3434')))
save('sprites/widget/slider_highlighted.png', track(TEAL_D))
def handle(hi):
    im = Image.new('RGBA', (8, 20))
    vgrad(im, 0, 0, 7, 19, hx('8FE0D0' if not hi else 'C8FFF4'), hx('2C6A60' if not hi else '3FA898'))
    rect(im, 1, 2, 6, 16, hx('4FA898' if not hi else '6FD8C6')); grain(im, 1, 2, 6, 16, 6)
    frame(im, 0, 0, 7, 19, OUTL); return im
save('sprites/widget/slider_handle.png', handle(False))
save('sprites/widget/slider_handle_highlighted.png', handle(True))

# ---------------------------------------------------------------- чекбокс 20x20
def checkbox(sel, hi):
    im = Image.new('RGBA', (20, 20)); rect(im, 0, 0, 19, 19, hx('0E1314'))
    frame(im, 0, 0, 19, 19, TEAL if hi else OUTL); frame(im, 1, 1, 18, 18, hx('2C3A3A') if not hi else hx('1F5C54'))
    if sel:
        pts = [(5, 10), (6, 11), (7, 12), (8, 13), (9, 12), (10, 11), (11, 10), (12, 9), (13, 8), (14, 7), (15, 6)]
        for x, y in pts:
            for dy in (0, 1): im.putpixel((x, y + dy), PALE if hi else TEAL)
    return im
save('sprites/widget/checkbox.png', checkbox(False, False))
save('sprites/widget/checkbox_highlighted.png', checkbox(False, True))
save('sprites/widget/checkbox_selected.png', checkbox(True, False))
save('sprites/widget/checkbox_selected_highlighted.png', checkbox(True, True))

# ---------------------------------------------------------------- вкладки 130x24 (рамка 2, снизу 0)
def tab(sel, hi):
    im = Image.new('RGBA', (130, 24))
    vgrad(im, 0, 0, 129, 23, hx('233033' if sel else '161C1E'), hx('1A2224' if sel else '101416'))
    for x in range(130): im.putpixel((x, 0), OUTL)
    for y in range(24): im.putpixel((0, y), OUTL); im.putpixel((129, y), OUTL)
    if sel or hi:
        for x in range(1, 129): im.putpixel((x, 1), TEAL if sel else TEAL_D)
    return im
save('sprites/widget/tab.png', tab(False, False)); save('sprites/widget/tab_highlighted.png', tab(False, True))
save('sprites/widget/tab_selected.png', tab(True, False)); save('sprites/widget/tab_selected_highlighted.png', tab(True, True))

# ---------------------------------------------------------------- полоса прокрутки 6x32
im = Image.new('RGBA', (6, 32)); vgrad(im, 0, 0, 5, 31, hx('5FC8B6'), hx('2E7E72')); frame(im, 0, 0, 5, 31, OUTL); save('sprites/widget/scroller.png', im)
im = Image.new('RGBA', (6, 32)); rect(im, 0, 0, 5, 31, hx('0A0E0F', 200)); frame(im, 0, 0, 5, 31, hx('1C2425')); save('sprites/widget/scroller_background.png', im)

# ---------------------------------------------------------------- фоны меню и разделители
def tile(a, base):
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            brick = (y % 8 == 7) or ((x + (8 if (y // 8) % 2 else 0)) % 16 == 15)
            c = hx('0D1112', a) if brick else hx(base, a)
            d = random.randint(-3, 3); im.putpixel((x, y), (max(0, c[0] + d), max(0, c[1] + d), max(0, c[2] + d), a))
    return im
save('menu_background.png', tile(215, '12181A')); save('menu_list_background.png', tile(200, '161D1F'))
save('inworld_menu_background.png', tile(150, '12181A')); save('inworld_menu_list_background.png', tile(140, '161D1F'))
def sep(top, bot):
    im = Image.new('RGBA', (32, 2))
    for x in range(32): im.putpixel((x, 0), top); im.putpixel((x, 1), bot)
    return im
save('header_separator.png', sep(hx('2A9C8C'), hx('000000', 150))); save('footer_separator.png', sep(hx('000000', 150), hx('2A9C8C')))
save('inworld_header_separator.png', sep(hx('2A9C8C', 200), hx('000000', 120))); save('inworld_footer_separator.png', sep(hx('000000', 120), hx('2A9C8C', 200)))
im = Image.new('RGBA', (16, 16), hx('0E1314', 230)); save('tab_header_background.png', im)

# ---------------------------------------------------------------- хотбар 182x22 и выделение 24x23
im = Image.new('RGBA', (182, 22), (0, 0, 0, 0))
rect(im, 0, 0, 181, 21, hx('1A2224')); grain(im, 0, 0, 181, 21, 3); frame(im, 0, 0, 181, 21, OUTL)
for x in range(1, 181): im.putpixel((x, 1), hx('2C5C55'))
for i in range(9):
    x0 = 1 + i * 20
    rect(im, x0 + 1, 2, x0 + 18, 19, hx('0B0F10', 235)); frame(im, x0 + 1, 2, x0 + 18, 19, hx('24302F'))
save('sprites/hud/hotbar.png', im)
im = Image.new('RGBA', (24, 23), (0, 0, 0, 0))
frame(im, 0, 0, 23, 22, OUTL); frame(im, 1, 1, 22, 21, TEAL); frame(im, 2, 2, 21, 20, hx('1F6F64'))
for (x, y) in [(1, 1), (22, 1), (1, 21), (22, 21)]: im.putpixel((x, y), PALE)
save('sprites/hud/hotbar_selection.png', im)

# ---------------------------------------------------------------- контейнеры: перекраска по яркости в тёмный сланец (подписи светлые — миксин)
RAMP = [(0, hx('050708')), (0x37, hx('070A0B')), (0x55, hx('0E1314')), (0x8B, hx('141B1D')), (0xC6, hx('263133')), (0xFF, hx('4E6663'))]
def ramp(l):
    for (a, ca), (b, cb) in zip(RAMP, RAMP[1:]):
        if l <= b: return lerp(ca, cb, (l - a) / (b - a))
    return RAMP[-1][1]
names = ['inventory', 'generic_54', 'crafting_table', 'furnace', 'blast_furnace', 'smoker', 'dispenser', 'hopper', 'shulker_box', 'anvil', 'brewing_stand', 'enchanting_table', 'grindstone', 'smithing', 'stonecutter', 'loom', 'cartography_table', 'beacon', 'crafter', 'horse', 'villager']
extra = ['advancements/window', 'recipe_book'] + [n[len('assets/minecraft/textures/gui/'):-4] for n in z.namelist()
         if n.startswith('assets/minecraft/textures/gui/sprites/advancements/tab') and n.endswith('.png')]
for n in ['container/' + x for x in names] + extra:
    try: src = Image.open(io.BytesIO(z.read(f'assets/minecraft/textures/gui/{n}.png'))).convert('RGBA')
    except KeyError: continue
    out = src.copy(); px = src.load(); po = out.load()
    for y in range(src.height):
        for x in range(src.width):
            r, g, b, a = px[x, y]
            if a == 0: continue
            mx, mn = max(r, g, b), min(r, g, b)
            if mx - mn > 18: continue                     # цветные детали (стрелки, иконки) оставляем
            c = ramp((r + g + b) // 3)
            if 0xB8 <= (r + g + b) // 3 <= 0xD0: d = random.randint(-3, 3); c = (c[0] + d, c[1] + d, c[2] + d, 255)
            po[x, y] = (c[0], c[1], c[2], a)
    save(f'{n}.png', out)
print('ok')
