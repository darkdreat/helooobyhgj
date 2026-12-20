#!/usr/bin/env python3
"""Glock17.fbx -> glock17.glb (skinning + 6 animation clips + textures). Pure python/numpy/PIL."""
import sys, io, json, struct, math, os
import numpy as np
from PIL import Image
sys.path.insert(0, os.path.dirname(__file__))
from fbxparse import parse

SRC, TEXDIR, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
TEXMAX = int(sys.argv[4]) if len(sys.argv) > 4 else 1024
TICKS = 46186158000.0
ver, roots = parse(SRC)
R = {r.name: r for r in roots}
obj, con = R['Objects'], R['Connections']
nm = lambda c: c.props[1].split('\x00')[0]
byid = {c.props[0]: c for c in obj.children}
warn = []

# ---- connections
parent_of, children_of = {}, {}
oo = []; op = []
for c in con.children:
    k, a, b = c.props[0], c.props[1], c.props[2]
    (oo if k == 'OO' else op).append((a, b, c.props[3] if len(c.props) > 3 else None))
def conns_to(dst, kind=None, name=None):
    L = oo if kind == 'OO' else op
    return [a for a, b, p in L if b == dst and (name is None or byid.get(a) is not None and byid[a].name == name)]

# ---- models
models = {c.props[0]: c for c in obj.children if c.name == 'Model'}
def props(c):
    d = {}
    p = c.first('Properties70')
    if p:
        for x in p.children: d[x.props[0]] = x.props[4:]
    return d
def euler_q(deg, order=0):
    rx, ry, rz = [math.radians(v) / 2 for v in deg]
    qx = np.array([math.sin(rx), 0, 0, math.cos(rx)])
    qy = np.array([0, math.sin(ry), 0, math.cos(ry)])
    qz = np.array([0, 0, math.sin(rz), math.cos(rz)])
    return qmul(qz, qmul(qy, qx))  # XYZ order => Rz*Ry*Rx
def qmul(a, b):
    ax, ay, az, aw = a; bx, by, bz, bw = b
    return np.array([aw*bx+ax*bw+ay*bz-az*by, aw*by-ax*bz+ay*bw+az*bx,
                     aw*bz+ax*by-ay*bx+az*bw, aw*bw-ax*bx-ay*by-az*bz])
def qconj(q): return np.array([-q[0], -q[1], -q[2], q[3]])
mprops = {}
for mid, m in models.items():
    p = props(m); mprops[mid] = p
    for k in ('RotationOrder',):
        if k in p and p[k][0] != 0: warn.append(f'{nm(m)} rotation order {p[k]}')
    for k in ('RotationOffset', 'RotationPivot', 'ScalingOffset', 'ScalingPivot', 'GeometricTranslation', 'GeometricRotation'):
        if k in p and any(abs(v) > 1e-6 for v in p[k]): warn.append(f'{nm(m)} nonzero {k} {p[k]}')
    if 'GeometricScaling' in p and any(abs(v - 1) > 1e-6 for v in p['GeometricScaling']): warn.append(f'{nm(m)} GeometricScaling {p["GeometricScaling"]}')
    if 'PostRotation' in p and any(abs(v) > 1e-6 for v in p['PostRotation']): warn.append(f'{nm(m)} PostRotation')
def static_trs(mid):
    p = mprops[mid]
    t = list(p.get('Lcl Translation', [0, 0, 0])); r = list(p.get('Lcl Rotation', [0, 0, 0])); s = list(p.get('Lcl Scaling', [1, 1, 1]))
    return t, r, s
def compose_q(mid, r):
    pre = mprops[mid].get('PreRotation', [0, 0, 0])
    return qmul(euler_q(pre), euler_q(r))


def rotm(q):
    x, y, z, w = q
    M = np.eye(4); M[:3, :3] = np.array([[1-2*(y*y+z*z), 2*(x*y-z*w), 2*(x*z+y*w)], [2*(x*y+z*w), 1-2*(x*x+z*z), 2*(y*z-x*w)], [2*(x*z-y*w), 2*(y*z+x*w), 1-2*(x*x+y*y)]]); return M
