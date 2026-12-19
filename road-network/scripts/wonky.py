"""wonky.py roads.json: junctions that lie off the straight run of the roads meeting there"""
import json,sys,numpy as np
from collections import defaultdict
g=json.load(open(sys.argv[1]));N={n['id']:n for n in g['nodes']};A=defaultdict(list)
for e in g['edges']:A[e['from']].append((e,1));A[e['to']].append((e,-1))
def ray(e,s,a=12,b=32):
    p=np.array(e['points'],float)[::s][:,[0,2]];t=np.r_[0,np.cumsum(np.hypot(*np.diff(p,axis=0).T))]
    if t[-1]<a+10:return None
    u=np.arange(a,min(b,t[-1]-4)+.1,1);q=np.stack([np.interp(u,t,p[:,i]) for i in(0,1)],1)
    if len(q)<6:return None
    c=q.mean(0);_,sv,v=np.linalg.svd(q-c);d=v[0]*np.sign((q[-1]-q[0])@v[0]);r=abs((q-c)@[-d[1],d[0]]).max();return c,d,r
R=[]
for i,L in A.items():
    if len(L)<3:continue
    n=np.array([N[i]['x'],N[i]['z']]);o=[]
    for e,s in L:
        if e['kind']=='highway':continue
        k=ray(e,s)
        if k and k[2]<.7:o.append((round(float(abs((n-k[0])@[-k[1][1],k[1][0]])),1),e['id'],int(np.degrees(np.arctan2(k[1][1],k[1][0])))))
    if o and max(o)[0]>1.5:R.append((max(o)[0],i,round(N[i]['x']),round(N[i]['z']),len(L),sorted(o,reverse=True)))
R.sort(reverse=True);print(len(R),'of',sum(len(L)>2 for L in A.values()),'over 3:',sum(r[0]>3 for r in R))
for r in R[:int(sys.argv[2]) if len(sys.argv)>2 else 400]:print(*r)
