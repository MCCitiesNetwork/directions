"""Move every line onto the true middle of its road: at each block along it, find the sideways offset where the two halves of the road mirror each other best.
usage: center.py IN.json OUT.json world.npz highway.json"""
import json,sys,math,numpy as np
from scipy.ndimage import map_coordinates,gaussian_filter1d,uniform_filter1d
g=json.load(open(sys.argv[1]));w=np.load(sys.argv[3]);I=w['c'].astype(np.float32)/255;HT=w['h'].astype(np.float32);HW=json.load(open(sys.argv[4]));O=500
from scipy.ndimage import distance_transform_edt
_m=np.load(sys.argv[5])['m'];INS=distance_transform_edt(_m).astype(np.float32)
N={n['id']:n for n in g['nodes']};E=g['edges'];B={e['id']:e for e in E}
# better guides for the northern interchange, following the painted centre lines (x,z)
GUIDE={1131:[(4095,1154),(4080,1166),(4060,1181),(4040,1196),(4022,1209),(4014,1222),(4012,1236),(4016,1248),(4026,1256),(4040,1258.5),(4049,1258)],
1138:[(4049,1258),(4059,1252),(4065,1243),(4067,1233),(4066,1223),(4062.5,1212),(4057,1203)],
1137:[(4108,1288),(4090,1280),(4070,1271),(4056,1264),(4049,1258)],
1140:[(3940,1028),(3947,1035),(3955,1043),(3964,1051),(3971,1059),(3978,1066),(3988,1072),(3997,1075),(4006,1074),(4015,1072),(4024,1070),(4032,1066)],
1139:[(4032,1066),(4038,1064),(4046,1061.5),(4055,1059.5),(4075.5,1060)],
1134:[(4104,1124),(4101,1138),(4095,1149),(4085,1157.5),(4072,1161.5),(4062,1161),(4053,1158.5),(4043,1153),(4033,1147)],
1136:[(4120,1148),(4108,1154),(4097,1166),(4090,1178),(4087,1190),(4085.5,1202),(4087,1216),(4092,1229)]}
def samp(p,step=1.):
    p=np.array(p,float);s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,-1]],axis=0).T))];n=max(1,round(s[-1]/step));t=np.linspace(0,s[-1],n+1);return np.stack([np.interp(t,s,p[:,i]) for i in range(p.shape[1])],1)
def normals(q,sg=3):
    d=np.gradient(gaussian_filter1d(q,sg,axis=0,mode='nearest'),axis=0);d/=np.maximum(np.hypot(*d.T),1e-6)[:,None];return np.stack([-d[:,1],d[:,0]],1)
RK=np.load('work/roadcells.npz')['key']
def under(x,z,y):
    """1 where a road block lies at this height, whatever grows or is built above it"""
    k=((np.round(z).astype(np.int64)+O)*7000+np.round(x).astype(np.int64)+O)*256;y=np.round(y).astype(np.int64);return (np.searchsorted(RK,k+y+3)>np.searchsorted(RK,k+y-2)).astype(np.float32)
def mirror_under(q,nv,half,reach,y,step=.5):
    R=int((reach+half)/step)+1;k=np.arange(-R,R+1)*step;P=q[:,None]+nv[:,None]*k[None,:,None];V=under(P[...,0],P[...,1],np.repeat(y[:,None],len(k),1));V=uniform_filter1d(V,9,axis=0,mode='nearest')
    off=np.arange(-int(reach/step),int(reach/step)+1);ds=np.arange(1,int(half/step)+1);C=np.stack([abs(V[:,R+o+ds]-V[:,R+o-ds]).mean(1)+.5*(1-np.stack([V[:,R+o+d] for d in range(-8,9)]).mean(0)) for o in off],1)
    return C,off*step,V.mean(1)>.12
