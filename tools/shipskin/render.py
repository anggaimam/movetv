import numpy as np, cv2
from common import *
def cam(yaw,pitch,dist,target,W,H,fov=38):
    cy,sy=np.cos(yaw),np.sin(yaw); cp,sp=np.cos(pitch),np.sin(pitch)
    eye=target+dist*np.array([sy*cp,sp,cy*cp])
    f=(target-eye); f/=np.linalg.norm(f); r=np.cross(f,[0,1,0]); r/=np.linalg.norm(r); u=np.cross(r,f)
    return eye,r,u,f,(0.5*H)/np.tan(np.radians(fov)/2)
def render(parts_data,yaw,pitch,W=900,H=620,dist=17,target=(0,2.0,0),tex=None,flat=False):
    """parts_data: list of (V,I) with V=[pos,n,uv]. tex: HxWx3 float image or None (flat uses swatch colour)"""
    eye,r,u,f,fp=cam(yaw,pitch,dist,np.array(target,float),W,H)
    img=np.zeros((H,W,3),np.float32); img[:]=np.array([0.70,0.83,0.93])*np.linspace(1.0,0.82,H)[:,None,None]
    zb=np.full((H,W),1e9,np.float32)
    sun=np.array([0.4,0.8,0.45]); sun/=np.linalg.norm(sun)
    for V,I in parts_data:
        P=V[:,:3]-eye; x=P@r; y=P@u; z=P@f
        sx=W/2+fp*x/z; sy_=H/2-fp*y/z
        n=V[:,3:6]
        light=(np.array([0.42,0.42,0.40])[None]*(1-(0.5+0.5*n[:,1:2]))+np.array([0.62,0.68,0.76])[None]*(0.5+0.5*n[:,1:2]))+np.array([0.62,0.58,0.50])[None]*np.maximum(n@sun,0)[:,None]
        if tex is None:
            sw=swatch_of(V); col=np.array([base_colour(int(s)) for s in sw])
        for t in I.reshape(-1,3):
            a,b,c=t
            xs=sx[[a,b,c]]; ys=sy_[[a,b,c]]; zs=z[[a,b,c]]
            if (zs<0.1).any(): continue
            x0=max(int(np.floor(xs.min())),0); x1=min(int(np.ceil(xs.max())),W-1); y0=max(int(np.floor(ys.min())),0); y1=min(int(np.ceil(ys.max())),H-1)
            if x1<x0 or y1<y0: continue
            d=(ys[1]-ys[2])*(xs[0]-xs[2])+(xs[2]-xs[1])*(ys[0]-ys[2])
            if abs(d)<1e-9: continue
            gx,gy=np.meshgrid(np.arange(x0,x1+1)+0.5,np.arange(y0,y1+1)+0.5)
            l0=((ys[1]-ys[2])*(gx-xs[2])+(xs[2]-xs[1])*(gy-ys[2]))/d
            l1=((ys[2]-ys[0])*(gx-xs[2])+(xs[0]-xs[2])*(gy-ys[2]))/d
            l2=1-l0-l1
            m=(l0>=0)&(l1>=0)&(l2>=0)
            if not m.any(): continue
            zz=l0/zs[0]+l1/zs[1]+l2/zs[2]; zz=1/zz
            sub=zb[y0:y1+1,x0:x1+1]; m&=zz<sub
            if not m.any(): continue
            sub[m]=zz[m]
            L=(l0[...,None]*light[a]+l1[...,None]*light[b]+l2[...,None]*light[c])
            if tex is None: C=col[a]
            else:
                uv=(l0[...,None]*V[a,6:8]+l1[...,None]*V[b,6:8]+l2[...,None]*V[c,6:8])
                th,tw=tex.shape[:2]
                px=np.clip((uv[...,0]*tw).astype(int),0,tw-1); py=np.clip((uv[...,1]*th).astype(int),0,th-1)
                C=tex[py,px]
            img[y0:y1+1,x0:x1+1][m]=(C*L)[m] if tex is not None else (C*L)[m]
    return np.clip(img,0,1)
def save(path,img): cv2.imwrite(path,(img[...,::-1]*255).astype(np.uint8))
