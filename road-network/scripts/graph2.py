"""Mask -> centreline graph -> roads.json"""
import numpy as np,sys,json,math
from collections import defaultdict,Counter
from scipy import ndimage as nd
from scipy.spatial import cKDTree
from skimage.morphology import skeletonize
from skimage.draw import polygon
W=sys.argv[1]; z=np.load(W+'/work/mask.npz'); m=z['m'].copy();H=z['H'];C=z['C'];O=500
CL={1:'paved',2:'bridge',3:'paved-north',4:'unpaved'}
# explicit non-roads (world x,z)
EXCL={'airfield':[(2165,5240),(2080,5490),(3060,5830),(3150,5590),(3040,5455),(2835,5400),(2815,5345),(2500,5255)],
      'kart track':[(2022,3745),(2160,3745),(2160,3932),(2022,3932)]}
for p in EXCL.values():
    r,c=polygon([b+O for a,b in p],[a+O for a,b in p],m.shape); m[r,c]=False
from skimage.draw import line as _ln
HW=json.load(open(W+'/work/highway.json')); band=np.zeros_like(m); YH=np.zeros(m.shape,np.int16)
for r in HW.values():
    A_,B_=[np.array(r[k]) for k in('left','right')]
    for a,b in zip(A_,B_):
        u=np.array([a[0]-b[0],a[2]-b[2]]);u/=np.hypot(*u)
        n_=int(np.hypot(a[0]-b[0],a[2]-b[2])+13)
        for t in np.arange(0,n_,.5):
            x=b[0]-u[0]*6.5+u[0]*t;q=b[2]-u[1]*6.5+u[1]*t;i,j=int(round(q))+O,int(round(x))+O
            band[i,j]=True;YH[i,j]=round(a[1])
band=nd.binary_closing(band,np.ones((3,3)))
ii=nd.distance_transform_edt(YH==0,return_distances=False,return_indices=True);YH=YH[ii[0],ii[1]]
m0=m.copy();m&=~(band&(abs(H-YH)<=4))
nb_=nd.binary_dilation(band,np.ones((3,3)),iterations=12);m=np.where(nb_,nd.binary_opening(m,np.hypot(*np.ogrid[-2:3,-2:3])<=2),m)
_r,_c=polygon([q+O for x,q in [(4070,1172),(4088,1153),(4096,1165),(4078,1184)]],[x+O for x,q in [(4070,1172),(4088,1153),(4096,1165),(4078,1184)]],m.shape);m[_r,_c]=False  # ramp is hand-traced
for x0,x1,z0,z1 in [(4662,4701,3622,3652),(4184,4216,4316,4345),(3298,3346,5303,5370),(3285,3495,5738,5800)]: m[z0+O:z1+O,x0+O:x1+O]=False  # slivers at highway ends, car lot, ship
_r,_c=polygon([q+O for x,q in [(2940,5138),(2981,5138),(2981,5183),(2940,5176)]],[x+O for x,q in [(2940,5138),(2981,5138),(2981,5183),(2940,5176)]],m.shape);m[_r,_c]=False  # car park
_l,_n=nd.label(m,np.ones((3,3)));_a=np.bincount(_l.ravel());_a[0]=0;m=(_a>=260)[_l]
dt=nd.distance_transform_edt(m); sk=skeletonize(m)
P=set(zip(*map(lambda a:a.tolist(),np.nonzero(sk))))
N8=[(0,1),(1,0),(0,-1),(-1,0),(1,1),(1,-1),(-1,1),(-1,-1)]
def nbrs(p):
    o=[(p[0]+a,p[1]+b) for a,b in N8[:4]]; o=[q for q in o if q in P]
    for a,b in N8[4:]:
        q=(p[0]+a,p[1]+b)
        if q in P and (p[0]+a,p[1]) not in P and (p[0],p[1]+b) not in P: o.append(q)
    return o
NB={p:nbrs(p) for p in P}
nodes={};edges={};adj=defaultdict(set);nid=0;eid=0
def add_node(p):
    global nid; nid+=1; nodes[nid]=tuple(map(float,p)); return nid
def add_edge(a,b,pts,inf=None):
    global eid; eid+=1; edges[eid]=dict(a=a,b=b,p=[tuple(map(float,q)) for q in pts],inf=inf); adj[a].add(eid);adj[b].add(eid);return eid
def rm(e): d=edges.pop(e);adj[d['a']].discard(e);adj[d['b']].discard(e);return d
def deg(n): return sum((edges[e]['a']==n)+(edges[e]['b']==n) for e in adj[n])
pn={p:add_node(p) for p in P if len(NB[p])!=2}; seen=set()
for p in pn:
    for q in NB[p]:
        if (p,q) in seen: continue
        path=[p,q]
        while path[-1] not in pn:
            path.append(next(r for r in NB[path[-1]] if r!=path[-2]))
        seen.add((p,q));seen.add((path[-1],path[-2])); add_edge(pn[p],pn[path[-1]],path)
used={tuple(map(int,q)) for e in edges.values() for q in e['p']}
for p in P: # pure loops
    if p in used or p in pn: continue
    path=[p,NB[p][0]]
    while path[-1]!=p: path.append(next(r for r in NB[path[-1]] if r!=path[-2]))
    used.update(path); n=add_node(p); add_edge(n,n,path)
L=lambda pts:sum(math.dist(a,b) for a,b in zip(pts,pts[1:]))
def wid(p): return 2*dt[min(max(int(round(p[0])),0),dt.shape[0]-1),min(max(int(round(p[1])),0),dt.shape[1]-1)]
def ewid(e): return float(np.median([wid(q) for q in edges[e]['p']]))
def ht(p):
    i,j=int(round(p[0])),int(round(p[1])); return int(H[i,j])