def mirror(q,nv,half,reach,y=None,step=.5,road=True):
    """cost[station, offset]: how badly the road mirrors about that offset"""
    R=int((reach+half)/step)+1;k=np.arange(-R,R+1)*step;P=q[:,None]+nv[:,None]*k[None,:,None]
    c=[P[...,1].ravel()+O,P[...,0].ravel()+O];V=np.stack([map_coordinates(I[...,j],c,order=1,mode='nearest').reshape(len(q),-1) for j in range(3)],-1)
    off=np.arange(-int(reach/step),int(reach/step)+1);C=np.zeros((len(q),len(off)),np.float32);ds=np.arange(1,int(half/step)+1)
    for i,o in enumerate(off):C[:,i]=np.minimum(abs(V[:,R+o+ds]-V[:,R+o-ds]).mean(-1),.3).mean(1)
    ins=map_coordinates(INS,[(q[:,1,None]+nv[:,1,None]*off*step).ravel()+O,(q[:,0,None]+nv[:,0,None]*off*step).ravel()+O],order=1).reshape(C.shape)
    if y is not None and road:C=C+.12*(ins<1)+.02*np.clip(3-ins,0,3)
    ok=np.ones(len(q),bool)
    if y is not None:ok=abs(map_coordinates(HT,[q[:,1]+O,q[:,0]+O],order=0)-y)<=2.5   # only where this road is the visible top layer
    return C,off*step,ok
def track(C,o,ok,win,stiff,prior):
    C=C-np.median(C,1,keepdims=True);C[~ok]=0;C=uniform_filter1d(C,win,axis=0,mode='nearest')+prior*(o/4)**2
    n,m=C.shape;D=C[0].copy();bk=np.zeros((n,m),np.int16);J=np.arange(m)
    for i in range(1,n):
        best=D.copy();b=J.copy()
        for s in(-1,1):
            t=np.full(m,np.inf,np.float32);t[max(0,-s):m-max(0,s)]=D[max(0,s):m-max(0,-s)] if s>0 else D[:m-1];t=t+stiff
            k=t<best;best[k]=t[k];b[k]=J[k]+s
        D=best+C[i];bk[i]=b
    j=int(D.argmin());r=[j]
    for i in range(n-1,0,-1):j=bk[i][j];r.append(j)
    return o[np.array(r[::-1])]
def rdpkeep(p,eps=.12):
    k=[0,len(p)-1];st=[(0,len(p)-1)]
    while st:
        a,b=st.pop()
        if b-a<2:continue
        d=p[b]-p[a];l=np.hypot(*d);v=p[a:b+1]-p[a];r=abs(v[:,0]*d[1]-v[:,1]*d[0])/l if l else np.hypot(*v.T);i=int(r.argmax())
        if r[i]>eps:k.append(a+i);st+=[(a,a+i),(a+i,b)]
    return sorted(set(k))
# 1. highways: centre the median, then offset both carriageways from it
MED={}
# stretches where the first trace of the median was wrong: points read off the painted median
FIX=[[(4681,3721),(4672,3740),(4662,3760),(4652,3780),(4640,3800),(4628,3820),(4615,3840),(4601,3860),(4586,3880),(4569,3900),(4552,3920),(4533,3940),(4513,3960),(4493,3980),(4473,4000)],[(4252,4262),(4245,4280),(4235,4295),(4222,4311),(4208,4325),(4196,4336)]]
def refix(q):
    for F in FIX:
        F=np.array(F,float);a,b=[int(np.hypot(q[:,0]-x,q[:,2]-z).argmin()) for x,z in(F[0],F[-1])]
        if np.hypot(q[a,0]-F[0,0],q[a,2]-F[0,1])>25 or abs(a-b)<20:continue
        if a>b:a,b,F=b,a,F[::-1]
        m=samp(F);y=np.interp(np.linspace(0,1,len(m)),np.linspace(0,1,b-a+1),q[a:b+1,1]);q=np.concatenate([q[:a],np.stack([m[:,0],y,m[:,1]],1),q[b+1:]]);print('   median retraced',F[0],F[-1])
    return q
