import struct, json, numpy as np, sys
sys.path.insert(0,__import__('os').path.dirname(__file__))
from shipread import read
ROOT='/home/claude/movetv/app/src/main/assets/fishing/meshes/'
idx=json.load(open(ROOT+'index.json'))
RAMPS={r['swatch']:r for r in idx['ramps']}
def hexc(h): h=h.lstrip('#'); return np.array([int(h[i:i+2],16) for i in (0,2,4)],float)/255
def base_colour(sw):
    r=RAMPS[sw]; return 0.25*hexc(r['dark'])+0.75*hexc(r['light'])
def swatch_of(V):
    u=V[:,6];v=V[:,7]
    return np.round((u*512-0.5-11.25)/16).astype(int)+32*(np.round((v*512-8)/16).astype(int)-1)
def write_mesh(path,ds,parts):
    out=bytearray(b'MTVM'); out+=struct.pack('<HHB',1,len(parts),1 if ds else 0)
    for p in parts:
        nb=p['name'].encode(); out+=struct.pack('<H',len(nb))+nb+struct.pack('<h',p['parent'])
        out+=struct.pack('<3f',*p['t'])+struct.pack('<4f',*p['r'])+struct.pack('<3f',*p['s'])
        V=np.ascontiguousarray(p['V'],'<f4'); I=np.ascontiguousarray(p['I'],'<u2')
        out+=struct.pack('<II',len(V),len(I))+V.tobytes()+I.tobytes()
    open(path,'wb').write(out)
