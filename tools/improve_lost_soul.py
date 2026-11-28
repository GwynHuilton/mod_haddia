"""Улучшение модели Заблудшей души владельца: рёбра, позвонки, когти, хвост-пламя души (светится, анимируется).
Новые кубоиды клонируют грани существующих (те же материалы). Запуск: python3 -I tools/improve_lost_soul.py <вход.bbmodel> <выход.bbmodel>"""
import copy, json, sys, uuid
src, dst = sys.argv[1], sys.argv[2]
m = json.load(open(src, encoding='utf-8'))
by = {e['name']: e for e in m['elements']}

def group(name, nodes=None):
    for n in nodes if nodes is not None else m['outliner']:
        if isinstance(n, dict):
            if n['name'] == name: return n
            g = group(name, n.get('children', []))
            if g: return g

def add(base, name, f, t, grp):
    e = copy.deepcopy(by[base])
    e.update(name=name, uuid=str(uuid.uuid4()), **{'from': f, 'to': t}, origin=[(f[i] + t[i]) / 2 for i in range(3)])
    m['elements'].append(e)
    group(grp)['children'].append(e['uuid'])

# рёбра: по 3 планки с каждого бока торса
for i, z in enumerate((-5.5, -3.5, -1.5)):
    add('Withered belly', f'Rib L{i + 1}', [-4.5, 6.5, z], [-4, 10.5, z + 0.75], 'body')
    add('Withered belly', f'Rib R{i + 1}', [4, 6.5, z], [4.5, 10.5, z + 0.75], 'body')
# позвонки-шипы вдоль хребта
for i, (z, h) in enumerate(((-6.5, 1.0), (-4.5, 1.5), (-2.5, 1.25), (-0.5, 0.75))):
    add('Upper back ridge', f'Vertebra {i + 1}', [-0.75, 12.25 if z > -5.5 else 11.5, z], [0.75, (12.25 if z > -5.5 else 11.5) + h, z + 1], 'body')
# когти: по два на каждую лапу, вперёд (+Z)
for leg, grp in (('front foot L', 'front_shin_L'), ('front foot R', 'front_shin_R'), ('rear foot L', 'rear_shin_L'), ('rear foot R', 'rear_shin_R')):
    f, t = by[leg]['from'], by[leg]['to']
    for k, x in enumerate((f[0] + 0.25, t[0] - 0.75)):
        add(leg, f'{leg} claw {k + 1}', [x, f[1], t[2]], [x + 0.5, f[1] + 0.5, t[2] + 1.0], grp)
# хвост-пламя души: новая группа с осью у крупа, три языка (светятся)
tail = {'name': 'soul_tail', 'origin': [0, 9, -9], 'rotation': [0, 0, 0], 'uuid': str(uuid.uuid4()), 'export': True,
        'isOpen': False, 'locked': False, 'visibility': True, 'autouv': 0, 'color': 0, 'children': []}
group('body')['children'].append(tail)
for i, (y, z, w, h) in enumerate(((9, -10.5, 2.0, 2.0), (9.75, -12, 1.5, 2.0), (10.75, -13.25, 1.0, 1.75))):
    add('Soul eye L', f'Soul flame {i + 1}', [-w / 2, y, z], [w / 2, y + h, z + 1.5], 'soul_tail')
# анимации хвоста: покой — медленно колышется, ходьба — быстрее
for a in m['animations']:
    if a['name'] in ('idle', 'walk'):
        L = a['length']
        kf = [{'channel': 'rotation', 'time': round(t, 3), 'interpolation': 'linear', 'uuid': str(uuid.uuid4()),
               'data_points': [{'x': '0', 'y': str(v), 'z': '0'}]} for t, v in ((0, -14), (L / 2, 14), (L, -14))]
        a['animators'][tail['uuid']] = {'name': 'soul_tail', 'type': 'bone', 'keyframes': kf}
json.dump(m, open(dst, 'w', encoding='utf-8'))
print(len(m['elements']), 'elements')
