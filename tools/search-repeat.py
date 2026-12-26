"""Repeat glass Search twice on the same AVD. Start in full glass with the same layout."""
import os,sys,subprocess
from pathlib import Path
for i in (1,2):
    target=Path('v11')/('search-repeat-'+str(i))
    env=dict(os.environ,VYU_ONLY_SEARCH='1',VYU_SECONDS='0',VYU_RUN=str(target))
    for name in ('measure','report'):
        script=Path(__file__).with_name(name+'.py')
        subprocess.run([sys.executable,'-u',str(script)],env=env,check=True)
