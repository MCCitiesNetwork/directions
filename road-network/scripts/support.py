"""share of each known road that has connected road blocks at its own height"""
import json,numpy as np
K=np.load('work/reach.npz')['key'];A=np.load('work/roadcells.npz')['key'];g=json.load(open('work/roads_v2.json'))['edges'];T=0;L=0;out=[]
def has(K,x,y,z):
    for dx in(-2,-1,0,1,2):
        for dz in(-2,-1,0,1,2):
            k=((int(round(z))+dz+500)*7000+int(round(x))+dx+500)*256+int(round(y));u,v=np.searchsorted(K,[k-3,k+4])
            if v>u:return True
    return False
for i,e in enumerate(g):
    s=[]
    for a,b in zip(e['points'],e['points'][1:]):
        n=max(1,int(np.hypot(a[0]-b[0],a[2]-b[2])/3))
        for t in range(n):s.append([a[q]+(b[q]-a[q])*t/n for q in range(3)])
    r=[has(K,*q) for q in s];c=[has(A,*q) for q in s];T+=len(s);L+=len(s)-sum(r);bad=len(s)-sum(r)
    if bad*3>=15:m=s[r.index(False)];out.append((bad*3,round(np.mean(r),2),round(np.mean(c),2),e['surface'],e.get('inferred'),[round(v) for v in m],e.get('highway') or e.get('kind') or ''))
print('unsupported %.1f%%'%(100*L/T));[print(*o) for o in sorted(out,key=lambda t:-t[0])]
