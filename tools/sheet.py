from obj import *
import matplotlib; matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.collections import PolyCollection
V,VT,objs=load('../wiggleplay-assets/source/fishing/trees/lowpoly_tree_collection_01/LowPoly_Tree_Collection_01_obj.obj')
def comps(o):
    par={}
    def fd(x):
        while par.setdefault(x,x)!=x: par[x]=par[par[x]]; x=par[x]
        return x
    for f in o['f']:
        for a,b in f[1:]: par[fd(f[0][0])]=fd(a)
    g={}
    for f in o['f']: g.setdefault(fd(f[0][0]),[]).append(f)
    return list(g.values())
def tris(g):
    for f in g:
        for i in range(1,len(f)-1): yield (f[0][0]-1,f[i][0]-1,f[i+1][0]-1)
def classify(o):
    cs=comps(o); out=[]
    for g in cs:
        P=V[[a-1 for f in g for a,b in f]]
        ext=max(np.ptp(P[:,0]),np.ptp(P[:,2]))
        out.append((g,P[:,1].min(),P[:,1].max(),ext))
    return out
if __name__=='__main__':
    fig,axs=plt.subplots(10,20,figsize=(40,22))
    for k,o in enumerate(objs):
        ax=axs[k//20][k%20]; ax.axis('off'); ax.set_aspect('equal')
        cl=classify(o); polys=[];cols=[]
        allp=V[[a-1 for f in o['f'] for a,b in f]]; c=allp[:,[0,2]].mean(0)
        H=allp[:,1].max()
        for g,y0,y1,ext in cl:
            trunk=(y0<0.2*H and ext<0.9) or ext<0.6
            for t in tris(g):
                p=V[list(t)]; n=np.cross(p[1]-p[0],p[2]-p[0]); n/= (np.linalg.norm(n)+1e-9)
                sh=0.55+0.45*max(0,n[0]*.5+n[1]*.7+n[2]*.5)
                polys.append(np.c_[p[:,0]-c[0]+p[:,2]*0.0,p[:,1]]); 
                cols.append((0.4*sh,0.25*sh,0.1*sh) if trunk else (0.2*sh,0.6*sh,0.2*sh))
        ax.add_collection(PolyCollection(polys,facecolors=cols,edgecolors='none'))
        ax.set_xlim(-6,6); ax.set_ylim(0,11); ax.set_title('%d t%d'%(k,sum(len(f)-2 for f in o['f'])),fontsize=8)
    plt.tight_layout(); plt.savefig('sheet.png',dpi=40)
