"""highway lines against the real road blocks under them (works under snow and trees)"""
import json,sys,numpy as np
from itertools import groupby
k=np.load('work/roadcells.npz');k=np.sort(k[k.files[0]])
def has(x,y,z):
    r=np.zeros(x.shape,bool)
    for dy in(-1,0,1):
        a=((np.round(z).astype(np.int64)+500)*7000+np.round(x).astype(np.int64)+500)*256+np.round(y).astype(np.int64)+dy;i=np.minimum(np.searchsorted(k,a),len(k)-1);r|=k[i]==a
    return r
o=np.arange(-12,13)
for e in json.load(open(sys.argv[1]))['edges']:
    if e['kind']!='highway' or e['length']<30:continue
    p=np.array(e['points'],float);t=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];u=np.arange(0,t[-1],4);q=np.stack([np.interp(u,t,p[:,i]) for i in range(3)],1)
    d=np.gradient(q[:,[0,2]],axis=0);d/=np.hypot(*d.T)[:,None]+1e-9
    M=has(q[:,0,None]-d[:,1,None]*o,np.repeat(q[:,1,None],25,1),q[:,2,None]+d[:,0,None]*o)
    c=M[:,9:16].mean(1);bad=c<.6;i=0
    for b,g in groupby(bad):
        n=len(list(g))
        if b and n>4:
            m=M[i:i+n].mean(0);print(e['id'],e['carriageway'],n*4,'blocks',q[i,[0,2]].astype(int),q[i+n-1,[0,2]].astype(int),'y',q[i,1].round(),''.join('#' if v>.6 else '+' if v>.25 else '.' for v in m))
        i+=n