def merge2():
    for n in list(nodes):
        if deg(n)==0: adj.pop(n,None); nodes.pop(n); continue
        if deg(n)==2 and len(adj[n])==2:
            e,f=tuple(adj[n])
            if edges[e]['inf'] or edges[f]['inf']: continue
            E,F=rm(e),rm(f); p=E['p'] if E['b']==n else E['p'][::-1]; q=F['p'] if F['a']==n else F['p'][::-1]
            add_edge(E['a'] if E['b']==n else E['b'],F['b'] if F['a']==n else F['a'],p+q[1:]); nodes.pop(n);adj.pop(n)
def prune():
    k=0
    for e in list(edges):
        d=edges.get(e)
        if not d or d['inf'] or d['a']==d['b']: continue
        da,db=deg(d['a']),deg(d['b'])
        if (da==1)!=(db==1):
            j=d['b'] if da==1 else d['a']
            if L(d['p'])<max(10,.5*wid(nodes[j])+1.0*min(ewid(e),30)+4): rm(e);k+=1
    return k
def contract():
    k=0
    for e in sorted(edges,key=lambda e:L(edges[e]['p'])):
        d=edges.get(e)
        if not d or d['a']==d['b'] or deg(d['a'])<3 or deg(d['b'])<3 : continue
        if L(d['p'])<max(6,.6*max(wid(nodes[d['a']]),wid(nodes[d['b']]))):
            a,b=d['a'],d['b'];rm(e);k+=1
            c=tuple((u+v)/2 for u,v in zip(nodes[a],nodes[b])); nodes[a]=c
            for f in list(adj[b]):
                F=edges[f]
                if F['a']==b:F['a']=a
                if F['b']==b:F['b']=a
                adj[a].add(f)
            adj.pop(b);nodes.pop(b)
            for f in list(adj[a]):
                F=edges[f]
                if F['a']==a:F['p'][0]=c
                if F['b']==a:F['p'][-1]=c
                if F['a']==F['b'] and L(F['p'])<40: rm(f)
    return k
merge2()
for _ in range(8):
    k=prune();merge2();k+=contract();merge2()
    if not k:break
print('raw graph',len(nodes),len(edges))
from scipy.ndimage import gaussian_filter1d
RAW=np.load(W+'/work/world.npz')['h']
X=lambda p:[round(p[1]-O),ht(p),round(p[0]-O)]
HY={}   # heights for highway edges: eid -> list
def comps():
    s={};out=[]
    for n in nodes:
        if n in s: continue
        st=[n];s[n]=1;c=[]
        while st:
            x=st.pop();c.append(x)
            for e in adj[x]:
                for y in(edges[e]['a'],edges[e]['b']):
                    if y not in s:s[y]=1;st.append(y)
        out.append(c)
    return out
def sweep():
    for n in [n for n in nodes if not deg(n)]: nodes.pop(n);adj.pop(n,None)
for cc in comps():
    es={e for n in cc for e in adj[n]}; hs=[ht(q) for e in es for q in edges[e]['p']]
    if hs and np.median(hs)>112: [rm(e) for e in es]
sweep()
def unit(a,b):
    l=math.dist(a,b) or 1;return((b[0]-a[0])/l,(b[1]-a[1])/l)
# 3. square off loose ends: skeleton tails curl into a corner of the road end
def square(n):
    e=next(iter(adj[n]));d=edges[e];p=d['p'] if d['b']==n else d['p'][::-1]   # n last
    if len(p)<16: return
    w=ewid(e);cut=int(min(w*.75+3,len(p)-12));q=p[:-cut];k=min(len(q),18)
    u=unit(tuple(np.mean(q[-k:-k+4] if k>4 else q[:2],axis=0)),tuple(np.mean(q[-4:],axis=0)));t=q[-1];r=1
    while r<cut+w and m[int(round(t[0]+u[0]*r)),int(round(t[1]+u[1]*r))]: r+=1
    q=q+[(t[0]+u[0]*i,t[1]+u[1]*i) for i in range(1,max(2,r))];nodes[n]=q[-1];d['p']=q if d['b']==n else q[::-1]
for n in list(nodes):
    if deg(n)==1: square(n)
# 4. highways, one edge per carriageway
_c=np.load(W+'/work/world.npz')['c'].astype(int);_k=_c[...,0]<<16|_c[...,1]<<8|_c[...,2];RDS=np.isin(_k,[86<<16|91<<8|91,76<<16|81<<8|84])
def own_height(q,y0):
    v=np.full(len(q),np.nan)
    for j,(a,b) in enumerate(q):
        i0,j0=int(round(a)),int(round(b));k=RDS[i0-2:i0+3,j0-2:j0+3]
        if k.sum()>=8: v[j]=np.median(RAW[i0-2:i0+3,j0-2:j0+3][k])
    i=np.arange(len(q))
    def fill(v): ok=~np.isnan(v);return np.interp(i,i[ok],v[ok])
    f=fill(v);lo=nd.minimum_filter1d(nd.maximum_filter1d(nd.minimum_filter1d(f,81),161),81) # floor over a window wider than any street
    v[(f>lo+3)]=np.nan
    return gaussian_filter1d(fill(v),4,mode='nearest')
for nm,r in HW.items():
    for side in('left','right'):
        p=[(q[2]+O,q[0]+O) for q in r[side]];a,b=add_node(p[0]),add_node(p[-1]);e=add_edge(a,b,p);edges[e]['hw']=nm+'-'+side;edges[e]['y']=[q[1] for q in r[side]]
def eh(e,i):
    d=edges[e]
    if 'y' in d: return d['y'][i]
    return ht(d['p'][i])
