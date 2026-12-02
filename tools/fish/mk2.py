import numpy as np, cv2, json, os
from PIL import Image, ImageDraw, ImageFilter
from scipy import ndimage
from scipy.spatial import Delaunay
from mkmesh import write_mesh, OUT, build
import trimesh
U='/home/claude/work/'
def cutout(refpath,clean=None):
    im=cv2.imread(refpath,cv2.IMREAD_UNCHANGED); rgb=im[...,:3]; m=im[...,3]>0
    if clean=='perch':
        hsv=cv2.cvtColor(rgb,cv2.COLOR_BGR2HSV); m&=~((hsv[...,1]<40)&(hsv[...,2]>80))
    m=ndimage.binary_opening(m,iterations=2); lab,n=ndimage.label(m)
    if n>1: sizes=ndimage.sum(m,lab,range(1,n+1)); m=lab==(1+int(np.argmax(sizes)))
    m=ndimage.binary_fill_holes(m)
    ys,xs=np.nonzero(m); b=(xs.min(),ys.min(),xs.max()+1,ys.max()+1)
    return rgb[b[1]:b[3],b[0]:b[2]].copy(), m[b[1]:b[3],b[0]:b[2]]
def inflate(base,ref,length,clean,tmax_frac,spacings,W=1024):
    rgb,m=cutout(ref,clean); h0,w0=m.shape; sc=W/w0
    # texture: nearest-filled colours
    d,(iy,ix)=ndimage.distance_transform_edt(~m,return_indices=True); rgbf=rgb[iy,ix]
    tex=cv2.resize(rgbf,(W,int(h0*sc)),interpolation=cv2.INTER_AREA); mm=cv2.resize(m.astype(np.uint8),(W,tex.shape[0]),interpolation=cv2.INTER_NEAREST)>0
    H=tex.shape[0]; Image.fromarray(cv2.cvtColor(tex,cv2.COLOR_BGR2RGB)).save(f'{OUT}/tex/{base}.jpg',quality=90)
    ic=Image.fromarray(cv2.cvtColor(tex,cv2.COLOR_BGR2RGB)).convert('RGBA'); a=Image.fromarray((mm*255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(0.8)); ic.putalpha(a); ic=ic.crop(a.getbbox())
    w,h=ic.size; s=min(240/w,116/h); ic=ic.resize((int(w*s),int(h*s)),Image.LANCZOS); can=Image.new('RGBA',(256,128),(0,0,0,0)); can.paste(ic,((256-ic.size[0])//2,(128-ic.size[1])//2),ic); can.save(f'{OUT}/icons/{base}.png')
    dist=ndimage.distance_transform_edt(mm); body=np.percentile(dist[mm],97)
    scale_m=length/W   # metres per pixel
    info={}
    cs,_=cv2.findContours(mm.astype(np.uint8),cv2.RETR_EXTERNAL,cv2.CHAIN_APPROX_NONE); c=max(cs,key=len)[:,0,:]
    for lvl,sp in spacings.items():
        # contour points every sp px
        cp=[c[0]]; 
        for p in c[1:]:
            if np.hypot(*(p-cp[-1]))>=sp*0.8: cp.append(p)
        cp=np.array(cp,float)
        gx,gy=np.meshgrid(np.arange(sp/2,W,sp),np.arange(sp/2,H,sp)); g=np.c_[gx.ravel(),gy.ravel()]
        inside=mm[np.clip(g[:,1].astype(int),0,H-1),np.clip(g[:,0].astype(int),0,W-1)]&(dist[np.clip(g[:,1].astype(int),0,H-1),np.clip(g[:,0].astype(int),0,W-1)]>sp*0.55)
        pts=np.vstack([cp,g[inside]]); tri=Delaunay(pts)
        cen=pts[tri.simplices].mean(1); ok=mm[np.clip(cen[:,1].astype(int),0,H-1),np.clip(cen[:,0].astype(int),0,W-1)]
        # drop triangles with all three vertices on the contour that are outside (long edges across concavities)
        S=tri.simplices[ok]
        dd=ndimage.map_coordinates(dist,[np.clip(pts[:,1],0,H-1),np.clip(pts[:,0],0,W-1)],order=1)
        half=tmax_frac*length*np.sqrt(np.clip(dd/body,0,1))*1.0+0.0015*length*(dd>0.5)
        half[:len(cp)]=0
        n=len(pts); z=(pts[:,0]/W-0.5)*length; y=-(pts[:,1]-H/2)*scale_m
        Vp=np.c_[half,y,z]; Vn=np.c_[-half,y,z]
        V=np.vstack([Vp,Vn]); F=np.vstack([S,S[:,::-1]+n])
        uv=np.c_[pts[:,0]/W,pts[:,1]/H]; UV=np.vstack([uv,uv])
        t=trimesh.Trimesh(V,F,process=False); N=np.asarray(t.vertex_normals)
        nm=f'{base}_{lvl}' if lvl else base
        write_mesh(f'{OUT}/meshes/{nm}.mesh',V,N,UV,F)
        info[nm]=dict(file=nm+'.mesh',tris=int(len(F)),verts=int(len(V)),sizeM=[round(float(V[:,k].max()-V[:,k].min()),3) for k in range(3)],boundsMin=[round(float(V[:,k].min()),3) for k in range(3)],boundsMax=[round(float(V[:,k].max()),3) for k in range(3)],parts=['body'],level=lvl or 'single')
        print(nm,len(F),info[nm]['sizeM'])
    return info
if __name__=='__main__':
    info={}
    info.update(inflate('fish_perch',U+'ref_perch.png',0.27,'perch',0.11,{None:16}))
    info.update(inflate('fish_walleye',U+'ref_walleye.png',0.65,None,0.085,{'near':14,'mid':30,'far':56}))
    json.dump(info,open(OUT+'/inflated_index.json','w'),indent=1)
