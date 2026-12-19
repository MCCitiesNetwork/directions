"""Trace the divider of each divided highway. Guide = first draft route; refined to the grey/white divider pattern."""
import numpy as np,sys,json,heapq,math
from scipy.ndimage import gaussian_filter1d,median_filter
W=sys.argv[1];O=500;d=np.load(W+'/work/world.npz');c=d['c'].astype(int);h=d['h'].astype(int)
key=c[...,0]<<16|c[...,1]<<8|c[...,2];K=lambda q:q[0]<<16|q[1]<<8|q[2]
GR=np.isin(key,[K(q) for q in [(125,125,125),(136,136,136),(158,158,158),(132,134,133),(122,121,122)]]);WH=key==K((236,230,223));RD=np.isin(key,[K((86,91,91)),K((76,81,84))])
g=json.load(open(W+'/work/roads_v1.json'));N={n['id']:n for n in g['nodes']};A={}
for e in g['edges']:
    w=e['length']*(1 if (e['width'] or 20)>=17 else 40); A.setdefault(e['from'],[]).append((e['to'],w,e['points']));A.setdefault(e['to'],[]).append((e['from'],w,e['points'][::-1]))
wide=[n for n in g['nodes'] if n['degree']==1 and any(True for _ in A[n['id']])]
P3=lambda n:[n['x'],n['y'],n['z']]
for i,a in enumerate(wide):
    for b in wide[i+1:]:
        l=math.hypot(a['x']-b['x'],a['z']-b['z'])
        if l<130 and abs(a['y']-b['y'])<6:
            A[a['id']].append((b['id'],l*1.5,[P3(a),P3(b)]));A[b['id']].append((a['id'],l*1.5,[P3(b),P3(a)]))
near=lambda p:min(g['nodes'],key=lambda n:math.hypot(n['x']-p[0],n['z']-p[1]))['id']
def path(a,b):
    D={a:0};B={};q=[(0,a)]
    while q:
        l,u=heapq.heappop(q)
        if u==b:break
        if l>D[u]:continue
        for v,w,p in A[u]:
            if l+w<D.get(v,1e9):D[v]=l+w;B[v]=(u,p);heapq.heappush(q,(l+w,v))
    out=[]
    while b!=a:u,p=B[b];out=p[:-1]+out if out else p+out;b=u
    return out
G=lambda *k:('graph',k)
ROUTES={'south':[G((3863,4676),(2302,3473),(2302,3314),(2403,3176))],
 'loop':[[(4181,4343),(4248,4277),(4259,4240),(4263,4210),(4298,4170),(4431,4057),(4575,3850),(4685,3700),(4715,3600)],G((4725,3573),(4406,2041),(4066,1163),(3869,1080),(2934,1080),(2753,1098),(2691,1209),(2447,1714)),
   [(2300,1975),(2125,2350),(2060,2500),(2035,2675),(2060,2875),(2175,3075),(2325,3160),(2425,3193),(2600,3191),(2860,3191)],G((2866,3191),(3284,3191),(3634,3200),(3947,3373),(4004,3420),(4600,3654)),[(4650,3642),(4699,3629)]]}
def spline(k):
    k=np.array(k,float);t=np.r_[0,np.cumsum(np.hypot(*np.diff(k,axis=0).T))]
    from scipy.interpolate import PchipInterpolator
    u=np.arange(0,t[-1],4);return [list(v) for v in PchipInterpolator(t,k)(u)]
def resample(p,s=1.):
    p=np.array(p,float);l=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,-1]],axis=0).T))];k=np.r_[True,np.diff(l)>1e-9];l,p=l[k],p[k];t=np.arange(0,l[-1]+1e-9,s);return np.stack([np.interp(t,l,p[:,i]) for i in range(p.shape[1])],1)
