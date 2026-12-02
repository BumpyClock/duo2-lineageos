#!/usr/bin/env bash
set -euo pipefail

[[ $# == 1 ]] || { echo 'Usage: bash sync-duo.sh ANDROID_SOURCE' >&2; exit 2; }
tools=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)
mkdir -p -- "$1"
cd -- "$1"
exec 9<.
flock -n 9 || { echo 'Another sync or build owns this source checkout.' >&2; exit 1; }
manifest_url=$(python3 -c 'import pathlib,sys; print(pathlib.Path(sys.argv[1]).as_uri())' "$tools/manifest.xml")
if [[ -d .repo ]]; then
    current=$(git --git-dir=.repo/manifests.git config --get manifest.standalone || true)
    if [[ -z $current && -f .repo/duo-public-syncing ]]; then current=$(<.repo/duo-public-syncing); fi
    [[ "$current" == "$manifest_url" ]] || {
        echo 'This directory already belongs to a different repo manifest. Use an empty build directory.' >&2; exit 1;
    }
    [[ ! -e .repo/duo-public-prepared ]] || {
        echo 'This source is already prepared. Re-run build-duo.sh or sync a new directory.' >&2; exit 1;
    }
else
    [[ -z $(find . -mindepth 1 -maxdepth 1 -print -quit) ]] || {
        echo 'Use an empty directory for the Android source.' >&2; exit 1;
    }
fi
mkdir -p .repo
printf '%s\n' "$manifest_url" > .repo/duo-public-syncing
rm -f .repo/duo-public-synced
if [[ -d .repo/local_manifests && -n $(find .repo/local_manifests -name '*.xml' -print -quit) ]]; then
    echo 'Local manifest overrides change the pinned build. Use a separate source directory.' >&2; exit 1
fi
repo init --standalone-manifest --manifest-url="$manifest_url" --depth=1 --git-lfs \
    --no-clone-bundle --repo-url=https://github.com/GerritCodeReview/git-repo.git --repo-rev=v2.73
cmp "$tools/manifest.xml" .repo/manifests/default.xml
repo sync --current-branch --no-tags --no-clone-bundle --retry-fetches=4 --jobs="${SYNC_JOBS:-4}"
repo forall -e -c 'test "$(git rev-parse HEAD)" = "$REPO_RREV" || { echo "Wrong revision in $REPO_PATH" >&2; exit 1; }'
sha256sum .repo/manifests/default.xml | cut -d' ' -f1 > .repo/duo-public-syncing
mv -f .repo/duo-public-syncing .repo/duo-public-synced
