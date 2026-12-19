"""junction.py IN.json OUT.json log.txt: run each road straight on until the roads really meet, instead of bending them all to one misplaced point.
The best through road is laid first; the others run on until they reach it. Where they reach it at different places the junction becomes two."""
import json,sys,re,math,numpy as np
from collections import defaultdict
from scipy.ndimage import distance_transform_edt
g=json.load(open(sys.argv[1]));E={e['id']:e for e in g['edges']};N={n['id']:n for n in g['nodes']};O=500
m=np.load('work/mask.npz')['m']|np.load('work/mask_blocks.npz')['m'];DI=distance_transform_edt(m);DO=distance_transform_edt(~m)
RB=[tuple(map(float,re.findall(r'-?[\d.]+',t.replace('np.float64','')))) for t in re.findall(r'\((\d+, \d+, np\.float64\([\d.]+\), np\.float64\([\d.]+\))\)',[l for l in open(sys.argv[3]) if l.startswith('roundabouts')][0])]
def ix(q):q=np.round(q).astype(int)+O;return q[:,1],q[:,0]
def cen(q):return float(np.minimum(DI[ix(q)],5).mean()) if len(q) else 5
RK=np.sort(np.load('work/roadcells.npz')['key']);Y=[70]
def off(q):
    """points with no road block within a block of them at this junction's height: kerbs and verges count as off the road"""
    q=np.round(q).astype(np.int64)+O;k=np.zeros(len(q),bool);y=int(round(Y[0]))
    for dx in(-1,0,1):
        for dz in(-1,0,1):a=((q[:,1]+dz)*7000+q[:,0]+dx)*256+y;k|=np.searchsorted(RK,a+4)>np.searchsorted(RK,a-3)
    return int((~k).sum())
def samp(p,step=1.):
    p=np.array(p,float);s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,-1]],axis=0).T))];n=max(1,round(s[-1]/step));t=np.linspace(0,s[-1],n+1);return np.stack([np.interp(t,s,p[:,i]) for i in range(p.shape[1])],1)
def at():
    A=defaultdict(list)
    for e in E.values():A[e['from']].append((e,1));A[e['to']].append((e,-1))
    return A
