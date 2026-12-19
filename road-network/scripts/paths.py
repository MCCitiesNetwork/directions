"""paths.py ROADS.json OUT.json : dirt paths too narrow for the road pass, from the real blocks"""
import json,sys,glob,math,numpy as np
from scipy import ndimage as nd
from collections import defaultdict
O=500;n=7000
P={'podzol','coarse_dirt','dirt_path','rooted_dirt','packed_mud','spruce_planks','dirt','brown_mushroom_block','brown_concrete_powder','mud','soul_soil','brown_terracotta','mud_bricks','stripped_spruce_wood','spruce_slab','spruce_wood'}
core={'podzol','coarse_dirt','dirt_path','rooted_dirt','packed_mud'}
H=np.load('work/world.npz')['h'].astype(int);X=[];Z=[];Y=[];K=[];names=sorted(P)
for f in glob.glob('vox/*.npz'):
    d=np.load(f);lut=np.array([names.index(t)+1 if t in P else 0 for t in d['names']]);k=lut[d['b']];i=(k>0)&(d['y']>=55)&(d['y']<=200);X.append(d['x'][i]+O);Z.append(d['z'][i]+O);Y.append(d['y'][i]);K.append(k[i])
X,Z,Y,K=[np.concatenate(v).astype(int) for v in(X,Z,Y,K)];i=(X>=0)&(X<n)&(Z>=0)&(Z<n);X,Z,Y,K=X[i],Z[i],Y[i],K[i]
o=np.argsort(Y,kind='stable');X,Z,Y,K=X[o],Z[o],Y[o],K[o]     # highest one wins
G=np.zeros((n,n),np.int16);G[Z,X]=K;T=np.zeros((n,n),np.int16);T[Z,X]=Y
M=G>0;cnt=np.zeros((n,n),np.int8);top=np.zeros((n,n),np.float32);dens=nd.uniform_filter(M.astype(np.float32),5);big=nd.uniform_filter(M.astype(np.float32),9)+1e-6
for k,t in enumerate(names,1):
    s=nd.uniform_filter((G==k).astype(np.float32),9)/big;top=np.maximum(top,s)
    if t in core:cnt+=s>.1
S=nd.gaussian_filter(M.astype(np.float32),1.1)>.5;S&=(cnt>=2)&(top<.85);S=nd.binary_opening(S,iterations=1);S=nd.binary_closing(S,iterations=2)
S|=nd.binary_fill_holes(S)&(nd.uniform_filter(S.astype(np.float32),9)>.6)
D=nd.distance_transform_edt(S);wide=D>7.5;wide=nd.distance_transform_edt(~wide)<9;S&=~wide
l,c=nd.label(S,np.ones((3,3)));sz=np.bincount(l.ravel());S&=(sz>=160)[l];print('path cells',int(S.sum()))
np.savez_compressed('work/pathmask.npz',m=S,y=T)

# trace: thin the mask to a centre line, turn it into lines, drop stubs, join to the roads
from skimage.morphology import skeletonize
from scipy.spatial import cKDTree
g=json.load(open(sys.argv[1]));E={e['id']:e for e in g['edges']};N={q['id']:q for q in g['nodes']}
def samp(p,step=1.):
    p=np.array(p,float);s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];k=max(1,round(s[-1]/step));t=np.linspace(0,s[-1],k+1);return np.stack([np.interp(t,s,p[:,i]) for i in range(3)],1)
road=np.ones((n,n),bool)
for e in E.values():
    q=samp(e['points'],.7);road[np.round(q[:,2]).astype(int)+O,np.round(q[:,0]).astype(int)+O]=False
R=nd.distance_transform_edt(road)
SK=skeletonize(S)&(R>6.5);l,c=nd.label(SK,np.ones((3,3)));
pix=set(map(tuple,np.argwhere(SK)));nb=lambda p:[(p[0]+a,p[1]+b) for a in(-1,0,1) for b in(-1,0,1) if (a or b) and (p[0]+a,p[1]+b) in pix]
def lines():
    """graph of the skeleton: junction blobs and the lines between them"""
    J={p for p in pix if len(nb(p))>2};lab={};V=[]
    for p in J:
        if p in lab:continue
        st=[p];lab[p]=len(V);mem=[p]
        while st:
            for q in nb(st.pop()):
                if q in J and q not in lab:lab[q]=len(V);st.append(q);mem.append(q)
        V.append(np.mean(mem,0))
    L=[];seen=set()
    starts=[(p,q) for p in J for q in nb(p) if q not in J]+[(None,p) for p in pix if len(nb(p))<=1 and p not in J]
    for a,q in starts:
        if q in seen:continue
        path=[q];seen.add(q);prev=a;end=None
        while True:
            c=[r for r in nb(path[-1]) if r!=prev and r not in seen and r not in J];j=[r for r in nb(path[-1]) if r in J and (r!=a or len(path)>3) and (a is None or lab[r]!=lab[a] or len(path)>6)]
            if j:end=lab[j[0]];break
            if not c:break
            prev=path[-1];path.append(c[0]);seen.add(c[0])
        L.append([None if a is None else lab[a],end,path])
    return V,L
