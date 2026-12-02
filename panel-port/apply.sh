#!/usr/bin/env bash
set -euo pipefail

[[ $# == 1 ]] || { echo "Usage: $0 ANDROID_SOURCE" >&2; exit 2; }
top=$(cd -- "$1" && pwd -P)
here=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)
[[ -d $top/.repo ]] || { echo "Expected a repo checkout at $top" >&2; exit 1; }

stage=$(mktemp -d "$top/.repo/duo-panels.XXXXXX")
trap 'rm -rf -- "$stage"' EXIT
declare -a pending=() patches=()
while IFS=$'\t' read -r project base patch; do
    tree="$top/$project"
    [[ $(git -C "$tree" rev-parse HEAD) == "$base" ]] || {
        echo "$project requires revision $base" >&2
        exit 1
    }
    if git -C "$tree" apply --reverse --check "$here/$patch" 2>/dev/null; then
        continue
    fi
    git -C "$tree" apply --check "$here/$patch"
    pending+=("$tree")
    patches+=("$here/$patch")
done < "$here/series.tsv"

cp -R -- "$here/../posture-port" "$stage/posture"
vendor="$top/.repo/duo-inputs/duoVendor"
revision=f3bebbfd26ae5bc098239905d5d1153884bb4eed
if ! git --git-dir="$vendor" cat-file -e "$revision^{commit}" 2>/dev/null; then
    git init --quiet --bare "$vendor"
    git --git-dir="$vendor" fetch --no-tags --depth=1 \
        https://github.com/Archfx/duoVendor.git "$revision"
fi
git --git-dir="$vendor" archive "$revision" interfaces/{displaytopology,touchpen}/1.0 | tar -x -C "$stage/posture"
target="$top/device/duo2/gsi/posture"
if [[ -e $target ]]; then
    diff -qr -- "$stage/posture" "$target" || {
        echo "Existing posture sources differ at $target. Preserve local edits before preparing." >&2
        exit 1
    }
fi

for i in "${!pending[@]}"; do
    git -C "${pending[i]}" apply --whitespace=nowarn "${patches[i]}"
done
if [[ ! -e $target ]]; then
    mkdir -p "$(dirname "$target")"
    mv -T -- "$stage/posture" "$target"
fi
