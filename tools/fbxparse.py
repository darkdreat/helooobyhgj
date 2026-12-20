import struct, zlib, sys
class Node:
    __slots__=('name','props','children')
    def __init__(s,n): s.name=n; s.props=[]; s.children=[]
    def find(s,n): return [c for c in s.children if c.name==n]
    def first(s,n):
        f=s.find(n); return f[0] if f else None
def _arr(d,off,t):
    ln,enc,clen=struct.unpack_from('<III',d,off); off+=12
    sz={'f':4,'d':8,'i':4,'l':8,'b':1}[t]
    raw=d[off:off+clen]; off+=clen
    if enc==1: raw=zlib.decompress(raw)
    fmt={'l':'q'}.get(t,t)
    return struct.unpack('<%d%s'%(ln,fmt),raw), off
def parse(path):
    d=open(path,'rb').read()
    ver=struct.unpack_from('<I',d,23)[0]
    big=ver>=7500
    def rec(off):
        if big: end,np,pl,nl=struct.unpack_from('<QQQB',d,off); off+=25
        else: end,np,pl,nl=struct.unpack_from('<IIIB',d,off); off+=13
        if end==0: return None,off
        name=d[off:off+nl].decode('latin1'); off+=nl
        n=Node(name)
        for _ in range(np):
            t=chr(d[off]); off+=1
            if t=='Y': n.props.append(struct.unpack_from('<h',d,off)[0]); off+=2
            elif t=='C': n.props.append(d[off]); off+=1
            elif t=='I': n.props.append(struct.unpack_from('<i',d,off)[0]); off+=4
            elif t=='F': n.props.append(struct.unpack_from('<f',d,off)[0]); off+=4
            elif t=='D': n.props.append(struct.unpack_from('<d',d,off)[0]); off+=8
            elif t=='L': n.props.append(struct.unpack_from('<q',d,off)[0]); off+=8
            elif t in 'fdilb':
                a,off=_arr(d,off,t); n.props.append(a)
            elif t=='S':
                l=struct.unpack_from('<I',d,off)[0]; off+=4
                n.props.append(d[off:off+l].decode('utf8','replace')); off+=l
            elif t=='R':
                l=struct.unpack_from('<I',d,off)[0]; off+=4
                n.props.append(bytes(d[off:off+l])); off+=l
            else: raise Exception('bad type '+t)
        while off<end:
            c,off=rec(off)
            if c is None: break
            n.children.append(c)
        return n,end
    off=27; roots=[]
    while off<len(d)-30:
        n,off=rec(off)
        if n is None: break
        roots.append(n)
    return ver,roots
if __name__=='__main__':
    ver,roots=parse(sys.argv[1]); print('version',ver)
    for r in roots: print(r.name,len(r.children))
    obj=[r for r in roots if r.name=='Objects'][0]
    from collections import Counter
    print(Counter(c.name for c in obj.children))
    for c in obj.children:
        if c.name in('Geometry','Model','Material','Texture','AnimationStack','AnimationLayer','AnimationCurveNode','Deformer','Video'):
            print(c.name,c.props[:3] if c.name!='Video' else c.props[:3])
