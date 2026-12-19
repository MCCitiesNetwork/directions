"""Straighten streets: fit one line per street, put junctions where the lines meet, smooth what is really curved.
usage: straight.py IN.json OUT.json mask.npz log.txt  (log.txt lists the roundabouts found by graph2)"""
import json,sys,math,numpy as np
from scipy.ndimage import gaussian_filter1d
from collections import defaultdict
g=json.load(open(sys.argv[1]));E=g['edges'];N={n['id']:n for n in g['nodes']}
# dead ends (x,z) that are paving, roofs, parking bays or garden paths, checked on a contact sheet
SCRAP=[(2767.7,3837),(1384.7,2022.2),(1299.6,1970.8),(1903.1,3830.9),(1922.1,3870.1),(1686.2,976.8),(1915.7,3662.4),(3454.9,2813.4),(2871.3,5296.1),(3534.2,566.8),(1347.7,1959.8)]
def deg():
    d=defaultdict(list)
    for e in E:d[e['from']].append(e);d[e['to']].append(e)
    return d
d=deg();cut=[]
for x,z in SCRAP:
    n=min(d,key=lambda n:math.hypot(N[n]['x']-x,N[n]['z']-z));assert len(d[n])==1 and math.hypot(N[n]['x']-x,N[n]['z']-z)<2,(x,z)
    cut.append(d[n][0]['id'])
E=[e for e in E if e['id'] not in cut]
hwn={n for e in E if e['kind']=='highway' for n in(e['from'],e['to'])}
for e in [e for e in E if e['kind']=='road' and e['length']<3 and e['from']!=e['to']]:   # one junction stored as two points
    a,b=e['from'],e['to']
    if b in hwn:a,b=b,a
    if a==b or b in hwn:continue
    E.remove(e)
    for f in E:
        for j,k in((0,'from'),(-1,'to')):
            if f[k]==b:f[k]=a;f['points'][j][0],f['points'][j][2]=N[a]['x'],N[a]['z']
again=True
while again:
    again=False
    for n,a in deg().items():
        if len(a)==2 and a[0] is not a[1] and all(e['kind']=='road' and not e['inferred'] and not e.get('oneway') for e in a) and a[0]['surface']==a[1]['surface'] and len({a[0]['from'],a[0]['to'],a[1]['from'],a[1]['to']})==3:
            p,q=a;P=p['points'] if p['to']==n else p['points'][::-1];Q=q['points'] if q['from']==n else q['points'][::-1];o=p['from'] if p['to']==n else p['to'];t=q['to'] if q['from']==n else q['from']
            lp,lq=p['length'],q['length'];p.update({'from':o,'to':t,'points':P+Q[1:],'length':lp+lq,'width':round((p['width']*lp+q['width']*lq)/(lp+lq))})
            if p.get('blocks') is not None and q.get('blocks') is not None:p['blocks']=round((p['blocks']*lp+q['blocks']*lq)/(lp+lq),2)
            E.remove(q);again=True;break
d=deg();g['edges']=E;g['nodes']=[n for n in g['nodes'] if n['id'] in d]
for n in g['nodes']:n['degree']=sum((e['from']==n['id'])+(e['to']==n['id']) for e in d[n['id']] ) if all(e['from']!=e['to'] for e in d[n['id']]) else n['degree']
N={n['id']:n for n in g['nodes']};at=defaultdict(list)
for i,e in enumerate(E):at[e['from']].append((i,0));at[e['to']].append((i,1))
def samp(p,step=1.):
    p=np.array(p,float);s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];n=max(1,round(s[-1]/step));t=np.linspace(0,s[-1],n+1);return np.stack([np.interp(t,s,p[:,i]) for i in range(3)],1)
def fit(q):
    """robust line: centre, direction"""
    w=np.ones(len(q))
    for _ in range(12):
        c=(q*w[:,None]).sum(0)/w.sum();d=q-c;u=np.linalg.svd(d*np.sqrt(w)[:,None],full_matrices=False)[2][0];r=abs(d[:,0]*u[1]-d[:,1]*u[0]);w=1/np.maximum(r,.4)
    return c,u,r
