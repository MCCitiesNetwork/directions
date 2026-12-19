"""junctions whose roads do not meet on one level in the real blocks: walk each arm down its own connected surface and compare heights at the middle"""
import json,numpy as np,sys
K=np.load('work/reach.npz')['key'];g=json.load(open('work/roads.json'));E=g['edges']
def col(x,z):
    k=((z+500)*7000+x+500)*256;u,v=np.searchsorted(K,[k,k+256]);return [int(t-k) for t in K[u:v]]
def arm(e,end):
    p=np.array(e['points'],float);p=p if end==0 else p[::-1];s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];t=np.arange(min(45,s[-1]*.6),-.1,-1);y=None
    for x,yy,z in zip(*[np.interp(t,s,p[:,i]) for i in range(3)]):
        S=[c for dx in(-2,0,2) for dz in(-2,0,2) for c in col(round(x)+dx,round(z)+dz)]
        if y is None:
            S=[c for c in S if abs(c-yy)<=3]
            if S:y=float(np.median(S))
        else:
            S=[c for c in S if abs(c-y)<=1.6]
            if S:y=float(np.median(S))
    return y
A={}
for e in E:
    if e['kind']=='highway':continue
    A.setdefault(e['from'],[]).append((arm(e,0),e['id']));A.setdefault(e['to'],[]).append((arm(e,1),e['id']))
N={n['id']:n for n in g['nodes']}
for n,a in A.items():
    y=[q for q in a if q[0] is not None]
    if len(y)>1 and max(y)[0]-min(y)[0]>=3:print((N[n]['x'],N[n]['y'],N[n]['z']),[(round(h),i) for h,i in sorted(y)])
