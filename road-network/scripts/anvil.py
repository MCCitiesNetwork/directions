import struct,zlib,gzip,numpy as np
def nbt(b):
    p=0;u=struct.unpack_from
    def s():
        nonlocal p
        n=u('>H',b,p)[0];p+=2+n;return b[p-n:p].decode('utf8','replace')
    F={1:('>b',1),2:('>h',2),3:('>i',4),4:('>q',8),5:('>f',4),6:('>d',8)};A={7:('>i1',1),11:('>i4',4),12:('>u8',8)}
    def v(t):
        nonlocal p
        if t in F: f,n=F[t];r=u(f,b,p)[0];p+=n;return r
        if t==8: return s()
        if t in A: n=u('>i',b,p)[0];p+=4;f,w=A[t];r=np.frombuffer(b,f,n,p);p+=n*w;return r
        if t==9: k=b[p];n=u('>i',b,p+1)[0];p+=5;return [v(k) for _ in range(n)]
        d={}
        while True:
            k=b[p];p+=1
            if not k:return d
            n=s();d[n]=v(k)
    t=b[0];p=1;s();return v(t)
def chunks(path):
    b=open(path,'rb').read()
    if len(b)<8192:return
    for i in range(1024):
        o=int.from_bytes(b[i*4:i*4+3],'big')*4096
        if not o or o+5>len(b):continue
        n=struct.unpack_from('>I',b,o)[0];c=b[o+4];r=b[o+5:o+4+n]
        try:
            if c==2:r=zlib.decompress(r)
            elif c==1:r=gzip.decompress(r)
            elif c!=3:yield i,('compression',c);continue
            yield i,nbt(r)
        except Exception as e:yield i,('error',repr(e))
def nm(q):
    if isinstance(q,str):return q.split('[')[0]
    if '' in q:return nm(q[''])
    for k in('Name','name','id','block'):
        if k in q:return q[k]
    raise KeyError(str(list(q)))
def blocks(sec):
    """-> palette names, uint16[4096] in y,z,x order"""
    bs=sec.get('block_states')
    if not bs:return None
    pal=[nm(q) for q in bs['palette']];d=bs.get('data')
    if d is None or len(pal)==1:return pal,None
    bits=max(4,(len(pal)-1).bit_length());per=64//bits
    a=((d.astype(np.uint64)[:,None]>>(np.arange(per,dtype=np.uint64)*np.uint64(bits)))&np.uint64((1<<bits)-1)).astype(np.uint16).ravel()[:4096]
    return pal,a