DARK=(abs(w['c'].astype(int)-[82,88,92]).max(-1)<22)
def lanes(p,nv,y,sgn):
    """offset of the carriageway's middle from the median, measured on the asphalt at every block"""
    from scipy.ndimage import median_filter
    u=np.arange(0,26,.5);P=p[:,None]+sgn*nv[:,None]*u[None,:,None];ix=np.round(P[...,1]).astype(int)+O,np.round(P[...,0]).astype(int)+O;K=DARK[ix]&(abs(HT[ix]-y[:,None])<=3);a=np.full(len(p),np.nan);b=a.copy()
    K=uniform_filter1d(K.astype(np.float32),7,axis=0)>.3      # dashes and lamp posts
    for i,k in enumerate(K):
        j=0
        while j<len(k):
            if not k[j]:j+=1;continue
            e=j;gap=0;t=j
            while t<len(k) and gap<=3:
                if k[t]:e=t;gap=0
                else:gap+=1
                t+=1
            if e-j>=6:a[i],b[i]=u[j],u[e];break
            j=e+1
    if DBG is not None:
        j=int(np.hypot(*(p-DBG).T).argmin())
        if math.dist(p[j],DBG)<15:print('dbg',p[j],sgn,a[j],b[j],''.join('#' if v else '.' for v in K[j]),[tuple(int(v) for v in w['c'][ix[0][j,t],ix[1][j,t]]) for t in range(0,40,3)],[float(HT[ix[0][j,t],ix[1][j,t]]) for t in range(0,40,6)],y[j])
    ok=~np.isnan(a);i=np.arange(len(p));W=median_filter(np.interp(i,i[ok],(b-a)[ok]),161,mode='nearest');A=median_filter(np.interp(i,i[ok],a[ok]),31,mode='nearest');off=A+np.minimum(W,np.interp(i,i[ok],(b-a)[ok])+3)/2
    off=gaussian_filter1d(median_filter(off,41,mode='nearest'),9,mode='nearest');print('   side',sgn,'seen %.0f%%'%(100*ok.mean()),'offset',np.percentile(off,[5,50,95]).round(1));return off
RKS=np.load('work/roadcells.npz');RKS=np.sort(RKS[RKS.files[0]])
def profile_fit(p,y,reach=14):
    """slide the highway's own typical cross-section sideways to where it fits best; real blocks stand in where the road is covered"""
    step=.5;R=int((reach+18)/step);k=np.arange(-R,R+1)*step;m=int(reach/step);off=np.arange(-m,m+1);h=int(18/step)
    nv=normals(p,12);P=p[:,None]+nv[:,None]*k[None,:,None];ix=np.round(P[...,1]).astype(np.int64)+O,np.round(P[...,0]).astype(np.int64)+O
    top=(DARK[ix]&(abs(HT[ix]-y[:,None])<=4)).astype(np.float32);blk=np.zeros_like(top)
    for dy in(-1,0,1):
        a=(ix[0]*7000+ix[1])*256+np.round(y).astype(np.int64)[:,None]+dy;i=np.minimum(np.searchsorted(RKS,a),len(RKS)-1);blk=np.maximum(blk,RKS[i]==a)
    C=[];cov=top[:,R-20:R+21].mean(1)<.12
    for V in(top,blk):
        V=uniform_filter1d(V,9,axis=0,mode='nearest');mid=V[:,R-h:R+h+1];g=mid.mean(1)>.15
        if g.sum()<40:C.append((np.zeros((len(p),len(off)),np.float32),g));continue
        tp=np.median(mid[g],0);tp=(tp+tp[::-1])/2;C.append((np.stack([abs(V[:,R+o-h:R+o+h+1]-tp).mean(1) for o in off],1).astype(np.float32),V.mean(1)>.1))
    D=np.where(cov[:,None],C[1][0],C[0][0]);ok=np.where(cov,C[1][1],C[0][1]);z=track(D,off*step,ok,15,.01,.004);i=np.arange(len(z))
    bad=np.zeros(len(z),bool);a=None
    for j in range(len(z)+1):
        hit=j<len(z) and ok[j] and abs(z[j])>1.5
        if hit:a=j if a is None else a
        elif a is not None:
            # the divider widens around trees at x 2035, and the tunnel mouth at x 2420 has no matching profile
            if j-a>=12 and not(1990<p[a,0]<2090 and 2500<p[a,1]<2850) and not(2400<p[a,0]<2440 and 3180<p[a,1]<3220) and not(3790<p[a,0]<3870 and 4660<p[a,1]<4800) and not(4190<p[a,0]<4280 and 4200<p[a,1]<4340):bad[max(0,a-6):j+6]=True;print('   profile moves',p[a].round(),'to',p[j-1].round(),'by %.1f'%np.median(z[a:j]),'(blocks)' if cov[a:j].mean()>.5 else '')
            a=None
    z=np.where(bad,z,0);return p+nv*gaussian_filter1d(z,6,mode='nearest')[:,None]
