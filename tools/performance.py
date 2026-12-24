#!/usr/bin/env python3
"""Check Mellow's release size or managed-device timings against stored measurements."""

import argparse
import json
import os
from pathlib import Path
import re
from statistics import median
import sys

ROOT = Path(__file__).resolve().parents[1]
REFERENCE = Path(__file__).with_name("performance_baseline.json")
PHONE = Path("app/build/outputs/androidTest-results/managedDevice/debug/phone") / (
    "logcat-app.mellowbrowser.android.PerformanceTest-localPaintAndWarmSwitches.txt"
)
SMOKE = Path("smoke/build/outputs/androidTest-results/managedDevice/smoke/phone") / (
    "logcat-app.mellowbrowser.smoke.ReleaseTest-launchAndOpenFinder.txt"
)
TIMINGS = {
    "launchMs": ("Cold launch", SMOKE, 1),
    "firstPagePaintMs": ("First paint", PHONE, 5),
    "tabSwitchMs": ("Warm tab switch", PHONE, 8),
}


def timings(root):
    result = {}
    for key, (label, file, count) in TIMINGS.items():
        log = (root / file).read_text(errors="replace")
        samples = re.findall(rf"\bMellowMetrics:\s+{key}=(\S+)", log)
        if len(samples) != count or not all(re.fullmatch(r"[0-9]+", item) for item in samples):
            unit = "sample" if count == 1 else "samples"
            raise ValueError(f"{label} requires {count} valid {unit} from {file.name}")
        result[key] = [int(item) for item in samples]
    return result


def compare(samples, baseline):
    report = {}
    for key, values in samples.items():
        reference = baseline[key]
        measured = median(values)
        target = median(reference["runs"])
        ceiling = reference["limit"]
        if not (0 < target < ceiling and measured > 0):
            label = "ARM64 APK" if key == "apkBytes" else TIMINGS[key][0]
            raise ValueError(f"Invalid measurement or baseline for {label}")
        report[key] = {
            "samples": values, "median": measured, "baseline": target, "limit": ceiling,
            "change": round(100 * (measured / target - 1), 1), "passed": measured <= ceiling,
        }
    return report


def summary(report):
    rows = ["| Measurement | Median | Baseline | Change | Limit | Result |",
            "| --- | ---: | ---: | ---: | ---: | --- |"]
    for key, row in report.items():
        if key == "apkBytes":
            label, unit, scale = "ARM64 APK", "MiB", 1048576
        else:
            label, unit, scale = TIMINGS[key][0], "ms", 1
        value = row["median"] / scale
        target = row["baseline"] / scale
        limit = row["limit"] / scale
        result = "Pass" if row["passed"] else "Over limit"
        rows.append(f"| {label} | {value:.2f} {unit} | {target:.2f} {unit} | "
                    f"{row['change']:+.1f}% | {limit:.2f} {unit} | {result} |")
    return "\n".join(rows)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--device", action="store_true")
    source.add_argument("--apk", type=Path)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    try:
        samples = timings(ROOT) if args.device else {"apkBytes": [args.apk.stat().st_size]}
        report = compare(samples, json.loads(REFERENCE.read_text()))
        if args.report:
            args.report.parent.mkdir(parents=True, exist_ok=True)
            args.report.write_text(json.dumps(report, indent=2) + "\n")
        print(summary(report))
        if os.getenv("GITHUB_STEP_SUMMARY"):
            with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as out:
                print(summary(report), file=out)
    except (OSError, KeyError, ValueError) as error:
        sys.exit(f"Performance check failed. {error}")
    if not all(row["passed"] for row in report.values()):
        sys.exit("Performance limit exceeded. See docs/performance.md.")


if __name__ == "__main__":
    main()
