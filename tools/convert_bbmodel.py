"""Конвертирует bbmodel маски в компактный JSON для рендерера и сетку барьеров.
Запуск: python3 -I tools/convert_bbmodel.py art/razlom-funeral-mask.bbmodel src/main/resources/assets/razlom/decor/funeral_mask.json
Мир: x = 0.5 + mx*S/16, y = (Y+1) + my*S/16, z = Z0 + mz*S/16. Текстуры (встроенные) — в textures/decor/<sha1>.png, UV нормализованы.
Светится группа Soul_seam."""
import base64, hashlib, json, math, os, sys
src, dst = sys.argv[1], sys.argv[2]
res = dst.split('assets/')[0]
m = json.load(open(src, encoding='utf-8'))
textures, sizes = [], []
for t in m['textures']:
    data = base64.b64decode(t['source'].split(',', 1)[1])
    name = hashlib.sha1(data).hexdigest()[:12]
    os.makedirs(os.path.join(res, 'assets/razlom/textures/decor'), exist_ok=True)
    open(os.path.join(res, f'assets/razlom/textures/decor/{name}.png'), 'wb').write(data)
    textures.append(f'razlom:textures/decor/{name}.png')
    sizes.append((t.get('uv_width') or m['resolution']['width'], t.get('uv_height') or m['resolution']['height']))
uuid_index = {t.get('uuid'): i for i, t in enumerate(m['textures'])}
group = {}
def walk(nodes, name, export):
    for n in nodes:
        if isinstance(n, str): group[n] = (name, export)
        else: walk(n.get('children', []), n['name'], export and n.get('export', True))
walk(m['outliner'], '', True)
ORDER = ['north', 'south', 'east', 'west', 'up', 'down']
cubes = []
for e in m['elements']:
    g, export = group.get(e['uuid'], ('', True))
    if not export or not e.get('visibility', True) or not e.get('export', True): continue
    assert e.get('rotation', [0, 0, 0]) == [0, 0, 0]
    faces = []
    for f in ORDER:
        fc = e['faces'].get(f)
        tx = None if fc is None else fc.get('texture')
        if tx is None:
            faces.append(None); continue
        ti = tx if isinstance(tx, int) else uuid_index[tx]
        w, h = sizes[ti]
        u0, v0, u1, v1 = fc['uv']
        faces.append([round(u0 / w, 5), round(v0 / h, 5), round(u1 / w, 5), round(v1 / h, 5), fc.get('rotation', 0), ti])
    cubes.append({'f': e['from'], 't': e['to'], 'e': 1 if g == 'Soul_seam' else 0, 'uv': faces})
S = 1.25          # масштаб модели в мире (лицо ~16x17 блоков)
ZMIN = min(c['f'][2] for c in cubes)
Z0 = -16 - ZMIN * S / 16  # задняя грань рамки вплотную к стене (z=-16)
cells = set()
for c in cubes:
    if c['e']: continue
    x0, y0, z0 = 0.5 + c['f'][0] * S / 16, c['f'][1] * S / 16, Z0 + c['f'][2] * S / 16
    x1, y1, z1 = 0.5 + c['t'][0] * S / 16, c['t'][1] * S / 16, Z0 + c['t'][2] * S / 16
    for bx in range(math.floor(x0), math.ceil(x1)):
        for by in range(math.floor(y0), math.ceil(y1)):
            for bz in range(math.floor(z0), math.ceil(z1)):
                ov = (min(x1, bx + 1) - max(x0, bx)) * (min(y1, by + 1) - max(y0, by)) * (min(z1, bz + 1) - max(z0, bz))
                if ov >= 0.15: cells.add((bx, by, bz))
json.dump({'textures': textures, 'z0': Z0, 's': S, 'cubes': cubes, 'cells': sorted(cells)}, open(dst, 'w'), separators=(',', ':'))
print(len(cubes), 'cubes', len(cells), 'cells', 'Z0', Z0)
