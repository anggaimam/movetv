import numpy as np, cv2, glob, json
from PIL import Image
from scipy import ndimage
from mkmesh import build, OUT
from mk2 import inflate, U
G={k:[p for p in glob.glob('/mnt/user-data/uploads/*.glb') if k in p][0] for k in ('brown','rainbow')}
def bronze(img,dark,light,bars=None,scales=None,orange_fins=False):
    a=np.asarray(img).astype(np.float32); 
    a=cv2.medianBlur(a.astype(np.uint8),9).astype(np.float32)           # blur the spots away
    lum=(a@np.array([0.3,0.59,0.11],np.float32))/255.0
    lum=np.clip((lum-0.15)/0.7,0,1)[...,None]
    col=np.array(dark,np.float32)*(1-lum)+np.array(light,np.float32)*lum
    H,W=col.shape[:2]
    if bars:
        u=np.arange(W)[None,:]/W; v=np.arange(H)[:,None]/H
        for z in bars:
            b=np.clip(1-np.abs(u-z)/0.016,0,1)*np.clip((0.7-v)/0.2,0,1)*np.clip((v-0.2)/0.1,0,1); col=col*(1-0.5*b[...,None])
    if scales:
        y=np.arange(H)[:,None]; x=np.arange(W)[None,:]; e=np.maximum(np.abs(np.sin(np.pi*(x+y)/scales)),np.abs(np.sin(np.pi*(x-y)/scales))); col=col*(1-0.14*np.clip((e-0.8)/0.2,0,1)[...,None])
    return Image.fromarray(np.clip(col,0,255).astype(np.uint8))
info={}
info.update(inflate('fish_perch',U+'ref_perch.png',0.27,'perch',0.11,{None:26}))
info.update(build(G['rainbow'],'fish_smallmouth',0.30,{'':900},tex_tint=lambda im:bronze(im,(60,44,20),(222,196,128),bars=[0.34,0.42,0.50,0.58,0.66,0.74]),yscale=1.0))
info.update(build(G['brown'],'fish_carp',0.60,{'':900},tex_tint=lambda im:bronze(im,(78,58,24),(232,206,120),scales=20),yscale=1.0,xscale=1.4))
json.dump(info,open(OUT+'/mk3_index.json','w'),indent=1)