def tm(v): M = np.eye(4); M[:3, 3] = v; return M
def full_local(mid, t=None, r=None, s=None):
    """Complete FBX local transform incl. pivots/offsets (column-vector convention)."""
    p = mprops[mid]; g = lambda k, d: np.array(p.get(k, d), dtype=float)
    st, sr, ss = static_trs(mid)
    t = st if t is None else t; r = sr if r is None else r; s = ss if s is None else s
    Roff = g('RotationOffset', [0, 0, 0]); Rp = g('RotationPivot', [0, 0, 0]); Soff = g('ScalingOffset', [0, 0, 0]); Sp = g('ScalingPivot', [0, 0, 0])
    post = g('PostRotation', [0, 0, 0])
    return (tm(t) @ tm(Roff) @ tm(Rp) @ rotm(euler_q(g('PreRotation', [0, 0, 0]))) @ rotm(euler_q(r)) @
            np.linalg.inv(rotm(euler_q(post))) @ tm(-Rp) @ tm(Soff) @ tm(Sp) @ np.diag(list(s) + [1.0]) @ tm(-Sp))
def decompose(M):
    t = M[:3, 3].copy(); A = M[:3, :3]; sc = np.linalg.norm(A, axis=0); sc[sc == 0] = 1
    Rm = A / sc
    if np.linalg.det(Rm) < 0: sc[0] = -sc[0]; Rm[:, 0] = -Rm[:, 0]
    tr = Rm[0, 0] + Rm[1, 1] + Rm[2, 2]
    if tr > 0:
        S_ = math.sqrt(tr + 1) * 2; q = [(Rm[2, 1]-Rm[1, 2])/S_, (Rm[0, 2]-Rm[2, 0])/S_, (Rm[1, 0]-Rm[0, 1])/S_, 0.25*S_]
    elif Rm[0, 0] > Rm[1, 1] and Rm[0, 0] > Rm[2, 2]:
        S_ = math.sqrt(1 + Rm[0, 0] - Rm[1, 1] - Rm[2, 2]) * 2; q = [0.25*S_, (Rm[0, 1]+Rm[1, 0])/S_, (Rm[0, 2]+Rm[2, 0])/S_, (Rm[2, 1]-Rm[1, 2])/S_]
    elif Rm[1, 1] > Rm[2, 2]:
        S_ = math.sqrt(1 + Rm[1, 1] - Rm[0, 0] - Rm[2, 2]) * 2; q = [(Rm[0, 1]+Rm[1, 0])/S_, 0.25*S_, (Rm[1, 2]+Rm[2, 1])/S_, (Rm[0, 2]-Rm[2, 0])/S_]
    else:
        S_ = math.sqrt(1 + Rm[2, 2] - Rm[0, 0] - Rm[1, 1]) * 2; q = [(Rm[0, 2]+Rm[2, 0])/S_, (Rm[1, 2]+Rm[2, 1])/S_, 0.25*S_, (Rm[1, 0]-Rm[0, 1])/S_]
    q = np.array(q); q /= np.linalg.norm(q)
    return t, q, sc

# hierarchy
mparent = {}
for a, b, _ in oo:
    if a in models and b in models: mparent[a] = b
order = list(models.keys())
names = {}
used = set()
for mid in order:
    n = nm(models[mid])
    if n in used: n = n + '_Mesh' if models[mid].props[2] == 'Mesh' else n + '_Node'
    while n in used: n += '_'
    used.add(n); names[mid] = n

# ---- geometry
def mat_from(a): return np.array(a, dtype=np.float64).reshape(4, 4).T
def load_geometry(g, vert_xform=None):
    V = np.array(g.first('Vertices').props[0]).reshape(-1, 3)
    if vert_xform is not None:
        V = (np.c_[V, np.ones(len(V))] @ vert_xform.T)[:, :3]
    pvi = np.array(g.first('PolygonVertexIndex').props[0])
    ln = g.first('LayerElementNormal'); lu = g.first('LayerElementUV'); lm = g.first('LayerElementMaterial')
    N = np.array(ln.first('Normals').props[0]).reshape(-1, 3)
    Nidx = ln.first('NormalsIndex').props[0] if ln.first('NormalsIndex') else None
    Nmap = ln.first('MappingInformationType').props[0]
    U = np.array(lu.first('UV').props[0]).reshape(-1, 2)
    Uidx = np.array(lu.first('UVIndex').props[0]) if lu.first('UVIndex') else None
    Umap = lu.first('MappingInformationType').props[0]
    Mats = list(lm.first('Materials').props[0]) if lm and lm.first('Materials') else [0]
    Mmap = lm.first('MappingInformationType').props[0] if lm else 'AllSame'
    polys = []; cur = []
    for i, v in enumerate(pvi):
        if v < 0: cur.append((i, ~v)); polys.append(cur); cur = []
        else: cur.append((i, v))
    return V, polys, N, Nidx, Nmap, U, Uidx, Umap, Mats, Mmap

