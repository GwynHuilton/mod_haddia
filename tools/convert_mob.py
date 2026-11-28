"""bbmodel моба (Free, кости-группы с осями и поворотом, кубоиды без поворота) → JSON для BoneRenderer.
Запуск: python3 -I tools/convert_mob.py <id> <файл.bbmodel> src/main/resources
Кубоиды — в абсолютных координатах модели (px); кость поворачивает их вокруг своей оси (порядок Z, Y, X).
Анимации: ключи rotation/position по костям, интерполяция линейная. Светятся кубоиды, в имени которых есть soul/eye core/flame."""
import base64, hashlib, json, os, sys
mid, src, res = sys.argv[1], sys.argv[2], sys.argv[3]
m = json.load(open(src, encoding='utf-8'))
textures, sizes = [], []
os.makedirs(os.path.join(res, 'assets/razlom/textures/decor'), exist_ok=True)
for t in m['textures']:
    data = base64.b64decode(t['source'].split(',', 1)[1])
    name = hashlib.sha1(data).hexdigest()[:12]
    open(os.path.join(res, f'assets/razlom/textures/decor/{name}.png'), 'wb').write(data)
    textures.append(f'razlom:textures/decor/{name}.png')
    sizes.append((t.get('uv_width') or m['resolution']['width'], t.get('uv_height') or m['resolution']['height']))
uuid_index = {t.get('uuid'): i for i, t in enumerate(m['textures'])}
bones, bone_of, guid = [], {}, {}
def walk(nodes, parent, export):
    for n in nodes:
        if isinstance(n, str):
            bone_of[n] = (parent, export)
            continue
        ex = export and n.get('export', True)
        bones.append({'name': n['name'], 'parent': parent, 'pivot': n.get('origin', [0, 0, 0]), 'rot': n.get('rotation', [0, 0, 0])})
        guid[n['uuid']] = len(bones) - 1
        walk(n.get('children', []), len(bones) - 1, ex)
walk(m['outliner'], -1, True)
ORDER = ['north', 'south', 'east', 'west', 'up', 'down']
GLOW = ('soul', 'eye core', 'flame')
cubes = []
for e in m['elements']:
    b, export = bone_of.get(e['uuid'], (-1, True))
    if not export or not e.get('export', True) or not e.get('visibility', True): continue
    assert all(abs(r) < 1e-6 for r in e.get('rotation', [0, 0, 0])), e['name']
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
    cubes.append({'b': b, 'f': e['from'], 't': e['to'], 'e': 1 if any(k in e['name'].lower() for k in GLOW) else 0, 'uv': faces})
def num(v):
    try: return float(v)
    except (TypeError, ValueError): return 0.0
anims = {}
for a in m.get('animations', []):
    tracks = {}
    for key, an in a.get('animators', {}).items():
        if key not in guid: continue
        tr = {}
        for k in an['keyframes']:
            if k['channel'] not in ('rotation', 'position'): continue
            d = k['data_points'][0]
            tr.setdefault(k['channel'], []).append([k['time'], num(d['x']), num(d['y']), num(d['z'])])
        for ch in tr.values(): ch.sort()
        tracks[str(guid[key])] = tr
    anims[a['name']] = {'length': a.get('length', 1), 'loop': a.get('loop') == 'loop', 'tracks': tracks}
out = {'id': mid, 'textures': textures, 'bones': bones, 'cubes': cubes, 'anims': anims}
dst = os.path.join(res, f'assets/razlom/mobs/{mid}.json')
os.makedirs(os.path.dirname(dst), exist_ok=True)
json.dump(out, open(dst, 'w', encoding='utf-8'), separators=(',', ':'))
print(mid, len(bones), 'bones', len(cubes), 'cubes', 'glow', sum(c['e'] for c in cubes), 'anims', {k: (v['length'], len(v['tracks'])) for k, v in anims.items()})
