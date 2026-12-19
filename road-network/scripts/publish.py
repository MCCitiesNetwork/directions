"""r9.json -> roads.json -> viewer -> road-network/"""
import json,subprocess,shutil,os
from collections import Counter
D=os.environ.get('ROAD_OUT','road-network/');W=os.getcwd()
g=json.load(open('work/r9.json'));old=json.load(open('work/roads_new.json'));g['notes']=old.get('notes',g.get('notes'))
for e in g['edges']:
    e.pop('fixed',None);e.pop('keep',None);e['length']=round(e['length'],1);e['points']=[[round(c,1) for c in p] for p in e['points']]
json.dump(g,open('work/roads.json','w'))
for c in(['-I','src/validate.py',W],['-I','src/oneway.py',W],['src/cover.py','work/roads.json']):
    r=subprocess.run(['env/bin/python']+c,capture_output=True,text=True);print(c[-2],r.stdout[-2600:],r.stderr[-800:]);r.check_returncode()
g=json.load(open('work/roads.json'));N={n['id']:n for n in g['nodes']};d=Counter()
for e in g['edges']:d[e['from']]+=1;d[e['to']]+=1
for n in g['nodes']:n['degree']=d[n['id']]
assert set(d)==set(N),(set(d)^set(N))
for e in g['edges']:
    for k,p in(('from',e['points'][0]),('to',e['points'][-1])):
        n=N[e[k]];assert abs(n['x']-p[0])+abs(n['z']-p[2])<.5,(e['id'],n,p)
t=json.dumps(g,separators=(',',':'));open('work/roads.json','w').write(t);h=open('src/viewer.html').read();assert '/*DATA*/' in h;open('work/final.html','w').write(h.replace('/*DATA*/',t.replace('</','<\\/')))
shutil.copy('work/final.html',D+'reveille-roads.html');shutil.copy('work/roads.json',D+'reveille-roads.json')
for f in('center','straight','aligned','ongrass','oneway','under_check','hw_check','cover','publish','junction','touchup','paths','polish','kink','ends','wide','circles','islands','wonky','zig'):shutil.copy(f'src/{f}.py',D+'scripts/')
print('published',len(g['edges']),'edges',round(sum(e['length'] for e in g['edges'])/1000,1),'km',sum(n['degree']==1 for n in g['nodes']),'dead ends')
