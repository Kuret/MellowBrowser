#!/usr/bin/env bash
# Build the previous tag in a temporary directory, using the same machine-local
# test certificate as the current tree. Only Gradle-managed devices are involved.
set -euo pipefail

cd "$(dirname "$0")/.."
previous="${1:-$(git tag -l 'v*' --sort=-version:refname | head -1)}"
[[ "$previous" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]
commit=$(git rev-parse --verify "refs/tags/$previous^{commit}")
stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT
mkdir "$stage/previous" "$stage/apks"
git archive "$commit" | tar -xf - -C "$stage/previous"
(cd "$stage/previous" && ./gradlew --console=plain :app:assembleSmoke)
./gradlew --console=plain :app:assembleSmoke
cp "$stage/previous/app/build/outputs/apk/smoke/app-smoke.apk" "$stage/apks/previous.apk"
cp app/build/outputs/apk/smoke/app-smoke.apk "$stage/apks/current.apk"
for apk in "$stage"/apks/*.apk; do
    "$ANDROID_HOME/build-tools/37.0.0/aapt" dump badging "$apk" > "$stage/info"
    grep -Fq "package: name='app.mellowbrowser.android.smoke'" "$stage/info"
    grep -Fxq "native-code: 'x86_64'" "$stage/info"
done
./gradlew --console=plain :upgrade:phoneDebugAndroidTest --rerun \
    "-PupgradeApks=$stage/apks" \
    "-Pandroid.testInstrumentationRunnerArguments.network=${NETWORK:-false}" \
    -Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect

python3 - <<'PY'
import xml.etree.ElementTree as ET
path = "upgrade/build/outputs/androidTest-results/managedDevice/debug/phone/TEST-phone.xml"
tests = list(ET.parse(path).iter("testcase"))
if len(tests) != 1 or any(tests[0].find(tag) is not None for tag in ("skipped", "failure", "error")):
    raise SystemExit("Expected the APK upgrade test to run successfully")
PY