OFF={};DBG=None
for nm,r in HW.items():
    q=refix(samp(r['divider']));p=q[:,[0,2]].copy();p=gaussian_filter1d(p,8,axis=0,mode='nearest');tot=0
    p0=p.copy()
    for reach,win,sm in((6,25,14),(3,17,9),(2,13,7)):
        nv=normals(p,8);C,o,ok=mirror(p,nv,11,reach,q[:,1],road=False);cs=uniform_filter1d(C,15,axis=0,mode='nearest');ok&=cs.min(1)<.55*np.median(cs,1);z=track(C,o,ok,win,.006,.006)
        # where the median is hidden, carry the offset across instead of trusting it
        i=np.arange(len(z));z=np.interp(i,i[ok],z[ok]) if ok.sum()>50 else z
        p=p+nv*gaussian_filter1d(z,sm/2,mode='nearest')[:,None];p=gaussian_filter1d(p,sm,axis=0,mode='nearest')
    mv=np.hypot(*(p-p0).T);run=mv>2;st=None
    for i in range(len(p)+1):
        if i<len(p) and run[i]:st=i if st is None else st
        elif st is not None:print('   moved over 2: from',p0[st].round(),'to',p0[i-1].round(),'max %.1f'%mv[st:i].max());st=None
    p=profile_fit(p,q[:,1])
    MED[nm]=p;nv=normals(p,8);OFF[nm]={t:lanes(p,nv,q[:,1],t) for t in(1,-1)};print(nm,'median moved: mean %.1f max %.1f'%(np.hypot(*(p-q[:,[0,2]]).T).mean(),np.hypot(*(p-q[:,[0,2]]).T).max()))
from scipy.spatial import cKDTree
hwn={};SG={}
for c in {e['carriageway'] for e in E if e['kind']=='highway'}:     # which side of the median a whole carriageway lies on
    nm=c.rsplit('-',1)[0];p=MED[nm];nv=normals(p,8);q=np.concatenate([samp(e['points'])[:,[0,2]] for e in E if e.get('carriageway')==c]);d,i=cKDTree(p).query(q)
    t=((q-p[i])*nv[i]).sum(1);SG[c]=np.sign(np.median(t));print(c,SG[c],'agreement %.2f'%np.mean(np.sign(t)==SG[c]))
for e in E:
    if e['kind']!='highway':continue
    nm,side=e['carriageway'].rsplit('-',1);p=MED[nm];nv=normals(p,8);T=cKDTree(p);q=samp(e['points']);_,i=T.query(q[:,[0,2]]);off=((q[:,[0,2]]-p[i])*nv[i]).sum(1);sg=SG[e['carriageway']];ln=p+nv*(sg*OFF[nm][int(sg)])[:,None]
    _,j=cKDTree(ln).query(q[:,[0,2]]);r=ln[j];end=abs(np.arange(len(p))-len(p)/2)>len(p)/2-2
    l=np.arange(len(r));far=np.hypot(*(r-q[:,[0,2]]).T)>34;r=np.where(far[:,None],q[:,[0,2]],r)
    r=gaussian_filter1d(r,2,axis=0,mode='nearest');k=rdpkeep(r,.15);e['points']=[[round(float(r[a,0]),1),round(float(q[a,1]),1),round(float(r[a,1]),1)] for a in k];hwn.setdefault(e['from'],[]).append(r[0]);hwn.setdefault(e['to'],[]).append(r[-1])
def paved(x,z):
    """middle and width of the marked asphalt across (x,z), read east-west"""
    r=w['c'][z+O,int(x)-25+O:int(x)+26+O].astype(int);k=(abs(r-[82,88,92]).max(1)<22)|(r.min(1)>200);b=None;i=0
    while i<51:
        if not k[i]:i+=1;continue
        j=i
        while j<51 and k[j]:j+=1
        if j-i>=7 and (b is None or abs((i+j-1)/2-25)<abs((b[0]+b[1])/2-25)):b=(i,j-1)
        i=j
    return b and (int(x)-25+(b[0]+b[1])/2,b[1]-b[0]+1)
def reline(i,z0,z1,part,cx):
    """between z0 and z1 take the line straight from the asphalt: part 0 = its middle, -1/+1 = its west/east half"""
    e=B[i];q=samp(e['points']);a=(q[:,2]>=z0)&(q[:,2]<=z1);j=np.nonzero(a)[0];R=[]
    for t in j[::4]:
        m=paved(np.interp(q[t,2],*cx),int(round(q[t,2])))
        if m:R.append((int(round(q[t,2])),m[0]+part*m[1]/4))
    R=sorted(set(R));Z,X=np.array(R,float).T;X=gaussian_filter1d(X,2,mode='nearest');q[a,0]=np.interp(q[a,2],Z,X);q[:,0]=gaussian_filter1d(q[:,0],3,mode='nearest')
    k=rdpkeep(q[:,[0,2]],.15);e['points']=[[round(float(c),1) for c in q[t]] for t in k];hwn[e['from']]=[v for v in hwn[e['from']] if False]+[q[0,[0,2]]];hwn[e['to']]=[q[-1,[0,2]]];print('   relined',i,len(R))
