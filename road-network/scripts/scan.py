"""Every standable surface (solid block with 2+ clear blocks above), y 40..140, one npz per region."""
import sys,os,re;sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from anvil import *;from multiprocessing import Pool
R,OUT=sys.argv[1:3];Y0,NS=32,7
PASS=re.compile(r'(^|_)(air|carpet|sign|button|torch|lever|rail|pressure_plate|banner|sapling|flower|grass|fern|bush|vine|vines|tripwire|hook|string|roots|tulip|orchid|poppy|dandelion|allium|bluet|daisy|cornflower|lily|head|skull|snow|light|candle|cobweb|fire|leaves|petals|litter|redstone_wire|repeater|comparator|coral|fan|mushroom|wheat|carrots|potatoes|beetroots|kelp|seagrass|sprouts|fungus|lichen|moss_carpet|sugar_cane|bamboo|dripleaf|water|lava|bubble_column|barrier|structure_void)$')
NOPASS={'grass_block','moss_block','snow_block','redstone_torch_block','mushroom_stem'}
def one(f):
    rx,rz=map(int,re.findall(r'-?\d+',f)[:2]);ids={};names=[];solid=[];out=[];bad=0
    for i,c in chunks(f'{R}/{f}'):
        if isinstance(c,tuple) or 'sections' not in c:bad+=1;continue
        v=np.zeros((NS*16,16,16),np.uint16)
        def gid(n):
            n=n.replace('minecraft:','')
            if n not in ids:ids[n]=len(names);names.append(n);solid.append(n in NOPASS or not PASS.search(n))
            return ids[n]
        air=gid('air');v[:]=air
        for s in c['sections']:
            k=s.get('Y',-99)-Y0//16
            if not 0<=k<NS:continue
            b=blocks(s)
            if b is None:continue
            g=np.array([gid(n) for n in b[0]],np.uint16);v[k*16:k*16+16]=g[0] if b[1] is None else g[b[1]].reshape(16,16,16)
        so=np.array(solid)[v];t=so[8:108]&~so[9:109]&~so[10:110]
        y,z,x=np.nonzero(t);y=y+8;h=np.full(len(y),2,np.uint8);ok=np.ones(len(y),bool)
        for q in range(3,7):
            ok&=~so[np.minimum(y+q,NS*16-1),z,x];h[ok]=q
        out.append((x+c['xPos']*16,z+c['zPos']*16,y+Y0,v[y,z,x],h))
    if not out:return f,0,bad
    a=[np.concatenate(q) for q in zip(*out)];np.savez(f'{OUT}/{rx}.{rz}.npz',x=a[0].astype(np.int16),z=a[1].astype(np.int16),y=a[2].astype(np.uint8),b=a[3],h=a[4],names=np.array(names));return f,len(a[0]),bad
if __name__=='__main__':
    fs=[f'r.{x}.{z}.mca' for x in range(0,12) for z in range(0,12) if os.path.exists(f'{R}/r.{x}.{z}.mca')]
    with Pool(8) as p:r=p.map(one,fs,1)
    print(len(r),'regions',sum(q[1] for q in r)/1e6,'M surfaces, bad chunks',sum(q[2] for q in r))
