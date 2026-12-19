"""every place where asphalt runs all the way round something that is not asphalt, at or beside a road line"""
import json,sys,numpy as np
w=np.load('work/world.npz');C=w['c'].astype(int);H=w['h'].astype(int);g=json.load(open(sys.argv[1]))
K=((abs(C-[82,88,92]).max(-1)<24)|(abs(C-[60,57,60]).max(-1)<16))
A=np.linspace(0,2*np.pi,64,endpoint=False);F={}
def samp(p):
    p=np.array(p,float);s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];t=np.arange(0,s[-1]+.1,3);return np.stack([np.interp(t,s,p[:,i]) for i in range(3)],1)
yy,xx=np.mgrid[-2:3,-2:3]
for e in g['edges']:
    if e['kind']=='highway':continue
    for x,y,z in samp(e['points']):
        for dx in range(-4,5,2):
            for dz in range(-4,5,2):
                cx,cz=int(x)+dx+500,int(z)+dz+500
                if K[cz+yy,cx+xx].mean()>.3:continue
                for r in(4,5,6,7,8,9,10):
                    X=np.round(cx+np.outer([r,r+1,r+2],np.cos(A))).astype(int);Z=np.round(cz+np.outer([r,r+1,r+2],np.sin(A))).astype(int);f=(K[Z,X]&(abs(H[Z,X]-y)<2.5)).mean(1).min()
                    if f>.86:
                        q=(round((cx-500)/8),round((cz-500)/8))
                        if q not in F or f>F[q][0]:F[q]=(round(float(f),2),cx-500,cz-500,r+1,e['id'])
                        break
for v in sorted(F.values(),key=lambda v:v[1]):print(*v)
