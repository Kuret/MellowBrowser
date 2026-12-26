# Mellow Browser

A small Android browser built around the sidebar you use in Zen. Open it beside
a page on an unfolded screen or pull it in from the edge on a phone.

**[Privacy policy](PRIVACY.md)** · [Download the signed APK](https://github.com/Kuret/MellowBrowser/releases/latest) · [Licenses and source](THIRD_PARTY_NOTICES.md)

Mellow Browser is an independent project. Mozilla and Zen do not produce or
endorse it. Back up your desktop Zen profile before using two-way sync.
See the [security and privacy review](docs/security-review.md) for what
we tested and what still needs checking.

<p align="center">
  <img src="docs/images/sidebar.png" height="420" alt="Mellow Browser sidebar with Essentials, folders and tabs">
  <img src="docs/images/finder.png" height="420" alt="Finder showing matching tabs, bookmarks and history">
</p>

The sidebar and Finder above use sample data.

## Install

Download the ARM64 APK from Releases on a device running Android 8 or newer.
Android may ask you to allow installs from the app that opened the APK. Each release
includes a SHA-256 checksum.

Mellow checks GitHub Releases daily, even when the browser is closed. Under
**Settings → Browser updates** you can see when Mellow last checked, turn
off **Check automatically** or turn on **Download automatically** for
unmetered connections. You can also turn on **Install automatically**.
Android may ask for permission to install an update. Mellow verifies the
release signature, file contents, package name and version first.

The package name is `app.mellowbrowser.android`. You can keep the earlier
Mellow app installed. Mellow Browser starts with its own profile, signing key
and settings.

Open **Menu** to see whether Mellow Browser is your default. Look for
the checkmark next to **Default browser**. Tap the row to choose a
browser in Android. Mellow never asks at startup.

## Browse

- Tap **New Tab** or press **Ctrl+T** to open Finder over the current page.
  Type an address or search across spaces, folders and containers, including
  tabs on other devices if you sync them. **Ctrl+L** edits the current address. You can also paste
  a link, copy the address or scan a QR code from your camera or an image.
- Tap the engine in Finder to switch for one search, or type a shortcut such as
  `!g weather`. Under **Settings → Search**, add engines with an HTTPS
  template such as `https://example.org/search?q={searchTerms}`. Suggestions
  start off. You can choose a separate suggestions provider.
- At the top of a page, pull down until the reload icon changes color,
  then let go to refresh. Drag back up to cancel. If the page failed to
  load, pull down to try again. In split view, only the page you pull on
  refreshes. In Glance, pull down on the page to refresh or swipe down
  on the title to dismiss the preview.
- Swipe in from either edge to open the sidebar over the page. Swipe in
  again to go back one page without closing the sidebar. Tap outside the
  sidebar or tap a tab to close it. The sidebar button opens it on your
  preferred side.
  To keep Android’s Back gesture on one edge, choose the other edge under
  **Settings → Gestures and keyboard → Sidebar edges**.
- Under **Settings → Appearance and layout**, turn on **Hide bottom toolbar**
  to give the page more room. The sidebar has the address bar, Back,
  Forward, Reload and the menu. Find in page still opens its own bar.
  Choosing **Off** under **Sidebar edges** brings the bottom toolbar back.
- On wide screens, choose **Keep sidebar open**, **Collapse to icons** or
  **Hide sidebar** under **Settings → Appearance and layout**. Swipe from
  the opposite edge to move a docked sidebar. Drag its inner edge to resize it.
- Press and hold a tab to pin it, add it to Essentials, rename it or move it.
  Hold and drag to rearrange tabs, folders, Essentials and spaces. Drop a tab
  on a folder or space icon to move it there. Drop it on the space name to
  pin it. Drag a pin onto **New Tab**, a regular tab or the empty area below
  the tab list to unpin it. If **Sync regular tabs** is off, Mellow asks
  before removing the pin from Zen and keeps the tab on this device.
- Tap a space name to create a folder. Press and hold a folder to nest
  another. To reset a pin or an Essential, press and hold it and choose
  **Return to pinned page**.
- Swipe across the tab list to switch spaces. Drag back before lifting your
  finger to stay in the current space. Under **Settings → Appearance and
  layout → Space themes and Mellow Mods**, choose **Edit Zen theme** to set
  up to three colors and adjust opacity.
  With two-way sync on, the changes reach desktop Zen. The other color choices
  apply only on this device.
- Preview a Mellow Mod to adjust tile height, text size and the position
  of Glance controls. Share the values as text or export a JSON file.
  Review a preset before choosing **Apply appearance**. Tap **Undo** to
  restore the previous settings.
- Open **Settings → Links and sites → Glance controls** and turn on
  **Links from other apps** to preview them in a temporary window.
  Close the preview to return to the other app. To keep the page, choose
  a space or folder, or tap **Open in private tab**. Mellow reloads the
  current address without the preview’s cookies or navigation history.
  If you go private, other links waiting in Glance reappear when you
  return to **Regular tabs**.
  **Glance controls** let you preview links to other sites, change the
  quick action and choose how to dismiss a preview.
- Use the icons at the bottom of the sidebar to switch spaces. Set a space’s
  container to keep its cookies separate. Tabs keep their original container
  when you move them. To show every container’s Essentials in all spaces,
  turn off **Separate Essentials by container** under **Settings → Tabs and spaces**.
- Strict tracking protection, a small ad filter and tracking parameter
  removal start enabled. Under **Menu → Protection**, you can also turn on
  **Reject optional cookies** for supported OneTrust and Cookiebot banners.
- Open **Menu → Extensions** to install uBlock Origin, or choose **Browse
  Android extensions** to search Mozilla Add-ons. Review the publisher and
  permissions first. Use **Sidebar shortcuts** to hide or move buttons.
  Mellow checks enabled extensions daily while you use the browser.
  Mellow asks before granting new permissions.
- Press **Ctrl+F** to find text on the page. Press **Ctrl+Shift+T** to
  reopen a tab, or choose **Recently closed** from the menu.
- Tap the icon in the address field to check site permissions, change
  protection or remember the **Desktop site** setting. **Forget site settings** keeps
  your cookies. **Clear site data** can sign you out in every container.
- Turn on Android Autofill under **Settings → Privacy and security → Password managers**, then
  choose a service in Android settings. Check the website before filling.

## Personalize Mellow

On a nested Settings page, use Back, the arrow in the header or a tap
outside the panel to go up one level. Tap **×** to close Settings. In a
confirmation, **×** cancels the action.

Under **Settings → Tabs and spaces → Space preferences**, choose the defaults for the current
space. You can override search, suggestions, protection, cookie banners,
desktop mode and Glance. Site settings take priority. **Use browser defaults**
removes the overrides for that space.

Open **Settings → Gestures and keyboard** to change the toolbar and sidebar
swipes, choose which edges open the sidebar or assign shortcuts.
Pick a command, then press a Ctrl shortcut or enter a letter or number.
Remove an existing assignment before using that shortcut for another command.

Press and hold a tab and choose **Select tabs** to work with up to 24 tabs
in the current space. Move them to another space, pin them to a folder or
review which tabs and pins to close. Essentials and tabs in saved Zen splits
stay out of the selection. Moving a tab keeps its original container.

**Settings → Data and recovery → Transfer settings** saves a JSON file with layout preferences,
Reader settings, gestures, shortcuts, Glance controls and the built-in search engine.
Review each change before applying it. Tap **Undo** to revert the import.
Space preferences, custom search engines, accounts, Protection, site settings,
link rules, space locks and browsing data stay on the original device.

## Space locks

Choose **Settings → Privacy and security → Space locks** to protect spaces with a strong Android
biometric such as a fingerprint. Space names stay visible. A single check
unlocks all protected spaces and shared data, including Essentials, history
and bookmarks. Mellow locks them again when it goes into the background or
when you choose **Lock now**. You can still open a space that has no lock.

Locks apply to this device’s interface. Cookies, downloaded files, extensions
and other devices follow their usual rules. To keep cookies separate,
use different containers. With any lock enabled, screenshots are disabled
throughout Mellow. Protected tabs can’t use picture-in-picture, background
playback or site notifications.

## Pages, files and media

Swipe left or right across the bottom toolbar to switch tabs in the current
space. Hold **Back** to choose an earlier page in the current tab.
**Menu → Reader mode** shows an article with adjustable text. Close Reader
to return to the original page.

PDFs open in the tab unless the website asks you to download them. Choose
**Menu → Open PDF** for a local file. **Print** opens Android’s print dialog
on supported devices. **Save as PDF** lets you choose a file destination.

Tap a download link in a tab or in Glance, then choose **Save as…**.
Once the download starts, you can close Glance or switch apps.

On Android 13 and later, Mellow may ask for notification permission the
first time you save a file. Saving still works if you decline. Tap the
progress notification to open **Downloads**. If only one file is
downloading, you can cancel it from the notification.

Use **Menu → Downloads** to check progress, cancel a transfer or open a
saved file. If notifications are off, tap **Download notifications** to
open Android settings and turn them on. Clearing the list keeps the files.
If Android stops the browser or a connection fails, start the download
again at the original site.

While a video is playing in a regular tab, choose **Menu → Picture-in-picture**
on supported devices. Android’s playback controls follow the playing tab.
Mellow does not show private media in those controls.

Passkey support depends on the website, Android version and credential
provider. The [provider must recognize the browser](https://developer.android.com/identity/sign-in/privileged-apps).
In an Android 15 emulator test, Google Play services rejected a passkey
request from the signed 1.0.0 app because it didn’t recognize Mellow’s
signing certificate. See the
[browser recognition notes](docs/roadmap-notes.md#browser-recognition).
Check the website before confirming a request. Android Autofill and
passkeys work independently.

## Archived tabs

Hold a regular tab and choose **Archive tab**. Tap its title in **Menu →
Archived tabs** to restore it. If the space no longer exists, choose another.
The archive holds up to 500 tabs. Remove an entry by tapping its trash icon.

**Auto-archive** starts off. Set the interval in **Auto-archive** under
**Settings → Tabs and spaces** or in **Archived tabs**. It needs local
history and pauses if you sync
regular tabs with Zen or share open tabs with Firefox. It only archives pages you’ve
visited on this device that have no unfinished forms. Selected tabs, open
panes, pins, temporary tabs and private tabs stay open. Mellow checks when you return to the app.

## Live Folders

Open a Live Folder in the sidebar. Tap **Load feed** or **Refresh feed** for
an HTTPS RSS or Atom source. You can reopen recent results offline until
Mellow releases them from memory. GitHub folders open the saved filters on
GitHub in the current space. Manage sources in desktop Zen.

## Private tabs and temporary containers

Choose **Menu → New private tab** or press **Ctrl+Shift+P**. Use **Regular
tabs** to switch back and keep private tabs open. To clear the private
session, close its last tab or tap the **×** on the bar labeled **Private**. Downloads
and anything you copy or share can remain outside the browser.

For separate cookies in a regular tab, press and hold a link and choose
**Open in temporary container**. Look for the clock in the address field.
Pop-ups can share the container. Mellow clears its site data when you close
the last related tab. History and sync still follow your regular settings.

Under **Settings → Privacy and security → Temporary containers**, choose **Allowlist** to keep
site data only for listed domains or **Blocklist** to use temporary storage
only for those domains. List subdomains separately. To override a rule for
one tab, use site settings or the space picker. Changing containers reopens
the page, so a sign-in that uses another domain may need a one-time override.

## Split view

On an unfolded phone or tablet, drag a tab from the sidebar or the Glance
title onto a page. You can also choose **Menu → Split view**. Tap a page
to use its address and controls. Drag a divider to resize pages or drag a
page’s top bar onto another page to swap them. Removing a pane keeps its
tab open. Mellow remembers the tabs and divider positions for each space
on this device. Choose **Use desktop split** to return to the layout from Zen.

**Save split to Zen** groups two to four pins or regular tabs in the same
space or folder. Regular tabs must be included in Zen Sync on both devices.
**Remove split from Zen** keeps the tabs open. These changes reach other
devices when two-way sync is on. Divider positions stay on this device.
Desktop Zen may keep its existing pane order when you rearrange a group.

Mellow uses the available space and memory to decide how many pages to
display. It shows the focused page when the window gets too small. On
supported foldables, controls stay clear of the hinge. Extension
popups open beside their buttons when there’s room.

## Link rules

Use **Settings → Links and sites → Link rules** to send links from a domain to a space, pin
them to a folder, preview them in Glance, open them in an installed app or **Ask
every time**. **Include subdomains** is optional. **Check destination** shows
which rule matches without loading the page.

Use **Path pattern** to match `/work/*` or `/search?q=*`. An asterisk matches
any text in the path or query. Paths are case-sensitive. Mellow ignores
fragments and checks the query only if the pattern includes one. The closest
matching domain wins, then an exact path, then the wildcard pattern with the
most literal text. Turn on **HTTPS only** to limit the rule to secure links.

In the space picker, choose **Remember for this site** to save a rule.
The site settings panel shows which rule opened a tab. Use **Open somewhere
else** for a one-time choice. If a folder, space or app is missing, Mellow
asks again. Typed addresses stay in the tab you chose.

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
local sidebar on this device. Zen Sync starts in **Download only** mode,
including after an upgrade from 0.1.0. Choose **Review changes** to see
what Mellow would send before switching to two-way sync. Optional Firefox
collections can still upload. **Pause all sync** stops both sync paths.

After the first import, Mellow syncs about every 15 minutes in the
background. It uses your existing Zen Sync and Firefox Sync choices. To sync
only while you use the browser, turn off
**Menu → Zen Sync → Sync in the background**.
Android can delay background sync and update checks to save power. Both
wait for a network connection and enough battery charge.

If those delays happen often, tap **Unrestricted battery use** under
**Menu → Zen Sync** or **Settings → Browser updates**. Android asks for
your approval. This optional setting applies to all of Mellow and can
use more battery. Android still decides when background work runs.
Tap the row again to open app info, then open **Battery** to change the setting.

**Disconnect** keeps your current sidebar and removes local copies of the
Firefox collections. Restoring a sidebar backup pauses all sync. It leaves
changes on other devices alone. To start over, choose **Import fresh sidebar**.

## Send a tab

With Mozilla signed in and sync running, choose **Menu → Send tab to device**.
Check the title and address before tapping a device. You can send a tab
without syncing your full list of open tabs. If delivery fails, check the
other device before retrying.

Open **Menu → Received tabs** to check for links. Tap a link to choose its
space or dismiss it with **×**. Incoming links never open automatically.
Mellow checks for new tabs during sync, including in the background.

## Recovery

Press and hold the app icon and choose **Recovery mode**, or open it under
**Settings → Data and recovery**. You can preview saved tabs individually with sync paused, user-installed
extensions disabled and the default appearance. Choose which extensions to
keep disabled before returning to your previous session or opening a blank
tab. **Settings → Data and recovery → Diagnostics** shows a local report you can review and copy.

If Mellow can’t open your encrypted profile, choose **Try again** first.
If a local sidebar backup is available, you can choose it and confirm
**Replace profile**. Mellow checks the original again before replacing it.
The backup restores spaces, folders and tabs. Local history, bookmarks,
archived tabs and settings are lost. Cookies and space locks stay on the
device. No page opens automatically. To resume a connected account,
choose **Zen Sync → Import fresh sidebar** and review the result before
enabling two-way sync.

## Known limitations

- Zen’s Spaces engine must already contain a version 3 sidebar. A plain Firefox
  account without Zen Spaces cannot initialize the sidebar here.
- Create Live Folders in desktop Zen. Mellow supports HTTPS RSS and Atom
  feeds and GitHub issue and pull request filters.
- Mellow uses available memory to decide how many tabs to keep live.
  Unloaded tabs can restore navigation history and scrolling. When that
  state is unavailable, the saved address opens instead. Save unfinished forms.
- Extension and Autofill support varies. Website matching and saving with
  1Password still need verification on a signed build.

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
node --test tools/*.test.mjs
```

Debug builds use `app.mellowbrowser.android.debug`. The release task produces
an unsigned ARM64 APK. On a Linux host with KVM, the Android emulator and
the API 35 `aosp_atd` x86_64 image, run `tools/device_tests.sh`. Set
`NETWORK=true` to also load a public test page, start Mozilla sign-in and
exercise signed extensions on isolated virtual devices. No credentials are needed.

To check the system print dialog and picture-in-picture, use the API 35
`google_apis` x86_64 image. Run these tests separately from
`tools/device_tests.sh`.

```sh
for suite in DocumentsTest VideoTest; do
  ./gradlew :app:phoneDebugAndroidTest --rerun -PfullPhone=true \
    "-Pandroid.testInstrumentationRunnerArguments.class=app.mellowbrowser.android.$suite" \
    -Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect
done
```

For a smoke test on another Android version, install a
`google_apis` x86_64 image for that API level and run this command.
The API 26 image requires the Gradle option for older devices.
We also test API 37.

```sh
./gradlew :smoke:phoneSmokeAndroidTest --rerun --no-daemon -PtestPhoneApi=26 \
  -Pandroid.experimental.testOptions.managedDevices.allowOldApiLevelDevices=true \
  -Pandroid.testInstrumentationRunnerArguments.notAnnotation=androidx.test.filters.LargeTest \
  -Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect
```

See the [performance checks](docs/performance.md) for the fixtures,
baselines and limits used before release.

To test an upgrade from an earlier release, run `tools/upgrade.sh v0.8.0`.
It builds the previous and current optimized x86_64 APKs with the same local
test key.

To test sidebar gestures, use a `google_apis` x86_64 image.
Run `tools/upgrade.sh --sidebar` for the API 35 phone or
`tools/upgrade.sh --sidebar-fold` for the unfolded Pixel 9 Pro Fold on API 37.
Add `--published v1.1.8` to test the signed release.

Both tests open the sidebar from each edge, including with the bottom
toolbar hidden. They check that the sidebar appears before you lift your
finger and that dragging back cancels the swipe. A second edge swipe
should go back one page while the sidebar stays open. A tap outside
should close it. Back on a nested Settings page should go up one level.
The Pixel 9 Pro Fold test also moves the docked sidebar between sides.

Both tests swipe in from each edge over a link. After the swipe from the
right, they reopen Mellow from the home screen. The link menu should stay
closed until you press and hold the link.

To test the default browser choice, run `tools/upgrade.sh --default-browser`
for the API 35 phone or `tools/upgrade.sh --default-browser-fold` for the
unfolded Pixel 9 Pro Fold on API 37. The test cancels Android’s prompt,
checks that the default stays the same, then selects Mellow Browser
and verifies that it is the default for web links.

To test **Unrestricted battery use**, run `tools/upgrade.sh --battery` for
the API 35 phone or `tools/upgrade.sh --battery-fold` for the unfolded
Pixel 9 Pro Fold on API 37. The test dismisses Android’s prompt, checks that
unrestricted battery use is still off, then grants it and opens app info.
Add `--published v1.1.10` to test the signed release from both **Zen Sync**
and **Browser updates**.

To test pull-to-refresh, run `tools/upgrade.sh --refresh` for the API 35
phone or `tools/upgrade.sh --refresh-fold` for the unfolded Pixel 9 Pro
Fold on API 37. The test checks that pulling down reloads a local page
once and that links still work. Add `--published v1.1.7` to test the
signed release.

To test downloads from Glance, run `tools/upgrade.sh --downloads` for the
API 35 phone or `tools/upgrade.sh --downloads-fold` for the unfolded Pixel
9 Pro Fold on API 37. With notifications allowed, the test opens
**Downloads** from the notification. Prefix either command with
`DENY_NOTIFICATIONS=true` to check that saving still works after the test
declines notification permission. Both runs check that saving a file
generated by the page opens the file picker without asking for
notification permission again.

To test **Open in private tab**, run `tools/upgrade.sh --glance` for the
API 35 phone or `tools/upgrade.sh --glance-fold` for the unfolded Pixel 9
Pro Fold on API 37. Add `--published v1.1.6` to test the signed release.
A local site sets `HttpOnly` cookies to check that Glance, regular tabs
and private tabs keep separate sign-ins. The test reinstalls the APK
and checks that opening Mellow again does not reopen the link from Glance.

To test split views, hinge changes and Settings on the unfolded emulator,
run the wide-screen tests on the same API 37 image.

```sh
./gradlew :app:foldDebugAndroidTest --rerun \
  -Pandroid.testInstrumentationRunnerArguments.class=app.mellowbrowser.android.WideLayoutTest \
  -Pandroid.testInstrumentationRunnerArguments.notAnnotation=androidx.test.filters.LargeTest \
  -Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect
```

To test Android Autofill, run `tools/upgrade.sh --autofill` on an API 35
`google_apis` x86_64 image. Use `tools/upgrade.sh --autofill --published v1.0.0`
to check a signed release. A test Autofill service in the separate test APK
fills two local forms and checks which site Android includes in the save request.
The test uses a fresh emulator and needs no password manager account.

To test passkeys on the same image, run `tools/upgrade.sh --passkeys`.
Add `--published v1.0.0` to test the signed release. A test credential provider
checks the website origin, relying party and client data hash length for
sign-in and registration requests. It returns no credentials. The test page
cancels any pending request. This checks the Android passkey integration.
It cannot confirm whether your credential provider recognizes Mellow Browser.

To test **Browser updates**, run `tools/upgrade.sh --published v0.2.1` with
the API 35 `google_apis` x86_64 image. This optional network test verifies the
older APK’s signing certificate and installs it on a fresh emulator. It allows
Mellow Browser to install updates on that emulator, cancels the first
installation and retries. It checks that the latest signed release can
reopen an encrypted test space.

## Release

Increase both values in [version.properties](version.properties) and push to
`master`. The [Android workflow](.github/workflows/android.yml) tests and
builds the APK. A separate job checks its identity and checksum, signs it,
verifies the certificate and publishes the APK, checksum and signed update proof.
The [upstream checks](.github/workflows/upstream.yml) compare GeckoView and
test Zen’s sidebar protocol on each relevant push and every week.
Ordinary pushes and pull requests run the build without publishing.

To retry an unpublished version after a fix, run **Android** on `master` and
select **Sign and publish this version**. Keep the signing environment restricted
to that branch. Keep a separate protected backup of the signing key and password.

## License

The original code is [MIT licensed](LICENSE). The APK includes Mozilla and
other third-party libraries with [their own licenses and source archives](THIRD_PARTY_NOTICES.md).
