"""share of each road line whose own block (not just a neighbour) is not road surface"""
import sys,json,numpy as np
K=np.load('work/roadcells.npz')['key'];g=json.load(open(sys.argv[1]));T=[0,0];L=[]
for e in g['edges']:
    if e['inferred'] in('gap','tee'):continue
    p=np.array(e['points'],float);s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];t=np.arange(0,s[-1]+.1,1);q=np.stack([np.interp(t,s,p[:,i]) for i in range(3)],1);b=[]
    for x,y,z in q:
        h=False
        for dx,dz in((0,0),(1,0),(-1,0),(0,1),(0,-1)):
            k=((round(z)+dz+500)*7000+round(x)+dx+500)*256+round(y);u,v=np.searchsorted(K,[k-3,k+4]);h|=v>u
        b.append(not h)
    T[0]+=sum(b);T[1]+=len(b)
    if sum(b)>14:L.append((sum(b),e['id'],e['kind'][0]+e['surface'],round(sum(b)/len(b),2),*map(int,q[[i for i,v in enumerate(b) if v][sum(b)//2]][[0,2]])))
L.sort(reverse=True);print(sys.argv[1],'off road %.2f%%'%(100*T[0]/T[1]));print(L[:40]);open('work/og.txt','w').write(' '.join('%d,%d'%l[-2:] for l in L if 'bridge' not in l[2] and l[2][0]!='h'))
