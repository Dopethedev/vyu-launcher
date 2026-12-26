from pathlib import Path
import statistics, csv, math, os
print('mode,path,cycles,frames,p50_ms,p95_ms,missed,miss_pct,over_100_ms,max_ms')
for f in sorted((Path('evidence')/os.getenv('VYU_RUN','trace')).glob('*.csv')):
    data=list(csv.DictReader(f.open()))
    if not data: continue
    n=len(data)
    times=sorted((int(i['completedNs'])-int(i['intendedNs']))/1e6 for i in data)
    missed=sum(int(i['completedNs'])>int(i['deadlineNs']) for i in data)
    mode='glass' if 'glass' in f.stem else 'reduced'
    print(mode,f.stem[len(mode):],len({i['cycle'] for i in data}),n,round(statistics.median(times),2),round(times[math.ceil(.95*n)-1],2),missed,round(missed*100/n,2),sum(t>100 for t in times),round(max(times),2),sep=',')
