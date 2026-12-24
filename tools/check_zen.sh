#!/usr/bin/env bash
# The upstream modules see only the fixtures, their own code and a read-only Node runtime.
set -euo pipefail

cd "$(dirname "$0")/.."
staged="$(mktemp -d)"
trap 'rm -rf "$staged"' EXIT
python3 tools/upstream.py "${1:-pinned}" "$staged"
# The runner's home directory may not be traversable by the sandbox UID.
# Stage just these public inputs in a dedicated directory outside the checkout.
install -m 755 "$(node -p process.execPath)" "$staged/node"
install -m 644 tools/zen_roundtrip.mjs "$staged/check.mjs"
install -Dm 644 core/src/test/resources/zen-v3.json "$staged/core/src/test/resources/zen-v3.json"
install -Dm 644 core/build/zen-apply.json "$staged/core/build/zen-apply.json"
install -Dm 644 core/build/zen-edits.json "$staged/core/build/zen-edits.json"
chmod -R a+rX "$staged"
runner=(bwrap)
if [[ "${GITHUB_ACTIONS:-}" == true ]]; then
    runner=(sudo -n bwrap --uid 65534 --gid 65534 --cap-drop ALL)
fi
timeout 30 "${runner[@]}" --unshare-all --new-session --die-with-parent --clearenv \
    --ro-bind /usr /usr --ro-bind /lib /lib --ro-bind /lib64 /lib64 --ro-bind "$staged/node" /node \
    --dev /dev --proc /proc --tmpfs /tmp --dir /work --chdir /work \
    --ro-bind "$staged/check.mjs" /work/check.mjs --ro-bind "$staged/src" /work/src \
    --ro-bind "$staged/core" /work/core \
    /node --experimental-vm-modules check.mjs /work
