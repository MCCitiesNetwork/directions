"""cover.py roads.json: measures how much of each hidden road is proven by real road blocks, and where any road runs under something (tunnel)"""
import json,sys,numpy as np
from scipy.ndimage import uniform_filter1d
g=json.load(open(sys.argv[1]));HT=np.load('work/world.npz')['h'].astype(float);C=np.load('work/world.npz')['c'].astype(int);k=np.sort(np.load('work/roadcells.npz')['key']);n=0;tot=0
for e in g['edges']:
    p=np.array(e['points'],float);t=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];u=np.arange(0,t[-1]+.01,1);q=np.stack([np.interp(u,t,p[:,i]) for i in range(3)],1);x,z=[np.round(q[:,i]).astype(np.int64)+500 for i in(0,2)];y=np.round(q[:,1]).astype(np.int64)
    if e.get('inferred'):
        h=np.zeros(len(u),int)
        for dz in range(-2,3):
            for dx in range(-2,3):
                a=((z+dz)*7000+x+dx)*256+y;h+=np.searchsorted(k,a+4)>np.searchsorted(k,a-3)
        e['blocks']=round(float((h>=8).mean()),2);e['proven']=bool(e['blocks']>=.9)
    o=np.stack([HT[z+d,x+c]-q[:,1]>3.5 for d in(-2,0,2) for c in(-2,0,2)]).mean(0);o=uniform_filter1d(o.astype(float),5,mode='nearest')>.95;e.pop('tunnel',None);T=[];a=None
    for i in range(len(u)+1):
        if i<len(u) and o[i]:a=i if a is None else a
        elif a is not None:
            if i-a>=16:
                s=[a]+[j for j in range(a+1,i-1) if any(abs(u[j]-v)<=.5 for v in t)]+[i-1];T.append([[round(float(q[j,0]),1),round(float(q[j,2]),1)] for j in s])
                tot+=i-a;m=(a+i)//2;n+=1
                if i-a>60:print('tunnel',e['id'],i-a,'at',q[m].round().astype(int).tolist(),'above y',HT[z[m],x[m]],C[z[m],x[m]].tolist())
            a=None
    if T:e['tunnel']=T
print(n,'covered stretches',tot,'blocks; hidden roads',sum(bool(e.get('inferred')) for e in g['edges']),'proven',sum(bool(e.get('proven')) for e in g['edges']))
json.dump(g,open(sys.argv[1],'w'))