for it in range(3):     # cut stubs shorter than 14
    V,L=lines();cut=0
    for a,b,p in L:
        if (a is None)!=(b is None) and len(p)<14:
            pix.difference_update(p);cut+=1
    print('stubs cut',cut)
    if not cut:break
V,L=lines();nid=max(N)+1;eid=max(E)+1;VN={}
def node(x,z,y):
    global nid
    N[nid]=dict(id=nid,x=round(float(x),1),y=round(float(y),1),z=round(float(z),1),degree=0,component=1);nid+=1;return nid-1
def hy(z,x):
    a=T[int(z)-2:int(z)+3,int(x)-2:int(x)+3];a=a[a>0];return float(np.median(a)) if len(a) else float(H[int(z),int(x)])
PE=[]
for a,b,p in L:
    if len(p)<6 and (a is None or b is None):continue
    q=np.array(p,float)
    if a is not None:q=np.concatenate([[V[a]],q])
    if b is not None:q=np.concatenate([q,[V[b]]])
    if len(q)<3:continue
    s=q.copy();pad=min(len(q)-1,12);x=np.concatenate([2*q[0]-q[pad:0:-1],q,2*q[-1]-q[-2:-pad-2:-1]]);s=nd.gaussian_filter1d(x,3,axis=0)[pad:pad+len(q)];s[0],s[-1]=q[0],q[-1]
    y=nd.gaussian_filter1d(nd.median_filter(np.array([hy(*v) for v in q]),9,mode='nearest'),3,mode='nearest');P=np.stack([s[:,1]-O,y,s[:,0]-O],1);ends=[]
    for v,i in((a,0),(b,-1)):
        if v is None:ends.append(node(P[i,0],P[i,2],P[i,1]))
        else:
            if v not in VN:VN[v]=node(V[v][1]-O,V[v][0]-O,P[i,1])
            ends.append(VN[v])
    PE.append([ends[0],ends[1],P])
def deg():
    d=defaultdict(int)
    for a,b,_ in PE:d[a]+=1;d[b]+=1
    return d
# loose ends: onto a road within 16 blocks, or on to another path end
def line(p,q,k=None):t=np.linspace(0,1,max(2,int(math.dist(p[::2],q[::2]))+1))[:,None];return (np.array(p)*(1-t)+np.array(q)*t)
joined=0;split=defaultdict(list)
for pe in PE:
    for i,k in((0,0),(-1,1)):
        nd_=N[pe[k]]
        if deg()[pe[k]]!=1:continue
        p=pe[2][i];u=p-pe[2][min(8,len(pe[2])-1) if i==0 else -min(9,len(pe[2]))];u=u[[0,2]]/(np.hypot(u[0],u[2])+1e-9);best=None
        for e in E.values():
            if e['kind']=='highway' or e.get('carriageway'):continue
            q=np.array(e['points'],float)
            if q[:,0].min()>p[0]+16 or q[:,0].max()<p[0]-16 or q[:,2].min()>p[2]+16 or q[:,2].max()<p[2]-16:continue
            q=samp(q,.5);v=q[:,[0,2]]-p[[0,2]];d=np.hypot(*v.T);c=d-6*((v@u)/(d+1e-9));j=int(c.argmin())
            if d[j]<16 and (v[j]@u)/(d[j]+1e-9)>.3 and abs(q[j,1]-p[1])<5 and (best is None or c[j]<best[0]):best=(c[j],e['id'],q[j])
        if best:
            _,ei,q=best;m=None
            for t,w_ in split[ei]:
                if math.dist(t[::2],q[::2])<5:m=w_
            for w_ in(E[ei]['from'],E[ei]['to']):
                if math.dist((N[w_]['x'],N[w_]['z']),q[::2])<6:m=w_
            if m is None:m=node(q[0],q[2],q[1]);split[ei].append((q,m))
            N.pop(pe[k]);pe[k]=m;g_=line(p,[N[m]['x'],N[m]['y'],N[m]['z']])[1:];pe[2]=np.concatenate([g_[::-1],pe[2]]) if i==0 else np.concatenate([pe[2],g_]);joined+=1