def split(e,i):
    d=edges[e]
    if i<=4: return d['a']
    if i>=len(d['p'])-5: return d['b']
    D=rm(e);o=add_node(D['p'][i])
    for a,b,sl in((D['a'],o,slice(0,i+1)),(o,D['b'],slice(i,None))):
        f=add_edge(a,b,D['p'][sl],D['inf'])
        for k in('hw','traced'): 
            if k in D: edges[f][k]=D[k]
        if 'y' in D: edges[f]['y']=D['y'][sl]
    return o
def nearest(pt,ok=lambda e:True,r=60):
    best=(r,None,None)
    for e,d in edges.items():
        if not ok(e): continue
        q=np.array(d['p']);v=np.hypot(*(q-np.array(pt)).T);i=int(v.argmin())
        if v[i]<best[0]: best=(float(v[i]),e,i)
    return best
def dense(p):
    out=[p[0]]
    for a,b in zip(p,p[1:]):
        k=max(1,int(round(math.dist(a,b))));out+=[(a[0]+(b[0]-a[0])*i/k,a[1]+(b[1]-a[1])*i/k) for i in range(1,k+1)]
    return out
def attach(x,z,hw=None,r=22):
    t=(z+O,x+O);dd,e,i=nearest(t,lambda e:(('hw' in edges[e]) if hw else ('hw' not in edges[e])) and edges[e]['inf']not in('traced','gap') or kd=='traced',r)
    if e is None: print('   attach failed',x,z);return add_node(t)
    return split(e,i)
RK=np.load(W+'/work/roadcells.npz')['key']
def evid(p,q,h0,h1):
    """share of the way from p to q that has real road blocks at the right height"""
    n=max(2,int(math.dist(p,q)));got=0
    for i in range(n+1):
        a,b,y=int(round(p[0]+(q[0]-p[0])*i/n)),int(round(p[1]+(q[1]-p[1])*i/n)),h0+(h1-h0)*i/n;f=False
        for da,db in((0,0),(1,0),(-1,0),(0,1),(0,-1)):
            k=((a+da)*7000+b+db)*256;u,v=np.searchsorted(RK,[k+int(y)-2,k+int(y)+4]);f|=v>u
        got+=f
    return got/(n+1)
# hand-traced pieces whose surface is ordinary paving (world x,z); last flag: end joins a highway
MAN=[
 # northern interchange
 ([(4095,1155),(4050,1190),(4023,1210),(4014,1227),(4017,1246),(4030,1255)],0,0,'traced'),
 ([(4104,1124),(4096,1149),(4080,1162),(4066,1163),(4050,1162)],0,1,'traced'),
 ([(4135,1145),(4120,1146),(4108,1156),(4096,1172),(4088,1190),(4083,1208)],0,1,'traced'),
 ([(4035,1257),(4052,1250),(4064,1236),(4070,1217)],0,1,'traced'),
 # northern town streets hidden by trees or paving
 ([(4030,1060),(4005,1074),(3987,1067),(3970,1052),(3958,1043),(3940,1028)],0,2,'traced'),
 ([(4135,1030),(4137,1060),(4141,1077)],0,0,'traced'),
 ([(4248,879),(4250,825),(4248,772)],0,0,'traced'),
 ([(4252,1059),(4203,1059)],0,0,'traced'),
 ([(4233,1024),(4233,1059)],0,0,'traced'),
 ([(4331,1056),(4339,1066),(4340,1140),(4334,1157),(4320,1160),(4203,1160)],0,0,'traced'),
 ([(4150,1157),(4203,1160)],0,0,'traced'),
 # roads passing under stations, buses and the southern highway
# airport: road beside the ramp, arrivals under the departures deck, ramp from the loop
 ([(2903,5241),(2905,5248),(2903,5258),(2897,5274),(2891,5292),(2890,5318)],0,0,'traced'),
 ([(2720,5202),(2721,5218),(2727,5229),(2754,5234),(2786,5243),(2850,5263),(2878,5271),(2897,5274)],0,0,'traced'),
 ([(2700,5264),(2710,5257),(2715,5246),(2724,5228)],0,0,'traced'),
 # central underpass: below two cross streets and the park
 ([(2724,3514),(2724,3690),(2724,3854)],0,0,'traced'),
 ([(1298,2692),(1298,2665)],0,0,'gap'),
 ([(3496,3798),(3544,3798)],0,0,'gap'),
 ([(3657,3721),(3654,3687)],0,0,'gap'),
 ([(3147,3939),(3151,3909)],0,0,'gap'),
 ([(2828,4312),(2842,4317)],0,0,'gap'),
 ([(2674,3342),(2723,3342)],0,0,'gap'),
 ([(2759,4152),(2846,4152)],0,0,'gap'),
 ([(3310,5190),(3311,5300),(3312,5378)],0,0,'gap'),
 ([(2403,3175),(2372,3163)],0,1,'gap'),
 # ends of the divided highways
 ([(4197,4323),(4176,4348)],1,0,'gap'),([(4205,4334),(4176,4348)],1,0,'gap'),
 ([(3847,4685),(3872,4662)],1,0,'gap'),([(3858,4694),(3872,4662)],1,0,'gap'),
 ([(2432,3194),(2480,3198)],1,1,'gap'),
 ([(4680,3645),(4727,3638)],1,0,'gap'),([(4682,3631),(4727,3638)],1,0,'gap')]
for pl,h0,h1,kd in MAN:
    a,b=attach(*pl[0],h0),(add_node((pl[-1][1]+O,pl[-1][0]+O)) if h1==2 else attach(*pl[-1],h1));pts=dense([nodes[a]]+[(q+O,x+O) for x,q in pl[1:-1]]+[nodes[b]]);add_edge(a,b,pts,kd);print(kd,'blocks %.2f'%np.mean([evid(u_,v_,h_a,h_b) for u_,v_,h_a,h_b in [(pts[k_],pts[min(k_+6,len(pts)-1)],ht(nodes[a])+(ht(nodes[b])-ht(nodes[a]))*k_/len(pts),ht(nodes[a])+(ht(nodes[b])-ht(nodes[a]))*k_/len(pts)) for k_ in range(0,len(pts)-1,6)]]),X(nodes[a]),X(nodes[b]))