def build_prim_data(geo, vert_xform=None, normal_xform=None, weights=None):
    V, polys, N, Nidx, Nmap, U, Uidx, Umap, Mats, Mmap = geo
    out = {}  # material slot -> (verts list, idx list, dict)
    for pi, poly in enumerate(polys):
        slot = Mats[pi] if Mmap == 'ByPolygon' else Mats[0]
        verts, idx, dd = out.setdefault(slot, ([], [], {}))
        loop = []
        for (li, vi) in poly:
            ni = (Nidx[li] if Nidx is not None else li) if Nmap == 'ByPolygonVertex' else vi
            if Nmap == 'ByPolygonVertex' and Nidx is None: ni = li
            if Nmap == 'ByVertice' or Nmap == 'ByVertex': ni = vi
            if Umap == 'ByPolygonVertex': ui = Uidx[li] if Uidx is not None else li
            else: ui = vi
            key = (vi, ni, ui)
            if key not in dd:
                dd[key] = len(verts); verts.append(key)
            loop.append(dd[key])
        for k in range(1, len(loop) - 1):  # fan triangulation
            idx += [loop[0], loop[k], loop[k + 1]]
    res = {}
    for slot, (verts, idx, _) in out.items():
        pos = np.array([V[k[0]] for k in verts], dtype=np.float32)
        nor = np.array([N[k[1]] for k in verts], dtype=np.float32)
        if normal_xform is not None: nor = (nor @ normal_xform.T).astype(np.float32)
        nl = np.linalg.norm(nor, axis=1, keepdims=True); nl[nl == 0] = 1; nor = (nor / nl).astype(np.float32)
        uv = np.array([U[k[2]] for k in verts], dtype=np.float32); uv[:, 1] = 1.0 - uv[:, 1]  # glTF v flip
        res[slot] = dict(pos=pos, nor=nor, uv=uv, idx=np.array(idx, dtype=np.uint32), src=np.array([k[0] for k in verts]))
    return res

# ---- materials/textures
mats = {c.props[0]: c for c in obj.children if c.name == 'Material'}
texs = {c.props[0]: c for c in obj.children if c.name == 'Texture'}
mat_tex = {}
for a, b, p in op:
    if a in texs and b in mats: mat_tex.setdefault(b, {})[p] = a
def tex_file(tid):
    f = texs[tid].first('FileName').props[0].replace('\\', '/').split('/')[-1]
    stem = os.path.splitext(f)[0]
    for ext in ('.png', '.jpg'):
        if os.path.exists(os.path.join(TEXDIR, stem + ext)): return stem + ext
    raise SystemExit('texture missing ' + f)
NORMALS = {'Hand_D': 'Hand_N.png', 'Glove_D': 'Glove_N.png', 'Glock_D': 'Glock_N.png'}

# ---- glTF builders
bin_ = bytearray(); bviews = []; accs = []; images = []; gtex = []; gmats = []; meshes = []; nodes = []
def align():
    while len(bin_) % 4: bin_.append(0)
def add_view(data, target=None):
    align(); off = len(bin_); bin_.extend(data)
    v = {'buffer': 0, 'byteOffset': off, 'byteLength': len(data)}
    if target: v['target'] = target
    bviews.append(v); return len(bviews) - 1
def add_acc(arr, ctype, ncomp, target=None, minmax=False):
    arr = np.ascontiguousarray(arr)
    bv = add_view(arr.tobytes(), target)
    a = {'bufferView': bv, 'componentType': ctype, 'count': int(arr.shape[0]),
         'type': {1: 'SCALAR', 2: 'VEC2', 3: 'VEC3', 4: 'VEC4', 16: 'MAT4'}[ncomp]}
    if minmax:
        a['min'] = [float(x) for x in np.atleast_1d(arr.min(axis=0))]; a['max'] = [float(x) for x in np.atleast_1d(arr.max(axis=0))]
    accs.append(a); return len(accs) - 1
