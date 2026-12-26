#!/bin/bash
# Build a test-only launcher catalog. Install only on an isolated AVD.
set -eu
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
sdk="${ANDROID_HOME:?}/platforms/android-37.0/android.jar"
bin=$ANDROID_HOME/build-tools/37.0.0
keytool -genkeypair -keystore "$d/test.jks" -alias test -keyalg RSA -storepass changeit -keypass changeit -dname CN=Inventory -validity 14 >/dev/null
{
cat <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="dev.vyu.inventory" android:versionCode="1">
<uses-sdk android:minSdkVersion="30" android:targetSdkVersion="37"/>
<application android:label="Catalog Fixture" android:hasCode="false" android:icon="@android:drawable/ic_menu_gallery">
<activity android:name="android.app.Activity" android:exported="true"/>
XML
for i in $(seq -w 1 180); do
    title="Catalog $i"
    if [ "$i" = 179 ]; then title="Catalog 179 · A very long name for a local app"; fi
    if [ "$i" = 180 ]; then title="Catalog 180 · أدوات"; fi
    cat <<XML
<activity-alias android:name=".Demo$i" android:targetActivity="android.app.Activity" android:label="$title" android:exported="true">
<intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter>
</activity-alias>
XML
done
echo '</application></manifest>'
} > "$d/AndroidManifest.xml"
"$bin/aapt2" link -I "$sdk" --manifest "$d/AndroidManifest.xml" -o "$d/unsigned.apk"
"$bin/apksigner" sign --ks "$d/test.jks" --ks-pass pass:changeit --out "${1:-$PWD}/inventory.apk" "$d/unsigned.apk"
