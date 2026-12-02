import numpy as np, struct, base64, sys
from obj import load
from sheet import comps
V,VT,objs=load('../wiggleplay-assets/source/fishing/trees/lowpoly_tree_collection_01/LowPoly_Tree_Collection_01_obj.obj')
SX,SY,SZ=0.4/1.0344,0.8/1.0344,0.45/1.0344
def shade(n): return 0.50+0.18*n[1]+0.48*max(0.0,n@np.array([SX,SY,SZ]))
# species: (target height, trunk colour, foliage dark, foliage light)
SP={'shr':(1.5,(0.30,0.22,0.14),(0.12,0.27,0.10),(0.27,0.46,0.15)),
    'con':(12.0,(0.30,0.20,0.12),(0.09,0.26,0.14),(0.17,0.38,0.19)),
    'asp':(10.0,(0.84,0.82,0.74),(0.36,0.55,0.16),(0.55,0.72,0.24)),
    'cot':(12.0,(0.36,0.30,0.22),(0.20,0.42,0.15),(0.36,0.58,0.22))}
def build(idx,sp,H0=None,crown=False):
    o=objs[idx]; H00,tc,fd,fl=SP[sp]
    if H0 is None: H0=H00
    allv=V[sorted({a-1 for f in o['f'] for a,b in f})]
    top=allv[:,1].max(); low=allv[allv[:,1]<0.3]
    c=low[:,[0,2]].mean(0) if len(low) else allv[:,[0,2]].mean(0)
    s=H0/top
    cs=comps(o); tr=set()
    maxr=np.hypot(allv[:,0]-c[0],allv[:,2]-c[1]).max()
    for g in cs:
        P=V[[a-1 for f in g for a,b in f]]
        ext=max(np.ptp(P[:,0]),np.ptp(P[:,2]))
        if (P[:,1].min()<0.2*top and ext<0.9*max(1,top/6)) or (ext<0.6 and P[:,1].mean()<0.45*top):
            for f in g: tr.add(id(f))
    out=[]
    for f in o['f']:
        for i in range(1,len(f)-1):
            idxs=[f[0][0]-1,f[i][0]-1,f[i+1][0]-1]
            p=V[idxs].copy()
            cen=p.mean(0); rad=np.hypot(cen[0]-c[0],cen[2]-c[1])
            trunk=id(f) in tr or (cen[1]<0.2*top and rad<0.3*maxr)
            p[:,0]-=c[0]; p[:,2]-=c[1]
            nrm=np.cross(p[1]-p[0],p[2]-p[0]); l=np.linalg.norm(nrm)
            if l<1e-9: continue
            nrm/=l
            p=p*s
            p[p[:,1]<0.15*s,1]=-0.7   # bury the trunk foot
            if trunk and crown: continue
            if trunk: col=np.array(tc)
            else:
                t=np.clip(cen[1]/top,0,1); col=np.array(fd)*(1-t)+np.array(fl)*t
            col=col*shade(nrm)
            # keep winding but upward-facing correction not needed: double-sided
            out.append((p,np.clip(col,0,1),trunk))
    if crown and out:
        lo=min(p[:,1].min() for p,_,_ in out)
        out=[(p-np.array([0,lo+0.15,0]),c,t) for p,c,t in out]
    return out
# (pack object, height in metres); the variant is picked from a tree's tint, so every level lists the same heights in the same order
HS={'con':[14,20,24,16,12,9,6,18],'asp':[9,12,14,10,7,6,11,13],'cot':[16,18,14,12,20,11,9,15],'shr':[1.4,1.8,1.2,1.6,2.0,1.5,1.3,1.7]}
CHOICES={'con':{'L0':[85,87,88,91,150,151,154,86],'L1':[155,157,159,156,157,155,159,156],'L2':[155,157,159,156,157,155,159,156]},
 'asp':{'L0':[143,145,149,147,148,144,146,147],'L1':[100,101,100,101,100,101,100,101],'L2':[100,101,100,101,100,101,100,101]},
 'cot':{'L0':[120,121,122,123,124,68,64,66],'L1':[97,96,98,99,96,97,98,99],'L2':[97,96,98,99,96,97,98,99]},
 'shr':{'L0':[99,98,79,80,81,97,96,98],'L1':[99,98,79,80,81,97,96,98],'L2':[99,98,79,80,81,97,96,98]}}
HEADER='''package com.wiggleplay.app.games.fishing.dress;

/**
 * Tree models converted from "Low-Poly Tree Collection 01" (CGTrader, royalty free; see LICENSES/fishing-assets.txt) by tools/trees_from_obj.py.
 * Generated file: each model is a base64 blob of u16 triangle count, then per triangle 3 vertices of 3 int16 (1/512 m, base at y = 0, trunk at
 * the origin, the foot buried 0.7 m) and 3 colour bytes (the baked light is included). Do not edit by hand.
 */
final class TreeData {
    private TreeData() { }

    /** Keys: species (con, asp, cot, shr) _ level (L0, L1, L2) _ variant 0..7. */
    static final java.util.Map<String, String> DATA = new java.util.LinkedHashMap<>();

    static {
'''
def pack(tris):
    b=bytearray(struct.pack('<H',len(tris)))
    for p,col,tk in tris:
        for v in p: b+=struct.pack('<hhh',*[int(round(x*512)) for x in v])
        b+=bytes(int(round(x*255)) for x in col)
    return base64.b64encode(bytes(b)).decode()
if __name__=='__main__':
    import json
    res={}; 
    for sp,lv in CHOICES.items():
        for L,ids in lv.items():
            for k,i in enumerate(ids):
                t=build(i,sp,HS[sp][k],sp=='shr'); res[f'{sp}_{L}_{k}']=(i,len(t),pack(t))
    for k,v in res.items(): print(k,v[0],v[1],len(v[2]))
    json.dump(res,open('trees.json','w'))
    out=open('app/src/main/java/com/wiggleplay/app/games/fishing/dress/TreeData.java','w')
    out.write(HEADER)
    for k,v in res.items(): out.write('        DATA.put("%s", "%s"); // pack model %d, %d triangles\n'%(k,v[2],v[0],v[1]))
    out.write('    }\n}\n')
