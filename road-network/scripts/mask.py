"""Classify road surface pixels. Output: cls (0 none,1 paved,2 bridge,3 north,4 unpaved) and road height."""
import numpy as np,sys
from scipy import ndimage as nd
from skimage.morphology import remove_small_holes,remove_small_objects
W=sys.argv[1]; d=np.load(W+'/work/world.npz'); c=d['c'].astype(int); h=d['h'].astype(int)
key=c[...,0]<<16|c[...,1]<<8|c[...,2]; K=lambda q:q[0]<<16|q[1]<<8|q[2]
disk=lambda r:np.hypot(*np.ogrid[-r:r+1,-r:r+1])<=r
def dil(m,r): return nd.distance_transform_edt(~m)<=r
def ero(m,r): return nd.distance_transform_edt(m)>r
def close(m,r): return ero(dil(m,r),r)
def opn(m,r): return dil(ero(m,r),r)
def mix(cols,frac,kinds,share,w=9):
    tot=np.zeros(key.shape,np.float32);n=np.zeros(key.shape,np.int8);any_=np.zeros(key.shape,bool)
    for q in cols:
        m=key==K(q);any_|=m;f=nd.uniform_filter(m.astype(np.float32),w);tot+=f;n+=f>=share
    return any_&(tot>=frac)&(n>=kinds)
paved=(key==K((86,91,91)))|(key==K((76,81,84)))
north=mix([(60,57,60),(62,68,71),(76,81,84),(54,54,55),(77,77,80)],.24,3,.03)
dirt=mix([(114,84,48),(144,103,76),(91,63,24),(148,121,65),(119,85,59)],.5,4,.05)
# bridge decks: elongated grey-concrete strips that meet paved road at the same level
bk=(key==K((54,57,61)))|(key==K((108,109,102)));g=opn(close(bk,3),2); lab,n=nd.label(g,np.ones((3,3)))
ip=nd.distance_transform_edt(~paved,return_indices=True); dp,ii=ip
touch=g&(dp<=5)&(abs(h-h[ii[0],ii[1]])<=1)
tl=np.bincount(lab[touch],minlength=n+1); area=np.bincount(lab.ravel()); mw=nd.maximum(nd.distance_transform_edt(g),lab,np.arange(n+1))
ok=[i for i in range(1,n+1) if tl[i]>=5 and area[i]>=600 and area[i]/(2*mw[i])**2>=4]
print('bridge comps',[(int(area[i]),*[int(v.mean()-500) for v in np.nonzero(lab==i)][::-1]) for i in ok]); bridge=np.isin(lab,ok)&bk
# paved seeds inside north mix become north only where the mix is clearly present
cls=np.zeros(key.shape,np.uint8); cls[dirt]=4; cls[paved]=1; cls[north]=3; cls[bridge]=2
# yellow box-junction pattern counts as road surface
Y=key==K((186,133,35)); box=Y&(nd.uniform_filter(Y.astype(np.float32),5)>=.2)
dist,idx=nd.distance_transform_edt(cls==0,return_indices=True); box&=(dist<=14)&(abs(h-h[idx[0],idx[1]])<=1)&(cls==0); cls[box]=1
# drop specks (signal arms, lamps) sitting well above or below the road around them
idx=nd.distance_transform_edt(cls==0,return_distances=False,return_indices=True); hf=h[idx[0],idx[1]].astype(np.int16)
cls[(cls>0)&(abs(hf-nd.median_filter(hf,9))>3)]=0
seed=cls>0
marks=np.isin(key,[K(q) for q in [(236,230,223),(186,133,35),(143,61,46),(225,227,227),(188,188,188)]])
dist,idx=nd.distance_transform_edt(~seed,return_indices=True)
hn=h[idx[0],idx[1]]
seed2=seed|(marks&(dist<=6)&(abs(h-hn)<=1))
# thin things over a lane (signal arms, poles): road on both sides, same level, up to 3 blocks apart
for a in (0,1):
    for w in (1,2,3):
        for k in range(1,w+1):
            l=np.roll(seed2,k,a);r=np.roll(seed2,k-w-1,a);hl=np.roll(hn,k,a);hr=np.roll(hn,k-w-1,a)
            seed2=seed2|(l&r&(abs(hl-hr)<=1))
m=close(seed2,4)
dist,idx=nd.distance_transform_edt(~seed,return_indices=True)
H=h[idx[0],idx[1]]; C=cls[idx[0],idx[1]]
m&=dist<=9
# cut at level changes: lower side loses its edge so overpasses do not join the road beneath
H2=np.where(m,H,-999); up=nd.maximum_filter(H2,3); m&=~(up-H>3)
m=remove_small_holes(m,120); dist,idx=nd.distance_transform_edt(~seed,return_indices=True);H=h[idx[0],idx[1]];C=cls[idx[0],idx[1]]
up=nd.maximum_filter(np.where(m,H,-999),3); m&=~(up-H>3)
m=opn(m,1.6)&m
up=nd.maximum_filter(np.where(m,H,-999),3); m&=~(up-H>3)
m=remove_small_objects(m,500,connectivity=2)
wide=opn(m,27); print('wide px',wide.sum())
np.savez_compressed(W+'/work/mask.npz',m=m,H=H.astype(np.int16),C=C,wide=wide)
from PIL import Image
o=(d['c']//3).copy()
for k,col in {1:(255,200,60),2:(0,255,160),3:(90,170,255),4:(255,110,60)}.items(): o[m&(C==k)]=col
o[wide]=(255,0,255); Image.fromarray(o).save(W+'/work/cls.png'); Image.fromarray(o).resize((1400,1400),Image.BOX).save(W+'/work/cls_small.png')
print({k:int((m&(C==k)).sum()) for k in range(1,5)})
