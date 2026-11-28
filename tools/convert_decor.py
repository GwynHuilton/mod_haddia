"""Конвертирует bbmodel декора (Generic/Free, 16 ед. = 1 блок, фасад на юг +Z, без поворотов кубоидов)
в JSON для DecorRenderer + клетки барьеров. Встроенные текстуры сохраняются PNG (одинаковые — один файл).
Запуск: python3 -I tools/convert_decor.py <id> <файл.bbmodel> <корень resources>
Локальные координаты в блоках: X = mx/16, Y = my/16, Z = mz/16; якорь — центр низа блока-якоря.
Клетка (cx, cy, cz) — блок якорь + (cx, cy, cz). Группы с export:false пропускаются."""
import base64, hashlib, json, math, os, sys

mid, src, res = sys.argv[1], sys.argv[2], sys.argv[3]
m = json.load(open(src, encoding='utf-8'))
EMISSIVE = {'soul_glyph', 'coal_bed', 'coal_pieces', 'urn_seal', 'frieze_seal', 'portal_core', 'mold_glow'}  # точные имена групп
SKIP_COLLIDE = {'left_leaf', 'right_leaf', 'portal_core', 'entry_steps', 'stair_edge_wear', 'threshold'}  # створки, проём и ступени — без барьеров

# текстуры
tex_out, tex_size = [], []
os.makedirs(os.path.join(res, 'assets/razlom/textures/decor'), exist_ok=True)
for t in m['textures']:
    data = base64.b64decode(t['source'].split(',', 1)[1])
    name = hashlib.sha1(data).hexdigest()[:12]
    open(os.path.join(res, f'assets/razlom/textures/decor/{name}.png'), 'wb').write(data)
    tex_out.append(f'razlom:textures/decor/{name}.png')
    tex_size.append((t.get('uv_width') or m['resolution']['width'], t.get('uv_height') or m['resolution']['height']))
uuid_index = {t.get('uuid'): i for i, t in enumerate(m['textures'])}

# группа каждого элемента (вложенные группы; export:false наследуется)
info = {}
def walk(nodes, path, export):
    for n in nodes:
        if isinstance(n, str):
            info[n] = (path, export)
        else:
            walk(n.get('children', []), path + [n['name'].lower()], export and n.get('export', True))
walk(m['outliner'], [], True)

ORDER = ['north', 'south', 'east', 'west', 'up', 'down']
cubes, occ = [], {}
for e in m['elements']:
    path, export = info.get(e['uuid'], ([], True))
    if not export or not e.get('export', True) or not e.get('visibility', True):
        continue
    assert all(abs(r) < 1e-6 for r in e.get('rotation', [0, 0, 0])), f'поворот кубоида {e["name"]}'
    groups = set(path)
    emissive = bool(groups & EMISSIVE)
    faces = []
    for f in ORDER:
        fc = e['faces'].get(f)
        tx = None if fc is None else fc.get('texture')
        if tx is None:
            faces.append(None)
            continue
        ti = tx if isinstance(tx, int) else uuid_index[tx]
        w, h = tex_size[ti]
        u0, v0, u1, v1 = fc['uv']
        faces.append([round(u0 / w, 5), round(v0 / h, 5), round(u1 / w, 5), round(v1 / h, 5), fc.get('rotation', 0), ti])
    group = path[-1] if path else ''
    cubes.append({'f': e['from'], 't': e['to'], 'e': 1 if emissive else 0, 'g': group, 'uv': faces})
    if emissive or groups & SKIP_COLLIDE:
        continue
    x0, y0, z0 = (v / 16 for v in e['from'])
    x1, y1, z1 = (v / 16 for v in e['to'])
    # якорь: центр блока (0.5, 0, 0.5) — клетка bx покрывает [bx-0.5, bx+0.5)
    for bx in range(math.floor(x0 + 0.5), math.ceil(x1 + 0.5)):
        for by in range(math.floor(y0), math.ceil(y1)):
            for bz in range(math.floor(z0 + 0.5), math.ceil(z1 + 0.5)):
                ov = (min(x1, bx + 0.5) - max(x0, bx - 0.5)) * (min(y1, by + 1) - max(y0, by)) * (min(z1, bz + 0.5) - max(z0, bz - 0.5))
                if ov > 0:
                    occ[(bx, by, bz)] = occ.get((bx, by, bz), 0) + ov

# клетка — барьер, если мелкие кубоиды вместе заполняют её хотя бы на 30%
cells = {k for k, v in occ.items() if v >= 0.3}
lo = [min(c['f'][i] for c in cubes) / 16 for i in range(3)]
hi = [max(c['t'][i] for c in cubes) / 16 for i in range(3)]
out = {'id': mid, 'textures': tex_out, 'min': lo, 'max': hi, 'cubes': cubes, 'cells': sorted(cells)}
dst = os.path.join(res, f'assets/razlom/decor/{mid}.json')
os.makedirs(os.path.dirname(dst), exist_ok=True)
json.dump(out, open(dst, 'w', encoding='utf-8'), separators=(',', ':'))
print(mid, len(cubes), 'cubes', len(cells), 'cells', 'emissive', sum(c['e'] for c in cubes), 'bounds', lo, hi)
