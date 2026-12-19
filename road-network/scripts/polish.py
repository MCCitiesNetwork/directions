"""polish.py IN.json OUT.json : last hand corrections at junctions, read off the map: ramps join highways along the lane, streets run straight to the middle"""
import json,sys,math,numpy as np
g=json.load(open(sys.argv[1]));E={e['id']:e for e in g['edges']};N={n['id']:n for n in g['nodes']}
def xz(n):return N[n]['x'],N[n]['z']
def samp(p,step=.5):
    p=np.array(p,float);s=np.r_[0,np.cumsum(np.hypot(*np.diff(p[:,[0,2]],axis=0).T))];t=np.linspace(0,s[-1],max(1,round(s[-1]/step))+1);return np.stack([np.interp(t,s,p[:,i]) for i in range(3)],1)
def rdp(p,eps=.15):
    k=[0,len(p)-1];st=[(0,len(p)-1)]
    while st:
        a,b=st.pop()
        if b-a<2:continue
        d=p[b]-p[a];l=np.hypot(d[0],d[2]);v=p[a:b+1]-p[a];r=abs(v[:,0]*d[2]-v[:,2]*d[0])/l if l else np.hypot(v[:,0],v[:,2]);r=np.maximum(r,abs(v[:,1]-np.linspace(0,d[1],len(v)))*.4);i=int(r.argmax())
        if r[i]>eps:k.append(a+i);st+=[(a,a+i),(a+i,b)]
    return p[sorted(set(k))]
def setp(e,p):
    p=np.array(p,float);e['points']=[[round(float(c),1) for c in q] for q in p]
    for j,k in((0,'from'),(-1,'to')):n=N[e[k]];e['points'][j]=[n['x'],n['y'],n['z']]
    e['length']=round(sum(math.dist(a[::2],b[::2]) for a,b in zip(e['points'],e['points'][1:])),1)
def soft(P,k=3):
    for _ in range(k):P=[P[0]]+[[.75*a+.25*b for a,b in zip(p,q)] if h==0 else [.25*a+.75*b for a,b in zip(p,q)] for p,q in zip(P,P[1:]) for h in(0,1)]+[P[-1]]
    return P
def re(i,n,pts=(),cut=9):
    """redraw the end of road i at junction n: from the junction through pts, then on along the old line"""
    e=E[i];s=1 if e['from']==n else -1;assert n in(e['from'],e['to']),(i,n);q=samp(e['points'][::s])
    if pts:d=np.hypot(q[:,0]-pts[-1][0],q[:,2]-pts[-1][1]);j=int(d.argmin())+8
    else:d=np.hypot(q[:,0]-N[n]['x'],q[:,2]-N[n]['z']);j=int(np.nonzero(d<cut)[0].max())+1 if (d<cut).any() else 0
    keep=q[j:] if j<len(q)-6 else q[-1:];P=[xz(n)]+list(pts)+[(keep[0][0],keep[0][2])];P=soft([list(map(float,p)) for p in P]);s_=np.r_[0,np.cumsum([math.dist(a,b) for a,b in zip(P,P[1:])])];y=N[n]['y']+(keep[0][1]-N[n]['y'])*s_/s_[-1]
    p=np.concatenate([[[a,b,c] for (a,c),b in zip(P,y)],keep[1:]]);setp(e,rdp(samp(p))[::s])
def mv(n,x,z):N[n]['x'],N[n]['z']=float(x),float(z)
def slide(n,a,b,x,z):
    """move junction n along the road made of a and b to the point nearest x,z"""
    A=E[a]['points'][::1 if E[a]['to']==n else -1];B=E[b]['points'][::1 if E[b]['from']==n else -1];q=samp(A+B[1:],.25);d=np.hypot(q[:,0]-x,q[:,2]-z);j=int(d.argmin());assert 4<j<len(q)-4 and d[j]<4,(n,d[j],j)
    N[n].update(x=round(float(q[j,0]),1),y=round(float(q[j,1]),1),z=round(float(q[j,2]),1));setp(E[a],rdp(q[:j+1])[::1 if E[a]['to']==n else -1]);setp(E[b],rdp(q[j:])[::1 if E[b]['from']==n else -1])
