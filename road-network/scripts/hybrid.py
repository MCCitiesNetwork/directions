"""Final road surface: the overview surface, plus streets the blocks prove under cover, minus car parks."""
import numpy as np,sys
W=sys.argv[1];O=500;a=np.load(W+'/work/mask_img.npz');b=np.load(W+'/work/mask_blocks.npz');m,H,C=a['m'].copy(),a['H'].copy(),a['C'].copy()
# x0,x1,z0,z1 - streets hidden under the central park, the raised railway, stations and the terminal
ADD=[(2772,2800,3395,3560),(2768,2802,3800,4030),(3496,3518,3735,3795),(3103,3128,3262,3302),(3103,3128,3385,3450),(3510,3618,3715,3735),(3040,3072,3620,3640),(3080,3110,3920,3940),(3768,3790,505,550),(3430,3515,520,545),(4082,4135,988,1006),(4475,4510,2038,2072),(2840,2860,4320,4352)]
# roofs and car parks that only look like roads from above
DROP=[(3090,3138,5090,5215),(2594,2634,3470,3512),(2940,2986,4905,4953),(2430,2470,3968,3998),(2714,2735,3516,3560),(2714,2735,3807,3852),(2714,2735,3574,3794)]  # last three: the central underpass, listed in graph2
for x0,x1,z0,z1 in DROP:m[z0+O:z1+O,x0+O:x1+O]=False
for x0,x1,z0,z1 in ADD:
    s=np.s_[z0+O:z1+O,x0+O:x1+O];n=b['m'][s]&~m[s];H[s]=np.where(n,b['H'][s],H[s]);C[s]=np.where(n,b['C'][s],C[s]);m[s]|=n;print((x0,z0),'added',int(n.sum()))
# airport terminal: departures (y 78) lies right above arrivals (y 70); keep departures here, arrivals is a listed connection in graph2
from scipy import ndimage as nd
K=np.load(W+'/work/reach.npz')['key'];Y=K%256;Z,X=np.divmod(K//256,7000);X=X-O;Z=Z-O;c=5223+(X-2722)*.3115
for x in range(2706,2913):
    k=5223+(x-2722)*.3115;m[int(k-31 if x>2732 else k-9)+O:int(k+11)+O,x+O]=False
m[5207+O:5232+O,2712+O:2731+O]=False
i=(X>=2700)&(X<=2914)&(abs(Z-c)<=10)&(Y>=75)&(Y<=79);d=np.zeros_like(m);d[Z[i]+O,X[i]+O]=True;d=nd.binary_closing(d,np.ones((7,7)))
m|=d;H[d]=78;C[d]=1;print('departures deck',int(d.sum()))
np.savez_compressed(W+'/work/mask.npz',m=m,H=H,C=C,wide=a['wide'])
