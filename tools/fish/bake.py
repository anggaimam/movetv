import numpy as np, sys
from PIL import Image
from scipy import ndimage
from glbload import load
def merged(path):
    ms,img,j=load(path)
    P=[];UV=[];F=[];o=0
    for p,uv,f in ms: P.append(p);UV.append(uv);F.append(f+o);o+=len(p)
    return np.vstack(P),np.vstack(UV),np.vstack(F),img
def bake(path,W=1024,side=+1,grid=7):
    P,UV,F,img=merged(path)
    tex=np.asarray(img,dtype=np.float32)
    lo=P.min(0);hi=P.max(0)
    zl,zh=lo[2],hi[2]; yl,yh=lo[1],hi[1]
    H=int(np.ceil((yh-yl)/(zh-zl)*W))+8
    sc=(W-1)/(zh-zl)
    a,b,c=P[F[:,0]],P[F[:,1]],P[F[:,2]]
    n=np.cross(b-a,c-a)
    facing=(n[:,0]*side)>0
    ids=np.nonzero(facing)[0]
    buf=np.full((H,W),1e9,np.float32); col=np.zeros((H,W,3),np.float32)
    g=np.linspace(0.1,0.9,grid)
    wts=[(u,v) for u in g for v in g if u+v<=1.0]
    for (u,v) in wts:
        w0=1-u-v
        p=a[ids]*w0+b[ids]*u+c[ids]*v
        uv=UV[F[ids,0]]*w0+UV[F[ids,1]]*u+UV[F[ids,2]]*v
        px=np.clip(((p[:,2]-zl)*sc).round().astype(int),0,W-1); py=np.clip(((yh-p[:,1])*sc).round().astype(int)+4,0,H-1)
        depth=-p[:,0]*side
        tx=np.clip(uv[:,0]*(tex.shape[1]-1),0,tex.shape[1]-1); ty=np.clip(uv[:,1]*(tex.shape[0]-1),0,tex.shape[0]-1)
        x0=tx.astype(int);y0=ty.astype(int);x1=np.minimum(x0+1,tex.shape[1]-1);y1=np.minimum(y0+1,tex.shape[0]-1);fx=(tx-x0)[:,None];fy=(ty-y0)[:,None]
        cc=(tex[y0,x0]*(1-fx)+tex[y0,x1]*fx)*(1-fy)+(tex[y1,x0]*(1-fx)+tex[y1,x1]*fx)*fy
        flat=py*W+px
        order=np.argsort(depth)            # nearest to camera first
        flat_o=flat[order]; first=np.unique(flat_o,return_index=True)
        idx=first[0]; src=order[first[1]]
        d=depth[src]; cur=buf.reshape(-1)[idx]; upd=d<cur
        buf.reshape(-1)[idx[upd]]=d[upd]; col.reshape(-1,3)[idx[upd]]=cc[src[upd]]
    mask=buf<1e8
    # close pin holes
    m2=ndimage.binary_fill_holes(ndimage.binary_closing(mask,iterations=3))
    dist,(iy,ix)=ndimage.distance_transform_edt(~mask,return_indices=True)
    col2=col[iy,ix]
    out=np.zeros((H,W,4),np.uint8); out[...,:3]=np.clip(col2,0,255).astype(np.uint8); out[...,3]=(m2*255).astype(np.uint8)
    meta=dict(zl=float(zl),zh=float(zh),yl=float(yl),yh=float(yh),W=W,H=H,sc=float(sc))
    return out,meta
if __name__=='__main__':
    name=sys.argv[1]; path=[p for p in __import__('glob').glob('/mnt/user-data/uploads/*.glb') if name in p][0]
    for s in (1,-1):
        o,m=bake(path,side=s); Image.fromarray(o,'RGBA').save(f'bake_{name}_{s}.png'); print(name,s,m)