def node(x,z,y):i=max(N)+1;N[i]=dict(id=i,x=round(float(x),1),y=round(float(y),1),z=round(float(z),1),degree=0,component=0);return i
def new(a,b,like,pts=()):
    i=max(E)+1;e=E[i]=dict(E[like],id=i,inferred=None);e.pop('proven',None);e.pop('tunnel',None);e['from'],e['to']=a,b;P=soft([[*xz(a)]]+[list(p) for p in pts]+[[*xz(b)]]);y=np.linspace(N[a]['y'],N[b]['y'],len(P));setp(e,rdp(np.array([[p[0],v,p[1]] for p,v in zip(P,y)])));return i
def split(i,x,z):
    e=E[i];q=samp(e['points'],.25);j=int(np.hypot(q[:,0]-x,q[:,2]-z).argmin());m=node(q[j,0],q[j,2],q[j,1]);k=max(E)+1;E[k]=dict(e,id=k);E[k]['from']=m;e['to']=m;setp(e,rdp(q[:j+1]));setp(E[k],rdp(q[j:]));return m
def swap(i,a,b):e=E[i];e['from' if e['from']==a else 'to']=b
def hw(n):return [e['id'] for e in E.values() if e['kind']=='highway' and n in(e['from'],e['to'])]
# ramps on to highways
for n,r,at,pts in(
 (109,226,(2749.5,1127),[(2743.6,1143.5),(2741.7,1152),(2742.6,1160),(2745.5,1170),(2749.5,1182)]),
 (158,993,(2333,1960),[(2326.6,1978),(2325.4,1986),(2327,1994),(2330,2002),(2333.5,2012)]),
 (151,337,(4362.5,1889),[(4371.5,1908),(4375,1918),(4378.5,1926),(4384,1934),(4392,1940),(4407,1952)]),
 (329,893,(2576,3197.7),[(2564,3199.6),(2554,3202.7),(2544,3205.3),(2534,3206.5)]),
 (328,279,None,[(2609,3199),(2618,3202),(2628,3205),(2640,3206.5)]),
 (174,788,(2286,2054),[(2295.5,2040),(2301,2032),(2306,2026.7),(2312,2023.5),(2320,2022.4)]),
 (537,375,(4486,3658.8),[(4500,3655.5),(4513,3652),(4528,3648.3),(4541,3645.5),(4552,3643),(4562,3640),(4577,3636)]),
 (542,126,(4538,3664.6),[(4558,3665.3),(4570.5,3663),(4583,3661.7),(4594,3662),(4605.5,3665),(4613,3668.6),(4622,3674)]),
 (370,269,(3755,3251.5),[(3768.5,3258.5),(3776,3262.8),(3782,3266),(3789,3269),(3796,3273),(3801.5,3281),(3803.5,3291)]),
 (365,576,(2313.8,3236),[(2313,3244),(2314.2,3251),(2315.6,3258),(2316.5,3265.5)]),
 (548,1467,(4712,3661),[(4709,3675),(4705.5,3685),(4703,3694),(4701.5,3705),(4700.5,3718)]),
 (918,988,(2602,5034),[(2594,5022.5),(2589,5016.7),(2583,5011),(2577.4,5004),(2575.2,4998),(2575.7,4991.7),(2578.6,4985.5),(2584,4979)]),
 (133,1137,(4150,1316),[(4139,1309),(4129,1301.5),(4119,1295.5),(4106,1287.5)])):
    h=hw(n);assert len(h)==2,(n,h)
    if at:slide(n,*h,*at)
    re(r,n,pts)
