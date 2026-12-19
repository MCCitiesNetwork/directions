"""how far each line is from the middle of the road blocks beneath it (ignores trees and roofs)"""
import sys,numpy as np
src=open('src/center.py').read().split('MED={}')[0]
for f in sys.argv[1:]:
    A=sys.argv;sys.argv=['',f,'','work/world.npz','work/highway.json','work/mask.npz'];ns={};exec(src,ns);sys.argv=A;W=[];n=0
    for e in ns['E']:
        if e['kind']=='highway' or e['length']<30 or not(e['inferred'] or e['surface']=='paved-north'):continue
        q=ns['samp'](e['points']);p=q[:,[0,2]];nv=ns['normals'](p,4);C,o,ok=ns['mirror_under'](p,nv,float(np.clip((e['width'] or 8)/2+3,6,10)),5,q[:,1]);C=ns['uniform_filter1d'](C,15,axis=0);m=abs(o[C.argmin(1)])[12:-12];m=m[ok[12:-12]]
        if len(m):n+=len(m);W.append((int((m>2).sum()),e['id'],e['inferred'],round(float(np.median(m)),1),*map(int,p[len(p)//2])))
    W.sort(key=lambda t:-t[0]);print(f,'covered/northern roads: more than 2 off along %.1f%%'%(100*sum(w[0] for w in W)/n),W[:16])
