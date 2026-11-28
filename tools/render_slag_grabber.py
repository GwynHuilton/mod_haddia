"""Textured z-buffer renders and geometric checks of the SAVED .bbmodel, not its generator.
Usage: python3 tools/render_slag_grabber.py [model.bbmodel]
"""
from pathlib import Path
import base64, hashlib, io, json, math, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

ROOT=Path(__file__).resolve().parents[1]
PATH=Path(sys.argv[1]) if len(sys.argv)>1 else ROOT/'art/mobs/slag-grabber/slag-grabber.bbmodel'
M=json.loads(PATH.read_text());OUT=PATH.parent/'previews';OUT.mkdir(exist_ok=True)
textures=[np.asarray(Image.open(io.BytesIO(base64.b64decode(t['source'].split(',',1)[1]))).convert('RGBA')) for t in M['textures']]
E={e['uuid']:e for e in M['elements']};G={};parent={};owner={}
def walk(nodes,p=None):
    for n in nodes:
        if isinstance(n,str):owner[n]=p;continue
        G[n['uuid']]=n;parent[n['uuid']]=p;walk(n['children'],n['uuid'])
walk(M['outliner']);names={g['name']:u for u,g in G.items()}
A={a['name']:a for a in M['animations']}
def sample(keys,t):
    keys=sorted(keys,key=lambda k:k['time'])
    def val(k):return np.array([float(k['data_points'][0].get(axis,0)) for axis in ('x','y','z')])
    if t<=keys[0]['time']:return val(keys[0])
    for a,b in zip(keys,keys[1:]):
        if t<=b['time']:
            f=(t-a['time'])/(b['time']-a['time']) if b['time']>a['time'] else 1
            return val(a)*(1-f)+val(b)*f
    return val(keys[-1])
def translate(v):
    a=np.eye(4);a[:3,3]=v;return a
def rotation(v):
    x,y,z=np.radians(v);cx,cy,cz=np.cos([x,y,z]);sx,sy,sz=np.sin([x,y,z])
    rx=np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
    ry=np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])
    rz=np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])
    a=np.eye(4);a[:3,:3]=rz@ry@rx;return a
def pose(anim=None,t=0):
    tracks={} if not anim else A[anim]['animators'];mat={}
    for u,g in G.items():
        channels={}
        for k in tracks.get(u,{}).get('keyframes',[]):channels.setdefault(k['channel'],[]).append(k)
        r=sample(channels['rotation'],t) if 'rotation' in channels else np.zeros(3)
        p=sample(channels['position'],t) if 'position' in channels else np.zeros(3)
        # Same native convention as the mod's existing BoneModel renderer.
        r=np.array(g.get('rotation',[0,0,0]))+r*np.array([-1,-1,1]);p*=np.array([-1,1,1])
        o=np.array(g['origin']);local=translate(p)@translate(o)@rotation(r)@translate(-o)
        mat[u]=(mat[parent[u]] if parent[u] else np.eye(4))@local
    return mat
def exported(u):
    return u is None or (G[u].get('export',True) and G[u].get('visibility',True) and exported(parent[u]))
def corners(e,mat):
    x0,y0,z0=e['from'];x1,y1,z1=e['to']
    raw=np.array([[x,y,z,1] for x in (x0,x1) for y in (y0,y1) for z in (z0,z1)])
    return (mat@raw.T).T[:,:3]