def outdir(n):
    e=next(iter(adj[n]));d=edges[e];p=d['p'] if d['a']==n else d['p'][::-1];k=min(len(p)-1,18)
    return unit(p[k],p[0]),(11 if 'hw' in d else ewid(e)),e
def ang(u,v): return math.degrees(math.acos(max(-1,min(1,u[0]*v[0]+u[1]*v[1]))))
def cover(p,q,h0):
    n=max(2,int(math.dist(p,q)));v=[RAW[int(round(p[0]+(q[0]-p[0])*i/n)),int(round(p[1]+(q[1]-p[1])*i/n))]-h0 for i in range(n+1)]
    return float(np.mean([x>=3 for x in v]))
def endh(n):
    e=next(iter(adj[n]));return eh(e,0 if edges[e]['a']==n else len(edges[e]['p'])-1)
def join():
    T,own=[],[]
    for e,d in edges.items():
        if d['inf']=='traced': continue
        for i,q in enumerate(d['p']): T.append(q);own.append((e,i))
    tree=cKDTree(T);ends=[n for n in nodes if deg(n)==1];info={n:outdir(n)+(endh(n),) for n in ends};cand=[]
    def blocked(n,o):
        p,q=nodes[n],nodes[o];g=math.dist(p,q);mine=adj[n]|adj[o]
        for s in range(8,int(g)-8):
            t=s/g;hh=info[n][3]+(info[o][3]-info[n][3])*t
            for i in tree.query_ball_point((p[0]+(q[0]-p[0])*t,p[1]+(q[1]-p[1])*t),2.5):
                if own[i][0] not in mine and abs(eh(*own[i])-hh)<=3: return True
        return False
    for n in ends:
        v,w,e,hp=info[n];p=nodes[n]
        for k in ends:
            if k<=n or info[k][2]==e: continue
            q=nodes[k];g=math.dist(p,q)
            if g>85: continue
            if g<1.5: cand.append((0,n,k,None,'gap'));continue
            u=unit(p,q);a1,a2=ang(v,u),ang(info[k][0],(-u[0],-u[1]));dh=abs(info[k][3]-hp);A=max(a1,a2)
            lat=g*math.sin(math.radians(min(A,90)))
            if dh<=3+.1*g and (A<=12 or (A<=45 and g<30) or (A<=25 and g<60)) and lat<=max(w,8):
                ev=evid(p,q,hp,info[k][3])
                if abs(p[0]-O-540)+abs(p[1]-O-3650)<28: continue   # 4-block drop between two roads
                if ev>=.5 or (ev>=(.4 if g>12 else 0) and not(w<11 and A>14 and g>25 and cover(p,q,(info[k][3]+hp)/2)>.5)): cand.append((g+A*.5,n,k,None,'gap'))
        reach=34+w/2
        for s in range(2,int(58+w/2)):
            q=(p[0]+v[0]*s,p[1]+v[1]*s);dd,i=tree.query(q)
            if dd<=1.5 and own[i][0]!=e and abs(eh(*own[i])-hp)<=4:
                ev=evid(p,T[i],hp,eh(*own[i]));cv=cover(p,T[i],hp)
                if abs(p[0]-O-540)+abs(p[1]-O-3650)<28: break
                if ev>=.65 or (ev>=(.4 if s>12 else 0) and ((cv<=.35 and s<=reach) or (w>=9 and cv>=.4))): cand.append((s+4,n,None,own[i],'tee'))
                break
    done=set();k=0;touched=set()
    for c,n,o,hit,kind in sorted(cand,key=lambda t:t[0]):
        if n in done or o in done: continue
        if not hit and c and blocked(n,o): continue
        if hit:
            f,i=hit
            if f not in edges: continue      # split already; next round picks it up
            o=split(f,i)
        if o==n: continue
        l=math.dist(nodes[n],nodes[o]);add_edge(n,o,dense([nodes[n],nodes[o]]),kind if l>w_off(n) else 'near');done.add(n);k+=1
        if not hit: done.add(o)
    return k
def w_off(n): return 14      # a join this short only bridges kerb or pavement at a junction mouth
_dv=cKDTree([(q[2]+O,q[0]+O) for r in HW.values() for q in r['divider']])
for e in list(edges):
    if 'hw' not in edges[e] and edges[e]['inf'] is None and np.mean(_dv.query(edges[e]['p'])[0]<5)>.6: print('median leftover',X(edges[e]['p'][0]));rm(e)
sweep()
# 5. slip roads merge forwards into the nearest carriageway
def merges():
    k=0
    for n in [n for n in nodes if deg(n)==1]:
        e=next(iter(adj[n]))
        if 'hw' in edges[e]: continue
        v,w,_=outdir(n);p=nodes[n];hp=endh(n)
        if 2840<p[1]-O<2925 and 5200<p[0]-O<5270: continue   # airport forecourt does not join the highway
        best=None
        for f,d in edges.items():
            if 'hw' not in d: continue
            q=np.array(d['p']);r=q-np.array(p);dist=np.hypot(*r.T);i=int(dist.argmin())
            if dist[i]>24 or abs(eh(f,i)-hp)>5: continue
            i0=max(0,i-1);i1=min(len(q)-1,i+1);t=unit(tuple(q[i0]),tuple(q[i1]));c=t[0]*v[0]+t[1]*v[1]
            if abs(c)<.35: tgt=i
            else: tgt=int(np.clip(i+math.copysign(max(16,dist[i]*2.6),c),0,len(q)-1))
            seg=dense([p,tuple(q[tgt])])
            if np.mean([m0[int(round(a_)),int(round(b_))] for a_,b_ in seg])<.7 and dist[i]>9: continue
            seg=seg[3:-5]
            if any(len(seg) and g_!=f and 'hw' in D_ and abs(D_['y'][0]-hp)<40 and cKDTree(D_['p']).query(seg)[0].min()<.8 for g_,D_ in edges.items()): continue
            if best is None or dist[i]<best[0]: best=(dist[i],f,tgt)
        if best:
            o=split(best[1],best[2]);add_edge(n,o,dense([nodes[n],nodes[o]]),'near');k+=1
    return k
