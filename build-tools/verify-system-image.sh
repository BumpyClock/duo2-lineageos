#!/usr/bin/env bash
set -euo pipefail

[[ $# == 1 ]] || { echo 'Usage: bash verify-system-image.sh ANDROID_PRODUCT_OUT' >&2; exit 2; }
tools=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)
out=$(cd -- "$1" && pwd -P)
image="$out/system.img"
[[ $(od -An -j1080 -N2 -tx1 "$image" | tr -d ' \n') == 53ef ]] || { echo 'Expected a raw ext4 image.' >&2; exit 1; }
stage=$(mktemp -d "$out/.duo-verify.XXXXXX")
trap 'rm -rf -- "$stage"' EXIT

for path in build.prop etc/selinux/mapping/30.0.cil etc/vintf/compatibility_matrix.5.xml \
    system_ext/apex/com.android.vndk.v30.apex system_ext/app/DuoCamera/DuoCamera.apk \
    system_ext/priv-app/Launcher3QuickStep/Launcher3QuickStep.apk; do
    target="$stage/${path##*/}"
    debugfs -R "dump \"/system/$path\" \"$target\"" "$image" 2>/dev/null
    [[ -s $target ]] && cmp -s -- "$out/system/$path" "$target" || {
        echo "Missing or changed packaged file: /system/$path" >&2; exit 1;
    }
done
for property in ro.build.type=user ro.debuggable=0 ro.adb.secure=1 ro.surface_flinger.set_idle_timer_ms=3000; do
    grep -Fxq "$property" "$stage/build.prop" || { echo "Missing $property in system image" >&2; exit 1; }
done
grep -Eq '^ro\.(system\.)?build.version.sdk=37$' "$stage/build.prop"
if grep -Eq '^persist\.sys\.usb\.config=.*adb' "$stage/build.prop"; then
    echo 'Unexpected default USB debugging property in system image.' >&2; exit 1
fi
python3 "$tools/verify-duo-apex-payloads.py" "$image" "$stage" "$out/system"
sha256sum "$image"
