"""kink.py ROADS : junctions where a road turns one way and back again just before it arrives"""
import json,sys,numpy as np
g=json.load(open(sys.argv[1]));N={n['id']:n for n in g['nodes']};R={};D={}
for e in g['edges']:
    for k in('from','to'):D[e[k]]=D.get(e[k],0)+1
for e in g['edges']:
    if e['kind'] in('path','highway') or e.get('roundabout'):continue
    for k,s in(('from',1),('to',-1)):
        if D[e[k]]<3:continue
        p=np.array(e['points'],float)[::s][:,[0,2]];t=np.r_[0,np.cumsum(np.hypot(*np.diff(p,axis=0).T))]
        if t[-1]<14:continue
        u=np.arange(0,min(t[-1],34),4);q=np.stack([np.interp(u,t,p[:,i]) for i in(0,1)],1);v=np.diff(q,axis=0);a=np.degrees(np.unwrap(np.arctan2(v[:,1],v[:,0])));d=np.diff(a)
        sc=min(d[d>0].sum() if (d>0).any() else 0,-d[d<0].sum() if (d<0).any() else 0);m=abs(d).max() if len(d) else 0
        if sc>14 or m>38:R[e[k]]=max(R.get(e[k],(0,)),(round(max(sc,m/2.5)),e['id']))
print(json.dumps({str(i):v for i,v in R.items()}))
