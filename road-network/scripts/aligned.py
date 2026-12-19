"""how far each final line sits from the mirror centre of its road, measured independently every 12 blocks"""
import sys,json,types,numpy as np
src=open('src/center.py').read().split('# 1. highways')[0];A=sys.argv[:]
for f in A[1:]:
    sys.argv=['',f,'','work/world.npz','work/highway.json','work/mask.npz'];ns={};exec(src,ns);R=[];W=[]
    for e in ns['E']:
        if e['kind']=='highway' or e.get('fixed') or e['inferred'] in('gap','tee') or e['length']<45:continue
        q=ns['samp'](e['points']);p=q[:,[0,2]];nv=ns['normals'](p,4);C,o,ok=ns['mirror'](p,nv,float(np.clip((e['width'] or 8)/2+3,6,10)),5,q[:,1]);C=ns['uniform_filter1d'](C,15,axis=0)
        for i in range(14,len(p)-14,12):
            c=C[i]
            if ok[i-7:i+8].all() and c.min()<.6*np.median(c):R.append(abs(o[c.argmin()]));W.append((R[-1],e['id'],int(p[i,0]),int(p[i,1])))
    R=np.array(R);print(f,len(R),'clear checks: within 1 block %.1f%%, within 2 %.1f%%, over 3 %.1f%%'%(100*(R<=1).mean(),100*(R<=2).mean(),100*(R>3).mean()));W=sorted(W,reverse=True)
    seen=set();L=[w for w in W if not(w[1] in seen or seen.add(w[1]))];open('work/al.txt','w').write(' '.join('%d,%d'%w[2:] for w in L[:30]))