print('merges',merges())
# 6. highway ends
def hwend(x,z,r=26):
    t=(z+O,x+O);return sorted((n for n in nodes if deg(n)==1 and 'hw' in edges[next(iter(adj[n]))]),key=lambda n:math.dist(nodes[n],t))[:2]
for n in [n for n in nodes if deg(n)==1 and 'hw' in edges[next(iter(adj[n]))]]: print('highway end',X(nodes[n]),edges[next(iter(adj[n]))]['hw'])
for _ in range(4):
    k=join();print('joined',k)
    if not k: break
merge2()
# at-grade crossroads through the highway median at the farmland dirt road
a=attach(2030,2665,1);b=attach(2056,2665,1)
if a!=b: add_edge(a,b,dense([nodes[a],nodes[b]]),'traced')
# roundabouts: round (or square) islands ringed by road
isl,_n2=nd.label(~m);RB=[]
for i,sl in enumerate(nd.find_objects(isl),1):
    hgt,wdt=sl[0].stop-sl[0].start,sl[1].stop-sl[1].start
    if not(9<=hgt<=75 and 9<=wdt<=75 and abs(hgt-wdt)<=.16*max(hgt,wdt)+1): continue
    b=isl[sl]==i;fill=b.sum()/(hgt*wdt);cy,cx=(sl[0].start+sl[0].stop-1)/2,(sl[1].start+sl[1].stop-1)/2
    yy,xx=np.nonzero(b);rr=np.hypot(yy+sl[0].start-cy,xx+sl[1].start-cx).max();R=(hgt+wdt)/4
    if rr<R*1.12 and .7<fill<.86:
        ringpx=[m[int(cy+(R+3)*math.sin(t)),int(cx+(R+3)*math.cos(t))] for t in np.linspace(0,6.28,40)]
        if np.mean(ringpx)>.9:
            w=np.median([next((k for k in range(1,40) if not m[int(cy+(R+1+k)*math.sin(t)),int(cx+(R+1+k)*math.cos(t))]),40) for t in np.linspace(0,6.28,72)]);RB.append((cy,cx,R+w/2+.5,w))
RB=[q for q in RB if all(math.dist((q[1]-O,q[0]-O),b)>12 for b in [(3220,3674),(2936,3922),(2985,5180)])]  # checked by eye: traffic islands, not roundabouts
print('roundabouts',[(round(b-O),round(a-O),round(r,1),w) for a,b,r,w in RB])
def onrb(q):
    for j,(a,b,r,w) in enumerate(RB):
        if abs(math.dist(q,(a,b))-r)<=max(4,w*.6): return j
    return None
