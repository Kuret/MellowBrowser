# Performance checks

The Android workflow measures a cold launch, first paint, a warm tab switch
and the size of the unsigned ARM64 release. The job summary compares each
result with the median in [the baseline file](../tools/performance_baseline.json).
A missing sample, a malformed report or a result above a limit blocks
publication. The device test artifact includes the individual timings in
`device-performance.json`. The app keeps its own timings on the device.

| Measurement | Baseline | Limit | What the test measures |
| --- | ---: | ---: | --- |
| Cold launch | 1,163 ms | 3,500 ms | From a launch request to the first accessible New Tab button |
| First paint | 23 ms | 800 ms | From the page starting to load to Gecko’s first contentful paint |
| Warm tab switch | 44 ms | 350 ms | From selecting a loaded tab to the next frame with that tab active |
| ARM64 APK | 101.37 MiB | 106.44 MiB | Unsigned package on disk before signing |

These numbers measure the same fixtures on each run. Real sites, networks,
hardware and the contents of a profile can all change the results. The
limits allow for slower shared CI runners. A result under the limit still
appears in the job summary. The size limit allows 5% growth over 0.8.0.

## Reproduce the measurements

Run `tools/device_tests.sh` on a machine with hardware acceleration and
the Android 15 x86_64 AOSP ATD image. It starts clean Gradle-managed
emulators. The optimized smoke test starts a new process once per run.
The debug phone test warms up Gecko, then loads five small pages from
the test’s local server in separate sessions. It switches between the
last two sessions eight times. The switch measurement ends at the next
Compose frame. A page may still be drawing at that point.

To check size, run `./gradlew :app:assembleRelease`, then
`python3 tools/performance.py --apk app/build/outputs/apk/release/app-release-unsigned.apk`.
For a new baseline, repeat the device run three times on the same host.
Record each run’s median, explain any difference from the current baseline
and review any limit change with the code that needs it. The initial timings come from three
local emulator runs during 1.0 development.

## Memory pressure and idle work

The phone test opens six tabs, including an edited form. Under simulated
memory pressure it keeps the visible tab and the draft alive, releases
four clean tabs, then checks the draft again. Another test switches the
browser between foreground and background eight times within its memory
budget. It checks that this triggers no extra form queries when Auto-archive
is off. Unit tests cover stopping the foreground sync timer. Android tests
check that repeated launches keep a single background schedule, that sync
respects server retry times and that new pages stay unloaded while the
browser is in the background.

These checks count work and live sessions. They do not measure battery
life or total RAM used by Gecko’s child processes.
