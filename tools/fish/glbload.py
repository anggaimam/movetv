import struct,json,numpy as np,io
from PIL import Image
def load(path):
    b=open(path,'rb').read(); jl,_=struct.unpack_from('<I4s',b,12); j=json.loads(b[20:20+jl]); bs=20+jl+8; bin_=b[bs:]
    def acc(i):
        a=j['accessors'][i]; bv=j['bufferViews'][a['bufferView']]; o=bv.get('byteOffset',0)+a.get('byteOffset',0)
        ct={5126:'<f4',5125:'<u4',5123:'<u2'}[a['componentType']]; n={'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4}[a['type']]
        return np.frombuffer(bin_,ct,a['count']*n,o).reshape(a['count'],n)
    meshes=[]
    for m in j['meshes']:
        p=m['primitives'][0]; at=p['attributes']
        meshes.append((acc(at['POSITION']).astype(np.float64),acc(at['TEXCOORD_0']).astype(np.float64),acc(p['indices'])[:,0].reshape(-1,3).astype(np.int64)))
    bv=j['bufferViews'][j['images'][0]['bufferView']]; o=bv.get('byteOffset',0)
    img=Image.open(io.BytesIO(bin_[o:o+bv['byteLength']])).convert('RGB')
    nodes=j.get('nodes',[])
    return meshes,img,j
if __name__=='__main__':
    import sys,glob
    for f in sorted(glob.glob('/mnt/user-data/uploads/*.glb')):
        ms,img,j=load(f); print(f.split('/')[-1],img.size,[ (len(m[2]),m[0].min(0).round(2).tolist(),m[0].max(0).round(2).tolist()) for m in ms])
        print([ (n.get('name'),n.get('matrix'),n.get('rotation'),n.get('scale'),n.get('translation')) for n in j['nodes']][:4])
        img.save('/home/claude/work/tex_'+f.split('/')[-1][9:-4]+'.png')
