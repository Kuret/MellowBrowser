#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
testOptions=()
device="phone"
case "${1:-}" in
    --sidebar|--sidebar-fold|--glance|--glance-fold|--default-browser|--default-browser-fold|--refresh|--refresh-fold|--battery|--battery-fold|--downloads|--downloads-fold)
        case "${1%-fold}" in
            --sidebar) testClass=SidebarApkTest ;;
            --glance) testClass=GlanceApkTest ;;
            --default-browser) testClass=BrowserRoleApkTest ;;
            --refresh) testClass=RefreshApkTest ;;
            --battery) testClass=BatteryApkTest ;;
            --downloads) testClass=DownloadsApkTest ;;
        esac
        testOptions=(-PfullPhone=true)
        if [[ $testClass == DownloadsApkTest ]]; then
            testOptions+=("-Pandroid.testInstrumentationRunnerArguments.denyNotifications=${DENY_NOTIFICATIONS:-false}")
        fi
        if [[ $1 == *-fold ]]; then
            device="fold"
            testOptions+=(-Pandroid.testInstrumentationRunnerArguments.unfolded=true)
        fi
        shift
        ;;
    --autofill|--passkeys)
        type=${1#--}
        testOptions=(-PfullPhone=true "-Pandroid.testInstrumentationRunnerArguments.providerTest=$type")
        if [[ $type == autofill ]]; then testClass=AutofillApiTest; else testClass=PasskeyApiTest; fi
        shift
        ;;
    *) testClass=UpgradeTest ;;
esac
published=false
if [[ ${1:-} == --published ]]; then
    published=true
    shift
    : "${1:?Specify a published release tag}"
fi
if [[ $published == true || $testClass == UpgradeTest ]]; then
    previous="${1:-$(git tag -l 'v*' --sort=-version:refname | head -1)}"
    [[ "$previous" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]
fi
stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT
mkdir "$stage/apks"
if [[ $published == true ]]; then
    # The published ARM64 app runs on a fresh emulator with ARM translation.
    apk="$stage/apks/previous.apk"
    tools="$ANDROID_HOME/build-tools/37.0.0"
    curl --fail --show-error --silent --location --proto '=https' --retry 2 -o "$apk" \
        "https://github.com/Kuret/MellowBrowser/releases/download/$previous/MellowBrowser-${previous#v}-arm64-v8a.apk"
    "$tools/apksigner" verify --print-certs "$apk" > "$stage/identity"
    signer=$(sed -n 's/^.* certificate SHA-256 digest: //p' "$stage/identity")
    test "$signer" = 92c25b7291659b10cc3e6beef1cadce118a034783a073efa4844b56013c67fad
    "$tools/aapt" dump badging "$apk" > "$stage/info"
    grep -Fq "package: name='app.mellowbrowser.android'" "$stage/info"
    grep -Fq "versionName='${previous#v}'" "$stage/info"
elif [[ $testClass != UpgradeTest ]]; then
    ./gradlew --console=plain :app:assembleSmoke
    cp app/build/outputs/apk/smoke/app-smoke.apk "$stage/apks/previous.apk"
else
    mkdir "$stage/previous"
    commit=$(git rev-parse --verify "refs/tags/$previous^{commit}")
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
fi
./gradlew --console=plain ":upgrade:${device}DebugAndroidTest" --rerun \
    "-PpublishedUpgrade=$published" "-PupgradeApks=$stage/apks" "${testOptions[@]}" \
    "-Pandroid.testInstrumentationRunnerArguments.class=app.mellowbrowser.upgrade.$testClass" \
    "-Pandroid.testInstrumentationRunnerArguments.network=${NETWORK:-false}" \
    -Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect

python3 - "$device" <<'PY'
import sys
import xml.etree.ElementTree as ET
device = sys.argv[1]
path = f"upgrade/build/outputs/androidTest-results/managedDevice/debug/{device}/TEST-{device}.xml"
tests = list(ET.parse(path).iter("testcase"))
if len(tests) != 1 or any(tests[0].find(tag) is not None for tag in ("skipped", "failure", "error")):
    raise SystemExit("Expected the APK test to run successfully")
PY