def add_image(path, kind):
    im = Image.open(os.path.join(TEXDIR, path))
    if max(im.size) > TEXMAX: im = im.resize((TEXMAX, TEXMAX) if im.size[0] == im.size[1] else (TEXMAX, int(im.size[1] * TEXMAX / im.size[0])), Image.LANCZOS)
    buf = io.BytesIO()
    has_alpha = im.mode in ('RGBA', 'LA') and np.array(im.convert('RGBA'))[:, :, 3].min() < 250
    if kind == 'base' and has_alpha: im.convert('RGBA').save(buf, 'PNG', optimize=True); mime = 'image/png'
    else: im.convert('RGB').save(buf, 'JPEG', quality=88); mime = 'image/jpeg'
    bv = add_view(buf.getvalue()); images.append({'bufferView': bv, 'mimeType': mime, 'name': path})
    gtex.append({'sampler': 0, 'source': len(images) - 1}); return len(gtex) - 1, has_alpha
gmat_of = {}
for mid, m in mats.items():
    n = nm(m); t = mat_tex.get(mid, {})
    pbr = {'metallicFactor': 0.0, 'roughnessFactor': 0.6}
    gm = {'name': n, 'pbrMetallicRoughness': pbr, 'doubleSided': False}
    if 'DiffuseColor' in t:
        ti, ha = add_image(tex_file(t['DiffuseColor']), 'base'); pbr['baseColorTexture'] = {'index': ti}
        if ha and n.startswith('Glove'): gm['alphaMode'] = 'MASK'; gm['alphaCutoff'] = 0.5
    if n in NORMALS and os.path.exists(os.path.join(TEXDIR, NORMALS[n])):
        ni, _ = add_image(NORMALS[n], 'normal'); gm['normalTexture'] = {'index': ni}
    if n.startswith('Glock'): pbr['metallicFactor'] = 0.2; pbr['roughnessFactor'] = 0.45
    gmats.append(gm); gmat_of[mid] = len(gmats) - 1

# ---- skin info
skin_deformers = [c for c in obj.children if c.name == 'Deformer' and c.props[2] == 'Skin']
clusters = {c.props[0]: c for c in obj.children if c.name == 'Deformer' and c.props[2] == 'Cluster'}
cl_bone = {}; cl_skin = {}
for a, b, _ in oo:
    if a in clusters and b in byid and byid[b].name == 'Model': pass
    if b in clusters and a in models: cl_bone[b] = a        # model -> cluster
    if a in clusters and b in byid and byid[b].name == 'Deformer': cl_skin[a] = b
for a, b, _ in oo:
    if a in models and b in clusters: cl_bone[b] = a
geom_of_model = {}
for a, b, _ in oo:
    if a in byid and byid[a].name == 'Geometry' and b in models: geom_of_model[b] = a
skin_geom = {}
for a, b, _ in oo:
    if a in skin_deformers_ids if False else False: pass
skin_ids = {c.props[0] for c in skin_deformers}
skin_to_geom = {}
for a, b, _ in oo:
    if a in skin_ids and b in byid and byid[b].name == 'Geometry': skin_to_geom[a] = b
mat_of_model = {}
for a, b, _ in oo:
    if a in mats and b in models: mat_of_model.setdefault(b, []).append(a)

# glTF nodes: index per FBX model, under a root (cm -> m)
node_idx = {mid: i + 1 for i, mid in enumerate(order)}
gn = [None] * (len(order) + 1)
gn[0] = {'name': 'Root', 'scale': [0.01, 0.01, 0.01], 'children': []}
for mid in order:
    t, q, s = decompose(full_local(mid))
    d = {'name': names[mid], 'translation': [float(x) for x in t], 'rotation': [float(x) for x in q], 'scale': [float(x) for x in s]}
    gn[node_idx[mid]] = d
for mid in order:
    p = mparent.get(mid)
    gn[(node_idx[p] if p else 0)].setdefault('children', []).append(node_idx[mid])

def prim_json(d, mat, skinned):
    at = {'POSITION': add_acc(d['pos'], 5126, 3, 34962, True), 'NORMAL': add_acc(d['nor'], 5126, 3, 34962),
          'TEXCOORD_0': add_acc(d['uv'], 5126, 2, 34962)}
    if skinned: at['JOINTS_0'] = add_acc(d['joints'], 5123, 4, 34962); at['WEIGHTS_0'] = add_acc(d['weights'], 5126, 4, 34962)
    p = {'attributes': at, 'indices': add_acc(d['idx'].astype(np.uint32), 5125, 1, 34963), 'mode': 4}
    if mat is not None: p['material'] = mat
    return p

