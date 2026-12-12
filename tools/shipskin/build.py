import sys, os, time
sys.path.insert(0,'tools/shipskin')
from bake import *; from render import *
import cv2
OUT_MESH='/home/claude/movetv/app/src/main/assets/fishing/meshes/'
OUT_TEX='/home/claude/movetv/app/src/main/assets/fishing/skin/'
os.makedirs(OUT_TEX,exist_ok=True)
LAMP=hexc('#F7E3A6')
def one(src,res,strip,name):
    ds,parts=read(ROOT+src)
    hull=[p for p in parts if p['name']=='hull'][0]; light=[p for p in parts if p['name']=='light'][0]
    nV,nI,img=bake(hull['V'],hull['I'],res,None)
    img[res-strip:,res-strip:]=LAMP
    cu=(res-strip/2)/res
    lv=light['V'].copy(); lv[:,6]=cu; lv[:,7]=cu
    out=[dict(hull,V=nV,I=nI),dict(light,V=lv)]
    write_mesh(OUT_MESH+name+'.mesh',ds,out)
    cv2.imwrite(OUT_TEX+name+'.png',(np.clip(img,0,1)[...,::-1]*255+0.5).astype(np.uint8))
    return out,img
t=time.time()
hi,img_hi=one('ship.mesh',512,8,'ship_skin'); print('hi',time.time()-t)
lo,img_lo=one('ship_lod1.mesh',256,6,'ship_skin_lod1'); print('lo',time.time()-t)
np.save('/tmp/hi.npy',img_hi);np.save('/tmp/lo.npy',img_lo)