# cloverleaf: loop and ramp run side by side behind a kerb and meet past its end
mv(122,2757.5,1219);re(226,122,[(2761,1213),(2762.8,1206),(2761.5,1200),(2757,1194),(2750.5,1183.6)]);re(227,122,[(2756.2,1212),(2755,1206),(2753,1201),(2749,1197),(2743.6,1194),(2737,1192.6)]);re(145,122,[(2754,1224),(2748,1228.5)])
mv(172,2232.5,2022);re(977,172,[(2235.5,2016)]);re(787,172,[(2228.8,2030),(2228,2037),(2231,2044),(2236,2052),(2244,2066)]);re(744,172,[(2234.7,2028),(2235.8,2034),(2238,2040),(2242,2044.7),(2247,2048),(2253.4,2049.7)])
mv(168,2343,2047);re(993,168,[(2346.3,2041),(2347.3,2036),(2346.4,2030.6),(2342,2024.4),(2335.7,2014.4)]);re(788,168,[(2340.6,2041),(2339.8,2036),(2337.6,2030.6),(2332.6,2026),(2327,2023.4),(2320,2022.4)]);re(409,168,[(2340.6,2053),(2335,2064)])
# town streets
mv(108,4103.3,1133);re(1133,108,[(4104.2,1128.5),(4102.5,1122)]);re(1134,108,[(4100.5,1139),(4095,1147.5)]);re(1132,108,cut=3)
swap(870,364,352);mv(364,2924,3245.6);re(444,364,cut=3);re(870,352,[(2936,3230.5),(2950,3230.7)]);re(183,364,[(2924.2,3254),(2923.8,3268)]);re(10,364,[(2916,3253.5)])
mv(383,3467,3317.3);mv(402,3467.5,3342);re(131,383,[(3459,3317.6),(3450,3318)]);re(132,383,[(3467.2,3330)]);re(132,402,cut=4);re(9,402,cut=4);re(68,402,cut=4);re(1098,383,[(3467,3300)]);m=split(1098,3467,3306);swap(667,383,m);re(667,m,[(3476,3306),(3488,3305.7)])
mv(547,3852.5,3687.4);s=node(3852.5,3671.5,N[547]['y']);swap(374,547,s);re(374,s,[(3860,3668)]);re(373,547,[(3838,3687.4)]);re(527,547,[(3864,3687.4),(3876,3687.4)]);re(812,547,[(3852.5,3700)]);new(s,547,812);new(s,576,374,[(3845,3677.6),(3832,3682.8)])
mv(577,3151.6,3687.5);re(543,577,[(3151.8,3676),(3151.8,3664)]);re(542,577,[(3139,3687.5)]);re(211,577,[(3165,3687.4),(3185,3687)]);re(210,577,[(3151.8,3704),(3152,3722)])
mv(641,2341.6,3798.2);mv(614,2371.9,3798.5);re(713,641,[(2332,3798.2),(2320,3798.5)]);re(952,641,[(2341.6,3788)]);re(60,641,[(2341.7,3812)]);re(439,641,[(2355,3798.3)]);re(439,614,cut=3);re(438,614,[(2383,3798.7)]);re(440,614,[(2377,3793.5)])
mv(687,3701.5,3908.7);re(736,687,[(3703.3,3896)]);re(855,687,[(3699.6,3921)]);re(61,687,[(3712,3908.9),(3724,3909)]);re(320,687,[(3690,3908.6)])
slide(659,171,891,3737,3849.5);re(172,659,[(3736.8,3843),(3736.8,3828)]);re(930,659,[(3744,3852.3)])
slide(595,643,644,3815.6,3768.3);re(645,595,[(3814.8,3760),(3814.6,3747)])
re(42,884,[(3003,4737),(3014,4738)])
mv(957,3491.6,5429.5);re(142,957,[(3491.6,5418)]);re(1074,957,[(3498,5423.5),(3508,5414.5)]);re(1106,957,[(3482,5438.5),(3472,5447.8)])
# tram crossing: the diagonal street goes straight over
for i in(207,530):swap(i,471,474)
del E[539];re(207,474,[(2785.9,3494)]);re(530,474,[(2773.5,3493.3),(2761.5,3482)])
# two streets that reach the roundabout at different places
m=split(819 if E[819]['from']==532 else 1023,3938.7,3645.6);slide(532,*[e['id'] for e in E.values() if e.get('roundabout') and 532 in(e['from'],e['to'])],3934.2,3638.3);swap(525,532,m);re(525,m,[(3932,3652.8),(3926.5,3658.2)]);re(374,532,[(3927,3641.3),(3919.5,3644.5)])
m=split(min((e['id'] for e in E.values() if e['kind']=='road' and 686 in(e['from'],e['to'])),key=lambda i:np.hypot(*(samp(E[i]['points'])[:,[0,2]]-[3312,3901]).T).min()),3312,3901.5);swap(1045,686,m);re(1045,m,[(3322,3896)])
for i in(444,132,373,439,320,1132,210):e=E[i];setp(e,[[*q] for q in((N[e['from']]['x'],N[e['from']]['y'],N[e['from']]['z']),(N[e['to']]['x'],N[e['to']]['y'],N[e['to']]['z']))])     # short links: straight
d={}
for e in E.values():
    for k in('from','to'):d[e[k]]=d.get(e[k],0)+1
    for j,k in((0,'from'),(-1,'to')):n=N[e[k]];e['points'][j]=[n['x'],n['y'],n['z']]
g['edges']=list(E.values());g['nodes']=[n for n in N.values() if n['id'] in d];json.dump(g,open(sys.argv[2],'w'),separators=(',',':'))
