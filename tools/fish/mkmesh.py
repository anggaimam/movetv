import numpy as np, struct, json, os, glob, sys
import trimesh, fast_simplification
from PIL import Image
from bake import merged, bake
OUT='/home/claude/work/out'; os.makedirs(OUT+'/meshes',exist_ok=True); os.makedirs(OUT+'/tex',exist_ok=True); os.makedirs(OUT+'/icons',exist_ok=True)
def write_mesh(path,V,N,UV,F,name='body'):
    b=bytearray(b'MTVM'+struct.pack('<HHB',1,1,1))
    nb=name.encode(); b+=struct.pack('<H',len(nb))+nb+struct.pack('<h',-1)+struct.pack('<3f',0,0,0)+struct.pack('<4f',0,0,0,1)+struct.pack('<3f',1,1,1)
    b+=struct.pack('<II',len(V),len(F)*3)
    arr=np.hstack([V,N,UV]).astype('<f4'); b+=arr.tobytes()
    b+=F.astype('<u2').reshape(-1).tobytes()
    open(path,'wb').write(bytes(b))
def build(glb,base,length,targets,tex_tint=None,mirror_fix=False,yscale=1.0,xscale=1.0):
    P,UV,F,img=merged(glb)
    m=trimesh.Trimesh(P,F,process=False); m.merge_vertices(digits_vertex=5); m.remove_unreferenced_vertices()
    P0=np.asarray(m.vertices); F0=np.asarray(m.faces)
    baked,meta=bake(glb)
    zl,zh,yl,yh,W,H,sc=meta['zl'],meta['zh'],meta['yl'],meta['yh'],meta['W'],meta['H'],meta['sc']
    rgb=Image.fromarray(baked[...,:3],'RGB'); alpha=baked[...,3]
    if tex_tint is not None: rgb=tex_tint(rgb)
    rgb.save(f'{OUT}/tex/{base}.jpg',quality=88)
    icon=Image.fromarray(np.dstack([np.asarray(rgb),alpha]),'RGBA')
    bb=np.argwhere(alpha>128); y0,x0=bb.min(0);y1,x1=bb.max(0); icon=icon.crop((x0,y0,x1+1,y1+1)); icon.save(f'{OUT}/icons/{base}_full.png'); icon=icon.resize((icon.width,int(icon.height*yscale)),Image.LANCZOS); icon.save(f'{OUT}/icons/{base}_yscaled.png')
    info={}
    for lvl,tr in targets.items():
        if tr>=len(F0): V,Fs=P0,F0
        else:
            V,Fs=fast_simplification.simplify(P0.astype(np.float32),F0.astype(np.int32),target_count=tr,agg=5)
        s=length/(zh-zl)
        V=np.asarray(V,np.float64)
        uv=np.c_[((V[:,2]-zl)*sc+0.5)/W,((yh-V[:,1])*sc+4.0)/H]
        cy=(yl+yh)/2; zc=0
        Vg=np.c_[V[:,0]*s*xscale,(V[:,1]-cy)*s*yscale,V[:,2]*s]
        t=trimesh.Trimesh(Vg,Fs,process=False); N=np.asarray(t.vertex_normals)
        name=f'{base}_{lvl}' if lvl else base
        write_mesh(f'{OUT}/meshes/{name}.mesh',Vg,N,uv,np.asarray(Fs))
        info[name]=dict(file=name+'.mesh',tris=int(len(Fs)),verts=int(len(Vg)),sizeM=[round(float(Vg[:,k].max()-Vg[:,k].min()),3) for k in range(3)],
            boundsMin=[round(float(Vg[:,k].min()),3) for k in range(3)],boundsMax=[round(float(Vg[:,k].max()),3) for k in range(3)],parts=['body'],level=lvl)
        print(name,len(Fs),info[name]['sizeM'])
    return info
if __name__=='__main__':
    G={k:[p for p in glob.glob('/mnt/user-data/uploads/*.glb') if k in p][0] for k in ('brown','rainbow','northern')}
    T={'near':3200,'mid':1000,'far':320}
    allinfo={}
    allinfo.update(build(G['brown'],'fish_brook_trout',0.45,T))
    allinfo.update(build(G['rainbow'],'fish_rainbow_trout',0.60,T))
    allinfo.update(build(G['northern'],'fish_pike',1.07,T))
    def lake(img):
        a=np.asarray(img).astype(np.float32); g=a.mean(2,keepdims=True)
        a=g+(a-g)*0.35; a=a*np.array([0.78,0.92,0.88]); return Image.fromarray(np.clip(a,0,255).astype(np.uint8))
    allinfo.update(build(G['brown'],'fish_lake_trout',0.879,T,tex_tint=lake))
    json.dump(allinfo,open(OUT+'/glb_index.json','w'),indent=1)
