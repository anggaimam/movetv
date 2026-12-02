import cv2, numpy as np, sys
def seg(path,rect):
    im=cv2.imread(path); mask=np.zeros(im.shape[:2],np.uint8); bg=np.zeros((1,65)); fg=np.zeros((1,65))
    cv2.grabCut(im,mask,rect,bg,fg,6,cv2.GC_INIT_WITH_RECT)
    m=np.where((mask==1)|(mask==3),255,0).astype(np.uint8)
    return im,m
if __name__=='__main__':
    U='/mnt/user-data/uploads/'
    jobs={'perch':(U+'78b82846-image.png',(60,180,1100,560)),'walleye':(U+'40623afb-image.png',(50,230,1100,440)),'crappie':(U+'6721b4d3-image.png',(70,200,1070,610))}
    for k,(p,r) in jobs.items():
        im,m=seg(p,r); print(k,im.shape,m.mean()/255)
        out=np.dstack([im,m]); cv2.imwrite(f'ref_{k}.png',out)
        vis=im.copy(); vis[m==0]=(vis[m==0]*0.2+np.array([255,0,255])*0.8).astype(np.uint8); cv2.imwrite(f'refvis_{k}.png',cv2.resize(vis,None,fx=0.5,fy=0.5))
