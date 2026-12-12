import numpy as np, xatlas
from common import *
def _atlas(V,I,tpu,padding,cost=12):
    atlas=xatlas.Atlas()
    atlas.add_mesh(np.ascontiguousarray(V[:,:3],np.float32),np.ascontiguousarray(I.reshape(-1,3),np.uint32))
    co=xatlas.ChartOptions(); co.max_cost=cost
    po=xatlas.PackOptions(); po.resolution=0; po.padding=padding; po.bilinear=True; po.texels_per_unit=tpu; po.rotate_charts=True
    atlas.generate(co,po)
    return atlas
def unwrap(V,I,res,padding=2,usable=None):
    """largest texel density whose atlas fits in `usable` (default res-8) pixels; returns atlas,vmap,indices,uv normalised to res x res"""
    usable=usable or res-8
    lo,hi=1.0,120.0; best=None
    for _ in range(10):
        mid=(lo+hi)/2; a=_atlas(V,I,mid,padding)
        if a.width<=usable and a.height<=usable: best=(mid,a); lo=mid
        else: hi=mid
    tpu,a=best
    vm,ind,uv=a[0]
    uv=uv*np.array([a.width/res,a.height/res],np.float32)
    print('unwrap: tpu',round(tpu,1),'atlas',a.width,a.height,'charts',a.chart_count,'util',round(a.utilization,2))
    return a,vm,ind,uv