FACES=[('north',[6,2,0,4],[0,0,-1]),('south',[3,7,5,1],[0,0,1]),('east',[7,6,4,5],[1,0,0]),('west',[2,3,1,0],[-1,0,0]),('up',[2,6,7,3],[0,1,0]),('down',[1,5,4,0],[0,-1,0])]
def render(anim=None,t=0,yaw=30,w=900,h=900,label=None):
    mat=pose(anim,t);camera=np.array([math.sin(math.radians(yaw))*.94,.34,math.cos(math.radians(yaw))*.94]);camera/=np.linalg.norm(camera)
    right=np.array([math.cos(math.radians(yaw)),0,-math.sin(math.radians(yaw))]);up=np.cross(camera,right)
    center=np.array([2,22,-.7]);scale=min(w/65,h/57)
    bg=np.array([23,31,37],dtype=float)
    arr=np.empty((h,w,4),dtype=np.uint8);arr[:,:,:3]=bg;arr[:,:,3]=255
    zbuf=np.full((h,w),-np.inf)
    image=Image.fromarray(arr);d=ImageDraw.Draw(image)
    # Context is deliberately outside the saved model.
    pts=[]
    for x,z in [(-24,-19),(26,-19),(26,21),(-24,21)]:
        v=np.array([x,0,z])-center;pts.append((w/2+v@right*scale,h/2-v@up*scale+15))
    d.polygon(pts,fill=(30,41,46))
    shadow=Image.new('RGBA',(w,h));sd=ImageDraw.Draw(shadow)
    base=np.array([2,0,0])-center;cx=w/2+base@right*scale;cy=h/2-base@up*scale+15
    sd.ellipse((cx-18*scale,cy-3.7*scale,cx+18*scale,cy+3.7*scale),fill=(0,0,0,130))
    image=Image.alpha_composite(image.convert('RGBA'),shadow.filter(ImageFilter.GaussianBlur(12)))
    arr=np.array(image)
    keylight=np.array([-.4,.8,.6]);keylight/=np.linalg.norm(keylight)
    for u,e in E.items():
        if not e.get('export',True) or not e.get('visibility',True) or not exported(owner[u]):continue
        world=corners(e,mat[owner[u]]);v=world-center
        screen=np.column_stack((w/2+v@right*scale,h/2-v@up*scale+15,v@camera))
        for name,idx,normal in FACES:
            n=mat[owner[u]][:3,:3]@normal
            if n@camera<=0:continue
            f=e['faces'].get(name)
            if not f or f.get('texture') is None:continue
            texture=textures[f['texture']];u0,v0,u1,v1=f['uv'];uv=np.array([[u0,v0],[u1,v0],[u1,v1],[u0,v1]])
            q=screen[idx]
            glow=e.get('material_hint') in ('core','hot')
            bright=1 if glow else .59+.37*max(0,n@keylight)
            for tri in ([0,1,2],[0,2,3]):
                p=q[tri];tex=uv[tri]
                xmin=max(0,int(np.floor(p[:,0].min())));xmax=min(w-1,int(np.ceil(p[:,0].max())))
                ymin=max(0,int(np.floor(p[:,1].min())));ymax=min(h-1,int(np.ceil(p[:,1].max())))
                if xmin>xmax or ymin>ymax:continue
                xx,yy=np.meshgrid(np.arange(xmin,xmax+1)+.5,np.arange(ymin,ymax+1)+.5)
                den=(p[1,1]-p[2,1])*(p[0,0]-p[2,0])+(p[2,0]-p[1,0])*(p[0,1]-p[2,1])
                if abs(den)<1e-8:continue
                a=((p[1,1]-p[2,1])*(xx-p[2,0])+(p[2,0]-p[1,0])*(yy-p[2,1]))/den
                b=((p[2,1]-p[0,1])*(xx-p[2,0])+(p[0,0]-p[2,0])*(yy-p[2,1]))/den;c=1-a-b
                zz=a*p[0,2]+b*p[1,2]+c*p[2,2]
                mask=(a>=-1e-7)&(b>=-1e-7)&(c>=-1e-7)&(zz>zbuf[ymin:ymax+1,xmin:xmax+1])
                if not mask.any():continue
                tx=np.clip((a*tex[0,0]+b*tex[1,0]+c*tex[2,0]).astype(int),int(min(u0,u1)),int(max(u0,u1))-1)
                ty=np.clip((a*tex[0,1]+b*tex[1,1]+c*tex[2,1]).astype(int),int(min(v0,v1)),int(max(v0,v1))-1)
                pixels=texture[ty,tx].copy();pixels[:,:,:3]=(pixels[:,:,:3]*bright).astype(np.uint8)
                dst=arr[ymin:ymax+1,xmin:xmax+1];dst[mask]=pixels[mask];zbuf[ymin:ymax+1,xmin:xmax+1][mask]=zz[mask]
    image=Image.fromarray(arr)
    if label:
        d=ImageDraw.Draw(image);font=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',24)
        d.text((28,24),label,font=font,fill=(197,221,213))
        font=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',15)
        d.text((28,h-35),'SLAG GRABBER  /  saved .bbmodel  /  16 px = 1 block',font=font,fill=(123,150,153))
    return image