def S(a,x,z):return a[np.clip(np.round(z).astype(int)+O,0,6999),np.clip(np.round(x).astype(int)+O,0,6999)]
out={}
for name,parts in ROUTES.items():
    p=[]
    for q in parts:
        if q[0]=='graph':
            ids=[near(k) for k in q[1]]
            for a,b in zip(ids,ids[1:]):p+=path(a,b)
        else:p+=[[x,float(np.nan),zz] for x,zz in spline(q)]
    p=np.array(p,float);bad=np.isnan(p[:,1]);i0=np.arange(len(p))
    # heights on hand-drawn stretches come from the road surface itself
    hs=np.array([np.median(h[int(zz)+O-8:int(zz)+O+9,int(x)+O-8:int(x)+O+9][RD[int(zz)+O-8:int(zz)+O+9,int(x)+O-8:int(x)+O+9]]) if RD[int(zz)+O-8:int(zz)+O+9,int(x)+O-8:int(x)+O+9].sum()>30 else np.nan for x,_,zz in p])
    p[bad,1]=hs[bad];ok=~np.isnan(p[:,1]);p[:,1]=np.interp(i0,i0[ok],p[ok,1])
    p=resample(p)
    for it,(R,sg) in enumerate([(16,12),(9,8),(5,6),(4,6)]):
        q=p.copy()
        for i in (0,2):q[:,i]=gaussian_filter1d(p[:,i],sg,mode='nearest')
        t=np.gradient(q[:,[0,2]],axis=0);t/=np.hypot(*t.T)[:,None]+1e-9;n=np.stack([-t[:,1],t[:,0]],1)
        os=np.arange(-R,R+.1,.5);sc=np.zeros((len(q),len(os)))
        for j,o in enumerate(os):
            f=lambda a,r:S(a,q[:,0]+n[:,0]*(o+r),q[:,2]+n[:,1]*(o+r)).astype(float)
            sc[:,j]=f(GR,0)+.5*f(GR,1)+.5*f(GR,-1)+f(WH,2)+f(WH,-2)+.5*(f(RD,4)+f(RD,5)+f(RD,-4)+f(RD,-5)+f(RD,9)+f(RD,-9))
        sc=gaussian_filter1d(sc,6,axis=0);j=sc.argmax(1);v=sc.max(1);ok=v>4.2
        i=np.arange(len(q));off=np.interp(i,i[ok],os[j][ok]);off=median_filter(off,41,mode='nearest')
        p=q.copy();p[:,0]+=n[:,0]*off;p[:,2]+=n[:,1]*off;p=resample(p)
    for i in (0,2):
        e0,e1=p[0,i],p[-1,i];p[:,i]=gaussian_filter1d(p[:,i],8,mode='nearest')
    if name=='south':p=p[~((p[:,0]>2376)&(p[:,2]<3200))]
    p[:,1]=gaussian_filter1d(p[:,1],6,mode='nearest')
    t=np.gradient(p[:,[0,2]],axis=0);t/=np.hypot(*t.T)[:,None]+1e-9;n=np.stack([-t[:,1],t[:,0]],1);res={'divider':p}
    div=sum(S(GR,p[:,0]+n[:,0]*r,p[:,2]+n[:,1]*r)+S(WH,p[:,0]+n[:,0]*2*q,p[:,2]+n[:,1]*2*q).astype(float) for r,q in((0,1),(0,-1)))
    weak=gaussian_filter1d((div<3).astype(float),25)>.6
    if name=='loop': weak&=(p[:,0]<2300)&(p[:,2]>2300)&(p[:,2]<3000)   # only place the carriageways part company
    else: weak[:]=False
    for side in(1,-1):
        os=np.arange(5,20,.5);sc=np.zeros((len(p),len(os)))
        for k,o in enumerate(os):
            f=lambda a,r:S(a,p[:,0]+n[:,0]*side*(o+r),p[:,2]+n[:,1]*side*(o+r)).astype(float)
            sc[:,k]=sum(f(RD,r) for r in(-3,-2,-1,1,2,3))+f(WH,4.6)+f(WH,-4.6)
        o=np.where(weak,os[gaussian_filter1d(sc,5,axis=0).argmax(1)],6.8);o=gaussian_filter1d(median_filter(o,31),10)
        if side==1:print(name,'parted',int(weak.sum()),'max offset',round(o.max(),1))
        q=p.copy();q[:,0]+=n[:,0]*side*o;q[:,2]+=n[:,1]*side*o;q[:,0]=gaussian_filter1d(q[:,0],5,mode='nearest');q[:,2]=gaussian_filter1d(q[:,2],5,mode='nearest');res['left' if side==1 else 'right']=q
    def own(q):
        from scipy.ndimage import minimum_filter1d as mn,maximum_filter1d as mx
        v=np.full(len(q),np.nan)
        for j,(x,_,zz) in enumerate(q):
            a=slice(int(zz)+O-2,int(zz)+O+3),slice(int(x)+O-2,int(x)+O+3);k=RD[a]
            if k.sum()>=8:v[j]=np.median(h[a][k])
        i=np.arange(len(q));fill=lambda v:np.interp(i,i[~np.isnan(v)],v[~np.isnan(v)]);f=fill(v);lo=mn(mx(mn(f,81),161),81);v[f>lo+3]=np.nan
        return gaussian_filter1d(fill(v),4,mode='nearest')
    ys=np.mean([own(res['left']),own(res['right'])],0)
    for q in res.values():q[:,1]=ys
    out[name]={k:v.round(2).tolist() for k,v in res.items()};print(name,len(p),'divider visible',round(ok.mean(),2))
json.dump(out,open(W+'/work/highway.json','w'))
from PIL import Image,ImageDraw
im=Image.open(W+'/work/world.png');D=ImageDraw.Draw(im)
for r in out.values():
    for a,cc in(('divider',(255,0,255)),('left',(0,255,0)),('right',(0,255,0))):D.line([(x+O+.5,z+O+.5) for x,_,z in r[a]],fill=cc,width=1)
im.save(W+'/work/hw.png')