CX=([4250,4260,4270,4280,4290,4300,4310,4320,4330],[4260,4255.5,4250,4244,4237,4226,4218,4206,4197])
for i,t in((1216,1),(1226,-1)):reline(i,4250,4322,t,CX)
reline(1238,4684,4800,0,([4680,4700,4720,4740,4760,4780,4800],[3847,3836,3827,3817,3807,3796,3786]))
for n,v in hwn.items():N[n]['x'],N[n]['z']=[round(float(a),1) for a in np.mean(v,0)]
# the real northbound carriageway is the one through the toll booths (1181); the straight line beside it was never a road
for i in(1267,1184):E.remove(B[i])
g['nodes'].remove(N.pop(881));B[1181]['oneway']=True;B[1269]['oneway']=True
e=B[1269];e['from'],e['to']=e['to'],e['from'];e['points']=e['points'][::-1]
# 2. ramp ends slide along the highway to where the ramp really leaves it
def slide(n,x,z):
    a=[e for e in E if e['kind']=='highway' and e['to']==n][0];b=[e for e in E if e['kind']=='highway' and e['from']==n][0];P=a['points']+b['points'][1:];q=samp(P,.5);i=int(np.hypot(q[:,0]-x,q[:,2]-z).argmin())
    for e,v in((a,q[:i+1]),(b,q[i:])):
        k=rdpkeep(v[:,[0,2]],.15);e['points']=[[round(float(c),1) for c in v[j]] for j in k];e['length']=round(float(np.hypot(*np.diff(v[:,[0,2]],axis=0).T).sum()),1);assert e['length']>3
    N[n]['x'],N[n]['z']=[round(float(c),1) for c in q[i,[0,2]]];print('slid',n,N[n]['x'],N[n]['z'])
# these four were the real carriageway, seen as a separate road while the highway line lay beside it; the ramp joins the highway itself
for i in(797,830,1217,1261):E.remove(B[i])
slide(742,4558,3921);e=B[721];P=[q for q in e['points'] if q[0]>4616];y=N[742]['y'];e['points']=P+[[4604,y,3891],[4590,y,3895],[4575,y,3906],[N[742]['x'],y,N[742]['z']]];assert e['to']==681;e['to']=742
for n in(739,681,642):g['nodes'].remove(N.pop(n))
for i in(231,146,1062):B[i]['keep']=True                # the mirror test prefers a roof edge / a clearing here
N[953]['z']=5381.0;e=B[1176];e['points']=[[e['points'][0][0],e['points'][0][1],5381.0],e['points'][-1]];e['keep']=True   # forecourt beside the street looks like road
slide(125,4057,1203);slide(124,4092,1229);slide(119,4033,1147)
N[128]['x'],N[128]['z']=4049,1258
N[113]['x'],N[113]['z']=4095,1154;N[98]['x'],N[98]['z']=4032,1066
# guides
import re                                           # 1049: the dark forecourt beside this street looks like road, so read the street off its white edge lines
def street(x,z0,z1):
    t=''.join('W' if min(c)>200 else '#' if abs(c-np.array([82,88,92])).max()<22 else '.' for c in w['c'][z0+O:z1+O,x+O].astype(int));m=list(re.finditer('W###W###W|W#######W',t));return z0+m[-1].start()+4 if m else None
GUIDE[1049]=[(3109,5428),(3109,5406),(3109,5333),(3111,5325),(3117,5319.5),(3126,5318)]+[(x,z) for x in range(3140,3480,8) for z in [street(x,5230,5330)] if z]+[(3491,5247)];B[1049]['keep']=True;print(GUIDE[1049])
B[1183].update({'from':B[1183]['to'],'to':B[1183]['from'],'points':B[1183]['points'][::-1],'oneway':True})
for i,G in GUIDE.items():
    e=B[i];y=np.array(e['points'])[:,1];f=np.array([N[e['from']]['x'],N[e['from']]['z']]);Gx=np.array(G,float)
    if math.dist(f,Gx[0])>math.dist(f,Gx[-1]):Gx=Gx[::-1]
    q=samp(Gx);e['points']=[[a,float(np.interp(t,np.linspace(0,1,len(y)),y)),b] for (a,b),t in zip(q,np.linspace(0,1,len(q)))];print('guide',i,e['from'],e['to'])
