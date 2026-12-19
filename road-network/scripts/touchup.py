"""touchup.py pre|post IN OUT: spots read block by block.  pre: wrong joins and the corner under the tram.  post: roads go round islands, never through them."""
import json,sys,math,numpy as np
from scipy.ndimage import gaussian_filter1d,median_filter
WM=np.load('work/world.npz');WM={k:WM[k] for k in WM.files};g=json.load(open(sys.argv[2]));E={e['id']:e for e in g['edges']};N={n['id']:n for n in g['nodes']}
def samp(p,step=.5):
    p=np.array(p,float);s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];n=max(1,round(s[-1]/step));t=np.linspace(0,s[-1],n+1);return np.stack([np.interp(t,s,p[:,i]) for i in range(3)],1)
def rdp(p,eps=.15):
    k=[0,len(p)-1];st=[(0,len(p)-1)]
    while st:
        a,b=st.pop()
        if b-a<2:continue
        d=p[b]-p[a];l=np.hypot(d[0],d[2]);v=p[a:b+1]-p[a];r=abs(v[:,0]*d[2]-v[:,2]*d[0])/l if l else np.hypot(v[:,0],v[:,2]);i=int(r.argmax())
        if r[i]>eps:k.append(a+i);st+=[(a,a+i),(a+i,b)]
    return p[sorted(set(k))]
def setp(e,p):
    p=np.array(p,float);e['points']=[[round(float(c),1) for c in q] for q in p]
    for j,k in((0,'from'),(-1,'to')):e['points'][j][0],e['points'][j][2]=N[e[k]]['x'],N[e[k]]['z']
    e['length']=round(sum(math.dist(a[::2],b[::2]) for a,b in zip(e['points'],e['points'][1:])),1)
def soft(P,k=3):
    for _ in range(k):P=[P[0]]+[[.75*a+.25*b for a,b in zip(p,q)] if h==0 else [.25*a+.75*b for a,b in zip(p,q)] for p,q in zip(P,P[1:]) for h in(0,1)]+[P[-1]]
    return P
def node(x,y,z):i=max(N)+1;N[i]=dict(id=i,x=round(float(x),1),y=round(float(y),1),z=round(float(z),1),degree=0,component=0);return i
def road(a,b,P,like,**k):e=dict(like,**{'id':max(E)+1,'from':a,'to':b,'inferred':None},**k);e.pop('proven',None);E[e['id']]=e;setp(e,[[N[a]['x'],N[a]['y'],N[a]['z']]]+P+[[N[b]['x'],N[b]['y'],N[b]['z']]]);return e
def move(i,x,z):
    for e in E.values():
        for j,k in((0,'from'),(-1,'to')):
            if e[k]==i:e['points'][j][0],e['points'][j][2]=x,z
    N[i]['x'],N[i]['z']=x,z
def split(i,x,z):
    """cut road i at its point nearest (x,z); returns the node"""
    e=E[i];q=samp(e['points']);j=int(np.hypot(q[:,0]-x,q[:,2]-z).argmin())
    if j<6:return e['from']
    if j>len(q)-7:return e['to']
    n=node(q[j,0],q[j,1],q[j,2]);f=dict(e,id=max(E)+1);E[f['id']]=f;f['from']=n;b=e['to'];e['to']=n;setp(f,rdp(q[j:]));setp(e,rdp(q[:j+1]));return n
if sys.argv[1]=='pre':
    E.pop(1371)                                        # second guess at a street that is already there
    like=dict(E[1163]);y=74
    for i in(1164,441,966,1162):E.pop(i)               # corner under the tram at (3505,3795)
    move(603,3506.5,3787);move(606,3492.4,3798);move(639,3515.5,3812);t=node(3515.5,y,3797)
    e=E[967];P=[q for q in e['points'] if abs(q[0]-N[639]['x'])>18];setp(e,([[3515.5,y,3812],[3505,y,3816]]+P) if e['from']==639 else (P+[[3505,y,3816],[3515.5,y,3812]]))
    road(606,t,[[3508,y,3798]],dict(like,width=7));road(t,640,[],dict(like,width=5));road(t,639,[],dict(like,width=5));road(639,640,[[3522,y,3810.5],[3529,y,3808],[3536,y,3804.5]],like)
