# Licenses and corresponding source

The original Mellow Browser code is available under the [MIT license](LICENSE).
The APK contains third-party software under its own licenses. Mellow Browser is
independent of Mozilla and Zen.

## Mozilla

The following libraries are distributed under the
[Mozilla Public License 2.0](app/src/main/assets/licenses/MPL-2.0.txt).
You can download the corresponding source from the links below.

- **GeckoView and Android Components.** GeckoView Omni
  `162.0.20261218144139` and the HTTP fetch components `162.0.2` come from
  Mozilla release revision [b9752a64d66f](https://hg.mozilla.org/releases/mozilla-release/rev/b9752a64d66f3a56ba7c6ae2811da23650f41a50).
  Download the [Firefox 162.0.2 source archive](https://archive.mozilla.org/pub/firefox/releases/162.0.2/source/firefox-162.0.2.source.tar.xz).
  The [GeckoView artifact metadata](https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview-omni/162.0.20261218144139/geckoview-omni-162.0.20261218144139.pom)
  identifies the exact revision.
  Mellow Browser changes one GeckoView module to clear private cookies for
  retired session contexts ([Mozilla bug 2103688](https://bugzilla.mozilla.org/show_bug.cgi?id=2103688)).
  The complete modified source is in the APK. Open `assets/omni.ja` as a ZIP
  archive and extract `modules/GeckoViewStorageController.sys.mjs`. The module
  remains under the Mozilla Public License 2.0. The [build script](app/build.gradle.kts)
  applies the change to a copy of the archive.
- **Mozilla Application Services 162.0.** [Source and build instructions](https://github.com/mozilla/application-services/tree/v162.0)
  for Mozilla Accounts, Sync Manager, Places, remote tabs, Viaduct and their
  shared native library.
- **Glean 71.0.0.** [Source and build instructions](https://github.com/mozilla/glean/tree/v71.0.0)
  for the Glean bindings used by Mozilla libraries.

Gecko’s own open-source notices ship in the APK at
`assets/omni.ja` → `chrome/toolkit/content/global/license.html`.
The archive also contains separate font and PDF.js notices.

## Other dependencies

- AndroidX and Jetpack Compose, Kotlin, Kotlin coroutines and serialization,
  JSpecify, JetBrains annotations, Guava and SnakeYAML are distributed under
  the [Apache License 2.0](app/src/main/assets/licenses/Apache-2.0.txt).
  See [AndroidX](https://android.googlesource.com/platform/frameworks/support/),
  [Kotlin](https://github.com/JetBrains/kotlin), [coroutines](https://github.com/Kotlin/kotlinx.coroutines),
  [serialization](https://github.com/Kotlin/kotlinx.serialization),
  [JSpecify](https://github.com/jspecify/jspecify), [annotations](https://github.com/JetBrains/java-annotations),
  [Guava](https://github.com/google/guava) and [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml).
- [ZXing Core 3.6.0](https://github.com/zxing/zxing/tree/zxing-3.6.0/core)
  decodes QR codes on the device under the
  [Apache License 2.0](app/src/main/assets/licenses/Apache-2.0.txt).
- [Java Native Access 5.18.1](https://github.com/java-native-access/jna/tree/5.18.1)
  is distributed under the Apache 2.0 option of its [dual license](https://github.com/java-native-access/jna/blob/5.18.1/LICENSE).
  Its native library includes [libffi](app/src/main/assets/licenses/libffi.txt).
- GeckoView depends on Google Play services for FIDO. Google distributes
  these components under its [SDK terms](https://developer.android.com/studio/terms).
  Their open-source license notices ship under `assets/licenses/play-services`
  in the APK.
- The [Gradle wrapper](https://github.com/gradle/gradle/tree/v9.8.2) is a
  build tool distributed under the Apache License 2.0.

Run `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`
to see the resolved Android dependencies.

## Optional extensions

Users may install extensions from [Mozilla Add-ons](https://addons.mozilla.org/android/).
Each extension has its own author, license and privacy policy. The APK includes
only Mellow Browser’s own scripts for the sign-in bridge, site icons and
ad filtering. It does not bundle uBlock Origin or any other third-party extension.
