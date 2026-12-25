# Security and privacy review for 1.0

This is a review of Mellow Browser’s Android and Kotlin code, bundled
extensions, merged Android manifest and release workflow. It covers the
boundaries below. The checks use synthetic profiles, local web fixtures and
disposable Android emulators. They include Mozilla’s public sign-in page
without entering a password. They do not constitute an independent audit
of Gecko, Mozilla’s services, Android, credential providers or extensions.

## What changed

- **Interrupted sync.** A lost upload response could leave Mellow unsure
  whether desktop Zen had already deleted a tab. Mellow now saves the
  pending removals before uploading. Reopening one of those tabs gives
  it a new ID. The next sync fetches a complete sidebar. A local save
  failure stops the upload.
- **Recovery.** Repeated imports could replace the only copy of a sidebar.
  The previous copy saved before import now enters the rotating backup list.
  If the encrypted profile won’t open, Mellow offers a retry and asks before
  replacing it with a sidebar backup. It checks the space locks first,
  retries the original profile and verifies the replacement on disk.
  The restored sidebar opens with sync off and no page selected.
  Android 8 testing found that several copies made in one second could
  share a timestamp. Starting in 1.0.1, Mellow checks each timestamp
  after writing and advances it if the file system rounds the time down
  to a whole second. Tests cover rapid rotation, a clock change and
  a stale selection.
- **Android entry points.** The app discards malformed links and
  oversized text before queuing a request. Notification actions must
  still match an active alert, transfer or player. The release manifest
  no longer includes an unused telemetry debug activity.
- **Permission prompts.** Android can return a permission result after
  the page that asked for it has gone away. Mellow checks the tab,
  document and origin again. A new document at the same origin needs a
  new request.
- **Passkeys.** A website sign-in request could crash Mellow on Android 14
  and later. GeckoView checks whether Android has prepared credential results.
  Mellow was missing the [permission to query those results](https://developer.android.com/reference/android/credentials/PrepareGetCredentialResponse#hasCredentialResults(java.lang.String)).
  The optimized APK test now checks for both Android permissions that
  GeckoView uses for passkeys. A separate test credential provider verifies
  the origin and relying party for local sign-in and registration requests.
  It returns no credentials.
- **Android logs.** During a local Autofill test, the signed 0.8.0 APK
  logged full navigation URLs with the `GeckoSession` tag. Turning off
  Gecko console output alone left these messages enabled. Mellow now turns off
  [Gecko debug logging](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoRuntimeSettings.Builder.html#debugLogging(boolean))
  and uses [R8 log removal](https://developer.android.com/topic/performance/app-optimization/additional-rule-types#maximumremovedandroidloglevel)
  for GeckoView’s Java log calls. The optimized test opens a local page and
  checks that Android logs omit a unique redirect URL and a console warning.
  Android itself may still record incoming links or file paths. Review
  any bug report before sharing it.
- **Clipboard.** Mellow marks copied links as sensitive to limit preview
  exposure on [supported versions of Android](https://developer.android.com/privacy-and-security/risks/secure-clipboard-handling).
  Pasting the link still gives the receiving app the full address.

## Boundaries checked

**Accounts and sync.** Mozilla sign-in uses a separate private session.
The account bridge checks the extension ID, session, top frame, exact
Mozilla account origin and pending OAuth state. The Spaces client checks
the account, engine version, collection timestamp and key timestamp
before writing. It requires a successful receipt for every record in
each [Sync 1.5 batch](https://mozilla-services.readthedocs.io/en/latest/storage/apis-1.5.html).
A preview and an initial import cannot upload Spaces records. Firefox
bookmarks, history and open tabs have separate switches. Use **Pause all
sync** to stop both paths. An upload already accepted by the server
cannot be recalled.

**Pages and apps.** External navigation accepts HTTP and HTTPS addresses.
The browser builds its own destination intent for an installed app. It
doesn’t forward an arbitrary incoming intent. Local PDFs and settings files
come from the system picker. Mellow checks PDF headers and types. It
limits JSON input size and accepts a fixed list of settings. A private window
excludes Android Autofill, suggestions, installed extensions and profile
writes. Unlocking a space grants access to the other locked spaces on the
same device. Space locks do not isolate cookies or prevent sync.

**Local data.** The account, profile, navigation cache, received tabs,
sidebar copies and lock list use Android Keystore keys. The app excludes
its data from [Android backup and device transfer](https://developer.android.com/identity/data/autobackup).
Gecko storage and Firefox library databases rely on Android’s app
isolation. Clearing Mellow’s storage removes local backups. An exported
file can outlive the app. Production code keeps page URLs and credentials
out of the diagnostics report and disables Gecko console output. Test
timings use synthetic data.

**Updates.** A separate signing job receives the tested APK and checksum.
It does not check out the source or run Gradle. The updater restricts
download redirects to selected GitHub hosts over HTTPS. It verifies the
signed file name and digest against the installed signing identity before
reading the package. It checks the signer, application ID, release name
and increasing version code before handing the file to Android. The
installer callback must match the pending session.

## How to repeat the checks

Follow the [build and test instructions](../README.md#build-and-test).
The core tests cover lost responses, interrupted batches, deletion limits
and desktop edits during sync. The Android tests cover stale requests,
locked and private browsing, Keystore files and backup recovery. The
optimized smoke test checks exported components, permission scope and
backup flags. The upgrade test reopens an encrypted space across an APK
replacement. Use disposable profiles for any further sync tests.

Real 1Password matching, passkeys through a provider that recognizes
Mellow, an enrolled fingerprint and tab delivery across two signed-in
devices still need hands-on checks. Keep a separate desktop profile backup
while testing conflicting changes with a real Zen account. See the
[privacy policy](../PRIVACY.md) for what leaves the device.
