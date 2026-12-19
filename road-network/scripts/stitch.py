import numpy as np, sys
from PIL import Image
W=sys.argv[1]; N=14*500
c=np.zeros((N,N,3),np.uint8); h=np.zeros((N,N),np.int16)
for x in range(-1,13):
    for z in range(-1,13):
        a=np.array(Image.open(f'{W}/tiles/x{x}_z{z}.png').convert('RGBA'))
        i,j=(z+1)*500,(x+1)*500
        c[i:i+500,j:j+500]=a[:500,:500,:3]
        m=a[501:1001,:500].astype(int); v=m[...,1]*256+m[...,2]
        h[i:i+500,j:j+500]=np.where(v>32767,v-65536,v)
np.savez(f'{W}/work/world.npz',c=c,h=h)
im=Image.fromarray(c); im.save(f'{W}/work/world.png'); im.resize((1400,1400),Image.BOX).save(f'{W}/work/small.png')
from collections import Counter
# palette of dark neutrals, unshaded exact colours
f=c.reshape(-1,3); sel=f[(np.ptp(f,axis=1)<=16)&(f.mean(1)<115)&(f.mean(1)>25)]
print(Counter(map(tuple,sel.tolist())).most_common(40))
