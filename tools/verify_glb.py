import sys, json, struct, numpy as np
from PIL import Image, ImageDraw
glb=open(sys.argv[1],'rb').read(); clip=sys.argv[2]; frac=float(sys.argv[3]); out=sys.argv[4]
jl,=struct.unpack_from('<I',glb,12); js=json.loads(glb[20:20+jl]); off=20+jl+8; B=glb[off:]
def acc(i):
    a=js['accessors'][i]; v=js['bufferViews'][a['bufferView']]
    n={'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4,'MAT4':16}[a['type']]; dt={5126:'<f4',5125:'<u4',5123:'<u2'}[a['componentType']]
    return np.frombuffer(B,dtype=dt,count=a['count']*n,offset=v['byteOffset']).reshape(a['count'],n)
def qm(q):
    x,y,z,w=q; return np.array([[1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w)],[2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w)],[2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y)]])
def local(n,t=None,q=None,s=None):
    M=np.eye(4); t=n.get('translation',[0,0,0]) if t is None else t; q=n.get('rotation',[0,0,0,1]) if q is None else q; s=n.get('scale',[1,1,1]) if s is None else s
    M[:3,:3]=qm(q)*np.array(s); M[:3,3]=t; return M
nodes=js['nodes']; parent={}
for i,n in enumerate(nodes):
    for c in n.get('children',[]): parent[c]=i
an=[a for a in js['animations'] if a['name']==clip][0]
tmax=acc(an['samplers'][0]['input']).max(); T=frac*tmax
over={}
for ch in an['channels']:
    s=an['samplers'][ch['sampler']]; ti=acc(s['input'])[:,0]; v=acc(s['output']); k=min(np.searchsorted(ti,T),len(ti)-1)
    over.setdefault(ch['target']['node'],{})[ch['target']['path']]=v[k]
def G(i):
    o=over.get(i,{}); M=local(nodes[i],o.get('translation'),o.get('rotation'),o.get('scale'))
    return (G(parent[i]) if i in parent else np.eye(4))@M
pts=[];cols=[]
for i,n in enumerate(nodes):
    if 'mesh' not in n: continue
    for p in js['meshes'][n['mesh']]['primitives']:
        P=acc(p['attributes']['POSITION']).astype(float); P4=np.c_[P,np.ones(len(P))]
        if 'skin' in n:
            sk=js['skins'][n['skin']]; ibm=acc(sk['inverseBindMatrices']).reshape(-1,4,4).transpose(0,2,1)
            J=acc(p['attributes']['JOINTS_0']).astype(int); W=acc(p['attributes']['WEIGHTS_0'])
            jm=np.array([G(j)@ibm[k] for k,j in enumerate(sk['joints'])])
            out_=np.zeros((len(P),4))
            for k in range(4): out_+=W[:,k:k+1]*np.einsum('vij,vj->vi',jm[J[:,k]],P4)
            pts.append(out_[:,:3]); cols.append((255,200,150))
        else:
            pts.append((P4@G(i).T)[:,:3]); cols.append((120,200,255))
allp=np.vstack(pts); print('bbox m',allp.min(0).round(3),allp.max(0).round(3))
W_=500; im=Image.new('RGB',(2*W_,W_),(15,15,18)); d=ImageDraw.Draw(im)
lo=allp.min(0); hi=allp.max(0); sc=0.9*W_/max(hi-lo)
for P,c in zip(pts,cols):
    for (a,b,ox) in ((2,1,0),(0,1,W_)):  # side view (z,y) and front (x,y)
        for p in P[::2]:
            x=ox+30+(p[a]-lo[a])*sc; y=W_-30-(p[b]-lo[b])*sc; d.point((x,y),fill=c)
im.save(out)
names={n['name']:i for i,n in enumerate(nodes)}
for bn in ['Glock17_Root','Spine','RightArm','RightForeArm','RightHand','RightHandIndex1','Main_j','Slide_j','LeftArm','LeftHand']:
    i=names[bn]; g=G(i); print(bn,'global t (m)',g[:3,3].round(3),'local T',np.array(nodes[i].get('translation')).round(2),'q',np.array(nodes[i].get('rotation')).round(3), 'over' , {k:v.round(2).tolist() for k,v in over.get(i,{}).items()})
