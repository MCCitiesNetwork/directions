import json,sys,numpy as np
for e in json.load(open(sys.argv[1]))['edges']:
    p=np.array(e['points'],float)[:,[0,2]];d=np.diff(p,axis=0);l=np.hypot(*d.T)
    if (l<.05).any():d=d[l>=.05];l=l[l>=.05]
    h=np.degrees(np.arctan2(d[:,1],d[:,0]));t=abs((np.diff(h)+180)%360-180)
    for i in np.nonzero(t>50)[0]:
        if min(l[i],l[i+1])<12 and not e.get('roundabout'):print(e['id'],p[min(i+1,len(p)-1)].tolist(),round(t[i]),l[i:i+2].round(1).tolist())
