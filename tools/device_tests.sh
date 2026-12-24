#!/usr/bin/env bash
# Device tests use isolated Gradle-managed AVDs. Opt in to public network tests
# with NETWORK=true. Never pass account credentials to this runner.
set -euo pipefail

cd "$(dirname "$0")/.."
for suite in app:Debug smoke:Smoke; do
    module="${suite%:*}"
    variant="${suite#*:}"
    ./gradlew ":$module:phone${variant}AndroidTest" --rerun \
        -Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect \
        "-Pandroid.testInstrumentationRunnerArguments.network=${NETWORK:-false}"
    # A runner crash can otherwise look like a successful run of zero tests.
    result="$module/build/outputs/androidTest-results/managedDevice/${variant,,}/phone/TEST-phone.xml"
    python3 - "$result" <<'PY'
import os
import sys
import xml.etree.ElementTree as ET

tests = list(ET.parse(sys.argv[1]).iter("testcase"))
run = [case for case in tests if case.find("skipped") is None]
print(f"{len(run)} of {len(tests)} tests ran")
if not run or (os.getenv("NETWORK") == "true" and len(run) != len(tests)):
    sys.exit(1)
PY
done
