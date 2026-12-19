"""Road surface from real blocks: highest ROAD surface per column, whatever covers it."""
import numpy as np,sys,glob
from scipy import ndimage as nd
from scipy.sparse import coo_matrix
from scipy.sparse.csgraph import connected_components
W=sys.argv[1];O=500;N=7000
CITY={'cyan_terracotta','gray_concrete_powder'};NORTH={'mud','gray_wool','deepslate_tiles','deepslate_tile_slab','cobbled_deepslate','cobbled_deepslate_slab','chiseled_deepslate','cracked_deepslate_tiles','polished_deepslate','gray_concrete_powder','black_concrete_powder','deepslate_tile_stairs','cobbled_deepslate_stairs'}
DIRT={'spruce_planks','rooted_dirt','podzol','dirt_path','coarse_dirt'};BRIDGE={'gray_concrete','tuff'}
MARK={'smooth_quartz','smooth_quartz_stairs','smooth_quartz_slab','quartz_block','quartz_slab','quartz_stairs','yellow_terracotta','red_terracotta','white_concrete_powder','white_concrete','polished_diorite','diorite','diorite_stairs','diorite_slab','polished_diorite_stairs','polished_diorite_slab','polished_andesite_slab','light_gray_wool','light_gray_concrete_powder'}
A=[]
for f in glob.glob(W+'/vox/*.npz'):
    d=np.load(f);nm=d['names'];code=np.array([1*(n in CITY)+2*(n in NORTH)+4*(n in DIRT)+8*(n in BRIDGE)+16*(n in MARK) for n in nm],np.uint8)
    k=code[d['b']];i=(k>0)&(d['y']>=50)&(d['y']<=135);tn=np.array([hash(n)%65521 for n in nm],np.uint16);A.append(np.stack([d['x'][i].astype(int)+O,d['z'][i].astype(int)+O,d['y'][i].astype(int),k[i].astype(int),np.unique(nm,return_inverse=True)[1][d['b'][i]] if False else d['b'][i].astype(int)*0+np.array([sorted(CITY|NORTH|DIRT|BRIDGE|MARK).index(n) if n in CITY|NORTH|DIRT|BRIDGE|MARK else 0 for n in nm])[d['b'][i]]],1))
A=np.concatenate(A);x,z,y,k,b=A.T
# local material mix, judged on cells within 2 blocks of height: NORTH and DIRT roads are recognised by variety
def mix(bit,frac,kinds,share):
    ok=np.zeros(len(x),bool);sel=np.nonzero(k&bit)[0]
    for y0 in range(50,136,3):
        s=sel[(y[sel]>=y0-2)&(y[sel]<y0+5)]
        if len(s)<200:continue
        tot=np.zeros((N,N),np.float32);cnt=np.zeros((N,N),np.int8)
        for t in np.unique(b[s]):
            g=np.zeros((N,N),np.float32);q=s[b[s]==t];g[z[q],x[q]]=1;g=nd.uniform_filter(g,9);tot+=g;cnt+=g>=share
        q=s[(y[s]>=y0)&(y[s]<y0+3)];ok[q]|=(tot[z[q],x[q]]>=frac)&(cnt[z[q],x[q]]>=kinds)
    return ok
import json
v=np.zeros((N,N),np.int16);vn=np.zeros((N,N),bool)
for e in json.load(open(W+'/work/roads_v2.json'))['edges']:
    for a_,b_ in zip(e['points'],e['points'][1:]):
        for t in np.linspace(0,1,max(2,int(np.hypot(a_[0]-b_[0],a_[2]-b_[2])))):v[int(a_[2]+(b_[2]-a_[2])*t)+O,int(a_[0]+(b_[0]-a_[0])*t)+O]=round(a_[1]+(b_[1]-a_[1])*t);vn[int(a_[2]+(b_[2]-a_[2])*t)+O,int(a_[0]+(b_[0]-a_[0])*t)+O]=e['surface']=='paved-north'
dv,iv=nd.distance_transform_edt(v==0,return_indices=True)
north=mix(2,.24,3,.03)|(((k&2)>0)&(dv[z,x]<=7)&vn[iv[0],iv[1]][z,x]&(abs(v[iv[0],iv[1]][z,x]-y)<=2));dirt=mix(4,.5,4,.05);city=(k&1)>0;bridge=(k&8)>0
road=city|north|dirt|bridge;cls=np.where(city,1,np.where(north,3,np.where(dirt,4,np.where(bridge,2,0))));print('road cells',{c:int((cls==c).sum()) for c in range(5)})
# 3-D flood: step up/down at most one block; may hop markings up to 3 wide
use=road|((k&16)>0);ix=np.nonzero(use)[0];X,Z,Y=x[ix],z[ix],y[ix];key=(Z.astype(np.int64)*N+X)*256+Y;o=np.argsort(key);key=key[o];ix=ix[o];X,Z,Y=X[o],Z[o],Y[o];I,J=[],[]
for dx,dz in [(1,0),(0,1),(1,1),(1,-1),(2,0),(0,2)]:
    for dy in(-1,0,1):
        t=((Z+dz)*np.int64(N)+X+dx)*256+Y+dy;p=np.searchsorted(key,t);p[p==len(key)]=0;h=key[p]==t;I.append(np.nonzero(h)[0]);J.append(p[h])
