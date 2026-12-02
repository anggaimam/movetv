import numpy as np, struct, base64, sys
from obj import load
from sheet import comps
V,VT,objs=load('../wiggleplay-assets/source/fishing/trees/lowpoly_tree_collection_01/LowPoly_Tree_Collection_01_obj.obj')
SX,SY,SZ=0.4/1.0344,0.8/1.0344,0.45/1.0344
def shade(n): return 0.50+0.18*n[1]+0.48*max(0.0,n@np.array([SX,SY,SZ]))
# species: (target height, trunk colour, foliage dark, foliage light)
SP={'con':(12.0,(0.30,0.20,0.12),(0.09,0.26,0.14),(0.17,0.38,0.19)),
    'asp':(10.0,(0.84,0.82,0.74),(0.36,0.55,0.16),(0.55,0.72,0.24)),
    'cot':(12.0,(0.36,0.30,0.22),(0.20,0.42,0.15),(0.36,0.58,0.22))}
def build(idx,sp):
    o=objs[idx]; H0,tc,fd,fl=SP[sp]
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
            if trunk: col=np.array(tc)
            else:
                t=np.clip(cen[1]/top,0,1); col=np.array(fd)*(1-t)+np.array(fl)*t
            col=col*shade(nrm)
            # keep winding but upward-facing correction not needed: double-sided
            out.append((p,np.clip(col,0,1),trunk))
    return out
CHOICES={'con':{'L0':[150,153,154],'L1':[155,157,159],'L2':[158]},
 'asp':{'L0':[146,147,148],'L1':[100,101],'L2':[100]},
 'cot':{'L0':[143,144,145],'L1':[101,100],'L2':[101]}}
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
                t=build(i,sp); res[f'{sp}_{L}_{k}']=(i,len(t),pack(t))
    for k,v in res.items(): print(k,v[0],v[1],len(v[2]))
    json.dump(res,open('trees.json','w'))
