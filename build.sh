#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"

variant=${1:-lite}
case "$variant" in
    lite)
        manifest=AndroidManifest.xml
        apk=Termux-Lite.apk
        ;;
    full)
        manifest=AndroidManifest-full.xml
        apk=Termux-Full.apk
        ;;
    *)
        echo "Usage: bash build.sh [lite|full]" >&2
        exit 2
        ;;
esac

jar=${ANDROID_JAR:-${ANDROID_HOME:-}/platforms/android-28/android.jar}
clang=${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64/bin/clang
mkdir -p build
work=$(mktemp -d "$PWD/build/work.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
mkdir "$work/gen" "$work/classes"
cp "$manifest" "$work/AndroidManifest.xml"

assets=assets
if [[ $variant == full ]]; then
    bootstrap=build/bootstrap-arm.zip
    bootstrap_sha=$(awk 'NR==1 {print $1}' .github/bootstrap.sha256)
    if [[ ! -f $bootstrap ]]; then
        curl --fail --location --silent --show-error --retry 3 \
            "https://github.com/termux/termux-packages/releases/download/bootstrap-2025.04.04-r%2Bapt.android-5/bootstrap-arm.zip" \
            -o "$bootstrap.tmp"
        echo "$bootstrap_sha  $bootstrap.tmp" | sha256sum --check -
        mv "$bootstrap.tmp" "$bootstrap"
    fi
    echo "$bootstrap_sha  $bootstrap" | sha256sum --check -
    mkdir "$work/assets"
    cp assets/* "$work/assets/"
    package=$(sed -n 's/.*package="\([^"]*\)".*/\1/p' "$manifest")
    python3 patch-bootstrap.py "$bootstrap" "$work/assets/bootstrap-arm.zip" "$package"
    assets="$work/assets"
fi

aapt package -f -m -M "$work/AndroidManifest.xml" -A "$assets" -S res -S vendor/view/res -I "$jar" \
    --auto-add-overlay --custom-package org.liteshell.terminal \
    --extra-packages com.termux.view -J "$work/gen" -F "$work/raw.apk"
find src vendor "$work/gen" -name '*.java' -print0 | xargs -0 javac -encoding UTF-8 \
    -source 8 -target 8 -bootclasspath "$jar" -g:none -d "$work/classes"
jar cf "$work/app.jar" -C "$work/classes" .
if [[ -n ${R8_JAR:-} ]]; then
    dex=(java -cp "$R8_JAR" com.android.tools.r8.D8)
else
    dex=(d8)
fi
"${dex[@]}" --release --min-api 21 --lib "$jar" --output "$work" "$work/app.jar"

compile_pty() {
    mkdir -p "$work/lib/$1"
    "$clang" --target="${2}21" -Oz -fPIC -shared -Wl,--no-undefined,-s,-soname,libtermux.so \
        vendor/emulator/jni/termux.c -o "$work/lib/$1/libtermux.so"
}
compile_pty armeabi-v7a armv7a-linux-androideabi
compile_pty arm64-v8a aarch64-linux-android
compile_pty x86 i686-linux-android
compile_pty x86_64 x86_64-linux-android
(
    cd "$work"
    zip -q -9 raw.apk classes.dex lib/*/*.so
    zipalign -f 4 raw.apk aligned.apk
)

keydir=${LITE_KEY_DIR:-"$HOME/.local/share/termux-lite"}
mkdir -p -m 700 "$keydir"
if [[ ! -f $keydir/lite.p12 && ! -f $keydir/password ]]; then
    (umask 077 && openssl rand -hex 32 > "$keydir/password")
    keytool -genkeypair -keystore "$keydir/lite.p12" -storetype PKCS12 \
        -storepass:file "$keydir/password" -alias lite -keyalg RSA -keysize 2048 \
        -validity 10950 -dname 'CN=Termux Lite, O=Unofficial build'
fi
apksigner sign --ks "$keydir/lite.p12" --ks-pass "file:$keydir/password" \
    --v1-signing-enabled true --v4-signing-enabled false --out "build/$apk" "$work/aligned.apk"
bash check-apk.sh "build/$apk" "$variant"