def arm(e,s,n):
    """how the road comes in: cut distance, point, direction towards the junction, taken where its straight run-on stays best centred"""
    if e['inferred'] or e['length']<20:return None
    q=samp(np.array(e['points'],float)[::s]);B=None
    for a in(5,8,12,16,22,28,36):
        b=min(a+24,len(q)-1-min(10,len(q)//4))
        if b-a<10:break
        w=q[a:b+1][:,[0,2]];c=w.mean(0);v=np.linalg.svd(w-c)[2][0];v=v*np.sign((w[0]-w[-1])@v);r=abs((w-c)@[-v[1],v[0]]).max()
        if r>1.1:continue
        P=c+v*((w[0]-c)@v);x=P+v*np.arange(0,max(a-4,1))[:,None];sc=cen(x)-.35*off(x)-.002*a-.5*r
        if B is None or sc>B[0]:B=(sc,a,P,v)
    if not B:return None
    a=B[1];z=min(a+32,len(q)-6);z=max(z,a);tail=q[a+1:z+1][:,[0,2]][::-1]     # the road's own line further out, where others may join it
    return a,B[2],B[3],q,z,tail
def turn(u,v):return math.degrees(math.acos(max(-1,min(1,float(-(u@v))))))      # 0 = straight through
def curve(P,u,Q,v):
    d=math.dist(P,Q);t=np.linspace(0,1,max(3,int(d)+1))[:,None]
    return (2*t**3-3*t**2+1)*P+(t**3-2*t**2+t)*u*d+(3*t**2-2*t**3)*Q+(t**3-t**2)*-v*d
def cross(a,b):
    """crossings of two polylines: (position along a, along b, point)"""
    R=[]
    for i in range(len(a)-1):
        p,r=a[i],a[i+1]-a[i];q=b[:-1];s=b[1:]-q;d=r[0]*s[:,1]-r[1]*s[:,0];d=np.where(abs(d)<1e-9,1e-9,d);w=q-p;t=(w[:,0]*s[:,1]-w[:,1]*s[:,0])/d;k=(w[:,0]*r[1]-w[:,1]*r[0])/d
        for j in np.nonzero((t>=0)&(t<1)&(k>=0)&(k<1))[0]:R.append((i+t[j],j+k[j],p+t[j]*r))
    return R
def bend(L,n):
    r=0
    for a,k in L:
        if k:
            c,v=k[1],k[2];r=max(r,abs(float((n-c)@[-v[1],v[0]])))
    return r
done=[];kept=[];skip=set()
def rebuild(i,A,only=None):
    L=A[i];Y[0]=N[i]['y'];n=np.array([N[i]['x'],N[i]['z']],float)
    if len(L)<3 or any(e['kind']=='highway' or e.get('fixed') or e.get('oneway') or e['from']==e['to'] for e,_ in L):return None
    if any(abs(math.dist(n,(x,z))-r)<5 for x,z,r,*_ in RB):return None
    K=[(e,s,arm(e,s,i)) for e,s in L];b=bend([(e,k) for e,s,k in K],n)
    if b<=1.2:return None
    F=[j for j,k in enumerate(K) if k[2]]
    if sys.argv[-1]==str(i):print([(e['id'],k and (k[0],k[1].round(1).tolist(),k[2].round(2).tolist())) for e,s,k in K])
    if len(F)<2:return 'too few straight arms'
    pr=sorted((turn(K[a][2][2],K[c][2][2]),a,c) for a in F for c in F if a<c);T=[];used=set()     # T: [line, start arm, end arm or None]
    for t,a,c in pr:
        if a in used or c in used or t>(40 if not T else 25):continue
        x=curve(K[a][2][1],K[a][2][2],K[c][2][1],K[c][2][2])
        if off(x)>2:continue
        x=np.concatenate([K[a][2][5],x,K[c][2][5][::-1]])
        if T and not cross(T[0][0],x):continue
        T.append([x,a,c]);used|={a,c}
    if not T:return 'no through road'
    rest=sorted((j for j in F if j not in used),key=lambda j:min(np.hypot(*(T[0][0]-K[j][2][1]).T)))
    tries=0
    while rest:            # an arm that cannot reach yet waits until the others are laid
        j=rest.pop(0);_,P,v,_,_,tail=K[j][2];x=P+v*np.arange(0,62)[:,None];H=[(h[0],h[2]) for l in T for h in cross(x,l[0])];M=[h for h in cross(x,T[0][0])]
        C=[(h[0],h[2]) for h in M]+sorted(H,key=lambda h:h[0]);C=[h for h in C if off(x[:int(h[0])+1])<=1]
        if not C:
            tries+=1
            if tries>6:return 'arm %d does not reach'%K[j][0]['id']
            rest.append(j);continue
        h=C[0];T.append([np.concatenate([tail,x[:int(h[0])+1],[h[1]]]),j,None])
    if sum(1 for j in range(len(K)) if not K[j][2])>1:return 'several short arms'
    # cut all lines where they meet
    S=[[] for _ in T];V=[]
    def vert(p):
        for k,(q,c) in enumerate(V):
            if math.dist(p,q)<5:V[k]=((q*c+p)/(c+1),c+1) if k else (q,c+1);return k
        V.append((np.array(p),1));return len(V)-1
    for a in range(len(T)):
        for c in range(a+1,len(T)):
            for ta,tc,p in cross(T[a][0],T[c][0]):k=vert(p);S[a].append((ta,k));S[c].append((tc,k))
        if T[a][2] is None:
            k=vert(T[a][0][-1]);S[a].append((len(T[a][0])-1,k))
            for c in range(a):
                d=np.hypot(*(T[c][0]-T[a][0][-1]).T)
                if d.min()<1:S[c].append((float(d.argmin()),k))
    if not V or len(V)>4 or any(math.dist(v[0],n)>34 for v in V):return 'meeting points too far apart'
    # pieces
    arms={};inner=set();G=[]
    for (x,a,c),s in zip(T,S):
        s=sorted(s);u=[]
        for t,k in s:
            if not u or u[-1][1]!=k:u.append((t,k))
        if not u:return 'loose road'
        arms[a]=(x[:int(u[0][0])+1],u[0][1])
        if c is not None:arms[c]=(x[int(math.ceil(u[-1][0])):][::-1],u[-1][1])
        for (t0,k0),(t1,k1) in zip(u,u[1:]):
            if (min(k0,k1),max(k0,k1)) not in inner:inner.add((min(k0,k1),max(k0,k1)));G.append((x[int(math.ceil(t0+.01)):int(t1)+1],k0,k1,a))
    par=list(range(len(V)))
    def f(k):
        while par[k]!=k:k=par[k]
        return k
    for _,a,c,_ in G:par[f(a)]=f(c)
    if len({f(k) for k in range(len(V))})>1:return 'pieces do not join'
    new={};y=N[i]['y']
    for j,(e,s,k) in enumerate(K):
        if j in arms:
            x,v=arms[j];a=k[4];q=k[3][a:];w=np.concatenate([x,[V[v][0]]]);w=w[:-1][np.hypot(*(w[:-1]-V[v][0]).T)>4];w=w[1:] if len(w)>1 else w
            w=np.concatenate([w,[V[v][0]]]) if len(w) else np.array([V[v][0]]);yy=np.linspace(q[0,1],y,len(w)+1)[1:]
            p=np.concatenate([q[::-1],np.stack([w[:,0],yy,w[:,1]],1)])[::-1];new[j]=(p,v)
        else:
            q=samp(np.array(e['points'],float)[::s]);v=min(range(len(V)),key=lambda k:math.dist(V[k][0],q[min(len(q)-1,8)][[0,2]]));d=V[v][0]-q[0,[0,2]];t=np.maximum(0,1-np.arange(len(q))/max(1,min(len(q)-1,14)))[:,None];q[:,[0,2]]+=d*t
            if off(q[:,[0,2]])>off(samp(e['points'])[:,[0,2]])+1 and not e['inferred']:return 'short arm leaves the road'
            new[j]=(q,v)
    r=40;o0=sum(off(samp(np.array(e['points'],float)[::s])[:r][:,[0,2]]) for e,s,_ in K);o1=sum(off(samp(p)[:r][:,[0,2]]) for p,_ in new.values())+sum(off(x) for x,*_ in G)
    c0=np.mean([cen(samp(np.array(e['points'],float)[::s])[4:r][:,[0,2]]) for e,s,_ in K]);c1=np.mean([cen(samp(p)[4:r][:,[0,2]]) for p,_ in new.values()])
    if o1>o0+1 or c1<c0-.35:return 'less central: off %d>%d centre %.1f>%.1f'%(o0,o1,c0,c1)
    if any(len(p)<4 for p,_ in new.values()):return 'arm vanishes'
    ids=[i]+[max(N)+1+k for k in range(len(V)-1)]
    for k,v in zip(ids,V):
        if k not in N:N[k]=dict(N[i],id=k)
        N[k]['x'],N[k]['z']=[round(float(c),1) for c in v[0]]
    def put(e,p,s):
        k=[0]
        for t in range(1,len(p)-1):
            if math.dist(p[t][[0,2]],p[k[-1]][[0,2]])>=.8 and math.dist(p[t][[0,2]],p[-1][[0,2]])>=.8:k.append(t)
        p=p[k+[len(p)-1]];o=p.copy();p[1:-1,[0,2]]=(o[:-2][:,[0,2]]+2*o[1:-1][:,[0,2]]+o[2:][:,[0,2]])/4;keep=rdp(p);p=p[keep][::s];e['points']=[[round(float(c),1) for c in q] for q in p];e['length']=round(float(np.hypot(*np.diff(p[:,[0,2]],axis=0).T).sum()),1)
        for j,k in((0,'from'),(-1,'to')):e['points'][j][0],e['points'][j][2]=N[e[k]]['x'],N[e[k]]['z']
    for j,(p,v) in new.items():
        e,s,_=K[j];e['from' if s==1 else 'to']=ids[v];put(e,p,s)
    for x,a,c,j in G:
        e=dict(K[j][0],id=max(E)+1,inferred=None);e['from'],e['to']=ids[a],ids[c];E[e['id']]=e;p=np.concatenate([[V[a][0]],x[(np.hypot(*(x-V[a][0]).T)>1.5)&(np.hypot(*(x-V[c][0]).T)>1.5)],[V[c][0]]]);put(e,np.stack([p[:,0],np.full(len(p),y),p[:,1]],1),1)
    return (b,len(V))
def rdp(p,eps=.2):
    k=[0,len(p)-1];st=[(0,len(p)-1)]
    while st:
        a,b=st.pop()
        if b-a<2:continue
        d=p[b]-p[a];l=np.hypot(d[0],d[2]);v=p[a:b+1]-p[a];r=abs(v[:,0]*d[2]-v[:,2]*d[0])/l if l else np.hypot(v[:,0],v[:,2]);r=np.maximum(r,abs(v[:,1]-np.linspace(0,d[1],len(v)))*.4);i=int(r.argmax())
        if r[i]>eps:k.append(a+i);st+=[(a,a+i),(a+i,b)]
    return sorted(set(k))
for rnd in range(2):
    for i in list(N):
        A=at();x0,z0=N[i]['x'],N[i]['z'];r=rebuild(i,A)
        if isinstance(r,tuple):done.append((i,round(x0),round(z0))+(round(r[0],1),r[1]))
        elif r and rnd:kept.append((i,round(x0),round(z0),r))
d=defaultdict(int)
for e in E.values():d[e['from']]+=1;d[e['to']]+=1
for n in N.values():n['degree']=d[n['id']]
g['edges']=list(E.values());g['nodes']=[n for n in N.values() if d[n['id']]];json.dump(g,open(sys.argv[2],'w'),separators=(',',':'))
print('rebuilt',len(done),'of which split',sum(r[4]>1 for r in done),'left',len(kept))
from collections import Counter
print(Counter(re.sub(r'[\d.]+','#',k[3]) for k in kept))
json.dump([done,kept],open('work/j.json','w'))
