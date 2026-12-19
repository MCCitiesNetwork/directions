"""ends.py roads.json: dead ends where the same surface clearly carries on"""
import json,sys,math,numpy as np
from collections import Counter
w=np.load('work/world.npz');C=w['c'].astype(int);H=w['h'].astype(int);g=json.load(open(sys.argv[1]));N={n['id']:n for n in g['nodes']};d=Counter()
for e in g['edges']:d[e['from']]+=1;d[e['to']]+=1
def samp(p):
    p=np.array(p,float);s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];t=np.arange(0,s[-1]+.1,1);return np.stack([np.interp(t,s,p[:,i]) for i in range(3)],1)
A=np.concatenate([samp(e['points'])[:,[0,2]] for e in g['edges']]);I=np.concatenate([np.full(len(samp(e['points'])),e['id']) for e in g['edges']])
from scipy.spatial import cKDTree
T=cKDTree(A);R=[]
for e in g['edges']:
    for k,s in(('from',1),('to',-1)):
        if d[e[k]]!=1:continue
        q=samp(e['points'])[::s]
        if len(q)<8:continue
        P=np.round(q[3:28][:,[2,0]]).astype(int)+500;pal=np.concatenate([C[P[:,0]+a,P[:,1]+b] for a in(-1,0,1) for b in(-1,0,1)]);pal=pal[::3]
        u=q[0,[0,2]]-q[min(12,len(q)-1),[0,2]];u/=np.hypot(*u);best=(0,)
        for ang in range(-30,31,5):
            c,z=math.cos(math.radians(ang)),math.sin(math.radians(ang));v=np.array([u[0]*c-u[1]*z,u[0]*z+u[1]*c]);t=np.arange(2,90);ok=[];y=q[0,1]
            for r in t:
                m=[]
                for o in(-1.5,0,1.5):
                    x=np.round(q[0,[0,2]]+v*r+np.array([-v[1],v[0]])*o).astype(int)+500;m.append(abs(pal-C[x[1],x[0]]).max(1).min()<=9 and abs(H[x[1],x[0]]-y)<=3)
                ok.append(np.mean(m))
            ok=np.array(ok);run=np.convolve(np.r_[ok,np.zeros(7)],np.ones(8)/8)[7:len(ok)+7];bad=np.nonzero(run<.7)[0];L=int(bad[0]) if len(bad) else len(t)
            if L>best[0]:
                f=q[0,[0,2]]+v*(L+6);dd,j=T.query(f);hit=dd<9 and I[j]!=e['id'];best=(L,ang,bool(hit),int(I[j]),f.round().astype(int).tolist())
        if best[0]>=7:R.append((best[0],e['id'],e['surface'],round(q[0,0]),round(q[0,2]),best[1:]))
R.sort(reverse=True);print(len(R))
for r in R:print(*r)
open('work/en.txt','w').write(' '.join('%d,%d'%(r[3],r[4]) for r in R[:66]))