def rbedge(e):
    p=edges[e]['p'];j=onrb(p[len(p)//2])
    if j is None or 'hw' in edges[e]: return None
    return j if np.mean([onrb(q)==j for q in p])>.85 else None
for q1,q2 in [((4315,3654),(4322,3640))]:   # median opening at a ground-level crossing
    a=attach(*q1,1);b=attach(*q2,1)
    if a!=b: add_edge(a,b,dense([nodes[a],nodes[b]]),'traced')
# 7. tidy junctions: several nodes inside one junction become one
def alt(e,lim):
    import heapq
    a,b=edges[e]['a'],edges[e]['b'];D={a:0};q=[(0,a)]
    while q:
        l,u=heapq.heappop(q)
        if u==b: return l
        if l>lim: return 1e9
        for f in adj[u]:
            if f==e: continue
            v=edges[f]['b'] if edges[f]['a']==u else edges[f]['a'];nl=l+L(edges[f]['p'])
            if nl<D.get(v,1e9): D[v]=nl;heapq.heappush(q,(nl,v))
    return 1e9
def ring(e): x=alt(e,170)+L(edges[e]['p']);return 45<x<170
def nw(n): return max([11 if 'hw' in edges[e] else ewid(e) for e in adj[n]] or [0])
def tidy():
    k=0
    for e in sorted(edges,key=lambda e:L(edges[e]['p'])):
        if e not in edges: continue
        d=edges[e];a,b=d['a'],d['b'];l=L(d['p'])
        if l>22: break
        if a==b: 
            if l<45: rm(e);k+=1
            continue
        if 'hw' in d or deg(a)<2 or deg(b)<2: continue
        if any('hw' in edges[f] for f in adj[a]|adj[b]): continue
        if deg(a)<3 and deg(b)<3: continue
        if l>max(7,1.0*min(13,max(nw(a),nw(b)))) or rbedge(e) is not None: continue
        rm(e);k+=1;c=tuple((u+v)/2 for u,v in zip(nodes[a],nodes[b]))
        if deg(a)+1<3: c=nodes[b]
        if deg(b)+1<3: c=nodes[a]
        nodes[a]=c
        for f in list(adj[b]):
            F=edges[f]
            if F['a']==b:F['a']=a
            if F['b']==b:F['b']=a
            adj[a].add(f)
        adj.pop(b);nodes.pop(b)
        for f in list(adj[a]):
            F=edges[f]
            if F['a']==a:F['p'][0]=c
            if F['b']==a:F['p'][-1]=c
            if F['a']==F['b'] and L(F['p'])<45: rm(f)
    return k
for _ in range(6):
    k=tidy();merge2()
    if not k: break
# parallel duplicates (tree islands): keep the shorter
for e in list(edges):
    if e in edges:
        d=edges[e]
        for f in list(adj[d['a']]):
            if f!=e and f in edges and {edges[f]['a'],edges[f]['b']}=={d['a'],d['b']} and L(edges[f]['p'])<60 and L(d['p'])<60 and 'hw' not in edges[f] and 'hw' not in d and d['a']!=d['b']:
                rm(f if L(edges[f]['p'])>=L(d['p']) else e);break
merge2()
for _ in range(4):
    k=prune();merge2()
    if not k: break
dropped=[];main=max(comps(),key=len)
for c in comps():
    es={e for n in c for e in adj[n]};l=sum(L(edges[e]['p']) for e in es)
    if c is not main and l<150:
        p=nodes[c[0]];dropped.append(dict(x=int(p[1]-O),z=int(p[0]-O),length=round(l)));[rm(e) for e in es]
sweep()
# 8. geometry for driving
for e,d in edges.items(): d['p']=dense(d['p']) if 'hw' not in d else d['p']
RE={e:rbedge(e) for e in edges if rbedge(e) is not None}
for e,j in RE.items():
    for n in(edges[e]['a'],edges[e]['b']):
        a,b,r,w=RB[j];u=unit((a,b),nodes[n]);nodes[n]=(a+u[0]*r,b+u[1]*r)
rings=set(RE)|{e for e in edges if 'hw' not in edges[e] and edges[e]['a']==edges[e]['b'] and L(edges[e]['p'])<170}
def trimmed(e,n):
    """points of e leading away from n, skipping the distorted part inside the junction"""
    d=edges[e];p=d['p'] if d['a']==n else d['p'][::-1];return p
def place(n):
    """junction point = where the approaching roads' straight lines meet"""
    if deg(n)<3 or any(e in rings or 'hw' in edges[e] for e in adj[n]): return
    r=nw(n)*.6+2;M=np.zeros((2,2));v=np.zeros(2);k=0
    for e in adj[n]:
        p=trimmed(e,n);q=np.array([x for x in p if r<=math.dist(x,nodes[n])<=r+18][:30])
        if len(q)<6: continue
        c=q.mean(0);u=np.linalg.svd(q-c)[2][0];pr=np.eye(2)-np.outer(u,u);M+=pr;v+=pr@c;k+=1
    if k>=2 and np.linalg.cond(M)<12:
        c=np.linalg.solve(M,v)
        if math.dist(c,nodes[n])<=nw(n)*.7+2: nodes[n]=tuple(c)
for n in nodes: place(n)
def relead(e):
    """replace the stretch inside each junction by a direct lead-in"""
    d=edges[e];p=d['p']
    if 'hw' in d: return
    for end in(0,1):
        n=d['a'] if end==0 else d['b'];q=p if end==0 else p[::-1]
        if deg(n)>=3 and e not in rings:
            r=min(nw(n)*.6+3,len(q)*.4);i=next((i for i,x in enumerate(q) if math.dist(x,nodes[n])>=r and i>=r),len(q)//2)
        else: i=1
        q=[nodes[n]]+q[max(1,i):];q=dense(q);p=q if end==0 else q[::-1]
    d['p']=p
def circle(e):
    a,b,r,w=RB[RE[e]];d=edges[e];f=lambda q:math.atan2(q[0]-a,q[1]-b);q=d['p'];th=np.unwrap([f(nodes[d['a']])]+[f(x) for x in q[2:-2]]+[f(nodes[d['b']])]);t=np.linspace(th[0],th[-1],max(3,int(abs(th[-1]-th[0])*r)))
    d['p']=[(a+r*math.sin(v),b+r*math.cos(v)) for v in t];d['p'][0]=tuple(nodes[d['a']]);d['p'][-1]=tuple(nodes[d['b']])
for e in edges:
    if e in RE: circle(e)
    else: relead(e)
rbn={n for e in RE for n in(edges[e]['a'],edges[e]['b'])}
def smooth(p,s):
    p=np.array(p)
    if len(p)<5: return p
    k=int(4*s);a=2*p[0]-p[1:k+1][::-1];b=2*p[-1]-p[-k-1:-1][::-1];q=np.concatenate([a,p,b])
    return gaussian_filter1d(q,s,axis=0,mode='nearest')[len(a):len(a)+len(p)]
def tang(e,n,k=14):
    d=edges[e];p=d['p'] if d['a']==n else d['p'][::-1];return unit(p[0],p[min(k,len(p)-1)])
for rnd in range(2):
    nxt={}
    for n in nodes:
        es=[(e,tang(e,n)) for e in adj[n] if 'hw' not in edges[e] and n not in rbn and edges[e]['a']!=edges[e]['b']]
        pr=sorted((180-ang(u,v),e,f) for i,(e,u) in enumerate(es) for f,v in es[i+1:] if (e in rings)==(f in rings))
        u_=set()
        for a,e,f in pr:
            if a<(75 if deg(n)==2 or e in rings else 40) and e not in u_ and f not in u_: u_|={e,f};nxt[(e,n)]=f;nxt[(f,n)]=e
    seen=set(RE);fixed={n:nodes[n] for n in rbn}
    order=sorted((e for e in edges if 'hw' not in edges[e]),key=lambda e:-ewid(e)*L(edges[e]['p']))
    for e0 in order:
        if e0 in seen: continue
        chain=[(e0,True)];seen.add(e0);closed=False
        for fwd in(True,False):
            e,di=chain[-1] if fwd else chain[0]
            while True:
                n=edges[e]['b'] if di==fwd else edges[e]['a'];f=nxt.get((e,n))
                if f is None: break
                if f in seen: closed=f==(chain[0][0] if fwd else chain[-1][0]);break
                seen.add(f);di=(edges[f]['a']==n)==fwd;e=f
                chain.append((f,di)) if fwd else chain.insert(0,(f,di))
        pts=[];cut=[0];ns=[]
        for e,di in chain:
            p=edges[e]['p'] if di else edges[e]['p'][::-1];pts+=p if not pts else p[1:];cut.append(len(pts)-1)
            ns.append(edges[e]['a'] if di else edges[e]['b'])
        ns.append(edges[chain[-1][0]]['b'] if chain[-1][1] else edges[chain[-1][0]]['a'])
        isr=any(e in rings for e,_ in chain);sg=1.6 if isr else 5
        if closed and len(pts)>30:
            q=np.array(pts[:-1]);q=gaussian_filter1d(q,sg,axis=0,mode='wrap');q=np.vstack([q,q[:1]])
        else: q=smooth(pts,sg)
        dl=np.zeros_like(q);i=np.arange(len(q))
        for c,n in zip(cut,ns):      # ends and nodes already placed by a bigger road stay put
            if n in fixed or c in(0,len(q)-1) and not closed:
                t=np.array(fixed.get(n,nodes[n]))-q[c];wg=np.clip(1-abs(i-c)/22,0,1);wg=wg*wg*(3-2*wg);dl+=np.outer(wg,t-dl[c])
        q=q+dl
        for c,n in zip(cut,ns): fixed.setdefault(n,tuple(q[c]))
        for (e,di),a,b in zip(chain,cut,cut[1:]):
            p=[tuple(v) for v in q[a:b+1]];edges[e]['p']=p if di else p[::-1]
    for n,v in fixed.items():
        if n in nodes and not any('hw' in edges[e] for e in adj[n]): nodes[n]=v
    for e,d in edges.items():
        if 'hw' in d or e in RE: continue
        p=[tuple(v) for v in d['p']]
        for end,n in((0,d['a']),(-1,d['b'])):
            t=np.array(nodes[n])-np.array(p[end])
            if np.hypot(*t)>.01:
                k=min(len(p)-1,22);q=np.array(p)
                for j in range(k+1):
                    w=1-j/k;w=w*w*(3-2*w);idx=j if end==0 else len(p)-1-j
                    if idx==(len(p)-1 if end==0 else 0): continue
                    q[idx]+=t*w
                p=[tuple(v) for v in q];p[end]=tuple(nodes[n])
        d['p']=dense(p)
def rdp(p,t):
    keep=[0,len(p)-1];st=[(0,len(p)-1)];q=np.array(p)
    while st:
        a,b=st.pop()
        if b-a<2: continue
        ab=q[b]-q[a];l=np.hypot(*ab);s=q[a+1:b]
        v=np.hypot(*(s-q[a]).T) if l<1e-6 else abs(ab[0]*(s[:,1]-q[a][1])-ab[1]*(s[:,0]-q[a][0]))/l
        i=int(v.argmax())
        if v[i]>t: i+=a+1;keep.append(i);st+=[(a,i),(i,b)]
    return sorted(set(keep))
XF=lambda p,y:[round(p[1]-O,1),round(float(y),1),round(p[0]-O,1)]
cp=sorted(comps(),key=lambda c:-sum(L(edges[e]['p']) for n in c for e in adj[n]));cid={n:i for i,c in enumerate(cp) for n in c}
ren={n:i+1 for i,n in enumerate(sorted(nodes,key=lambda n:(cid[n],nodes[n])))};EO=[];ny=defaultdict(list)
for e,d in edges.items():
    p=d['p'];k=rdp(p,.35)
    if 'y' in d: ys=np.interp(np.linspace(0,1,len(p)),np.linspace(0,1,len(d['y'])),d['y'])
    elif d['inf']=='traced' and 4000<p[0][1]-O<4100 and p[0][0]-O>1140: ys=gaussian_filter1d([float(RAW[int(q[0]),int(q[1])]) for q in p],3)
    elif d['inf'] in('gap','traced'): ys=np.linspace(*[np.median([eh(f,0 if edges[f]['a']==n else -1) for f in adj[n] if f!=e] or [ht(nodes[n])]) for n in(d['a'],d['b'])],len(p))
    elif d['inf']=='tee': ys=np.array([float(ht(q)) for q in p])
    if d['inf'] in('gap','tee','traced') and 'y' not in d:   # take the height from the blocks themselves where they are there
        low=2680<p[0][1]-O<2910 and 5180<p[0][0]-O<5325;deep=abs(p[0][1]-O-2724)<9 and 3480<p[0][0]-O<3900;yb=np.full(len(p),np.nan)
        for i_,q in enumerate(p):
            k_=(int(round(q[0]))*7000+int(round(q[1])))*256;S_=[RK[np.searchsorted(RK,k_+o_*256):np.searchsorted(RK,k_+o_*256+256)]%256 for o_ in(0,1,-1,7000,-7000)];S_=np.concatenate(S_).astype(float)
            if low:S_=S_[(S_>=70)&(S_<=73)]
            elif deep:S_=S_[S_<=74];S_=S_[S_==S_.min()] if len(S_) else S_
            else:S_=S_[abs(S_-ys[i_])<=3]
            if len(S_):yb[i_]=S_[abs(S_-(70 if low or deep else ys[i_])).argmin()]
        ok_=~np.isnan(yb)
        if ok_.sum()>=.4*len(p):i_=np.arange(len(p));ys=gaussian_filter1d(nd.median_filter(np.interp(i_,i_[ok_],yb[ok_]),9,mode='nearest'),2,mode='nearest')
    if 'y' not in d and d['inf'] not in('gap','traced','tee'):
        ys=np.array([float(ht(q)) for q in p]);on=np.array([m[int(round(q[0])),int(round(q[1]))] for q in p])
        if on.sum()>1: i=np.arange(len(p));ys=np.interp(i,i[on],ys[on])
        ys=nd.median_filter(ys,5,mode='nearest')
        for end,n in((0,d['a']),(-1,d['b'])):
            hy=[eh(f,0 if edges[f]['a']==n else -1) for f in adj[n] if 'hw' in edges[f]]
            if hy:
                ys[end]=np.median(hy)
                if len(p)<40:   # short slip under a bridge: both ends keep the lower road's height
                    o=d['b'] if end==0 else d['a'];oy=[eh(f,0 if edges[f]['a']==o else -1) for f in adj[o] if f!=e]
                    if oy and min(oy)<ys[-1-end if end else -1]-5: ys=np.linspace(*((ys[0],min(oy)) if end==0 else (min(oy),ys[-1])),len(p))
        j=[z_ for z_ in range(1,len(ys)) if abs(ys[z_]-ys[z_-1])>3];kk=0
        while kk+1<len(j):
            a,b=j[kk]-1,j[kk+1]
            if b-a<=75 and (ys[a+1]-ys[a])*(ys[b]-ys[b-1])<0: ys[a:b+1]=np.linspace(ys[a],ys[b],b-a+1);kk+=2
            else: kk+=1
        ys=gaussian_filter1d(ys,2,mode='nearest')
    d['ys']=ys;ny[d['a']].append(ys[0]);ny[d['b']].append(ys[-1])
    hid=0 if 'hw' in d else None
    cl=Counter(int(C[int(q[0]),int(q[1])]) for q in p).most_common(1)[0][0]
    inf=d['inf'] if d['inf'] not in(None,'near') else None
    EO.append({'id':len(EO)+1,'from':ren[d['a']],'to':ren[d['b']],'kind':'highway' if 'hw' in d else 'road','carriageway':d.get('hw'),'surface':'paved' if 'hw' in d else CL.get(cl,'paved'),'width':9 if 'hw' in d else round(ewid(e)),'length':round(L(p),1),'inferred':inf,'points':[XF(p[i],ys[i]) for i in k],'_e':e})
NO=[dict(id=ren[n],**dict(zip('xyz',XF(nodes[n],np.median(ny[n])))),degree=deg(n),component=cid[n]) for n in sorted(nodes,key=ren.get)]
byid={n['id']:n for n in NO}
for e in EO:
    for end,k in((0,'from'),(-1,'to')): q=byid[e[k]];e['points'][end]=[q['x'],e['points'][end][1],q['z']]
def turns(es,step=4):
    out=[]
    for e in es:
        q=np.array(e['points'])[:,[0,2]];l=np.r_[0,np.cumsum(np.hypot(*np.diff(q,axis=0).T))]
        if l[-1]<3*step: continue
        t=np.arange(0,l[-1],step);q=np.stack([np.interp(t,l,q[:,i]) for i in(0,1)],1);v=np.diff(q,axis=0);a=np.arctan2(v[:,1],v[:,0]);out+=list(abs(np.degrees((np.diff(a)+np.pi)%(2*np.pi)-np.pi)))
    return np.array(out)
old=json.load(open(W+'/work/roads_v1.json'))
for nm,es in(('before',old['edges']),('after',EO)): t=turns(es);print(nm,'turns per 4 blocks: over 20deg',int((t>20).sum()),'over 35deg',int((t>35).sum()),'p99',round(float(np.percentile(t,99)),1))
off=[(e['id'],) for e in EO if e['kind']=='road' and not e['inferred'] for d in[edges[e['_e']]] if d['inf'] is None and np.mean([m[int(round(q[0])),int(round(q[1]))] for q in d['p']])<.85]
print('segments under 85% on road',len(off),off[:20])
for e in EO: e.pop('_e')
json.dump(dict(world='Reveille',source='BlueMap overview tiles, map.democracycraft.net, 2026-12-19',status='draft 2',
  notes='points are [x,y,z]; y is the top road block. Divided highways have one line per carriageway (carriageway names the pair). Directions of travel are not set. inferred: null = seen on the map; gap/tee = join across hidden road; traced = drawn by eye.',excluded=EXCL,dropped=dropped,nodes=NO,edges=EO),open(W+'/work/roads.json','w'),separators=(',',':'))
tot=sum(e['length'] for e in EO)
print('nodes',len(NO),'edges',len(EO),'km',round(tot/1000,1),Counter(e['inferred'] for e in EO))
print('components',[(round(sum(L(edges[e]['p']) for e in {e for n in c for e in adj[n]})),X(nodes[c[0]])) for c in cp])
print('dead ends',sum(n['degree']==1 for n in NO),'dropped',len(dropped))
from PIL import Image,ImageDraw
im=Image.fromarray((np.load(W+'/work/world.npz')['c']*.6).astype(np.uint8));D=ImageDraw.Draw(im)
col={'paved':(255,210,60),'bridge':(0,255,160),'paved-north':(90,180,255),'unpaved':(255,120,50)}
for e in EO: D.line([(x+O+.5,zz+O+.5) for x,_,zz in e['points']],fill=(255,0,255) if e['inferred'] else (120,255,120) if e['kind']=='highway' else col[e['surface']],width=2)
for n in NO:
    if n['degree']==2: continue
    x,y=n['x']+O,n['z']+O;r=4 if n['degree']==1 else 2;D.ellipse((x-r,y-r,x+r,y+r),fill=(255,40,40) if n['degree']==1 else (255,255,255))
im.save(W+'/work/net.png')