skins_json = []; skinned_node = None
bbox_all = []
for mid in order:
    m = models[mid]
    if m.props[2] != 'Mesh' or mid not in geom_of_model: continue
    gid = geom_of_model[mid]; g = byid[gid]
    sid = [s for s, gg in skin_to_geom.items() if gg == gid]
    mlist = mat_of_model.get(mid, [])
    if sid:
        cls = [c for c, s in cl_skin.items() if s == sid[0]]
        bones = []; ibms = []; first_tf = None
        for c in cls:
            bone = cl_bone[c]; bones.append(bone)
            TL = mat_from(clusters[c].first('TransformLink').props[0]); ibms.append(np.linalg.inv(TL))
            if first_tf is None: first_tf = mat_from(clusters[c].first('Transform').props[0])
        geo = load_geometry(g)
        mesh_xf = np.eye(4)  # verified: vertices are already in bind-world space (matches TransformLink bbox); cluster Transform differs per cluster and must NOT be applied
        nx = np.linalg.inv(mesh_xf[:3, :3]).T
        prims = build_prim_data(geo, None, nx)
        # transform positions into bind-world space
        for d in prims.values():
            d['pos'] = (np.c_[d['pos'], np.ones(len(d['pos']))] @ mesh_xf.T)[:, :3].astype(np.float32)
        # weights per control point
        cpw = {}
        for ci, c in enumerate(cls):
            idxs = clusters[c].first('Indexes'); wts = clusters[c].first('Weights')
            if idxs is None: continue
            for i, w in zip(idxs.props[0], wts.props[0]): cpw.setdefault(i, []).append((w, ci))
        for slot, d in prims.items():
            J = np.zeros((len(d['src']), 4), dtype=np.uint16); W = np.zeros((len(d['src']), 4), dtype=np.float32)
            for vi, cp in enumerate(d['src']):
                lst = sorted(cpw.get(cp, []), reverse=True)[:4]
                if not lst: lst = [(1.0, 0)]
                tot = sum(w for w, _ in lst)
                for k, (w, ci) in enumerate(lst): J[vi, k] = ci; W[vi, k] = w / tot
            d['joints'] = J; d['weights'] = W
        prim_list = []
        for slot in sorted(prims):
            matid = mlist[slot] if slot < len(mlist) else (mlist[0] if mlist else None)
            prim_list.append(prim_json(prims[slot], gmat_of.get(matid), True)); bbox_all.append(prims[slot]['pos'])
        meshes.append({'name': names[mid], 'primitives': prim_list})
        ibm_arr = np.array([i.T.astype(np.float32) for i in ibms], dtype=np.float32)  # column-major
        skins_json.append({'joints': [node_idx[b] for b in bones], 'inverseBindMatrices': add_acc(ibm_arr.reshape(-1, 16), 5126, 16), 'name': names[mid] + '_skin'})
        # skinned mesh node lives at scene root (transform ignored by glTF for skinned meshes); keep inside Root so scale applies
        nodeidx = len(gn); gn.append({'name': names[mid] + '_Skinned', 'mesh': len(meshes) - 1, 'skin': len(skins_json) - 1})
        gn[0]['children'].append(nodeidx); skinned_node = nodeidx
        # remove the original (empty) model node from hierarchy as render target: keep as plain node
    else:
        prims = build_prim_data(load_geometry(g))
        prim_list = []
        for slot in sorted(prims):
            matid = mlist[slot] if slot < len(mlist) else (mlist[0] if mlist else None)
            prim_list.append(prim_json(prims[slot], gmat_of.get(matid), False))
        meshes.append({'name': names[mid], 'primitives': prim_list})
        gn[node_idx[mid]]['mesh'] = len(meshes) - 1

# ---- animations
stacks = [c for c in obj.children if c.name == 'AnimationStack']
clips = []
for st_ in stacks:
    p = props(st_); clips.append((nm(st_), p['LocalStart'][0] / TICKS, p['LocalStop'][0] / TICKS, st_.props[0]))
