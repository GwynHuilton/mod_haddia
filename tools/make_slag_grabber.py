"""Rebuild the editable Slag Grabber. Standard library + Pillow + numpy; no external assets.
Geometry follows the supplied slag-grabber.html; renders/validation read the saved bbmodel.
Run from repository root: python3 tools/make_slag_grabber.py
"""
from pathlib import Path
import base64, io, json, math, random, uuid
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'art/mobs/slag-grabber'
OUT.mkdir(parents=True, exist_ok=True)
TEX = OUT / 'textures'
TEX.mkdir(exist_ok=True)
SIZE = 512
NS = uuid.UUID('328243f5-e26e-466c-8a2c-0425834c8c46')
def uid(s): return str(uuid.uuid5(NS, s))
groups, elements = {}, []
def group(name, pivot, parent=None, export=True, visible=True):
    g = dict(name=name, uuid=uid('bone/'+name), origin=pivot, rotation=[0,0,0], export=export,
             visibility=visible, isOpen=False, children=[])
    groups[name] = g
    if parent: groups[parent]['children'].append(g)
    return name

PALETTES = {
 'basalt':['#333c40','#384347','#3f4a4e','#465053','#2d373b'],
 'armor':['#404b50','#485358','#3b454a','#505a5e','#364146'],
 'dark':['#1c252a','#222e33','#29343a','#182227','#303a3e'],
 'oxide':['#35675d','#40786b','#4a8474','#315e57','#568d79'],
 'copper':['#987247','#a47e50','#b38a59','#88643e','#bd9663'],
 'coal':['#20242b','#282c32','#30353a','#1a2027','#393d42'],
 'core':['#54b9ac','#6ed8c4','#86e6d1','#a9f5dc','#409d95'],
 'hot':['#b5f5d6','#ddffe6','#98e5c7','#ecfff0','#7fd4b9'],
}
atlas = Image.new('RGBA',(SIZE,SIZE),(0,0,0,0))
emissive = Image.new('RGBA',(SIZE,SIZE),(0,0,0,0))
shelves=[]
def tile(w,h,material,seed):
    # Exclusive rectangles, padded to prevent bleeding; two texels per model pixel.
    w,h=max(1,math.ceil(w*2)),max(1,math.ceil(h*2))
    for shelf in shelves:
        if h+2<=shelf['h'] and shelf['x']+w+2<=SIZE:
            x,y=shelf['x']+1,shelf['y']+1; shelf['x']+=w+2; break
    else:
        y0=sum(s['h'] for s in shelves)
        if y0+h+2>SIZE: raise ValueError('Atlas overflow')
        shelves.append(dict(y=y0,x=w+2,h=h+2));x,y=1,y0+1
    rng=random.Random(seed)
    colors=[tuple(bytes.fromhex(c[1:]))+(255,) for c in PALETTES[material]]
    a=np.zeros((h,w,4),dtype=np.uint8)
    # Coherent patches and fine grain; edge chips rather than plastic gradients.
    patches={}
    for yy in range(h):
        for xx in range(w):
            k=(xx//3,yy//3)
            if k not in patches: patches[k]=rng.randrange(3)
            ci=patches[k]
            if rng.random()<.19: ci=rng.randrange(len(colors))
            rgb=np.array(colors[ci][:3],dtype=int)
            if xx==0 or yy==0: rgb+=5 if material not in ('dark','coal') else 2
            if xx==w-1 or yy==h-1: rgb-=7
            if material=='copper' and yy%6==0: rgb+=3
            if material=='oxide' and rng.random()<.07: rgb=np.array((112,91,58))
            if material in ('armor','basalt') and xx%13==4 and yy%9<5: rgb-=6
            a[yy,xx,:3]=np.clip(rgb,0,255);a[yy,xx,3]=255
    image=Image.fromarray(a)
    atlas.paste(image,(x,y))
    # Extrude gutter pixels, preserving exact non-overlapping UV interiors.
    atlas.paste(image.crop((0,0,w,1)),(x,y-1));atlas.paste(image.crop((0,h-1,w,h)),(x,y+h))
    atlas.paste(image.crop((0,0,1,h)),(x-1,y));atlas.paste(image.crop((w-1,0,w,h)),(x+w,y))
    if material in ('core','hot'): emissive.paste(image,(x,y))
    return [x,y,x+w,y+h]

def cube(name, center, size, material, bone, export=True, visible=True):
    f=[round(c-s/2,4) for c,s in zip(center,size)]
    t=[round(c+s/2,4) for c,s in zip(center,size)]
    faces={}
    dims={'north':(size[0],size[1]),'south':(size[0],size[1]),'east':(size[2],size[1]),'west':(size[2],size[1]),'up':(size[0],size[2]),'down':(size[0],size[2])}
    for face,(w,h) in dims.items():
        faces[face]={'texture':0,'uv':tile(w,h,material,int(uid(name+'/'+face).replace('-','')[:12],16))}
    e=dict(name=name,type='cube',uuid=uid('cube/'+name),**{'from':f,'to':t},origin=groups[bone]['origin'],
           rotation=[0,0,0],box_uv=False,autouv=0,visibility=visible,export=export,color=0,material_hint=material,faces=faces)
    elements.append(e);groups[bone]['children'].append(e['uuid'])
    return e

group('root',[0,0,0]);group('hips',[0,15,0],'root');group('torso',[0,18,0],'hips')
cube('Pelvis reinforced block',[0,15.1,-.3],[14,4.6,10],'dark','hips')
cube('Waist copper belt',[0,17.2,.3],[16,1.8,11.5],'copper','hips')
cube('Belt lower basalt rim',[0,16,-.3],[15,1,11],'basalt','hips')
for x in (-6,-3,0,3,6): cube('Belt rivet '+str(x),[x,17.25,6.2],[.7,.7,.5],'dark','hips')
# Feet are actually on y=0. Separate foot bones keep the walk planted.
for side,x in [('L',-4.7),('R',4.7)]:
    leg=group('leg_'+side,[x,14.1,0],'hips');foot=group('foot_'+side,[x,3.1,1],leg)
    cube('Thigh '+side,[x,11.5,0],[6.3,6,7.2],'basalt',leg)
    cube('Shin armor '+side,[x,6.2,.6],[6.1,6.1,7.3],'armor',leg)
    cube('Knee copper '+side,[x,9.6,4.1],[4.4,1.5,1.0],'copper',leg)
    cube('Knee inset '+side,[x,9.5,4.65],[2.6,.6,.4],'dark',leg)
    cube('Foot slab '+side,[x,1.8,1.7],[7.4,3.6,10.2],'dark',foot)
    cube('Foot armored toe '+side,[x,2.25,5.6],[7,2.3,2.8],'basalt',foot)
    cube('Foot sole '+side,[x,.45,1.7],[7.6,.9,10.4],'coal',foot)
    for k in (-1,1): cube('Toe seam '+side+str(k),[x+k*1.6,2.3,7.07],[.4,1.8,.35],'dark',foot)

# Hollow chest: four structural edges plus rear lining, no hidden solid box over the core.
cube('Torso rear shell',[0,25,-3.6],[16,13.4,4.6],'basalt','torso')
cube('Furnace shadow backing',[0,24.9,1.3],[12,10.4,1.4],'dark','torso')
for side in (-1,1):
    cube('Torso side column '+str(side),[side*7.4,25.1,1.0],[2.7,13.2,9.5],'basalt','torso')
    cube('Chest armored jamb '+str(side),[side*6.6,24.8,6.5],[1.5,11.2,2.3],'armor','torso')
    cube('Chest copper hinge rail '+str(side),[side*5.7,24.8,7.8],[.7,10.3,1],'copper','torso')
    for y in (21.1,24.8,28.5): cube('Hinge pivot '+str(side)+' '+str(y),[side*5.7,y,8.1],[1,1.2,1.2],'dark','torso')
cube('Chest upper lintel',[0,31.2,2.3],[15,1.8,11.5],'armor','torso')
cube('Furnace lower ledge',[0,18.9,3.8],[14,1.8,8.5],'basalt','torso')
cube('Furnace inner ceiling',[0,29.4,4.5],[10,1,3.7],'dark','torso')
cube('Furnace inner hearth',[0,20.1,4.5],[10,1,3.7],'dark','torso')
core=group('furnace_core',[0,24.8,4.8],'torso')
cube('Soul core outer volume',[0,24.8,4.2],[7.4,7.5,2.6],'core',core)
cube('Soul core bright center',[0,24.8,5.65],[2.7,4.8,.9],'hot',core)
cube('Soul core central coal',[0,24.7,6.2],[1.3,2.8,.5],'core',core)
for side in (-1,1):
    cube('Core retainer '+str(side),[side*4.5,24.8,4.6],[.8,7.7,1.9],'dark','torso')
    for y in (21.8,27.7):cube('Core fastening '+str(side)+' '+str(y),[side*4.5,y,5.7],[1.1,.8,.9],'copper','torso')
for side,label in [(-1,'L'),(1,'R')]:
    b=group('chest_door_'+label,[side*5.7,24.8,7.9],'torso')
    cube('Copper shutter plate '+label,[side*2.95,24.8,7.9],[5.3,9.1,1.45],'oxide',b)
    cube('Shutter inner liner '+label,[side*2.95,24.8,7.05],[4.9,8.7,.35],'dark',b)
    for y in (20.8,28.8):cube('Shutter copper border '+label+str(y),[side*2.95,y,8.75],[5.3,1,.5],'copper',b)
    for i,y in enumerate((22.2,24.2,26.2)):
        cube('Vent recess '+label+str(i),[side*3.05,y,8.7],[3.5,.65,.4],'dark',b)
        cube('Vent lip '+label+str(i),[side*3.05,y+.5,8.85],[3.7,.35,.5],'oxide',b)
    cube('Shutter outer side rib '+label,[side*5.2,24.8,8.7],[.5,7.1,.5],'copper',b)

# Small sunken head; heavy stepped brow, not horns.
head=group('head',[0,33.2,.9],'torso')
cube('Head basalt block',[0,34.5,1.1],[8.7,6.5,7.8],'basalt',head)
cube('Head crown armor',[0,37.45,.4],[9.3,1.2,7.8],'armor',head)
cube('Heavy flat brow',[0,35.6,5.2],[10.1,1.7,1.4],'dark',head)
cube('Lower face guard',[0,32.8,5.3],[5.5,1.8,1.5],'armor',head)
cube('Face oxidized muzzle',[0,32.7,6.15],[2.8,.9,.6],'oxide',head)
for x,label in [(-2.15,'L'),(2.15,'R')]:
    cube('Eye socket '+label,[x,34.4,5.15],[2.5,1.6,.45],'coal',head)
    cube('Soul eye '+label,[x,34.4,5.45],[1.35,.8,.35],'hot',head)

# Bulky shoulders, layered plating and copper bolts.
for label,side in [('L',-1),('R',1)]:
    arm=group('arm_'+label,[side*11.5,29.8,.1],'torso')
    w=8.4 if side==1 else 7.4
    cube('Shoulder armor '+label,[side*11.5,28.9,0],[w,7.6,10.5],'armor',arm)
    cube('Shoulder top slab '+label,[side*11.5,32.8,-.1],[w+.5,1.2,10.8],'basalt',arm)
    cube('Shoulder forward rim '+label,[side*11.5,28.6,5.45],[w-.8,5.3,.8],'basalt',arm)
    for dx in (-1.9,1.9):cube('Shoulder rivet '+label+str(dx),[side*11.5+dx,30.5,5.95],[.8,.8,.5],'dark',arm)
    cube('Upper arm joint '+label,[side*11.5,24.2,.2],[4.8,3.8,5.7],'dark',arm)
    fore=group('forearm_'+label,[side*11.5,23.8,.3],arm)
    cube('Elbow copper collar '+label,[side*11.5,23.3,.4],[5.5,1.8,6.1],'copper',fore)
    if side==-1:
        cube('Utility palm '+label,[-11.5,19.8,1.2],[5.7,6,6.8],'oxide',fore)
        cube('Utility palm back '+label,[-11.5,20.1,-2.2],[5.9,5.2,1.2],'basalt',fore)
        for finger,d in [('inner',1),('outer',-1)]:
            b=group('utility_finger_'+finger,[-11.5+d*1.7,18.5,1.6],fore)
            cube('Utility jaw '+finger,[-11.5+d*2.1,16.4,1.7],[1.8,4.6,5.2],'dark',b)
            cube('Utility tooth '+finger,[-11.5+d*1.6,14.5,3.1],[2.3,1.6,3.3],'armor',b)
    else:
        # Crusher palm, a genuinely open gap between the two articulated jaws.
        cube('Crusher palm',[12.5,19.5,1.5],[10.2,7.6,10.1],'oxide',fore)
        cube('Crusher back reinforcement',[12.5,19.8,-3.65],[10.7,6.3,1.4],'basalt',fore)
        cube('Crusher thick copper cuff',[12.5,23.2,1.5],[11.4,1.6,11.2],'copper',fore)
        cube('Crusher bottom socket',[12.5,16.4,1.5],[8.2,1.4,7.8],'dark',fore)
        for x in (8.4,16.6):cube('Crusher cuff bolt '+str(x),[x,23.2,7.3],[.8,.9,.6],'dark',fore)
        for finger,side in [('inner',-1),('outer',1)]:
            b=group('crusher_finger_'+finger,[12.5+side*3.3,16.8,2.1],fore)
            cube('Crusher jaw armor '+finger,[12.5+side*3.7,13,2.1],[3.4,7.4,9.2],'basalt',b)
            cube('Crusher jaw front plate '+finger,[12.5+side*3.7,14.3,6.9],[3.1,3.2,.9],'armor',b)
            cube('Crusher jaw hinge '+finger,[12.5+side*3.45,16.7,7.1],[2.6,1.7,1.1],'copper',b)
            cube('Crusher inward tooth '+finger,[12.5+side*2.6,9.5,3.7],[4.1,2,5.6],'dark',b)
            for k,z in enumerate((2.0,4.6)):
                cube('Crusher bite serration '+finger+str(k),[12.5+side*1.0,10.4,z],[.9,1.9,1.5],'armor',b)

# Open coal hopper, with thick visible walls; no clipping coal through a solid lid.
hopper=group('coal_hopper',[0,25,-7],'torso')
cube('Hopper bottom',[0,22.2,-8.7],[13.4,1.7,6],'dark',hopper)
cube('Hopper rear wall',[0,26,-11],[14.2,7.4,1.7],'basalt',hopper)
for side in (-1,1):
    cube('Hopper side wall '+str(side),[side*6.6,26,-8.3],[1.5,7.4,5.4],'dark',hopper)
    cube('Hopper rear copper upright '+str(side),[side*6.4,26,-12],[.8,6.4,.5],'copper',hopper)
cube('Hopper rear copper rim',[0,29.8,-11],[15.2,1.5,2.1],'copper',hopper)
for side in (-1,1):cube('Hopper side copper rim '+str(side),[side*6.8,29.8,-8],[1.8,1.5,5.7],'copper',hopper)
for i,(x,y,z,w,h,d) in enumerate([(-4.6,29.9,-8.5,3.4,2.8,3.4),(-1.2,30.1,-8.9,3.2,3.3,3.5),(2.2,29.7,-8.4,3.8,2.5,3.7),(4.8,29.9,-9,2.8,2.8,3),(-2.5,31,-10,2.2,1.8,2),(1,31.6,-9.9,2.5,2.1,2.4)]):
    cube('Coal chunk '+str(i),[x,y,z],[w,h,d],'coal',hopper)

for label,x,top in [('L',-5.5,43.2),('R',5.5,39.9)]:
    b=group('exhaust_'+label,[x,30,-5.6],'torso')
    bottom=30.5;wide=3.5
    # Four tube walls plus recessed dark throat make the chimney genuinely hollow.
    for part,c,sz in [('front',[x,(bottom+top-1)/2,-3.95],[wide,(top-1-bottom),.7]),('back',[x,(bottom+top-1)/2,-7.25],[wide,top-1-bottom,.7]),('left',[x-1.65,(bottom+top-1)/2,-5.6],[.7,top-1-bottom,2.7]),('right',[x+1.65,(bottom+top-1)/2,-5.6],[.7,top-1-bottom,2.7])]:
        cube('Chimney '+label+' '+part,c,sz,'oxide',b)
    cube('Soot recessed throat '+label,[x,top-2,-5.6],[2.7,.5,2.7],'coal',b)
    for part,c,sz in [('front',[x,top-.55,-3.55],[4.8,1.1,.9]),('back',[x,top-.55,-7.65],[4.8,1.1,.9]),('left',[x-2.05,top-.55,-5.6],[.9,1.1,3.3]),('right',[x+2.05,top-.55,-5.6],[.9,1.1,3.3])]:
        cube('Chimney copper lip '+label+' '+part,c,sz,'copper',b)
    for y in (32,top-2.7):
        cube('Chimney dark binding '+label+str(y),[x,y,-3.9],[3.6,.7,.45],'dark',b)
    group('smoke_socket_'+label,[x,top+.1,-5.6],b)

helpers=group('particles_preview',[0,0,0],'root',False,False)
cube('Smoke marker L',[-5.5,45,-5.6],[1,1,1],'dark',helpers,False,False)
cube('Smoke marker R',[5.5,41.7,-5.6],[1,1,1],'dark',helpers,False,False)
cube('Soul mote marker',[0,24.8,10.7],[.6,.6,.6],'core',helpers,False,False)

# Keep both forearms outside the chest wall, while the elbow collars overlap the upper-arm joint.
def offset_tree(g,dx):
    g['origin'][0]+=dx
    for child in g['children']:
        if isinstance(child,dict):offset_tree(child,dx)
        else:
            e=next(e for e in elements if e['uuid']==child)
            e['from'][0]+=dx;e['to'][0]+=dx
            # Reassign, because origin initially referenced the group's pivot list.
            e['origin']=list(g['origin'])
offset_tree(groups['forearm_R'],1.7)
offset_tree(groups['forearm_L'],-.4)

animations=[]
def animation(name,length,loop=False):
    a=dict(uuid=uid('anim/'+name),name=name,loop='loop' if loop else 'once',override=False,length=length,snapping=20,anim_time_update='',blend_weight='',start_delay='',loop_delay='',animators={})
    animations.append(a);return a
def track(a,bone,channel,keys):
    an=a['animators'].setdefault(groups[bone]['uuid'],dict(name=bone,type='bone',keyframes=[]))
    for n,(t,v) in enumerate(keys):
        an['keyframes'].append(dict(uuid=uid(a['name']+'/'+bone+'/'+channel+'/'+str(n)),channel=channel,time=round(t,5),interpolation='linear',data_points=[dict(zip(('x','y','z'),map(str,v)))]))
def rot(a,b,keys):track(a,b,'rotation',keys)
def pos(a,b,keys):track(a,b,'position',keys)
idle=animation('idle',2.4,True)
pos(idle,'torso',[(0,[0,0,0]),(.6,[0,.15,0]),(1.2,[0,0,0]),(1.8,[0,-.12,0]),(2.4,[0,0,0])])
rot(idle,'head',[(0,[0,0,0]),(.8,[0,3,0]),(1.6,[0,-3,0]),(2.4,[0,0,0])])
for finger,s in [('inner',-1),('outer',1)]:rot(idle,'crusher_finger_'+finger,[(0,[0,0,s*2]),(1.2,[0,0,s*5]),(2.4,[0,0,s*2])])
rot(idle,'arm_L',[(0,[0,0,0]),(1.2,[2,0,1]),(2.4,[0,0,0])])
walk=animation('walk',1.2,True)
for label,s in [('L',-1),('R',1)]:
    times=[0,.15,.3,.45,.6,.75,.9,1.05,1.2]
    values=[round(math.cos(t/1.2*math.tau)*10*s,4) for t in times]
    rot(walk,'leg_'+label,list(zip(times,[[v,0,0] for v in values])))
    rot(walk,'foot_'+label,list(zip(times,[[-v,0,0] for v in values])))
    # Correct foot height analytically, plus a short clear swing arc.
    offsets=[]
    for t,v in zip(times,values):
        angle=math.radians(-v)
        pivot=14.1
        foot_y=pivot+math.cos(angle)*(3.1-pivot)-math.sin(angle)*1
        min_y=foot_y-3.1
        lift=max(0,math.sin(t/1.2*math.tau)*s)*1.0
        offsets.append((t,[0,round(-min_y+lift,5),0]))
    pos(walk,'leg_'+label,offsets)
rot(walk,'arm_L',[(0,[-5,0,0]),(.6,[5,0,0]),(1.2,[-5,0,0])])
rot(walk,'arm_R',[(0,[3,0,0]),(.6,[-3,0,0]),(1.2,[3,0,0])])
pos(walk,'torso',[(0,[0,-.15,0]),(.3,[0,.15,0]),(.6,[0,-.15,0]),(.9,[0,.15,0]),(1.2,[0,-.15,0])])

slam=animation('claw_slam',1.6)
rot(slam,'arm_R',[(0,[0,0,0]),(.3,[55,0,3]),(.7,[132,0,6]),(.8,[132,0,6]),(1.02,[8,0,0]),(1.18,[0,0,0]),(1.6,[0,0,0])])
rot(slam,'forearm_R',[(0,[0,0,0]),(.7,[12,0,0]),(1.02,[0,0,0]),(1.6,[0,0,0])])
rot(slam,'torso',[(0,[0,0,0]),(.7,[5,0,0]),(1.02,[-9,0,-12]),(1.3,[0,0,0]),(1.6,[0,0,0])])
pos(slam,'torso',[(0,[0,0,0]),(.7,[0,.35,0]),(1.02,[0,-4.3,0]),(1.35,[0,0,0]),(1.6,[0,0,0])])
for finger,s in [('inner',-1),('outer',1)]:rot(slam,'crusher_finger_'+finger,[(0,[0,0,0]),(.7,[0,0,s*27]),(.83,[0,0,s*27]),(1.02,[0,0,s*2]),(1.6,[0,0,0])])
rot(slam,'head',[(0,[0,0,0]),(.7,[-8,0,0]),(1.02,[9,0,0]),(1.6,[0,0,0])])

sweep=animation('claw_sweep',1.65)
rot(sweep,'arm_R',[(0,[0,0,0]),(.3,[55,-25,10]),(.75,[70,-65,18]),(.85,[70,-65,18]),(1.12,[70,62,16]),(1.3,[70,0,12]),(1.5,[15,0,4]),(1.65,[0,0,0])])
pos(sweep,'arm_R',[(0,[0,0,0]),(.45,[0,0,0]),(.85,[0,0,8]),(1.25,[0,0,8]),(1.4,[0,0,1.5]),(1.65,[0,0,0])])
rot(sweep,'torso',[(0,[0,0,0]),(.75,[0,-12,-2]),(.85,[0,-12,-2]),(1.12,[-4,14,2]),(1.65,[0,0,0])])
for finger,s in [('inner',-1),('outer',1)]:rot(sweep,'crusher_finger_'+finger,[(0,[0,0,0]),(.75,[0,0,s*20]),(1.12,[0,0,s*3]),(1.65,[0,0,0])])

overheat=animation('overheat',2.6)
for label,s in [('L',1),('R',-1)]:rot(overheat,'chest_door_'+label,[(0,[0,0,0]),(.25,[0,s*103,0]),(2.1,[0,s*103,0]),(2.6,[0,0,0])])
rot(overheat,'head',[(0,[0,0,0]),(.3,[7,0,0]),(1.2,[9,1,0]),(2.1,[7,-1,0]),(2.6,[0,0,0])])
pos(overheat,'torso',[(0,[0,0,0]),(.3,[0,-.2,0]),(.65,[0,-.05,0]),(1,[0,-.23,0]),(1.35,[0,-.05,0]),(1.7,[0,-.23,0]),(2.1,[0,-.1,0]),(2.6,[0,0,0])])
for finger,s in [('inner',-1),('outer',1)]:rot(overheat,'crusher_finger_'+finger,[(0,[0,0,0]),(.3,[0,0,s*9]),(2.1,[0,0,s*9]),(2.6,[0,0,0])])

hurt=animation('hurt',.45)
rot(hurt,'torso',[(0,[0,0,0]),(.09,[7,0,-3]),(.24,[-3,0,1]),(.45,[0,0,0])])
rot(hurt,'head',[(0,[0,0,0]),(.09,[-7,0,3]),(.45,[0,0,0])])

death=animation('death',2)
# Kneels forward onto the crusher; no whole-body fall through the floor.
pos(death,'hips',[(0,[0,0,0]),(.6,[0,-3,0]),(1.3,[0,-5.5,0]),(2,[0,-5.5,0])])
rot(death,'torso',[(0,[0,0,0]),(.6,[-12,0,0]),(1.3,[-27,0,0]),(2,[-27,0,0])])
rot(death,'arm_R',[(0,[0,0,0]),(.6,[-8,0,5]),(1.3,[-15,0,5]),(2,[-15,0,5])])
rot(death,'head',[(0,[0,0,0]),(1.3,[18,0,0]),(2,[18,0,0])])
for label,s in [('L',1),('R',-1)]:rot(death,'chest_door_'+label,[(0,[0,0,0]),(.5,[0,s*55,0]),(2,[0,s*75,0])])
# Feet remain fixed by inverse translation, lower legs retract into the hip armor.
for label in ('L','R'):pos(death,'leg_'+label,[(0,[0,0,0]),(.6,[0,3,0]),(1.3,[0,5.5,0]),(2,[0,5.5,0])])

atlas.save(TEX/'slag-grabber.png');emissive.save(TEX/'slag-grabber-emissive.png')
raw=io.BytesIO();atlas.save(raw,format='PNG')
model=dict(meta=dict(format_version='4.10',model_format='free',box_uv=False),name='Slag Grabber — Шлакохват',model_identifier='slag_grabber',resolution=dict(width=SIZE,height=SIZE),
           elements=elements,outliner=[groups['root']],textures=[dict(name='slag-grabber.png',id='0',uuid=uid('texture'),path='textures/slag-grabber.png',relative_path='textures/slag-grabber.png',width=SIZE,height=SIZE,uv_width=SIZE,uv_height=SIZE,render_mode='default',render_sides='auto',particle=False,visible=True,saved=True,source='data:image/png;base64,'+base64.b64encode(raw.getvalue()).decode())],animations=animations)
(OUT/'slag-grabber.bbmodel').write_text(json.dumps(model,ensure_ascii=False,indent=2)+'\n')
(OUT/'particle-sockets.json').write_text(json.dumps({'units':'model pixels; 16 = block','smoke_socket_L':[-5.5,43.3,-5.6],'smoke_socket_R':[5.5,40,-5.6],'core_sparks':[0,24.8,8.5],'preview_group':'particles_preview; visibility=false, export=false'},indent=2)+'\n')
print(len(elements),'cuboids;',len(groups),'bones;',len(animations),'animations; atlas height',sum(s['h'] for s in shelves))
