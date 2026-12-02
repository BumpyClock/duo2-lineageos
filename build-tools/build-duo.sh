#!/usr/bin/env bash
set -eo pipefail

usage() { echo 'Usage: bash build-duo.sh [--prepare-only] ANDROID_SOURCE' >&2; exit 2; }
prepare=false
if [[ ${1:-} == --prepare-only ]]; then prepare=true; shift; fi
[[ $# == 1 ]] || usage
tools=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)
src=$(cd -- "$1" && pwd -P)
camera_input=${DUO_CAMERA_APK:-}
if [[ -n $camera_input ]]; then camera_input=$(realpath -e -- "$camera_input"); fi
cd -- "$src"
exec 9<.
flock -n 9 || { echo 'Another sync or build owns this source checkout.' >&2; exit 1; }
manifest_hash=$(sha256sum "$tools/manifest.xml" | cut -d' ' -f1)
[[ -f build/envsetup.sh && -f .repo/duo-public-synced &&
    $(cat .repo/duo-public-synced) == "$manifest_hash" ]] || {
    echo 'Sync this manifest with build-tools/sync-duo.sh first.' >&2; exit 1;
}
stage=$(mktemp -d "$src/.repo/duo-public.XXXXXX")
trap 'rm -rf -- "$stage"' EXIT

touch .repo/duo-public-prepared
python3 "$tools/apply-compat.py" "$src"
bash "$tools/../panel-port/apply.sh" "$src"

product=device/duo2/duo2_gsi
mkdir -p "$product/kernel" "$stage/phh-products"
install_new() {
    if [[ -e $2 || -L $2 ]]; then
        [[ ! -L $2 ]] && cmp -s -- "$1" "$2" || {
            echo "Existing file differs: $2. Preserve your changes before preparing." >&2; return 1;
        }
    else
        install -Dm644 -- "$1" "$2"
    fi
}
for file in "$tools"/product/*; do install_new "$file" "$product/${file##*/}"; done
(cd "$stage/phh-products" && bash "$src/device/phh/treble/generate.sh" lineage)
while IFS= read -r -d '' file; do
    install_new "$file" "device/phh/treble/${file#"$stage/phh-products/"}"
done < <(find "$stage/phh-products" -type f -print0)

while read -r digest path url; do
    if [[ $path == Camera-94.apk && -n $camera_input ]]; then
        printf '%s  %s\n' "$digest" "$camera_input" | sha256sum --check --status
        install_new "$camera_input" "$product/$path"
    elif ! printf '%s  %s\n' "$digest" "$product/$path" | sha256sum --check --status 2>/dev/null; then
        curl --fail --location --retry 3 --output "$stage/download" "$url"
        printf '%s  %s\n' "$digest" "$stage/download" | sha256sum --check
        install_new "$stage/download" "$product/$path"
    fi
done < "$tools/product-inputs.sha256"

keys="$product/keys"
(
    umask 077
    [[ -s build/make/target/product/security/platform.pk8 ]]
    for template in releasekey build/make/target/product/security/*.pk8; do
        name=$(basename "$template" .pk8)
        if [[ ! -d $keys ]]; then
            mkdir -p "$stage/keys"
            openssl req -newkey rsa:3072 -nodes -x509 -sha256 -days 7300 \
                -subj "/CN=Local Duo 2 $name/" -keyout "$stage/key.pem" -out "$stage/keys/$name.x509.pem" 2>/dev/null
            openssl pkcs8 -topk8 -nocrypt -outform DER -in "$stage/key.pem" -out "$stage/keys/$name.pk8"
        else
            openssl pkey -inform DER -in "$keys/$name.pk8" -pubout -out "$stage/key.pub"
            openssl x509 -in "$keys/$name.x509.pem" -pubkey -noout | cmp -s - "$stage/key.pub" || {
                echo "Incomplete or mismatched local signing identity: $name" >&2; exit 1;
            }
        fi
    done
    if [[ ! -d $keys ]]; then mv -T -- "$stage/keys" "$keys"; fi
)
if $prepare; then echo 'Duo 2 sources prepared.'; exit 0; fi

(
    cd treble_app
    : "${ANDROID_HOME:?Set ANDROID_HOME to the SDK containing Android 33 and build-tools 30.0.3}"
    export JAVA_HOME=${TREBLE_APP_JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-amd64}
    [[ -f $ANDROID_HOME/platforms/android-33/android.jar && -x $JAVA_HOME/bin/java ]]
    export PATH="$JAVA_HOME/bin:$PATH"
    ./gradlew assembleRelease
    install -Cm644 app/build/outputs/apk/release/app-release-unsigned.apk TrebleApp.apk
)

release=$(sed -n 's/.*target:[[:space:]]*"\([^"]*\)".*/\1/p' build/release/release_config_map.textproto | head -n1)
[[ -n $release ]] || { echo 'No Android release configuration found.' >&2; exit 1; }
export TARGET_UNOFFICIAL_BUILD_ID=0.1
source build/envsetup.sh
lunch "lineage_gsi_duo2-$release-user"
jobs=${DUO_JOBS:-$(awk -v n="$(nproc)" '/MemAvailable:/ {j=int($2/(3*1024*1024)); print (j<1?1:(j<n?j:n))}' /proc/meminfo)}
[[ $jobs =~ ^[1-9][0-9]*$ ]] || { echo 'DUO_JOBS must be a positive integer.' >&2; exit 2; }
m -j"$jobs" systemimage
bash "$tools/verify-system-image.sh" "${ANDROID_PRODUCT_OUT:?}"
