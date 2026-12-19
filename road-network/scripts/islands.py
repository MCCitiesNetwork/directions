"""islands.py roads.json: raised islands in the middle of junctions / road ends that a line runs through; and streets drawn twice"""
import json,sys,numpy as np
from scipy.ndimage import label,binary_dilation
from collections import defaultdict
k=np.sort(np.load('work/roadcells.npz')['key']);g=json.load(open(sys.argv[1]));N={n['id']:n for n in g['nodes']};A=defaultdict(list)
for e in g['edges']:A[e['from']].append(e);A[e['to']].append(e)
def grid(x,y,z,R):
    X,Z=np.meshgrid(np.arange(x-R,x+R+1),np.arange(z-R,z+R+1));b=((Z+500)*7000+X+500)*256+y;return np.searchsorted(k,b+3)>np.searchsorted(k,b-2)
def samp(p):
    p=np.array(p,float);s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];t=np.arange(0,s[-1]+.1,1);return np.stack([np.interp(t,s,p[:,i]) for i in range(3)],1)
R=26;seen={};P=[(n['x'],n['y'],n['z'],n['id']) for n in N.values()]+[(*q,None) for e in g['edges'] if e['kind']!='highway' for q in samp(e['points'])[::6]]
for x,y,z,i in P:
    x,y,z=map(int,np.round([x,y,z]));M=grid(x,y,z,R);l,c=label(~M)
    for v in set(l[R-2:R+3,R-2:R+3].ravel())-{0}:
        h=l==v;zz,xx=np.nonzero(h)
        if len(zz)<5 or len(zz)>500 or zz.min()==0 or xx.min()==0 or zz.max()==2*R or xx.max()==2*R:continue
        w,t=np.ptp(xx)+1,np.ptp(zz)+1
        if max(w,t)>1.6*min(w,t) or len(zz)<.6*w*t:continue
        rim=binary_dilation(h,iterations=3)&~h
        if M[rim].mean()<.93:continue
        key=(round((x+xx.mean()-R)/3),round((z+zz.mean()-R)/3))
        if key not in seen:seen[key]=(round(x+xx.mean()-R,1),y,round(z+zz.mean()-R,1),len(zz),w,t,i,len(A[i]) if i else 0)
print(len(seen),'islands')
for v in sorted(seen.values()):print(*v)
print('drawn twice')
S={e['id']:samp(e['points']) for e in g['edges']};from scipy.spatial import cKDTree
for e in g['edges']:
    if e['kind']=='highway' or e.get('oneway') or e['length']<8:continue
    q=S[e['id']]
    near=[f for f in g['edges'] if f is not e and f['id']>e['id'] and f['kind']!='highway' and not f.get('oneway') and abs(S[f['id']][:,[0,2]].mean(0)-q[:,[0,2]].mean(0)).max()<(e['length']+f['length'])/2+6]
    for f in near:
        a,b=(q,S[f['id']]) if e['length']<f['length'] else (S[f['id']],q);m=a[5:-5] if len(a)>24 else a
        d=cKDTree(b*[1,3,1]).query(m*[1,3,1])[0]
        if (d<7).mean()>.8:print(e['id'],f['id'],'len',e['length'],f['length'],'share',len({e['from'],e['to']}&{f['from'],f['to']}),'sep %.1f'%d.mean(),a[len(a)//2].round().tolist())
