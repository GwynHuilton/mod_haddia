"""Critical OBB intersection checks over saved animations; joint armor overlaps are intentional."""
import json
import numpy as np
from render_slag_grabber import E, G, A, OUT, PATH, owner, pose, corners, exported

def intersects(e,f,p):
    a=corners(e,p[owner[e['uuid']]]);b=corners(f,p[owner[f['uuid']]])
    overlap=np.minimum(a.max(0),b.max(0))-np.maximum(a.min(0),b.min(0))
    if min(overlap)<.03:return False
    aa=p[owner[e['uuid']]][:3,:3];bb=p[owner[f['uuid']]][:3,:3]
    axes=[aa[:,i] for i in range(3)]+[bb[:,i] for i in range(3)]
    axes += [np.cross(aa[:,i],bb[:,j]) for i in range(3) for j in range(3)]
    for axis in axes:
        n=np.linalg.norm(axis)
        if n<1e-7:continue
        axis=axis/n;pa=a@axis;pb=b@axis
        if min(pa.max(),pb.max())-max(pa.min(),pb.min())<.03:return False
    return True

es=[e for u,e in E.items() if exported(owner[u]) and e.get('export',True)]
body=[e for e in es if e['name'].startswith(('Torso side','Torso rear','Chest upper','Chest armored','Head basalt','Heavy flat','Soul core','Lower face'))]
claw=[e for e in es if e['name'].startswith(('Crusher palm','Crusher back','Crusher jaw armor','Crusher inward tooth'))]
core=[e for e in es if e['name'].startswith('Soul core')]
doors=[e for e in es if e['name'].startswith(('Copper shutter','Shutter inner','Vent lip','Shutter copper'))]
inner=[e for e in es if e['name'].startswith(('Crusher inward tooth inner','Crusher bite serration inner'))]
outer=[e for e in es if e['name'].startswith(('Crusher inward tooth outer','Crusher bite serration outer'))]
pairs=[(e,f,'crusher/body') for e in claw for f in body]
pairs += [(e,f,'door/core') for e in doors for f in core]
pairs += [(e,f,'opposing teeth') for e in inner for f in outer]
issues=[];tested=0
for anim in A:
    for t in np.linspace(0,A[anim]['length'],101):
        p=pose(anim,float(t))
        for e,f,kind in pairs:
            tested+=1
            if intersects(e,f,p):issues.append({'animation':anim,'time':round(float(t),3),'pair':[e['name'],f['name']],'kind':kind})
report={'tested_obb_pairs':tested,'pose_samples':101*len(A),'issues':issues,'scope':'crusher versus chest/head, shutters versus core, opposing crusher teeth; structural joints and armor seams intentionally overlap'}
(PATH.parent/'critical-intersections.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({'tested':tested,'issues':len(issues),'first_issues':issues[:15]},ensure_ascii=False))
if issues:raise SystemExit(1)