# tree-lined avenue, x 4076, z 838-998: two separate roadways, traffic on the right
def node(x,y,z):n=max(N)+1;N[n]=dict(id=n,x=x,y=y,z=z,degree=0,component=0);g['nodes'].append(N[n]);return n
def road(a,b,P,like,**k):
    P=[[N[a]['x'],N[a]['y'],N[a]['z']]]+P+[[N[b]['x'],N[b]['y'],N[b]['z']]];e=dict(like,**{'id':max(x['id'] for x in E)+1,'from':a,'to':b,'points':[[float(c) for c in q] for q in P],'inferred':None,'length':sum(math.dist(u[::2],v[::2]) for u,v in zip(P,P[1:]))},**k);E.append(e)
top,bot,side=node(4076,71,837),84,69;like=dict(B[330],width=4,blocks=1.0);T0=B[123]['points'][0]
for i in(123,1310,330,1065,1341,1077,807):E.remove(B[i])
N[bot]['x'],N[bot]['z']=4075.5,1000;N[53]['x']=4076;N[side]['x'],N[side]['z']=4080,938
road(53,top,[],dict(like,width=7),fixed=True)
road(top,bot,[[4073,71,845],[4073,70,872],[4073,70,990]],like,fixed=True,oneway=True)
road(bot,side,[[4080,70,990]],like,fixed=True,oneway=True)
road(side,top,[[4080,70,872],[4080,71,845]],like,fixed=True,oneway=True)
for n in(62,63,75,66,70):g['nodes'].remove(N.pop(n))
# two straight northern streets under trees and beams, pieced together from fragments before: x 4137 and x 4248, read from the blocks
like=dict(B[886],width=7,blocks=1.0)
for i in(886,862,1338,512,1143,1144,281):E.remove(B[i])
for n,x,z in((55,4137,821.5),(68,4137,938.5),(86,4137,998.5),(102,4137,1073),(48,4248,772),(73,4248,960)):N[n]['x'],N[n]['z']=x,z
for a,b in((68,86),(86,102),(48,73)):road(a,b,[],like,fixed=True)
# z 828-932 has a planted strip: two one-way lanes, x 4134 southbound and 4140 northbound
u,v=node(4137,70,828),node(4137,70,932);road(55,u,[],like,fixed=True);road(v,68,[],like,fixed=True)
road(u,v,[[4134,70,833],[4134,70,927]],dict(like,width=3),fixed=True,oneway=True);road(v,u,[[4140,70,927],[4140,70,833]],dict(like,width=3),fixed=True,oneway=True)
# waterfront road runs on to a turning circle; the diagonal street stops at the pavement before it
e=B[1093];E.remove(e);c_,d_=node(2803,65,4423),node(2788,65,4419)
road(866,d_,[[2766,69,4394.5],[2773,67,4401.5],[2780,66,4409.5]],dict(e,width=6),fixed=True)
road(867,c_,[[2768,67,4444.5],[2776,67,4441.5],[2784,66,4437.5],[2791,65,4431.5],[2797,65,4426]],dict(e,width=9),fixed=True)
for n in(76,92,64):g['nodes'].remove(N.pop(n))
# planted boulevard, x 1934, z 1158-1308: roadways at x 1927 (southbound) and 1941 (northbound)
like=dict(B[1383],width=5,blocks=1.0);e=B[949];E.remove(B[1383]);nw=node(1927,68,1158);N[116]['x'],N[116]['z']=1941,1158
P=e['points'] if e['to']==116 else e['points'][::-1];P=[q for q in P if q[0]<1924]+[[1927,68,1158]]
e['points'],e['from'],e['to']=P,(e['from'] if e['to']==116 else e['to']),nw
road(nw,116,[],dict(like,width=8),fixed=True)
road(nw,134,[[1927,68,1296]],like,fixed=True,oneway=True);road(134,116,[[1941,68,1296]],like,fixed=True,oneway=True)
# tram boulevard: straight roadways at z 4142.5 (westbound) and 4161.5 (eastbound), a junction on each at every cross street
BV=[802,816,804,808,810,809,813,805,801,815,807,814,811,812,806];ext=set(BV)|{799};ZN,ZS=4142.5,4161.5;like=dict(B[859],width=4,blocks=1.0);ND,SD={},{}
E[:]=[e for e in E if not(e['from'] in ext and e['to'] in ext) and e['id'] not in(1173,228,238)]
for n in BV:
    y=N[n]['y'];x=round(N[n]['x'],1);ND[n]=node(x,y,ZN);SD[n]=node(x,y,ZS)
