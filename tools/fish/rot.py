import numpy as np, bake, mkmesh
_orig=bake.merged
ROT={}
def patched(path):
    P,UV,F,img=_orig(path)
    for k,R in ROT.items():
        if k in path: P=P@np.asarray(R,float).T
    return P,UV,F,img
bake.merged=patched; mkmesh.merged=patched
