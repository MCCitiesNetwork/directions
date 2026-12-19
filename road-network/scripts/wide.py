"""lines over open tarmac (runways, aprons) or across parking bays"""
import json,sys,numpy as np
w=np.load('work/world.npz');C=w['c'].astype(int);H=w['h'].astype(int);g=json.load(open(sys.argv[1]))
D=(abs(C-[82,88,92]).max(-1)<24)|(abs(C-[60,57,60]).max(-1)<16);W=C.min(-1)>185
def samp(p):
    p=np.array(p,float);s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];t=np.arange(0,s[-1]+.1,1);return np.stack([np.interp(t,s,p[:,i]) for i in range(3)],1)
R=[]
for e in g['edges']:
    if e['kind']=='highway' or e['surface'] not in('paved','paved-north') or e['length']<15:continue
    q=samp(e['points']);d=np.gradient(q[:,[0,2]],axis=0);d/=np.hypot(*d.T)[:,None]+1e-9;wd=[]
    for s in(1,-1):
        o=np.arange(1,26);X=np.round(q[:,0,None]-s*d[:,1,None]*o).astype(int)+500;Z=np.round(q[:,2,None]+s*d[:,0,None]*o).astype(int)+500;ok=(D|W)[Z,X]&(abs(H[Z,X]-q[:,1,None])<=3);bad=~ok&~np.roll(ok,-1,1);wd.append(np.where(bad.any(1),bad.argmax(1),25))
    t=wd[0]+wd[1];mid=slice(8,-8) if len(q)>30 else slice(None);x=np.round(q[:,[0,2]]).astype(int)+500;cross=W[x[:,1],x[:,0]]
    n=int((t[mid]>19).sum())
    if n>14:m=np.nonzero(t[mid]>19)[0];j=m[len(m)//2]+(8 if len(q)>30 else 0);R.append((n,e['id'],round(e['length']),int(np.median(t[mid][t[mid]>19])),round(float(cross.mean()),2),int(q[j,0]),int(q[j,2])))
R.sort(reverse=True);print(len(R));[print(*r) for r in R];open('work/wd.txt','w').write(' '.join('%d,%d'%r[-2:] for r in R[:48]))