for e in E:
    for j,k in((0,'from'),(-1,'to')):
        if e[k] in ext:
            far=e['points'][-1 if j==0 else 0];n=816 if e[k]==799 else e[k];north=far[2]<4152;t=ND[n] if north else SD[n];P=e['points'] if j==0 else e['points'][::-1]
            # drop the old lead-in to the middle of the junction
            P=[q for q in P if (q[2]<ZN-3 if north else q[2]>ZS+3)] or [P[-1]];P=[[N[t]['x'],N[t]['y'],N[t]['z']]]+P;e['points']=P if j==0 else P[::-1];e[k]=t
for n in BV:road(ND[n],SD[n],[],dict(like,width=8),fixed=True)
for a,b in zip(BV,BV[1:]):road(ND[b],ND[a],[],like,fixed=True,oneway=True);road(SD[a],SD[b],[],like,fixed=True,oneway=True)
fork=node(2779,72,4152);road(803,fork,[],dict(like,width=12),fixed=True)
road(ND[802],fork,[[2818,72,4143],[2800,72,4145.5],[2789,72,4149]],like,fixed=True,oneway=True);road(fork,SD[802],[[2789,72,4155],[2800,72,4158.5],[2818,72,4161]],like,fixed=True,oneway=True)
road(ND[806],800,[],like,fixed=True);road(SD[806],817,[],like,fixed=True)
for n,z in((800,ZN),(817,ZS)):
    N[n]['z']=z
    for e in E:
        if e['to']==n:e['points'][-1][2]=z
for n in ext:g['nodes'].remove(N.pop(n))
# 3. every other road
M=[]
for e in E:
    if e['kind']=='highway' or e.get('fixed') or e.get('keep') or e['length']<16 or e['inferred'] in('gap','tee'):continue
    q=samp(e['points']);p=q[:,[0,2]].copy()
    half=float(np.clip((e['width'] or 8)/2+3,6,10));cut=min(int(len(p)*.25),9);cov=e['inferred']=='traced' or e['surface']=='paved-north'
    def centre(blocks):
        p=q[:,[0,2]].copy()
        for reach,sm in((5,4),(2.5,3)):
            nv=normals(p,4);C,o,ok=mirror_under(p,nv,half,reach,q[:,1])
            if not cov:
                C1,_,ok1=mirror(p,nv,half,reach,q[:,1]);C=C1+.5*C if blocks else C1;ok=ok1&ok if blocks else ok1
            ok[:cut]=False;ok[len(ok)-cut:]=False
            if ok.sum()<10:break
            z=track(C,o,ok,11,.01,.006);i=np.arange(len(z));z=np.interp(i,i[ok],z[ok]);p=p+nv*gaussian_filter1d(z,sm,mode='nearest')[:,None]
        return p
    def turn(p):v=np.diff(p[::6],axis=0);h=np.unwrap(np.arctan2(v[:,1],v[:,0]));return abs(np.diff(h)).sum()
    p=centre(True)
    if not cov:
        r=centre(False);t0,t1,t2=[turn(v) for v in(q[:,[0,2]],p,r)]
        if t2<t1-.15:p,t1=r,t2
        if t1>t0+.6:print('   too wavy, kept as it was',e['id'],p[len(p)//2].round(),'%.1f %.1f'%(t0,t1));continue
    M.append(np.median(np.hypot(*(p-q[:,[0,2]]).T)));k=rdpkeep(p);e['points']=[[float(p[a,0]),float(q[a,1]),float(p[a,1])] for a in k];e['length']=float(np.hypot(*np.diff(p,axis=0).T).sum())
print('roads recentred',len(M),'typical shift %.2f'%np.median(M),'over 2 blocks:',int((np.array(M)>2).sum()))
json.dump(g,open(sys.argv[2],'w'))