def validate():
    seen=list(E)+list(G)
    assert len(seen)==len(set(seen))
    assert len(owner)==len(E) and all(u in G for u in owner.values())
    assert all(e['from'][i]<e['to'][i] for e in E.values() for i in range(3))
    uvrect=[]
    for e in E.values():
        for f in e['faces'].values():
            x0,y0,x1,y1=f['uv'];assert 0<=x0<x1<=512 and 0<=y0<y1<=512
            uvrect.append((x0,y0,x1,y1))
    # Atlas faces own their pixels, including no unintended overlap.
    occupancy=np.zeros((512,512),dtype=np.uint16)
    for x0,y0,x1,y1 in uvrect:occupancy[y0:y1,x0:x1]+=1
    assert occupancy.max()==1
    raw=base64.b64decode(M['textures'][0]['source'].split(',',1)[1])
    assert raw==(PATH.parent/'textures/slag-grabber.png').read_bytes()
    loops=[]
    for a in A.values():
        for u,tr in a['animators'].items():
            assert u in G
            for ch in set(k['channel'] for k in tr['keyframes']):
                keys=[k for k in tr['keyframes'] if k['channel']==ch]
                assert all(0<=k['time']<=a['length'] for k in keys)
                if a['loop']=='loop':assert np.max(abs(sample(keys,0)-sample(keys,a['length'])))<1e-5,(a['name'],G[u]['name'],ch)
        if a['loop']=='loop':loops.append(a['name'])
    base=pose();exported_e=[e for u,e in E.items() if exported(owner[u]) and e.get('export',True) and e.get('visibility',True)]
    pts=np.vstack([corners(e,base[owner[e['uuid']]]) for e in exported_e]);bounds=[pts.min(0).tolist(),pts.max(0).tolist()]
    assert abs(pts[:,1].min())<1e-5 and 40<=pts[:,1].max()<=44.8
    # Flat feet: actual transformed sole corners are on the same floor through idle/walk.
    foot_checks={}
    for anim in ('idle','walk'):
        errors=[];penetration=[]
        for t in np.linspace(0,A[anim]['length'],81):
            p=pose(anim,t);low=[]
            for side in ('L','R'):
                foot=next(e for e in exported_e if e['name']=='Foot sole '+side)
                low.append(corners(foot,p[owner[foot['uuid']]])[:,1].min())
            errors.append(min(low));penetration.extend(low)
        # Linear keys introduce at most a small subpixel residual between sampled foot corrections.
        assert min(penetration)>-.08,(anim,min(penetration))
        assert max(errors)<.15,(anim,max(errors))
        foot_checks[anim]={'minimum_y':round(min(penetration),4),'max_support_gap_px':round(max(errors),4)}
    def toothgap(anim,t):
        p=pose(anim,t)
        lo=next(e for e in exported_e if e['name']=='Crusher inward tooth inner')
        hi=next(e for e in exported_e if e['name']=='Crusher inward tooth outer')
        # Convert back to forearm frame, to ignore the arm's attack rotation.
        inv=np.linalg.inv(p[names['forearm_R']])
        l=(inv@np.c_[corners(lo,p[owner[lo['uuid']]]),np.ones(8)].T).T
        r=(inv@np.c_[corners(hi,p[owner[hi['uuid']]]),np.ones(8)].T).T
        return float(r[:,0].min()-l[:,0].max())
    gap0=toothgap(None,0);gap1=toothgap('claw_slam',.7)
    assert gap1>gap0+5 and gap0>0
    # Door plane turns more than 100 degrees; neither is just a texture toggle.
    for side in ('L','R'):
        p=pose('overheat',1);n=p[names['chest_door_'+side]][:3,:3]@np.array([0,0,1]);assert n[2]<0
    # Non-loop attack/overheat/hurt clips return to the rest matrices.
    for anim in ('claw_slam','claw_sweep','overheat','hurt'):
        p=pose(anim,A[anim]['length'])
        assert max(float(abs(p[u]-base[u]).max()) for u in G)<1e-5,anim
    floor_min={}
    for anim in A:
        minima=[]
        for t in np.linspace(0,A[anim]['length'],81):
            p=pose(anim,float(t));minima.extend(corners(e,p[owner[e['uuid']]])[:,1].min() for e in exported_e)
        floor_min[anim]=round(float(min(minima)),4)
        assert min(minima)>-.08,(anim,'floor penetration',min(minima))
    def core_rays(anim,t):
        p=pose(anim,t);count=0
        for x in range(-3,4):
            closest=1e10;name=''
            for e in exported_e:
                inv=np.linalg.inv(p[owner[e['uuid']]])
                origin=(inv@np.array([x,24.8,100,1]))[:3];direction=(inv@np.array([0,0,-1,0]))[:3]
                f=np.array(e['from']);to=np.array(e['to']);near,far=-np.inf,np.inf
                for i in range(3):
                    if abs(direction[i])<1e-8:
                        if not f[i]<=origin[i]<=to[i]:near=1e10;far=-1e10;break
                    else:
                        a,b=sorted(((f[i]-origin[i])/direction[i],(to[i]-origin[i])/direction[i]))
                        near=max(near,a);far=min(far,b)
                if 0<=near<=far and near<closest:closest=near;name=e['name']
            count+=name.startswith('Soul core')
        return count
    closed=core_rays(None,0);opened=core_rays('overheat',1)
    assert closed<=1 and opened>=5,(closed,opened)
    report=dict(model_sha256=hashlib.sha256(PATH.read_bytes()).hexdigest(),exported_cuboids=len(exported_e),helper_cuboids=len(E)-len(exported_e),bones=len(G),animations=list(A),closed_loops=loops,bounds_px=bounds,bounds_blocks=((pts.max(0)-pts.min(0))/16).round(4).tolist(),minimum_thickness_px=min(min(np.array(e['to'])-e['from']) for e in exported_e),uv_faces=len(uvrect),uv_overlap=False,embedded_png_matches=True,feet=foot_checks,crusher_gap_closed_px=round(gap0,3),crusher_gap_open_px=round(gap1,3),animation_floor_min_y=floor_min,core_visible_rays={'closed':closed,'open':opened,'total':7},not_verified=['Blockbench UI editing session'],intersection_scope='feet/floor, opposing crusher teeth, shutters/core clearance and sampled poses; armor overlaps at seams are intentional')
    (PATH.parent/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n');print(json.dumps(report,ensure_ascii=False))

if __name__=='__main__':
    validate()
    views=[('front',0,None,0,'01  FRONT'),('back',180,None,0,'02  BACK'),('three-quarter',32,None,0,'03  THREE QUARTER'),('open-core',32,'overheat',1,'04  OPEN CORE')]
    images=[]
    for name,yaw,anim,t,label in views:
        im=render(anim,t,yaw,label=label);im.save(OUT/(name+'.png'));images.append(im)
    sheet=Image.new('RGB',(1800,1800),(23,31,37))
    for i,im in enumerate(images):sheet.paste(im,((i%2)*900,(i//2)*900))
    sheet.resize((1400,1400),Image.Resampling.LANCZOS).save(OUT/'model-sheet.png')
    # Animated proof uses exactly the same saved keyframes and UVs.
    frames=[]
    for name in ('idle','walk','claw_slam','claw_sweep','overheat','hurt','death'):
        count=max(5,math.ceil(A[name]['length']*10))
        for t in np.linspace(0,A[name]['length'],count):frames.append(render(name,float(t),32,520,600,label=name))
    frames[0].save(OUT/'animations.gif',save_all=True,append_images=frames[1:],duration=100,loop=0,optimize=False)
    print('Rendered four views + animated proof from',PATH)
