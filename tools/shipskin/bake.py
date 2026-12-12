import numpy as np, cv2, sys, time
from common import *
from unwrap import unwrap

# ---------- noise ----------
def _h(ix,iy,iz,seed):
    n=(ix*374761393+iy*668265263+iz*2147483647+seed*1442695041)&0xFFFFFFFF
    n=((n^(n>>13))*1274126177)&0xFFFFFFFF
    n^=n>>16
    return (n&0xFFFFFF)/float(0x1000000)
def vnoise(p,seed=0):
    ix=np.floor(p[:,0]).astype(np.int64); iy=np.floor(p[:,1]).astype(np.int64); iz=np.floor(p[:,2]).astype(np.int64)
    f=p-np.floor(p); f=f*f*(3-2*f)
    out=0
    for dx in (0,1):
        for dy in (0,1):
            for dz in (0,1):
                w=(f[:,0] if dx else 1-f[:,0])*(f[:,1] if dy else 1-f[:,1])*(f[:,2] if dz else 1-f[:,2])
                out=out+w*_h(ix+dx,iy+dy,iz+dz,seed)
    return out
def fbm(p,seed=0,oct=3):
    a=0.5;s=0;tot=0
    for o in range(oct):
        s=s+a*vnoise(p*(2**o),seed+o*17); tot+=a; a*=0.5
    return s/tot
def smooth(e0,e1,x):
    t=np.clip((x-e0)/(e1-e0),0,1); return t*t*(3-2*t)

# ---------- paint ----------
THR=0.5
WOOD=np.array([0.62,0.47,0.31]); WOOD2=np.array([0.42,0.27,0.17])
def plank(coord,spacing,width):
    """returns (seam 0..1, index) for 1D coordinate"""
    c=coord/spacing; i=np.floor(c); fr=c-i
    d=np.minimum(fr,1-fr)*spacing
    return smooth(width,0.0,d), i
def paint(P,N,cls,wred,wwin):
    """P (n,3) object space metres; N normals; cls ignored; returns (n,3) colour"""
    n=len(P)
    ny=np.abs(N[:,1]); horiz=ny>0.7
    red=wred>THR; win=wwin>0.5
    col=np.zeros((n,3))
    cream=base_colour(16); redc=base_colour(21); winc=base_colour(42)
    # tangent coordinate along walls
    wall_s=np.where(np.abs(N[:,2])>=np.abs(N[:,0]),P[:,0],P[:,2])
    # plank coordinate: walls of hull/cabin -> horizontal strakes (y) for red, vertical boards (wall_s) for cream; horizontal -> along z (coordinate x)
    c_red=np.where(horiz,P[:,0]/0.17,P[:,1]/0.19)
    c_cream=np.where(horiz,P[:,0]/0.15,wall_s/0.14)
    seam_r,idx_r=plank(np.where(horiz,P[:,0],P[:,1]),np.where(horiz,0.17,0.19),0.024)
    seam_c,idx_c=plank(np.where(horiz,P[:,0],wall_s),np.where(horiz,0.15,0.14),0.020)
    side=np.sign(N[:,0]+0.001)+2*np.sign(N[:,2]+0.001)
    jit_r=(_h(idx_r.astype(np.int64),side.astype(np.int64)+7,np.zeros(n,np.int64),3)-0.5)*0.16
    jit_c=(_h(idx_c.astype(np.int64),side.astype(np.int64)+9,np.ones(n,np.int64),5)-0.5)*0.12
    # grain: stretched noise along the plank direction
    gp=np.where(horiz[:,None],P*np.array([22.0,22.0,2.2]),P*np.array([2.5,22.0,2.5]))
    gp_w=np.where(horiz[:,None],gp,np.stack([P[:,0]*0+wall_s*2.5,P[:,1]*22.0,P[:,2]*0+wall_s*0.0],1))
    grain=fbm(gp_w,11,3)-0.5
    wear_n=fbm(P*3.2+1.7,23,3)
    chips=smooth(0.72,0.78,fbm(P*8.0+3.1,23,2))
    blot=fbm(P*1.1,31,2)-0.5
    # red paint
    cr=redc[None]*(1+jit_r[:,None]+grain[:,None]*0.20+blot[:,None]*0.16)
    cr=cr*(1-0.7*seam_r[:,None]*np.array([0.6,0.9,0.9])[None])      # dark caulk seams
    chip_r=chips
    cr=cr*(1-chip_r[:,None]*0.6)+WOOD2[None]*chip_r[:,None]*0.6
    # waterline: green-brown growth then dark antifouling bottom
    y=P[:,1]
    alg=smooth(0.12,-0.12,y+blot*0.14)
    cr=cr*(1-alg[:,None]*0.55)+np.array([0.30,0.33,0.16])[None]*alg[:,None]*0.55
    anti=smooth(-0.30,-0.50,y+blot*0.1)
    cr=cr*(1-anti[:,None]*0.6)+np.array([0.20,0.10,0.09])[None]*anti[:,None]*0.6
    # cream paint
    cc=cream[None]*(1+jit_c[:,None]+grain[:,None]*0.14+blot[:,None]*0.12)
    cc=cc*(1-0.34*seam_c[:,None]*np.array([0.55,0.6,0.7])[None])
    chip_c=smooth(0.74,0.79,fbm(P*8.0+9.3,41,2))*0.8
    cc=cc*(1-chip_c[:,None]*0.5)+WOOD[None]*chip_c[:,None]*0.5
    grime=smooth(1.6,0.2,y)*0.16+smooth(0.9,0.25,y)*0.06
    cc=cc*(1-grime[:,None])+np.array([0.38,0.33,0.24])[None]*grime[:,None]
    # window glass
    gl=np.stack([winc[0]*np.ones(n),winc[1]*np.ones(n),winc[2]*np.ones(n)],1)
    gl=gl*(0.82+0.28*smooth(1.8,2.8,y)[:,None])
    glare=smooth(0.0,0.07,np.abs(((P[:,1]*0.9+P[:,2]*0.6)*1.3)%1.0-0.5)-0.38)*0
    st=(((P[:,1]*0.8+P[:,2]*0.55)*1.15)%1.0)
    glare=smooth(0.12,0.0,np.abs(st-0.5)-0.14)*0.28
    gl=gl+glare[:,None]*(1-gl)
    col=np.where(red[:,None],cr,cc)
    col=np.where(win[:,None],gl,col)
    # a little edge darkening toward the sheer line where cream meets red (paint line)
    edge=1-np.minimum(1,np.abs(wred-THR)*5)
    col=col*(1-0.25*edge[:,None]*(~win)[:,None])
    return np.clip(col,0,1)