S=[samp(e['points']) for e in E]
fixed={n for e in E if e['kind']=='highway' or e.get('fixed') for n in(e['from'],e['to'])}
import re
from scipy.ndimage import distance_transform_edt
D=distance_transform_edt(~np.load(sys.argv[3])['m'])   # distance outside the road surface; small holes are parked buses and trees
RB=[tuple(map(float,re.findall(r'-?[\d.]+',t.replace('np.float64','')))) for t in re.findall(r'\((\d+, \d+, np\.float64\([\d.]+\), np\.float64\([\d.]+\))\)',[l for l in open(sys.argv[4]) if l.startswith('roundabouts')][0])]
ring=set()
for i,e in enumerate(E):
    q=S[i][:,[0,2]]
    for x,z,r,*_ in RB:
        if abs(np.hypot(*(q-[x,z]).T)-r).max()<3.5:ring.add(i);fixed|={e['from'],e['to']}
    if e['from']==e['to']:fixed.add(e['from'])
print('roundabouts',len(RB),'ring pieces',len(ring))
DI=distance_transform_edt(np.load(sys.argv[3])['m'])
def cen(q):return float(np.minimum(DI[np.round(q[:,1]).astype(int)+500,np.round(q[:,0]).astype(int)+500],6).mean())
def off(q):return int((D[np.round(q[:,1]).astype(int)+500,np.round(q[:,0]).astype(int)+500]>2).sum())
banned=set();frozen=set();alone=set()   # alone: keeps its own line instead of sharing one with its neighbours
for turn in range(12):
    line={};mid=set()
    for i,e in enumerate(E):
        L=e['length'];q=S[i][:,[0,2]]
        if e['kind']=='highway' or e.get('fixed') or e['from']==e['to'] or L<14 or i in ring or i in banned:continue
        k=min(9,int(len(q)*.2));c,u,r=fit(q[k:len(q)-k]);tol=min(5,max(2.5,.36*(e['width'] or 9)))
        v=q-q[0];d=q[-1]-q[0];l=np.hypot(*d);bow=(v[:,0]*d[1]-v[:,1]*d[0])/max(l,1);one=abs(bow[k:len(q)-k].mean())/max(.1,abs(bow).mean())
        cv=np.polyfit(np.linspace(-1,1,len(q)-2*k),(q[k:len(q)-k]-c)@np.array([-u[1],u[0]]),2);resid=np.std((q[k:len(q)-k]-c)@np.array([-u[1],u[0]])-np.polyval(cv,np.linspace(-1,1,len(q)-2*k)))
        curved=abs(cv[0])>1.1 and resid<.45*abs(cv[0])   # a steady bow is a real curve; a local bump is not
        e_=abs((q[4:-4]-c)@np.array([-u[1],u[0]])).max() if len(q)>12 else 0
        dev=abs((q[k:len(q)-k]-c)@np.array([-u[1],u[0]]))
        if e_<=4 and e['length']<1.06*l+1 and np.quantile(dev,.9)<=1 and dev.max()<=2.2 and np.mean(r<=1.6)>=(.55 if L>40 else .8):line[i]=(c,u)
    # streets that only bow near a misplaced junction: straight in the middle, and a straight line sits just as central on the road
    for i,e in enumerate(E):
        if i in line or i in ring or i in banned or e.get('fixed') or e['kind']=='highway' or e['from']==e['to'] or e['length']<35:continue
        q=S[i][:,[0,2]];k=int(len(q)*.2);c,u,r=fit(q[k:len(q)-k]);z=c+((q-c)@u)[:,None]*u;w=slice(8,-8)
        if r.max()<=1.2 and abs((q-z)).max()<=4 and cen(z[w])>=cen(q[w])-.35 and off(z)==0:line[i]=(c,u);mid.add(i)
    # streets: straight edges that continue each other through a junction
    par={i:i for i in line}
    def root(i):
        while par[i]!=i:i=par[i]
        return i
    def ang(u,v):return math.degrees(math.acos(min(1,abs(float(u@v)))))
    def pts(i):
        q=S[i][:,[0,2]];k=int(len(q)*.2) if i in mid else min(9,int(len(q)*.2));return q[k:len(q)-k]
    grp={i:[i] for i in line};ln=dict(line)
    C=[]
    for n,a in at.items():
        for x in range(len(a)):
            for y in range(x):
                i,j=a[x][0],a[y][0]
                if i!=j and i in line and j in line and not{i,j}&alone and ang(line[i][1],line[j][1])<6:C.append((ang(line[i][1],line[j][1]),i,j))
    for _,i,j in sorted(C):
        a,b=root(i),root(j)
        if a==b:continue
        m=grp[a]+grp[b];c,u,r=fit(np.concatenate([pts(k) for k in m]));ok=True
        for k in m:
            d=pts(k)-c;o=d[:,0]*u[1]-d[:,1]*u[0]
            if abs(np.median(o))>.8 or np.quantile(abs(o),.9)>1.2:ok=False
        if ok:par[b]=a;grp[a]=m;ln[a]=(c,u)
    def L_(i):return ln[root(i)]
    # junction = meeting point of its streets
    new={};moved=[]
    for n,a in at.items():
        p=np.array([N[n]['x'],N[n]['z']],float);new[n]=p
        if n in fixed or n in frozen:continue
        st=[]
        for i,_ in a:
            if i in line:
                c,u=L_(i)
                if not any(ang(u,v)<12 and abs(float((c-k)@np.array([-v[1],v[0]])))<4 for k,v in st):st.append((c,u))
        if not st:continue
        M=np.eye(2)*.02;v=.02*p
        for c,u in st:P=np.eye(2)-np.outer(u,u);M+=P;v+=P@c
        q=np.linalg.solve(M,v);lim=5.5
        if math.dist(p,q)<=lim:new[n]=q;moved.append(math.dist(p,q))
    def rdp(p,eps):
        k=[0,len(p)-1];st=[(0,len(p)-1)]
        while st:
            a,b=st.pop()
            if b-a<2:continue
            d=p[b]-p[a];l=np.hypot(*d);v=p[a:b+1]-p[a];r=abs(v[:,0]*d[1]-v[:,1]*d[0])/l if l else np.hypot(*v.T);i=int(r.argmax())
            if r[i]>eps:k.append(a+i);st+=[(a,a+i),(a+i,b)]
        return sorted(set(k))
    mx=0
    out={};bad=set()
    for i,e in enumerate(E):
        if e['kind']=='highway' or e.get('fixed') or i in ring:continue
        p=S[i].copy();q=p[:,[0,2]];A,B=new[e['from']],new[e['to']];t=np.linspace(0,1,len(q));ch=A+(B-A)*t[:,None]
        if i in line:r=ch
        else:
            # one long bend after another: smooth hard, but never leave the detected centre by more than 2.2 blocks
            da,db=A-q[0],B-q[-1];l=e['length'];fa=np.exp(-t*l/7)[:,None];fb=np.exp(-(1-t)*l/7)[:,None];r=q+da*fa+db*fb;r[0],r[-1]=A,B
            for sg in(14,10,7,5,3):
                if l<sg*3:continue
                o=r-ch;pad=min(len(o)-1,60);x=np.concatenate([-o[pad:0:-1],o,-o[-2:-pad-2:-1]]);z=gaussian_filter1d(x,sg,axis=0)[pad:pad+len(o)]+ch
                if np.hypot(*(z-r).T).max()<=.9 and (e['inferred'] or off(z)<=off(q)+1):r=z;break
            r[0],r[-1]=A,B
        p[:,0],p[:,2]=r[:,0],r[:,1];k=rdp(r,.25);y=p[:,1];extra=rdp(np.stack([t*e['length'],y],1),.6);k=sorted(set(k)|set(extra))
        if not e['inferred'] and off(r)>off(q)+3:bad.add(i)
        if i in line and len(r)>30:     # a street line may not override the measured centre
            n_=np.array([-(q[-8]-q[8])[1],(q[-8]-q[8])[0]]);n_=n_/max(np.hypot(*n_),1)
            if np.median(abs(((r-q)@n_)[10:-10]))>.9:bad.add(i)
        mx=max(mx,np.hypot(*(r-q).T).max());out[i]=[[round(float(v),1) for v in p[j]] for j in k],round(float(np.hypot(*np.diff(r,axis=0).T).sum()),1)
    nb={i for i in bad if i in line}
    fr={n for i in bad if i not in line for n in(E[i]['from'],E[i]['to'])}-frozen
    if not nb and not fr:break
    banned|=nb&alone;alone|=nb;frozen|=fr
print('rounds',turn+1,'kept as curves by the surface check',len(banned),'junctions left in place',len(frozen),'still off',[E[i]['id'] for i in bad])
for i,(p,l) in out.items():E[i]['points'],E[i]['length']=p,l
for n,v in new.items():N[n]['x'],N[n]['z']=round(float(v[0]),1),round(float(v[1]),1)
for e in E:
    for j,k in((0,'from'),(-1,'to')):e['points'][j][0],e['points'][j][2]=N[e[k]]['x'],N[e[k]]['z']
json.dump(g,open(sys.argv[2],'w'),separators=(',',':'))
print('straight edges',len(line),'of',len(E),'streets',len({root(i) for i in line}),'nodes moved >1:',sum(m>1 for m in moved),'max',round(max(moved),1),'max line shift',round(mx,1))
