import rot
rot.ROT["smallmouth"]=[[1,0,0],[0,0,-1],[0,1,0]]
rot.ROT["carp_fish"]=[[-1,0,0],[0,1,0],[0,0,-1]]
import glob, json
from mkmesh import build, OUT
G={k:[p for p in glob.glob('/mnt/user-data/uploads/*.glb') if k in p][0] for k in ('carp_fish','smallmouth')}
info={}
info.update(build(G['smallmouth'],'fish_smallmouth',0.30,{'':2400}))
info.update(build(G['carp_fish'],'fish_carp',0.60,{'':2400}))
json.dump(info,open(OUT+'/mk4_index.json','w'),indent=1)
