#!/bin/bash
# Generates two minimal, test-only Android packages for update and removal checks.
set -eu
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
sdk="${ANDROID_HOME:?}/platforms/android-37.0/android.jar"
bin=$ANDROID_HOME/build-tools/37.0.0
keytool -genkeypair -keystore "$d/test.jks" -alias test -keyalg RSA -storepass changeit -keypass changeit -dname CN=Fixture -validity 14 >/dev/null
for version in 1 2; do
cat >"$d/AndroidManifest.xml" <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="dev.vyu.fixture" android:versionCode="$version">
<uses-sdk android:minSdkVersion="30" android:targetSdkVersion="37"/>
<application android:label="Fixture $version" android:hasCode="false">
<activity android:name="android.app.Activity" android:exported="true">
<intent-filter>
<action android:name="android.intent.action.MAIN"/>
<category android:name="android.intent.category.LAUNCHER"/>
</intent-filter>
</activity>
</application>
</manifest>
XML
"$bin/aapt2" link -I "$sdk" --manifest "$d/AndroidManifest.xml" -o "$d/unsigned.apk"
"$bin/apksigner" sign --ks "$d/test.jks" --ks-pass pass:changeit --out "${1:-$PWD}/fixture$version.apk" "$d/unsigned.apk"
done
