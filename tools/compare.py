"""Compare two runs. Uses per-frame timestamps, never averages precomputed percentiles."""
from pathlib import Path
import csv,math

def read(path):
    with path.open() as f:
        rows=list(csv.DictReader(f))
    assert len(set(r['cycle'] for r in rows))==20
    assert len(set(r['intendedNs'] for r in rows))==len(rows)
    def p95(end):
        durations=sorted((int(r[end])-int(r['intendedNs']))/1e6 for r in rows)
        return round(durations[math.ceil(len(durations)*.95)-1],2)
    over=[(int(r['completedNs'])-int(r['deadlineNs']))/1e6 for r in rows]
    late=sum(i>0 for i in over)
    return [len(rows),p95('gpuSubmitNs'),p95('completedNs'),late,round(100*late/len(rows),2),sum(i>1 for i in over),round(max(over),2)]

print('mode,path,version,frames,p95_to_issue_draw_ms,p95_to_complete_ms,misses,miss_pct,over_1ms_late,worst_late_ms')
for mode in ('glass','reduced'):
    for path in ('page','folder','search'):
        for version,folder in [('1.0','v1-baseline'),('1.1','final')]:
            row=read(Path('evidence')/folder/(mode+path+'.csv'))
            print(mode,path,version,*row,sep=',')
