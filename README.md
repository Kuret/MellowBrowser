# Mellow Browser

A small Android browser built around the sidebar you use in Zen. Open it beside
a page on an unfolded screen or pull it in from the edge on a phone.

**[Privacy policy](PRIVACY.md)** · [Download the signed APK](https://github.com/Kuret/MellowBrowser/releases/latest) · [Licenses and source](THIRD_PARTY_NOTICES.md)

Mellow Browser is an independent project. Mozilla and Zen do not produce or
endorse it. This first release is experimental. Keep a backup of your desktop
Zen profile before trying two-way sync.

<p align="center">
  <img src="docs/images/sidebar.png" height="420" alt="Mellow Browser sidebar with Essentials, folders and tabs">
  <img src="docs/images/finder.png" height="420" alt="Finder showing matching tabs, bookmarks and history">
</p>

The sidebar and Finder above use sample data.

## Install

Download the ARM64 APK from Releases on a device running Android 8 or newer.
Android may ask you to allow installs from the app that opened the APK. Each release
includes a SHA-256 checksum.

The package name is `app.mellowbrowser.android`. You can keep the earlier
Mellow app installed. Mellow Browser starts with its own profile, signing key
and settings.

## Browse

- Tap **New Tab** or press **Ctrl+T** to open Finder over the current page.
  Type an address or search, or choose a matching open tab, bookmark or recent
  page. **Ctrl+L** edits the current address.
- On a phone, open the sidebar with the sidebar button or swipe in from the edge.
  On a wide screen, use the button to hide or show it. Change its width and side in **Settings**.
- Press and hold a tab to pin it, add it to Essentials, rename it or move it.
  Tap a space name to create a folder. Press and hold a folder to nest another.
- Use the icons at the bottom of the sidebar to switch spaces. Set a space’s
  container to keep its cookies separate. Tabs keep their original container
  when you move them. To show every container’s Essentials in all spaces,
  turn off **Separate Essentials by container** in **Settings**.
- Gecko’s strict tracking protection and a small ad filter start enabled.
  For broader coverage, open **Menu → Extensions → Install uBlock Origin**.
  You can also paste a link to an Android extension from Mozilla Add-ons.
  Review the permissions before installing. Use the update button in Extensions
  to check for a new version.

## Zen Sync

1. In desktop Zen, sign in with your Mozilla account, enable Spaces and sync.
   Wait for the desktop sync to finish.
2. In Mellow Browser, open **Menu → Zen Sync**. Choose whether to sync regular
   tabs. Enable the matching option in desktop Zen if you want them on both devices.
3. Choose any optional Firefox Sync collections. Bookmarks, history and tabs
   on other devices are independent choices. Sharing open tabs with Firefox
   includes regular tabs even if you leave them out of Zen’s sidebar sync.
4. Tap **Sign in with Mozilla**. Check that the page is on
   `accounts.firefox.com`. It may say Firefox for Android because Mellow Browser
   uses its public OAuth configuration. Read the [privacy policy](PRIVACY.md)
   before connecting.

The first sidebar sync downloads your existing Zen setup and saves the previous
local sidebar on this device. Later syncs send edits and removals both ways.
Sync runs while the app is open. Use **Sync now** for an immediate refresh.

**Disconnect** keeps the current sidebar and clears local copies of optional
Firefox Sync collections. **Restore previous sidebar** disconnects and returns
to the sidebar saved before the last import. Neither action reverses changes
that have already reached your other devices.

## Scope of the first release

- Zen’s Spaces engine must already contain a version 3 sidebar. A plain Firefox
  account without Zen Spaces cannot initialize the sidebar here.
- Split views appear as individual tabs. Manage the split itself and live
  folders in desktop Zen. The mobile app preserves desktop theme data.
- Up to six tabs keep a live session. Other tabs reload from their saved
  address. A restart restores addresses and titles, so save unfinished forms.
- Extension compatibility varies. There is no password manager, private
  browsing UI, folder upload or background sync service in this release.

Read the [implementation notes](docs/architecture.md) for the research,
protocol details and remaining verification work. The [roadmap](ROADMAP.md)
covers planned features and how to test them.

## Build and test

Use JDK 17 with the Android SDK, platform `android-37.2` and Build Tools
`37.0.0`. Set `ANDROID_HOME` to the SDK directory.

```sh
./gradlew :core:test :app:testDebugUnitTest :app:lintRelease
./gradlew :app:assembleDebug :app:assembleRelease
python3 -m unittest discover -s tools
node --test tools/guard.test.mjs
```

Debug builds use `app.mellowbrowser.android.debug`. The release task produces
an unsigned ARM64 APK. On a Linux host with KVM, the Android emulator and
the API 35 `aosp_atd` x86_64 image, run `tools/device_tests.sh`. Set
`NETWORK=true` to also load a public test page, start Mozilla sign-in and
exercise a signed extension on isolated virtual devices. No credentials are needed.

## Release

Increase both values in [version.properties](version.properties) and push to
`master`. The [Android workflow](.github/workflows/android.yml) tests and
builds the APK. A separate job checks its identity and checksum, signs it,
verifies the certificate and publishes an APK and checksum under a version tag.
Ordinary pushes and pull requests run the build without publishing.

To retry an unpublished version after a fix, run **Android** on `master` and
select **Sign and publish this version**. Keep the signing environment restricted
to that branch. Keep a separate protected backup of the signing key and password.

## License

The original code is [MIT licensed](LICENSE). The APK includes Mozilla and
other third-party libraries with [their own licenses and source archives](THIRD_PARTY_NOTICES.md).