# ---------- bake ----------
def voxel_fields(V,I,vox=0.05,sig_red=7.0,sig_win=0.8):
    from scipy.ndimage import gaussian_filter
    sw=swatch_of(V); tri=I.reshape(-1,3)
    A=V[tri[:,0],:3];B=V[tri[:,1],:3];C=V[tri[:,2],:3]
    area=0.5*np.linalg.norm(np.cross(B-A,C-A),axis=1)
    cnt=np.maximum(1,np.ceil(area/(vox*vox)*3).astype(int))
    ti=np.repeat(np.arange(len(tri)),cnt)
    rng=np.random.default_rng(5)
    r1=rng.random(len(ti));r2=rng.random(len(ti)); f=r1+r2>1; r1[f]=1-r1[f]; r2[f]=1-r2[f]
    Pp=A[ti]+(B-A)[ti]*r1[:,None]+(C-A)[ti]*r2[:,None]
    Nn=V[tri[ti,0],3:6]
    cls=sw[tri[ti,0]]
    lo=np.array([-2.4,-0.8,-4.5]);hi=np.array([2.4,5.9,4.5]); dims=np.ceil((hi-lo)/vox).astype(int)
    ax=np.argmax(np.abs(Nn),1); sg=(np.take_along_axis(Nn,ax[:,None],1)[:,0]>0).astype(int); gid=ax*2+sg
    vi=np.clip(((Pp-lo)/vox).astype(int),0,dims-1)
    out={}
    for name,(cl,sig) in {'red':((21,),sig_red),'win':((42,),sig_win)}.items():
        T=np.zeros((6,)+tuple(dims),np.float32); R=np.zeros_like(T)
        np.add.at(T,(gid,vi[:,0],vi[:,1],vi[:,2]),1.0)
        np.add.at(R,(gid,vi[:,0],vi[:,1],vi[:,2]),np.isin(cls,cl).astype(np.float32))
        for g in range(6):
            T[g]=gaussian_filter(T[g],sig); R[g]=gaussian_filter(R[g],sig)
        out[name]=(R/(T+1e-4))
    def sample(name,P,N):
        a=np.argmax(np.abs(N),1); g=a*2+(np.take_along_axis(N,a[:,None],1)[:,0]>0).astype(int)
        from scipy.ndimage import map_coordinates
        v=np.clip((P-lo)/vox-0.5,0,dims-1.001)
        res=np.zeros(len(P))
        for gg in range(6):
            m=g==gg
            if m.any(): res[m]=map_coordinates(out[name][gg],v[m].T,order=1,mode='nearest')
        return res
    return sample

