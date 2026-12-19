"""vertical cross-section of real blocks: x0,x1,z0,z1,y0,y1  (a line of columns); prints letters + legend"""
import sys;sys.path.insert(0,sys.argv[1]+'/src')
from anvil import *
W=sys.argv[1];CH={}
def load(cx,cz):
    if (cx,cz) not in CH:
        f=f'{W}/new/overworld/region/r.{cx>>5}.{cz>>5}.mca';b=open(f,'rb').read();i=(cz&31)*32+(cx&31);o=int.from_bytes(b[i*4:i*4+3],'big')*4096;n=struct.unpack_from('>I',b,o)[0];r=b[o+5:o+4+n]
        c=nbt(zlib.decompress(r) if b[o+4]==2 else gzip.decompress(r) if b[o+4]==1 else r);CH[cx,cz]={s['Y']:blocks(s) for s in c['sections']}
    return CH[cx,cz]
def get(x,y,z):
    s=load(x>>4,z>>4).get(y>>4)
    if s is None:return 'air'
    p,a=s;return (p[0] if a is None else p[a[(y&15)*256+(z&15)*16+(x&15)]]).replace('minecraft:','')
for a in sys.argv[2:]:
    x0,x1,z0,z1,y0,y1=map(int,a.split(','));L={};print('==',a)
    for y in range(y1,y0-1,-1):
        r=''
        for x in range(x0,x1+1):
            for z in range(z0,z1+1):
                n=get(x,y,z);r+=' ' if 'air' in n and 'stair' not in n else L.setdefault(n,'#abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789@%&*+=?!'[len(L)%71])
        print(y,'|'+r)
    print({v:k for k,v in L.items()})
