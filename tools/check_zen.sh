#!/usr/bin/env bash
# The upstream modules see only the fixtures, their own code and a read-only Node runtime.
set -euo pipefail

cd "$(dirname "$0")/.."
staged="$(mktemp -d)"
trap 'rm -rf "$staged"' EXIT
python3 tools/upstream.py "${1:-pinned}" "$staged"
node="$(node -p process.execPath)"
runner=(bwrap)
if [[ "${GITHUB_ACTIONS:-}" == true ]]; then
    runner=(sudo -n bwrap --uid 65534 --gid 65534 --cap-drop ALL)
fi
timeout 30 "${runner[@]}" --unshare-all --new-session --die-with-parent --clearenv \
    --ro-bind /usr /usr --ro-bind /lib /lib --ro-bind /lib64 /lib64 --ro-bind "$node" /node \
    --dev /dev --proc /proc --tmpfs /tmp --dir /work --chdir /work \
    --ro-bind tools/zen_roundtrip.mjs /work/check.mjs --ro-bind "$staged/src" /work/src \
    --ro-bind core/src/test/resources/zen-v3.json /work/core/src/test/resources/zen-v3.json \
    --ro-bind core/build/zen-apply.json /work/core/build/zen-apply.json \
    /node --experimental-vm-modules check.mjs /work