I,J=np.concatenate(I),np.concatenate(J);n,lab=connected_components(coo_matrix((np.ones(len(I),bool),(I,J)),(len(key),)*2),False)
R=road[ix];size=np.bincount(lab[R],minlength=n);main=size.argmax();print('flood: main piece',size[main],'of',R.sum(),'next',np.sort(size)[::-1][1:8])
# a piece not joined to the main one counts only if it carries a road we already know
on=R&(dv[Z,X]<=3)&(abs(v[iv[0],iv[1]][Z,X]-Y)<=3);hit=np.bincount(lab[on],minlength=n)
good=(hit>=60)&(hit>=.2*size);good[main]=True;print('kept pieces',int(good.sum()));keep=good[lab]&R
X,Z,Y,c,key,l=X[keep],Z[keep],Y[keep],cls[ix][keep],key[keep],lab[keep]
np.savez_compressed(W+'/work/reach.npz',key=np.sort(key))
seed=np.zeros((N,N),bool);H=np.zeros((N,N),np.int16);C=np.zeros((N,N),np.uint8);M=np.zeros((N,N),bool)
H[Z,X]=Y;C[Z,X]=c;seed[Z,X]=True;M[Z[l==main],X[l==main]]=True      # sorted by y, so the highest road wins
low=Y<H[Z,X]-2;print('road cells under another road',int(low.sum()))
np.savez_compressed(W+'/work/roadcells.npz',key=np.sort((z[use].astype(np.int64)*N+x[use])*256+y[use]))
mk=np.zeros((N,N),bool);i=ix[(k[ix]&16)>0];i=i[np.argsort(y[i])];dist,id_=nd.distance_transform_edt(~seed,return_indices=True);hn=H[id_[0],id_[1]];i=i[abs(hn[z[i],x[i]]-y[i])<=1];mk[z[i],x[i]]=True
s2=seed|(mk&(dist<=6))
for a in(0,1):
    for w in(1,2,3):
        for q in range(1,w+1):
            l_,r_=np.roll(s2,q,a),np.roll(s2,q-w-1,a);s2=s2|(l_&r_&(abs(np.roll(hn,q,a)-np.roll(hn,q-w-1,a))<=1))
dil=lambda m,r:nd.distance_transform_edt(~m)<=r
ero=lambda m,r:nd.distance_transform_edt(m)>r
m=ero(dil(s2,4),4)&(dist<=9);Hf,Cf=hn,C[id_[0],id_[1]]
cut=lambda m:m&~(nd.maximum_filter(np.where(m,Hf,-999),3)-Hf>3)
m=cut(m);lb,nn=nd.label(~m);a=np.bincount(lb.ravel());a[0]=0;sm=(a<=120)&(a>0);m|=sm[lb];m=cut(m);m=dil(ero(m,1.6),1.6)&m;m=cut(m)
lb,nn=nd.label(m,np.ones((3,3)));a=np.bincount(lb.ravel());a[0]=0;m=(a>=500)[lb]
np.savez_compressed(W+'/work/mask.npz',m=m,H=Hf.astype(np.int16),C=Cf,wide=np.zeros((1,1)))
old=np.load(W+'/work/mask_img.npz')['m'];new=m&~dil(old,6);gone=old&~dil(m,6)
for nme,q in(('new road area',new),('lost road area',gone)):
    lb,nn=nd.label(dil(q,3));a=np.bincount(lb[q],minlength=nn+1);t=np.argsort(a)[::-1][:22];print(nme,int(q.sum()),[(int(a[j]),*[int(v) for v in np.array(nd.center_of_mass(lb==j))[::-1]-O]) for j in t[:14] if a[j]>150])
from PIL import Image
im=(np.load(W+'/work/world.npz')['c']//3).copy();im[m]=(255,205,70);im[new]=(0,255,120);im[gone]=(255,0,255);Image.fromarray(im).save(W+'/work/cls.png');Image.fromarray(im).resize((1400,1400),Image.BOX).crop((280,130,1150,1290)).save(W+'/work/c.png')