D_=deg();loose=[(pe,k) for pe in PE for k in(0,1) if D_[pe[k]]==1 and pe[k] in N and not any(pe[k]==m for v in split.values() for _,m in v) and pe[k]>=max(q for e in E.values() for q in(e['from'],e['to']))];gaps=0
C=[]
for a in range(len(loose)):
    for b in range(a):
        (x,i),(y,j)=loose[a],loose[b]
        if x is y:continue
        p,q=x[2][0 if i==0 else -1],y[2][0 if j==0 else -1];d=math.dist(p[::2],q[::2])
        if d<26 and abs(p[1]-q[1])<5:
            def out(e,k):w_=e[2] if k==0 else e[2][::-1];v=w_[0]-w_[min(8,len(w_)-1)];return v[[0,2]]/(np.hypot(v[0],v[2])+1e-9)
            t=(q-p)[[0,2]]/(d+1e-9)
            if d<5 or (out(x,i)@t>.5 and -(out(y,j)@t)>.5):C.append((d,a,b))
used=set()
for d,a,b in sorted(C):
    if a in used or b in used:continue
    used|={a,b};(x,i),(y,j)=loose[a],loose[b];PE.append([x[i],y[j],line(x[2][0 if i==0 else -1],y[2][0 if j==0 else -1])]);gaps+=1
# paths of other material, read off the map: snow path to the observatory and the lodge, and the way up to the hill house
def hand(P):
    P=samp([[x,0,z] for x,z in P],1.);P[:,1]=nd.gaussian_filter1d(nd.median_filter(np.array([hy(z+O,x+O) for x,_,z in P]),9,mode='nearest'),3,mode='nearest');Q=P.copy();Q[:,[0,2]]=nd.gaussian_filter1d(P[:,[0,2]],2.5,axis=0,mode='nearest');Q[0],Q[-1]=P[0],P[-1];r=[]
    for v in(P[0],P[-1]):
        d,m=min((math.dist((N[m]['x'],N[m]['z']),v[::2]),m) for a,b,_ in PE for m in(a,b))
        if d>=5:
            R_=[]
            for e in E.values():
                if e['kind']=='highway':continue
                t=samp(e['points'],.5);h_=np.hypot(t[:,0]-v[0],t[:,2]-v[2]);j=int(h_.argmin());R_.append((float(h_[j]),e['id'],t[j]))
            d,ei,q=min(R_,key=lambda t:t[0])
            if d<5:m=node(q[0],q[2],q[1]);split[ei].append((q,m))
            else:m=node(v[0],v[2],v[1])
        r.append(m)
    PE.append([r[0],r[1],Q]);return r
PE=[pe for pe in PE if not(4100<pe[2][:,0].min() and pe[2][:,0].max()<4285 and 1190<pe[2][:,2].min() and pe[2][:,2].max()<1315)]     # zoo, redrawn below
hand([(2784,790),(2783.5,800),(2782,813),(2776,820),(2768,821)]);hand([(2768,821),(2760,818),(2755,813)]);hand([(2768,821),(2770,831),(2777,838),(2793,834),(2806,837),(2815,843),(2848,843),(2858,835)]);hand([(2891,824.5),(2899,822),(2906,819.5),(2917,821),(2923,817.5),(2926,813),(2926.5,805),(2928,798)])
hand([(3126,392),(3138,394),(3142,399),(3142,410),(3137,424),(3133,425.5)])
for P in([(4120,1165),(4126,1169),(4131,1175),(4133,1184),(4136,1194),(4135,1202)],[(4135,1202),(4132.5,1210),(4131,1219),(4137.5,1227.5),(4142.5,1236),(4149,1245),(4152.5,1251),(4160,1260),(4169,1265)],
 [(4135,1202),(4129,1201),(4121,1201),(4111,1202),(4107,1208),(4108,1215),(4115,1224),(4122,1232.5),(4127.5,1240),(4130.5,1251),(4135.5,1262.5),(4141,1269),(4147,1276),(4156,1283.5),(4163,1290),(4170,1293.5)],
 [(4184,1255),(4176,1261),(4169,1265)],[(4169,1265),(4176,1276),(4175,1285),(4170,1293.5)],[(4170,1293.5),(4183,1294),(4192,1291),(4205,1288),(4218,1286.5)],
 [(4218,1286.5),(4222,1278),(4227,1272),(4227.5,1256),(4229,1252),(4236,1250.5),(4245,1251.5),(4256,1254.5),(4262,1264),(4264,1271),(4269,1285),(4275,1295),(4270,1303),(4254,1300),(4239,1300),(4228,1304),(4222,1301),(4221,1293),(4218,1286.5)]):hand(P)
