import numpy as np, sys
def load(path):
    V=[];VT=[];objs=[];cur=None
    for ln in open(path):
        if ln.startswith('v '): V.append(list(map(float,ln.split()[1:4])))
        elif ln.startswith('vt '): VT.append(list(map(float,ln.split()[1:3])))
        elif ln.startswith('o '): cur={'name':ln.split()[1],'f':[]}; objs.append(cur)
        elif ln.startswith('f '):
            idx=[tuple(int(x) if x else 0 for x in t.split('/')[:2]) for t in ln.split()[1:]]
            cur['f'].append(idx)
    return np.array(V),np.array(VT),objs
if __name__=='__main__':
    V,VT,objs=load(sys.argv[1]); print(len(V),len(VT),len(objs))
    for o in objs[:12]+objs[-5:]:
        vi=sorted({a-1 for f in o['f'] for a,b in f}); P=V[vi]
        tris=sum(len(f)-2 for f in o['f'])
        uv=np.array([VT[b-1] for f in o['f'] for a,b in f])
        print(o['name'],tris,P.min(0).round(2),P.max(0).round(2),'uvs',len(set(map(tuple,uv.round(3)))),uv.min(0).round(3),uv.max(0).round(3))
