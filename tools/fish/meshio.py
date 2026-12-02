import struct,numpy as np
def read(fn):
    b=open(fn,'rb').read(); p=4; ver,pc,ds=struct.unpack_from('<HHB',b,p); p+=5; parts=[]
    for _ in range(pc):
        nl,=struct.unpack_from('<H',b,p); p+=2; name=b[p:p+nl].decode(); p+=nl; par,=struct.unpack_from('<h',b,p); p+=2
        t=struct.unpack_from('<3f',b,p); p+=12; r=struct.unpack_from('<4f',b,p); p+=16; s=struct.unpack_from('<3f',b,p); p+=12
        vc,ic=struct.unpack_from('<II',b,p); p+=8
        V=np.frombuffer(b,'<f4',vc*8,p).reshape(vc,8).copy(); p+=vc*32
        F=np.frombuffer(b,'<u2',ic,p).reshape(-1,3).astype(np.int64); p+=ic*2
        parts.append((name,par,t,r,s,V,F))
    return ds,parts
