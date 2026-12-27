#!/usr/bin/env bash
# Inspect the packaged APK, including permissions and entry points added by libraries.
set -euo pipefail
apk=${1:?Pass an APK path}
mode=${2:-release}
case "$mode" in release|preview|benchmark|debug) ;; *) exit 2 ;; esac
info=$(apksigner verify --verbose --print-certs "$apk")
echo "$info"
cert=$(awk '/certificate SHA-256 digest:/ {print $NF; exit}' <<<"$info")
if [[ "$mode" = release ]]; then
    test -n "${VYU_RELEASE_CERT_SHA256:?Supply the expected production certificate SHA256 without separators}"
    [[ "$cert" = "$VYU_RELEASE_CERT_SHA256" ]]
    if grep -q 'CN=Android Debug' <<<"$info"; then echo 'Test key rejected' >&2; exit 1; fi
fi
zipalign -c -P 16 4 "$apk"
aapt2 dump badging "$apk" | grep -E '^(package|targetSdkVersion|minSdkVersion|uses-permission|application-debuggable)'
apkanalyzer manifest print "$apk" | python3 -c '
import xml.etree.ElementTree as ET,sys
mode=sys.argv[1]
root=ET.parse(sys.stdin).getroot()
a="{http://schemas.android.com/apk/res/android}"
def check(ok, msg):
    if not ok: raise SystemExit(msg)
check(root.get("package")=="dev.vyu.launcher","Unexpected package")
sdk=root.find("uses-sdk")
check(sdk.get(a+"minSdkVersion")=="26" and sdk.get(a+"targetSdkVersion")=="37","SDK changed")
permissions={p.get(a+"name") for p in root if p.tag.startswith("uses-permission")}
check(permissions=={"dev.vyu.launcher.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION","android.permission.ACCESS_NETWORK_STATE"},str(permissions))
signature=root.find("permission")
check(signature is not None and signature.get(a+"name")=="dev.vyu.launcher.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" and signature.get(a+"protectionLevel") in ("0x2","signature"),"Receiver permission changed")
app=root.find("application")
for key in ("allowBackup","fullBackupContent","usesCleartextTraffic"):
    check(app.get(a+key)=="false",key)
check((app.get(a+"debuggable")=="true")== (mode=="debug"),"Unexpected debugging state")
check((app.find("profileable") is not None)== (mode=="benchmark"),"Unexpected profiling state")
allowed={"dev.vyu.launcher.MainActivity":None,"androidx.profileinstaller.ProfileInstallReceiver":"android.permission.DUMP"}
for c in app:
    if c.get(a+"exported")=="true":
        name=c.get(a+"name")
        check(name in allowed and c.get(a+"permission")==allowed[name],"Unexpected exported component "+str(name))
check(app.get(a+"dataExtractionRules") is not None,"Missing transfer rules")
if mode in ("preview","release"):
    check([c.get(a+"name") for c in app if c.get(a+"exported")=="true"]==["dev.vyu.launcher.MainActivity"],"Unexpected extra components")
    check(all(c.get(a+"grantUriPermissions")!="true" for c in app.findall("provider")),"Unexpected file sharing provider")
home=app.find("activity")
check(home.get(a+"name")=="dev.vyu.launcher.MainActivity" and home.get(a+"exported")=="true","Home missing")
check({c.get(a+"name") for c in home.findall("intent-filter/category")}=={"android.intent.category.HOME","android.intent.category.LAUNCHER","android.intent.category.DEFAULT"},"Home filters changed")
print("Manifest checks passed")
' "$mode"
# R8 shortens the resource path. Follow the packaged reference and verify
# the extraction rules themselves, including the device transfer section.
rules=$(aapt2 dump resources "$apk" | awk '/ xml\/extraction$/ {entry=1; next} entry && $2=="(file)" {print $3; entry=0}')
test -n "$rules"
aapt2 dump xmltree "$apk" --file "$rules" | python3 -c '
import re,sys
events=[]
for line in sys.stdin:
    entry=re.search(r"E: ([^ ]+)",line)
    attr=re.search(r"""A: (domain|path)="([^"]+)""",line)
    if entry: events.append(entry.group(1))
    if attr: events.append(attr.groups())
skip=[x for d in ("root","file","database","sharedpref","external") for x in ("exclude",("domain",d),("path","."))]
expected=["data-extraction-rules","cloud-backup"]+skip+["device-transfer"]+skip
if events!=expected: raise SystemExit("Unexpected app data extraction rules")
print("Cloud and device-transfer exclusions verified")
'
sha256sum "$apk"
