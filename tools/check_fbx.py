import sys,math,numpy as np
sys.path.insert(0,'tools')
sys.argv=['x','glock/Glock17/Glock17.fbx','glock/Glock17','/tmp/t.glb','256']
src=open('tools/fbx2glb.py').read().split('# ---- animations')[0]
exec(src)
animated={k[0] for k in []}
# which models have curves
cn={c.props[0]:c for c in obj.children if c.name=='AnimationCurveNode'}
anim_models=set()
for a,b,p in op:
    if a in cn and b in models: anim_models.add(b)
bad=[]
for mid,m in models.items():
    p=mprops[mid]
    for k in ('RotationOffset','RotationPivot','ScalingOffset','ScalingPivot'):
        if k in p and any(abs(v)>1e-6 for v in p[k]): bad.append((names[mid],m.props[2],mid in anim_models,k)); 
from collections import Counter
print(Counter((t,a) for n,t,a,k in bad))
print([b for b in bad if b[1]=='LimbNode'][:10])
# global from static Lcl vs TransformLink
def local_m(mid):
    t,r,s=static_trs(mid); q=compose_q(mid,r)
    x,y,z,w=q
    Rm=np.array([[1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w)],[2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w)],[2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y)]])
    M=np.eye(4); M[:3,:3]=Rm*np.array(s); M[:3,3]=t; return M
def glob(mid):
    M=local_m(mid); p=mparent.get(mid)
    return (glob(p) if p else np.eye(4))@M
errs=[]
for c,bone in cl_bone.items():
    TL=mat_from(clusters[c].first('TransformLink').props[0])
    errs.append((np.abs(glob(bone)-TL).max(),names[bone]))
errs.sort(reverse=True); print('max bind err (cm):',errs[:5])

def rotm(q):
    x,y,z,w=q
    M=np.eye(4); M[:3,:3]=np.array([[1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w)],[2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w)],[2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y)]]); return M
def tm(v): M=np.eye(4); M[:3,3]=v; return M
def full_local(mid,t=None,r=None,s=None):
    p=mprops[mid]; g=lambda k,d: np.array(p.get(k,d),dtype=float)
    st,sr,ss=static_trs(mid)
    t=st if t is None else t; r=sr if r is None else r; s=ss if s is None else s
    Roff=g('RotationOffset',[0,0,0]);Rp=g('RotationPivot',[0,0,0]);Soff=g('ScalingOffset',[0,0,0]);Sp=g('ScalingPivot',[0,0,0])
    post=g('PostRotation',[0,0,0])
    S=np.diag(list(s)+[1.0])
    return tm(t)@tm(Roff)@tm(Rp)@rotm(euler_q(g('PreRotation',[0,0,0])))@rotm(euler_q(r))@np.linalg.inv(rotm(euler_q(post)))@tm(-Rp)@tm(Soff)@tm(Sp)@S@tm(-Sp)
def glob2(mid):
    M=full_local(mid); p=mparent.get(mid)
    return (glob2(p) if p else np.eye(4))@M
errs=[]
for c,bone in cl_bone.items():
    TL=mat_from(clusters[c].first('TransformLink').props[0])
    errs.append((float(np.abs(glob2(bone)-TL).max()),names[bone]))
errs.sort(reverse=True); print('FULL max bind err (cm):',errs[:4],'median',sorted(e for e,_ in errs)[len(errs)//2])
pose=[c for c in obj.children if c.name=='Pose'][0]
print('pose',pose.props[1:3],[x.name for x in pose.children][:5], len(pose.find('PoseNode')))

# evaluate animated pose at time t
ch={}
for a,b,p in op:
    if a in cn and b in models and p in('Lcl Translation','Lcl Rotation','Lcl Scaling'):
        ch[(b,p)]=a
curves_={c.props[0]:c for c in obj.children if c.name=='AnimationCurve'}
cvs={}
for a,b,p in op:
    if a in curves_ and b in cn and p in ('d|X','d|Y','d|Z'): cvs.setdefault(b,{})[{'d|X':0,'d|Y':1,'d|Z':2}[p]]=curves_[a]
def val(mid,prop,t,default):
    a=ch.get((mid,prop))
    if a is None: return default
    cp=props(cn[a]); v=[cp.get('d|X',[0])[0],cp.get('d|Y',[0])[0],cp.get('d|Z',[0])[0]]
    for ax,c in cvs.get(a,{}).items():
        kt=np.array(c.first('KeyTime').props[0],dtype=float)/TICKS; kv=np.array(c.first('KeyValueFloat').props[0],dtype=float)
        v[ax]=float(np.interp(t,kt,kv))
    return v
def glob3(mid,t):
    st,sr,ss=static_trs(mid)
    M=full_local(mid,val(mid,'Lcl Translation',t,st),val(mid,'Lcl Rotation',t,sr),val(mid,'Lcl Scaling',t,ss))
    p=mparent.get(mid); return (glob3(p,t) if p else np.eye(4))@M
for t in [0.0,0.0333,2.8333,2.8667,3.5333,6.6,7.0667,8.1667]:
    e=[float(np.abs(glob3(b,t)-mat_from(clusters[c].first('TransformLink').props[0])).max()) for c,b in cl_bone.items()]
    print('t=%.3f median err %.3f max %.3f'%(t,sorted(e)[len(e)//2],max(e)))

print('--- debug root chain')
inv={v:k for k,v in names.items()}
for bn in ['Glock17_Root','Spine','RightArm','Main_j','Slide_j']:
    mid=inv[bn]
    c=[c for c,b in cl_bone.items() if b==mid]
    chain=[];x=mid
    while x: chain.append(names[x]+':'+models[x].props[2]); x=mparent.get(x)
    print(bn,'chain',chain)
    if c:
        TL=mat_from(clusters[c[0]].first('TransformLink').props[0])
        G=glob3(mid,0.0)
        print(' TL t',np.round(TL[:3,3],3),' mine t',np.round(G[:3,3],3))
        print(' TL R',np.round(TL[:3,:3],3).tolist()); print(' mine R',np.round(G[:3,:3],3).tolist())
print('--- clustered bones')
for c,b in list(cl_bone.items())[:4]:
    TL=mat_from(clusters[c].first('TransformLink').props[0]); G=glob3(b,0.0)
    print(names[b],'TL t',np.round(TL[:3,3],2),'mine t',np.round(G[:3,3],2),'static?',np.round(static_trs(b)[0],2), 'has T curves',(b,'Lcl Translation') in ch)
    print('  TL col0',np.round(TL[:3,0],3),'mine col0',np.round(G[:3,0],3))
raw=clusters[list(cl_bone)[0]].first('TransformLink').props[0]; print('raw TL',np.round(raw,2))
print('--- anim debug')
inv={v:k for k,v in names.items()}
for bn in ['RightHand','RightForeArm','Slide_j','Mag1_j','Glock17_Root','Spine']:
    mid=inv[bn]
    for prop in ('Lcl Translation','Lcl Rotation'):
        a=ch.get((mid,prop))
        ncur=len(cvs.get(a,{})) if a else None
        vs=[np.round(val(mid,prop,t,[0,0,0]),2).tolist() for t in (0.0,1.0,2.0,3.0)]
        print(bn,prop,'curves',ncur,vs)
