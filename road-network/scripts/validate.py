import json,sys,math,numpy as np
from collections import Counter
W=sys.argv[1];g=json.load(open(W+'/work/roads.json'));N={n['id']:n for n in g['nodes']}
assert all(e['from'] in N and e['to'] in N for e in g['edges'])
for e in g['edges']:
    a,b=N[e['from']],N[e['to']];p=e['points']
    assert p[0][::2]==[a['x'],a['z']] and p[-1][::2]==[b['x'],b['z']],e
def sd(p,a,b):
    vx,vz=b[0]-a[0],b[2]-a[2];l=vx*vx+vz*vz;t=0 if not l else max(0,min(1,((p[0]-a[0])*vx+(p[1]-a[2])*vz)/l));return math.hypot(p[0]-a[0]-t*vx,p[1]-a[2]-t*vz)
B=json.load(open(W+'/bm/markers.json'))['Busses']['markers'].values();far=[]
for b in B:
    q=(b['position']['x'],b['position']['z']);d,e=min((min(sd(q,u,v) for u,v in zip(e['points'],e['points'][1:])),e['id']) for e in g['edges'])
    if d>15:far.append((round(d),b['label'],*map(int,q)))
print('bus stops near road',len(B)-len(far),'of',len(B),sorted(far,reverse=True))
# crossings without a node
S=[(e,u,v) for e in g['edges'] for u,v in zip(e['points'],e['points'][1:])];G={}
for i,(e,u,v) in enumerate(S):
    for x in range(int(min(u[0],v[0])//50),int(max(u[0],v[0])//50)+1):
        for z in range(int(min(u[2],v[2])//50),int(max(u[2],v[2])//50)+1):G.setdefault((x,z),[]).append(i)
X={}
for c in G.values():
    for i in c:
        for j in c:
            if j<=i:continue
            (e,a,b),(f,p,q)=S[i],S[j]
            if e is f or {e['from'],e['to']}&{f['from'],f['to']}:continue
            r=(b[0]-a[0],b[2]-a[2]);s=(q[0]-p[0],q[2]-p[2]);k=r[0]*s[1]-r[1]*s[0]
            if not k:continue
            t=((p[0]-a[0])*s[1]-(p[2]-a[2])*s[0])/k;w=((p[0]-a[0])*r[1]-(p[2]-a[2])*r[0])/k
            if 0<t<1 and 0<w<1:X[(e['id'],f['id'])]=(round(a[0]+t*r[0]),round(a[2]+t*r[1]),round(a[1]+t*(b[1]-a[1])),round(p[1]+w*(q[1]-p[1])),e['inferred'],f['inferred'])
print('crossings without junction',len(X));[print('  ',v) for v in X.values()]
g['crossings']=[dict(x=v[0],z=v[1],y1=v[2],y2=v[3],suspect=abs(v[2]-v[3])<4) for v in X.values()];json.dump(g,open(W+'/work/roads.json','w'),separators=(',',':'))
