#!/bin/bash
set -eu
apk=${1:-build/Termux-Full.apk}
variant=${2:-full}
apksigner verify --min-sdk-version 21 --verbose "$apk"
zipalign -c 4 "$apk"
info=$(aapt dump badging "$apk")
grep -Fx "sdkVersion:'21'" <<< "$info"
grep -F "launchable-activity: name='org.liteshell.terminal.MainActivity'" <<< "$info"
unzip -tq "$apk" assets/NotoSansBengali-Regular.ttf assets/OFL.txt
for abi in armeabi-v7a arm64-v8a x86 x86_64; do
    unzip -tq "$apk" "lib/$abi/libtermux.so"
done
size=$(stat -c %s "$apk")
echo "APK size $size bytes"

expected_permissions=(
    "uses-permission: name='android.permission.INTERNET'"
    "uses-permission: name='android.permission.READ_EXTERNAL_STORAGE'"
    "uses-permission: name='android.permission.WRITE_EXTERNAL_STORAGE'"
    "uses-permission: name='android.permission.FOREGROUND_SERVICE'"
    "uses-permission: name='android.permission.WAKE_LOCK'"
    "uses-permission: name='android.permission.VIBRATE'"
)
for permission in "${expected_permissions[@]}"; do
    grep -F "$permission" <<< "$info"
done
test "$(grep -c '^uses-permission' <<< "$info")" -eq "${#expected_permissions[@]}"

manifest_tree=$(aapt dump xmltree "$apk" AndroidManifest.xml)
grep -F 'org.liteshell.terminal.MainActivity' <<< "$manifest_tree"
grep -F 'org.liteshell.terminal.TerminalNotificationService' <<< "$manifest_tree"
grep -F 'com.lshell.app.TermuxFileReceiverActivity' <<< "$manifest_tree"
grep -F 'com.lshell.app.TermuxService' <<< "$manifest_tree"
grep -F 'com.lshell.app.TermuxOpenReceiver' <<< "$manifest_tree"
grep -F 'com.lshell.app.TermuxFileProvider' <<< "$manifest_tree"
grep -F 'android.intent.action.SEND' <<< "$manifest_tree"
grep -F 'android.intent.action.VIEW' <<< "$manifest_tree"

if [[ $variant == full ]]; then
    grep -F "package: name='com.lshell' versionCode='6' versionName='1.0.0'" <<< "$info"
    unzip -tq "$apk" assets/bootstrap-arm.zip
    grep -F 'com.lshell.fileprovider' <<< "$manifest_tree"
    python3 - "$apk" <<'PYCHECK'
import io, sys, zipfile
apk = zipfile.ZipFile(sys.argv[1])
boot = zipfile.ZipFile(io.BytesIO(apk.read("assets/bootstrap-arm.zip")))
login = boot.read("bin/login")
assert b"/data/data/com.lshell/files/usr" in login, "bootstrap prefix not relocated"
assert b"com.termux" not in login, "old bootstrap prefix left in login"
assert b"/data/data/com.lshell/files/usr" in boot.read("bin/pkg"), "pkg prefix not relocated"
assert b"/data/data/com.lshell/files/usr" in boot.read("bin/dpkg"), "dpkg prefix not relocated"
assert b"com.termux" not in boot.read("bin/pkg"), "old pkg prefix left in pkg"
assert b"com.termux" not in boot.read("bin/dpkg"), "old dpkg prefix left in dpkg"
helper = boot.read("bin/termux-relocate-debs")
assert b"/data/data/com.lshell/files/usr" in helper, "relocation helper prefix wrong"
for info in boot.infolist():
    if info.is_dir() or info.filename == "bin/termux-relocate-debs":
        continue
    assert b"com.termux" not in boot.read(info), "old bootstrap prefix left in " + info.filename
hook = boot.read("etc/apt/apt.conf.d/99-termux-relocate-debs")
assert b"/data/data/com.lshell/files/usr/bin/termux-relocate-debs" in hook, "apt relocation hook missing"
for script in ("bin/termux-open", "bin/termux-reload-settings", "bin/termux-setup-storage",
               "bin/termux-wake-lock", "bin/termux-wake-unlock"):
    content = boot.read(script)
    assert b"/data/data/com.lshell/files/usr" in content, script + " prefix not relocated"
PYCHECK
    test "$size" -lt 20000000
else
    grep -F "package: name='com.termux.lite' versionCode='6' versionName='1.0.0'" <<< "$info"
    grep -F 'com.termux.lite.fileprovider' <<< "$manifest_tree"
    if unzip -l "$apk" assets/bootstrap-arm.zip >/dev/null 2>&1; then exit 1; fi
    test "$size" -lt 262144
fi
aapt dump resources "$apk" | grep -q 'ic_stat_terminal'
