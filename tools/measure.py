"""Run on the isolated API 35 test AVD, 1080x2400 / 440 dpi, with Daily in slot 2."""
import csv, time, statistics, pathlib, subprocess, math, os, re
from xml.etree import ElementTree as ET
assert os.environ['ANDROID_SERIAL'].startswith('emulator-')
out=pathlib.Path('evidence')/os.getenv('VYU_RUN','trace')
out.mkdir(parents=True,exist_ok=True)
start=time.monotonic()
package='dev.vyu.launcher'
def shell(cmd):
    return subprocess.check_output(['adb','shell',cmd],text=True,timeout=35)
def tap_control(label):
    # Find the action by its current label, even if the scrollable panel
    # changes height when Vyu becomes the selected Home app.
    raw=shell("uiautomator dump /data/local/tmp/vyu-measure.xml >/dev/null && cat /data/local/tmp/vyu-measure.xml; rm -f /data/local/tmp/vyu-measure.xml")
    nodes=ET.fromstring(raw).iter("node")
    found=[n for n in nodes if n.get("package")==package and label in (n.get("text"),n.get("content-desc"))]
    if len(found)!=1: raise RuntimeError("Expected one visible Vyu control for "+label)
    l,t,r,b=map(int,re.findall(r"\d+",found[0].get("bounds")))
    shell(f"input tap {(l+r)//2} {(t+b)//2}; sleep .6")
def checkpoint(tag):
    elapsed=int(time.monotonic()-start)
    mem=shell('dumpsys meminfo '+package)
    print(elapsed,tag,shell('pidof '+package).strip(),[s.strip() for s in mem.splitlines() if 'TOTAL PSS' in s],shell('dumpsys window |grep mCurrentFocus').strip(),flush=True)
def snap(tag):
    with open(out/(tag+'.png'),'wb') as f:
        subprocess.run(['adb','exec-out','screencap','-p'],stdout=f,check=True)
def frames():
    data=shell('dumpsys gfxinfo '+package+' framestats')
    for row in data.splitlines():
        if row.startswith('Flags,'): cols=row.strip(',').split(',')
        if not row.startswith('0,'): continue
        entry=dict(zip(cols,map(int,row.strip(',').split(','))))
        if 0<entry['FrameCompleted']-entry['IntendedVsync']<10**10:
            yield [entry[k] for k in ('FrameTimelineVsyncId','IntendedVsync','FrameCompleted','FrameDeadline','DrawStart','IssueDrawCommandsStart')]
paths={
 'page':('input swipe 930 1340 103 1340 260','input swipe 140 1300 945 1300 260'),
 'folder':('input tap 414 206','input tap 574 1820'),
 'search':('input tap 541 1981','input tap 967 170')
}
single=os.getenv('VYU_PATH') or ('search' if os.getenv('VYU_ONLY_SEARCH') else None)
if single:
    paths={single:paths[single]}
checkpoint('initial')
for mode in ('glass','reduced'):
    if single and mode=="reduced": continue
    if mode=='reduced':
        tap_control('Vyu Settings')
        snap('reduceCheck')
        tap_control('Reduce Glass')
        shell('input keyevent BACK; sleep 5')
    for path,(a,b) in paths.items():
        cmd=a+'; sleep .65; '+b+'; sleep .6'
        shell(cmd+'; '+a+'; sleep 1')
        snap(mode+path)
        shell(b+'; sleep 1')
        snap(mode+path+'Rest')
        checkpoint(mode+path)
        with open(out/(mode+path+'.csv'),'w') as f:
            writer=csv.writer(f)
            writer.writerow(['cycle','id','intendedNs','completedNs','deadlineNs','drawNs','gpuSubmitNs'])
            seen=set()
            for cycle in range(20):
                shell('dumpsys gfxinfo '+package+' reset >/dev/null; '+cmd)
                count=0
                for row in frames():
                    if row[1] not in seen:
                        seen.add(row[1])
                        writer.writerow([cycle+1]+row)
                        count+=1
                f.flush()
                if count<4: print('check',mode,path,cycle,count,flush=True)
        checkpoint(mode+path+'End')
        snap(mode+path+'End')
while time.monotonic()-start<int(os.getenv('VYU_SECONDS','900')):
    for path,(a,b) in paths.items():
        shell(a+'; sleep .8; '+b+'; sleep .7')
    shell('input keyevent HOME; sleep 1; am start -n dev.vyu.launcher/.MainActivity >/dev/null; sleep 1')
    checkpoint('mixed')
    time.sleep(6)
checkpoint('final')
snap('soakEnd')
print(shell('dumpsys gfxinfo dev.vyu.launcher reset >/dev/null; sleep 8; dumpsys gfxinfo dev.vyu.launcher |grep "Total frames rendered"'))
print(shell("logcat -b events -d |grep -E 'am_anr|am_crash'|grep dev.vyu || true"))