def weld_fields(V,I):
    sw=swatch_of(V); tri=I.reshape(-1,3)
    key=np.round(V[:,:3]/0.002).astype(np.int64)
    ids={}; wid=np.zeros(len(V),np.int64)
    for i,k in enumerate(map(tuple,key)): wid[i]=ids.setdefault(k,len(ids))
    nw=len(ids)
    fields={}
    for name,cls in (('red',(21,)),('win',(42,))):
        val=np.isin(sw,cls).astype(float)
        s=np.zeros(nw);c=np.zeros(nw)
        np.add.at(s,wid,val); np.add.at(c,wid,1)
        fields[name]=(s/c)[wid]
    return fields
def bake(V,I,res,tpu,shrink=0.985):
    """returns (newV,newI,image)"""
    atlas,vm,ind,uv=unwrap(V,I,res)
    shrink=1.0
    swo=swatch_of(V); trio=I.reshape(-1,3)
    tris_new=ind.reshape(-1,3)
    assert len(tris_new)==len(trio)   # xatlas keeps the triangle order
    tri_cls=swo[trio[:,0]]
    nV=np.zeros((len(vm),8),np.float32)
    nV[:,:6]=V[vm,:6]; nV[:,6:8]=uv
    img=np.zeros((res,res,3),np.float32); cov=np.zeros((res,res),np.uint8)
    tris=ind.reshape(-1,3)
    for ti,t in enumerate(tris):
        a,b,c=t
        q=uv[[a,b,c]]*res
        x0=max(int(np.floor(q[:,0].min()))-1,0); x1=min(int(np.ceil(q[:,0].max()))+1,res-1)
        y0=max(int(np.floor(q[:,1].min()))-1,0); y1=min(int(np.ceil(q[:,1].max()))+1,res-1)
        gx,gy=np.meshgrid(np.arange(x0,x1+1)+0.5,np.arange(y0,y1+1)+0.5)
        d=(q[1,1]-q[2,1])*(q[0,0]-q[2,0])+(q[2,0]-q[1,0])*(q[0,1]-q[2,1])
        if abs(d)<1e-12: continue
        l0=((q[1,1]-q[2,1])*(gx-q[2,0])+(q[2,0]-q[1,0])*(gy-q[2,1]))/d
        l1=((q[2,1]-q[0,1])*(gx-q[2,0])+(q[0,0]-q[2,0])*(gy-q[2,1]))/d
        l2=1-l0-l1
        e=-0.02   # texel centres just outside still count (conservative)
        m=(l0>=e)&(l1>=e)&(l2>=e)
        if not m.any(): continue
        L=np.stack([l0[m],l1[m],l2[m]],1)
        P=L@nV[[a,b,c],:3]; Nn=L@nV[[a,b,c],3:6]; Nn/=np.maximum(np.linalg.norm(Nn,axis=1,keepdims=True),1e-6)
        c0=tri_cls[ti]; wr=np.full(len(P),1.0 if c0==21 else 0.0); ww=np.full(len(P),1.0 if c0==42 else 0.0)
        col=paint(P,Nn,None,wr,ww)
        ys,xs=np.nonzero(m)
        img[y0+ys,x0+xs]=col; cov[y0+ys,x0+xs]=1
    # padding: grow the covered texels into the empty ones, several times
    k=np.ones((3,3),np.float32)
    for _ in range(6):
        c=cov.astype(np.float32)
        s=cv2.filter2D(img*c[...,None],-1,k); n=cv2.filter2D(c,-1,k)
        fill=(cov==0)&(n>0)
        img[fill]=s[fill]/n[fill][:,None]; cov[fill]=1
    img[cov==0]=base_colour(16)
    return nV,ind.astype(np.uint16).reshape(-1),img
