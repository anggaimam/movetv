import struct, json, numpy as np
def read(path):
    b=open(path,'rb').read(); assert b[:4]==b'MTVM'
    ver,pc,ds=struct.unpack_from('<HHB',b,4); o=9; parts=[]
    for _ in range(pc):
        nl,=struct.unpack_from('<H',b,o); o+=2; name=b[o:o+nl].decode(); o+=nl
        parent,=struct.unpack_from('<h',b,o); o+=2
        t=struct.unpack_from('<3f',b,o); o+=12; r=struct.unpack_from('<4f',b,o); o+=16; s=struct.unpack_from('<3f',b,o); o+=12
        vc,ic=struct.unpack_from('<II',b,o); o+=8
        V=np.frombuffer(b,'<f4',vc*8,o).reshape(vc,8).copy(); o+=vc*32
        I=np.frombuffer(b,'<u2',ic,o).copy(); o+=ic*2
        parts.append(dict(name=name,parent=parent,t=t,r=r,s=s,V=V,I=I))
    return ds,parts
if __name__=='__main__':
    ds,parts=read('app/src/main/assets/fishing/meshes/ship.mesh')
    idx=json.load(open('app/src/main/assets/fishing/meshes/index.json'))
    ramps={r['swatch']:r for r in idx['ramps']}
    for p in parts:
        V=p['V']; u=V[:,6]; v=V[:,7]
        sw=np.round((u*512-0.5-11.25)/16).astype(int)+32*(np.round((v*512-8)/16).astype(int)-1)
        print(p['name'],len(V),len(p['I'])//3,p['t'],p['r'],p['s'])
        for k in np.unique(sw):
            c=(sw==k).sum(); print('  swatch',k,c,ramps.get(int(k),{}).get('name'),ramps.get(int(k),{}).get('dark'),ramps.get(int(k),{}).get('light'))
