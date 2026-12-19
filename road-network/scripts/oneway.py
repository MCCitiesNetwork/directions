"""Right-hand traffic: each highway carriageway runs so that the divider is on the driver's left. One-way edges go from -> to."""
import json,sys,math
from collections import defaultdict
W=sys.argv[1];p=W+'/work/roads.json';g=json.load(open(p));H=json.load(open(W+'/work/highway.json'));flip=0
for e in g['edges']:
    was=bool(e.get('oneway'));e['oneway']=e['kind']=='highway' or bool(e.get('oneway'))      # split avenues arrive already directed
    if e['kind']!='highway': continue
    div=H[e['carriageway'].split('-')[0]]['divider'];q=e['points'];vote=0
    for a,b in zip(q,q[1:]):
        dx,dz=b[0]-a[0],b[2]-a[2];mx,mz=(a[0]+b[0])/2,(a[2]+b[2])/2
        c=min(div,key=lambda v:(v[0]-mx)**2+(v[2]-mz)**2);vote+=(mx-c[0])*-dz+(mz-c[2])*dx   # right of heading is (-dz, dx)
    if vote<0 and not was: e['from'],e['to']=e['to'],e['from'];q.reverse();flip+=1      # directed highways keep their direction: the old divider trace is off in places
I=defaultdict(int);U=defaultdict(int);T=defaultdict(int)
for e in g['edges']:
    if e['kind']=='highway': U[e['from'],e['carriageway']]+=1;I[e['to'],e['carriageway']]+=1
print('one-way',sum(e['oneway'] for e in g['edges']),'flipped',flip,'conflicts',[k for k in set(U)|set(I) if U[k]>1 or I[k]>1])
out,inn=defaultdict(list),defaultdict(list)
for e in g['edges']:
    for a,b in [(e['from'],e['to'])]+([] if e['oneway'] else [(e['to'],e['from'])]): out[a].append(b);inn[b].append(a)
def reach(A,s):
    S={s};st=[s]
    while st:
        for v in A[st.pop()]:
            if v not in S:S.add(v);st.append(v)
    return S
C={n['id'] for n in g['nodes'] if n['component']==0};s=next(e['from'] for e in g['edges'] if e['kind']=='road' and e['from'] in C)
print('main network nodes',len(C),'reachable both ways',len(reach(out,s)&reach(inn,s)))
g['notes']=g['notes'].replace('Directions of travel are not set.','Traffic drives on the right; oneway edges run from -> to. Slip roads are not yet marked one-way.')
json.dump(g,open(p,'w'),separators=(',',':'))