curve_nodes = {c.props[0]: c for c in obj.children if c.name == 'AnimationCurveNode'}
curves = {c.props[0]: c for c in obj.children if c.name == 'AnimationCurve'}
layer_stack = {a: b for a, b, _ in oo if a in byid and byid[a].name == 'AnimationLayer' and b in byid and byid[b].name == 'AnimationStack'}
cn_stack = {a: layer_stack[b] for a, b, _ in oo if a in curve_nodes and b in layer_stack}
chan = {}  # (stack, model, 'T'/'R'/'S') -> {default, curves{axis:(t,v)}, node}
for a, b, p in op:
    if a in curve_nodes and b in models and p in ('Lcl Translation', 'Lcl Rotation', 'Lcl Scaling'):
        key = (cn_stack[a], b, {'Lcl Translation': 'T', 'Lcl Rotation': 'R', 'Lcl Scaling': 'S'}[p])
        cp = props(curve_nodes[a]); chan[key] = {'default': [cp.get('d|X', [0])[0], cp.get('d|Y', [0])[0], cp.get('d|Z', [0])[0]], 'curves': {}, 'node': a}
node_to_key = {v['node']: k for k, v in chan.items()}
for a, b, p in op:
    if a in curves and b in node_to_key and p in ('d|X', 'd|Y', 'd|Z'):
        ax = {'d|X': 0, 'd|Y': 1, 'd|Z': 2}[p]
        kt = np.array(curves[a].first('KeyTime').props[0], dtype=np.float64) / TICKS
        kv = np.array(curves[a].first('KeyValueFloat').props[0], dtype=np.float64)
        chan[node_to_key[b]]['curves'][ax] = (kt, kv)
def evalch(v, t):
    out = list(v['default'])
    for ax, (kt, kv) in v['curves'].items(): out[ax] = float(np.interp(t, kt, kv))
    return out
anims = []
animated_models = sorted({k[1] for k in chan}, key=lambda m: order.index(m))
FPS = 30.0
for name, t0, t1, sid_ in clips:
    n = max(2, int(round((t1 - t0) * FPS)) + 1)
    times = np.array([t0 + i * (t1 - t0) / (n - 1) for i in range(n)])
    samplers = []; channels = []
    tin = add_acc((times - t0).astype(np.float32), 5126, 1, None, True)
    for mid in animated_models:
        T = chan.get((sid_, mid, 'T')); Rr = chan.get((sid_, mid, 'R')); S = chan.get((sid_, mid, 'S'))
        st, sr, ss = static_trs(mid)
        tt, qq, sc = [], [], []; prev = None
        for t in times:
            M = full_local(mid, evalch(T, t) if T else st, evalch(Rr, t) if Rr else sr, evalch(S, t) if S else ss)
            a_, q_, s_ = decompose(M)
            if prev is not None and np.dot(prev, q_) < 0: q_ = -q_
            prev = q_; tt.append(a_); qq.append(q_); sc.append(s_)
        for path, arr, nc in (('translation', tt, 3), ('rotation', qq, 4), ('scale', sc, 3)):
            samplers.append({'input': tin, 'output': add_acc(np.array(arr, dtype=np.float32), 5126, nc), 'interpolation': 'LINEAR'})
            channels.append({'sampler': len(samplers) - 1, 'target': {'node': node_idx[mid], 'path': path}})
    anims.append({'name': name, 'samplers': samplers, 'channels': channels})

gltf = {'asset': {'version': '2.0', 'generator': 'LightWarsAR fbx2glb.py'}, 'scene': 0, 'scenes': [{'name': 'Glock17', 'nodes': [0]}],
        'nodes': gn, 'meshes': meshes, 'skins': skins_json, 'materials': gmats, 'textures': gtex, 'images': images,
        'samplers': [{'magFilter': 9729, 'minFilter': 9987, 'wrapS': 10497, 'wrapT': 10497}],
        'accessors': accs, 'bufferViews': bviews, 'animations': anims, 'buffers': [{'byteLength': len(bin_)}]}
js = json.dumps(gltf, separators=(',', ':')).encode()
while len(js) % 4: js += b' '
align()
glb = struct.pack('<III', 0x46546C67, 2, 12 + 8 + len(js) + 8 + len(bin_)) + struct.pack('<II', len(js), 0x4E4F534A) + js + struct.pack('<II', len(bin_), 0x004E4942) + bytes(bin_)
open(OUT, 'wb').write(glb)
print('GLB', OUT, len(glb) // 1024, 'KB')
print('nodes', len(gn), 'meshes', len(meshes), 'skins', [len(s['joints']) for s in skins_json], 'materials', [m['name'] for m in gmats], 'images', len(images))
print('animations', [(a['name'], len(a['channels'])) for a in anims])
print('warnings', warn[:20])
if bbox_all:
    b = np.vstack(bbox_all); print('skinned bbox cm', b.min(0), b.max(0))