# keep groups that reach a road and are worth having
par={}
def f(v):
    par.setdefault(v,v)
    while par[v]!=v:v=par[v]
    return v
for a,b,_ in PE:par[f(a)]=f(b)
RN={m for v in split.values() for _,m in v}|{q for e in E.values() for q in(e['from'],e['to'])};ln=defaultdict(float);hit=set()
for a,b,P in PE:
    ln[f(a)]+=len(P)
    if a in RN or b in RN:hit.add(f(a))
BAD=[(2340,4530,2680,4990),          # race track verge; then planting beds and a highway median, all looked at
(1990,3450,2040,3500),(2440,3900,2500,3945),(2010,2660,2040,2810),(3230,3915,3295,3945),(3225,4785,3295,4825),(2895,3560,2940,3620),(3500,4645,3550,4680),(3525,4830,3550,4915),(1660,1030,1715,1070)]
keep=[pe for pe in PE if f(pe[0]) in hit and ln[f(pe[0])]>=45 and not any(x0<pe[2][0,0]<x1 and z0<pe[2][0,2]<z1 for x0,z0,x1,z1 in BAD)]
print('joined to roads',joined,'gaps closed',gaps,'kept',len(keep),'pieces',round(sum(len(p) for *_,p in keep)),'blocks; unattached groups',[(round(v),) for k,v in sorted(ln.items(),key=lambda t:-t[1]) if k not in hit][:12])
grp=defaultdict(list)
for a,b,P in PE:
    if f(a) not in hit:grp[f(a)].append(P)
for k,v in sorted(grp.items(),key=lambda t:-ln[t[0]])[:24]:
    q=np.concatenate(v);print('alone',round(ln[k]),q[:,[0,2]].min(0).astype(int).tolist(),q[:,[0,2]].max(0).astype(int).tolist(),'y',int(np.median(q[:,1])))
json.dump([P.tolist() for v in grp.values() for P in v],open('work/alone.json','w'))
def rdp(p,eps=.3):
    k=[0,len(p)-1];st=[(0,len(p)-1)]
    while st:
        a,b=st.pop()
        if b-a<2:continue
        d=p[b]-p[a];l=np.hypot(d[0],d[2]);v=p[a:b+1]-p[a];r=abs(v[:,0]*d[2]-v[:,2]*d[0])/l if l else np.hypot(v[:,0],v[:,2]);r=np.maximum(r,abs(v[:,1]-np.linspace(0,d[1],len(v)))*.3);i=int(r.argmax())
        if r[i]>eps:k.append(a+i);st+=[(a,a+i),(a+i,b)]
    return p[sorted(set(k))]
def put(i,a,b,P,like):
    q=[[round(float(c),1) for c in v] for v in P];
    for j,m in((0,a),(-1,b)):q[j]=[N[m]['x'],N[m]['y'] if j else N[m]['y'],N[m]['z']]
    E[i]=dict(like,id=i,points=q,length=round(sum(math.dist(u[::2],v[::2]) for u,v in zip(q,q[1:])),1));E[i]['from'],E[i]['to']=a,b
us={m for a,b,_ in keep for m in(a,b)}
for ei,v in split.items():       # cut the roads where paths meet them
    v=[(q,m) for q,m in v if m in us]
    if not v:continue
    e=E[ei];q=samp(e['points'],.5);c=sorted((int(np.hypot(q[:,0]-t[0],q[:,2]-t[2]).argmin()),m) for t,m in v);c=[(0,e['from'])]+c+[(len(q)-1,e['to'])]
    for j,((i0,a),(i1,b)) in enumerate(zip(c,c[1:])):
        put(ei if j==0 else eid,a,b,rdp(q[i0:i1+1],.15),e);eid+=j>0
for a,b,P in keep:
    q=np.round(P[:,[2,0]]).astype(int)+O;W_=nd.distance_transform_edt(S[q[:,0].min()-9:q[:,0].max()+10,q[:,1].min()-9:q[:,1].max()+10]);wd=float(np.median(W_[q[:,0]-q[:,0].min()+9,q[:,1]-q[:,1].min()+9]))*2
    put(eid,a,b,rdp(P),dict(kind='path',carriageway=None,surface='path',width=round(max(wd,2)),inferred=None,oneway=False,blocks=None));eid+=1
u={m for e in E.values() for m in(e['from'],e['to'])};comp={}
g['edges']=list(E.values());g['nodes']=[q for i,q in N.items() if i in u];json.dump(g,open(sys.argv[2],'w'),separators=(',',':'))