else:
    e=E[1085];P=[q for q in e['points'] if q[0]>4064];w=[[3987,68,578],[4064,68,578]]
    move(30,3982,579);end=[[3982,68,579]];setp(e,P+w[::-1]+end if e['to']==30 else end+w+P)
    # airport: the runway is not a road; the road ends at the airport gate, and the car park has its own aisles
    for i in(26,1025,1128):E.pop(i)
    like=dict(E[755],width=6);y=69;a,b,c=node(1773.5,y,784),node(1773.5,y,716.5),node(1783,y,720)
    road(49,a,[[1773,y,795]],like);road(a,b,[],like);road(b,c,[[1778,y,718]],like);road(a,b,[[1746.5,y,784],[1744,y,781.5],[1744,y,719],[1746.5,y,716.5]],like)
    # broken tarmac into the ruined town in the west
    e=E[274];o=e['to'] if e['from']==51 else e['from'];move(o,1592,671);P=[[1700,811.3],[1590,811.3],[1583,808],[1578.8,801],[1577.5,790],[1577.5,760],[1575.5,752.5],[1570,749],[1557,750.5],[1551,748.5],[1548.5,742],[1548.5,690],[1551,680.5],[1558,675.5],[1575,674]]
    y0=WM['h'];P=[[x,float(y0[int(z)+500,int(x)+500]),z] for x,z in P];P=[[N[51]['x'],N[51]['y'],N[51]['z']]]+P+[[1592,float(y0[1171,2092]),671]];N[o]['y']=P[-1][1];setp(e,P if e['from']==51 else P[::-1])
    # main street at x 3780
    move(31,3780,591.5);move(28,3780,551.5);e=E[1109];setp(e,[e['points'][0],e['points'][-1]])
    e=E[849];P=[q for q in e['points'] if q[2]<527];end=[[3780,64,551.5]];setp(e,end+P if e['from']==28 else P+end)
    e=E[948];P=[q for q in e['points'] if q[2]>600];end=[[3780,68,591.5]];setp(e,P+end if e['to']==31 else end+P)
    # tram boulevard: turnaround under the highway, so its last stretch is one-way too
    a,b=E[1451],E[1452]
    for e,n,x in((a,800,4312),(b,817,4311)):
        move(n,x,N[n]['z']);e['oneway']=True
    if a['to']==800:a['from'],a['to']=a['to'],a['from'];a['points']=a['points'][::-1]
    if b['from']==817:b['from'],b['to']=b['to'],b['from'];b['points']=b['points'][::-1]
    road(817,800,[[4314.5,72,4160],[4317,72,4156],[4317.5,72,4148],[4316,72,4144]],a,oneway=True)
    # stadium loop: two separate carriageways, measured on the asphalt
    K=abs(WM['c'].astype(int)-[82,88,92]).max(-1)<22
    def lane(g_,reach=5):
        q=samp([[x,0,z] for x,z in g_],1)[:,[0,2]]
        for sm in(6,4):
            t=np.gradient(q,axis=0);t/=np.hypot(*t.T)[:,None];v=np.stack([-t[:,1],t[:,0]],1);o=np.arange(-reach-4,reach+4.1,.5);X=q[:,None]+v[:,None]*o[None,:,None];k=K[np.round(X[...,1]).astype(int)+500,np.round(X[...,0]).astype(int)+500].astype(float);k=gaussian_filter1d(gaussian_filter1d(k,4,axis=0),4,axis=1);f=k[:,8:-8];z=o[8:-8][f.argmax(1)];ok=f.max(1)>.45
            z[0]=z[-1]=0;ok[0]=ok[-1]=True;z=np.interp(np.arange(len(z)),np.nonzero(ok)[0],z[ok]);z=median_filter(z,15,mode='nearest');q=q+v*gaussian_filter1d(z,sm)[:,None]
        u=(q[:,0]>4690)&(q[:,0]<4745)&(q[:,1]<3660)      # under the highway: straight on
        if u.any():
            j=np.nonzero(u)[0];q[j]=np.stack([np.linspace(q[j[0],c],q[j[-1],c],len(j)) for c in(0,1)],1)
        return q
    arc=lambda r,a0,a1:[(4790.5+r*math.cos(math.radians(t)),3722.5+r*math.sin(math.radians(t))) for t in np.arange(a0,a1,3 if a1>a0 else -3)]
    e=E[327];old=[q for q in (e['points'] if e['from']==644 else e['points'][::-1]) if q[0]<4765 and q[2]>3703]+[(4700.8,82,3697)]
    P=lane([(4671,3643.5),(4700,3640),(4727,3637)]+arc(90.5,-112,100)+[(q[0],q[2]) for q in old])
    e=E[721];out=[(q[0],q[2]) for q in (e['points'] if e['from']==742 else e['points'][::-1]) if q[0]<4780]
    Q=lane(out+[(4795,3827.5),(4815,3821)]+arc(103,64,-112)+[(4727,3627),(4700,3631.5),(4669.5,3634.5)])
    ya,yb=N[534]['y'],N[548]['y'];lk=dict(E[327],width=8,oneway=True)
    h=lambda q,a,b:[[float(x),float(np.interp(i/len(q),[0,.2,.6,1],[a[0],a[1],a[2],a[3]])),float(z)] for i,(x,z) in enumerate(q)]
    for i in(327,382,721,1186,1187):E.pop(i)
    road(534,548,h(P,(72,72.5,76.5,82),0)[2:-2:3],lk);road(742,527,h(Q,(71.4,73,76,72),0)[2:-2:3],lk)
    # park drives under the trees, read from the blocks: lanes either side of a planted strip
    y=72;T3=lambda L:soft([[x,y,z] for x,z in L]);lk=dict(E[1151],width=3,oneway=False);one=dict(lk,oneway=True)
    t=split(1151,4158,1160);f_=node(4158,y,1168);p_=node(4179,y,1249);road(t,f_,[],dict(lk,width=6))
    road(f_,p_,T3([(4155.3,1173),(4155,1206),(4156.5,1218),(4158.7,1226),(4162,1233),(4166,1240),(4170,1246),(4174.5,1249.5)]),one)
    road(p_,f_,T3([(4177.5,1243),(4173.5,1237),(4168.8,1229),(4166,1222),(4163,1214),(4161,1205),(4161,1173)]),one)
    road(p_,p_,T3([(4184,1241),(4190,1236),(4196,1239),(4201,1245),(4202,1250),(4196,1257),(4190,1261.5),(4185,1257)]),one)
    e=E[1148];a=e['to'] if e['from']==118 else e['from'];move(a,4296,1233);q_,b=node(4303,y,1286),node(4292,y,1254);lk=dict(E[1148],oneway=False,width=6);one=dict(lk,width=4,oneway=True)
    road(a,b,T3([(4293.5,1237),(4292,1243)]),lk);road(a,q_,T3([(4325,1233),(4335,1235),(4341,1241),(4341,1273),(4337,1280),(4327,1284)]),lk)
    road(b,q_,T3([(4290.5,1262),(4291,1284),(4293,1292),(4293.5,1311),(4297,1316),(4300.8,1311),(4301.3,1292)]),one);road(q_,b,T3([(4300,1279),(4299.5,1265),(4296,1257.5)]),one)
    # town centre: the four dirt roads run on to the ring round the plaza, and an outer lane links north and east
    for i,(x,z) in {451:(1300.3,2073),471:(1265.5,2038.3),611:(1300.2,2004.5),820:(1334.5,2038.3)}.items():
        e=E[i];n=min((e['from'],e['to']),key=lambda n:math.dist((N[n]['x'],N[n]['z']),(1300,2038)));old=[N[n]['x'],N[n]['y'],N[n]['z']];N[n]['x'],N[n]['y'],N[n]['z']=x,69,z
        e['points'][0 if e['from']==n else -1]=[x,69,z];e['points'].insert(1 if e['from']==n else len(e['points'])-1,old);setp(e,e['points'])
    a,b=split(611,1300,1953),split(820,1391,2038);road(a,b,[[1311,69,1953],[1325,70,1955],[1343,70,1962],[1359,70,1972],[1371,70,1984],[1377,70,1995],[1379,70,2009],[1383,70,2021],[1389,70,2030]],dict(E[611],width=6))
    # centre x, z, radius of the driving line round the island
    for cx,cz,r in((3630,491,7),(3686,551,4.5),(4138,821.5,5.5),(1756,1064,6),(1886,1064,6),(4203,821,9),(4076,821,8.5),(3979.5,582,5.5),(3231.5,3950.5,4.5),(1300.3,2038.3,35.3)):
        c=np.array([cx,cz],float);ring=[];arms=[]
        for e in list(E.values()):
            if e['kind']=='highway':continue
            q=samp(e['points']);d=np.hypot(q[:,0]-cx,q[:,2]-cz)
            if d.min()>r+8:continue
            if d.max()<r+7.5 and e['length']<40:ring.append(e)
        gone={n for e in ring for n in(e['from'],e['to'])}
        for e in list(E.values()):
            if e in ring or e['kind']=='highway':continue
            for s,k in((1,'from'),(-1,'to')):
                n=N[e[k]];dn=math.dist((n['x'],n['z']),c)
                if dn<r or (e[k] in gone and dn<r+8):arms.append((e,s,k))
        assert arms,(cx,cz)
        for e in ring:E.pop(e['id'])
        y=float(np.mean([N[e[k]]['y'] for e,s,k in arms]));V=[]
        for e,s,k in arms:
            q=samp(e['points'])[::s];d=np.hypot(q[:,0]-cx,q[:,2]-cz);i=int(np.nonzero(d<=r)[0].max())+1 if (d<=r).any() else 0
            q=q[i:] if len(q)-i>=2 else q[-2:]
            u=q[0,[0,2]]-c;u/=np.hypot(*u);a=math.atan2(u[1],u[0]);m=None
            for v in V:
                if abs(math.remainder(v[0]-a,2*math.pi))*r<3:m=v
            if m is None:m=(a,node(cx+r*u[0],y,cz+r*u[1]));V.append(m)
            e[k]=m[1];p=np.concatenate([[[N[m[1]]['x'],y,N[m[1]]['z']]],q]);setp(e,rdp(p)[::s])
        like=dict(arms[0][0],width=5,oneway=False);V.sort(key=lambda v:-v[0])      # angle falls = anticlockwise on the map (north up)
        for j,(a,n) in enumerate(V):
            b,m=V[(j+1)%len(V)];sw=(a-b)%(2*math.pi) or 2*math.pi;t=np.linspace(0,sw,max(4,int(sw*r/1.5)+1))[1:-1]
            road(n,m,[[cx+r*math.cos(a-h),y,cz+r*math.sin(a-h)] for h in t],like,oneway=True,roundabout=True)
        print('island',cx,cz,'roads in',len(V))
    move(684,2992,3901)                                # splitter island at x 2982-2992, z 3904-3909: pass north of it
    for e in E.values():
        for s_,k in((1,'from'),(-1,'to')):
            if e[k]==684:
                q=samp(e['points'])[::s_];f=q[np.hypot(q[:,0]-2992,q[:,2]-3901)>16]
                if len(f) and f[0,0]<2985 and f[0,2]>3897:
                    y=q[0,1];setp(e,rdp(np.concatenate([[q[0],[2981,y,3901.5]],f]))[::s_])
    # the big roundabouts were already rings: give them a direction too
    import re
    RB=[tuple(map(float,re.findall(r'-?[\d.]+',t.replace('np.float64','')))) for t in re.findall(r'\((\d+, \d+, np\.float64\([\d.]+\), np\.float64\([\d.]+\))\)',[l for l in open('work/log.txt') if l.startswith('roundabouts')][0])]
    for x,z,r,*_ in RB:
        k=0
        for e in E.values():
            q=samp(e['points'])
            if e['kind']=='highway' or e.get('roundabout') or abs(np.hypot(q[:,0]-x,q[:,2]-z)-r).max()>3.5 or e['length']<3:continue
            v=q[:-1,[0,2]]-[x,z];d=np.diff(q[:,[0,2]],axis=0)
            if (v[:,0]*d[:,1]-v[:,1]*d[:,0]).sum()>0:e['from'],e['to']=e['to'],e['from'];e['points']=e['points'][::-1]
            e['oneway']=True;e['roundabout']=True;k+=1
        print('roundabout',x,z,r,'pieces',k)
u={n for e in E.values() for n in(e['from'],e['to'])};g['edges']=list(E.values());g['nodes']=[n for i,n in N.items() if i in u];json.dump(g,open(sys.argv[3],'w'),separators=(',',':'))
