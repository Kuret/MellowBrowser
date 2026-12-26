# Moving Mellow Browser to GeckoView

Research snapshot, December 24, 2026.

## Decision

Mellow Browser uses GeckoView directly. The Android app owns the sidebar,
Finder, session lifecycle, settings and extension controls. Mozilla supplies
the web engine, account client and standard Firefox Sync engines. A separate
Kotlin module implements Zen’s sidebar protocol.

This keeps the app’s own source under the MIT license. Browser behavior
that a Firefox fork would inherit becomes our responsibility. Examples include
window creation, handling downloads and prompts, releasing inactive tabs,
presenting extension permissions and keeping Gecko up to date.

## What the other browsers demonstrate

[Sideraven](https://github.com/Dweep4269/sideraven/tree/6a12deb0467a5dd5507d3b140c2ef1aabc5de9b2)
starts from Iceraven, a Firefox for Android fork. It isolates its
[sidebar host](https://github.com/Dweep4269/sideraven/blob/6a12deb0467a5dd5507d3b140c2ef1aabc5de9b2/app/src/main/java/pt/dweep/sideraven/SidebarHost.kt)
and keeps explicit integration points in upstream files.
It has its own [Zen sync runner](https://github.com/Dweep4269/sideraven/blob/6a12deb0467a5dd5507d3b140c2ef1aabc5de9b2/app/src/main/java/pt/dweep/sideraven/sync/ZenSyncRunner.kt).
This makes upstream changes easier to locate. Each upstream update still
requires maintaining a complete mobile browser fork.

[Déjà Vu](https://dejavubrowser.com/) started from
[Firefox for Android, also called Fenix](https://github.com/by-architect/Dejavu/tree/f58abd727b44b947044f00fe0d591f07863a48e7).
Its [Spaces engine](https://github.com/by-architect/Dejavu/blob/f58abd727b44b947044f00fe0d591f07863a48e7/mobile/android/fenix/app/src/main/java/org/mozilla/fenix/dejavu/sync/SpacesSyncEngine.kt),
[container storage](https://github.com/by-architect/Dejavu/blob/f58abd727b44b947044f00fe0d591f07863a48e7/mobile/android/fenix/app/src/main/java/org/mozilla/fenix/dejavu/containers/DejavuContainerStorage.kt)
and [uBlock Origin integration](https://github.com/by-architect/Dejavu/blob/f58abd727b44b947044f00fe0d591f07863a48e7/mobile/android/fenix/app/src/main/java/org/mozilla/fenix/dejavu/browser/UBlockOrigin.kt)
show how much of this experience lives in the app around Gecko.

Both projects use MPL 2.0. A direct fork would retain the licenses and source
obligations on those files. The earlier Mellow had an AGPL codebase and a
Flutter bridge. This project starts with new Kotlin and JavaScript files
and uses the published Mozilla libraries. See the [MPL FAQ](https://www.mozilla.org/en-US/MPL/2.0/FAQ/)
and [third-party notices](../THIRD_PARTY_NOTICES.md).

## Link destinations

Use Android’s `ACTION_VIEW` or `ACTION_SEND` to open a link in Mellow.
If you need to target Mellow directly, set the package name and let
Android resolve the activity. `LinkActivity` validates the request and
passes it to `MainActivity` through a single-use Binder in the same process.
The browser task starts with an `ACTION_MAIN` intent that carries no URL,
shared text, clip data or URI permission grants. This prevents Android
from reopening the original link when it restores the task after an update.
`MainActivity` ignores `ACTION_VIEW` and `ACTION_SEND` intents left on tasks
created by older releases.

Incoming intents, confirmed scans and user gestures on links share domain
and path rules. Explicit choices take priority. The most specific eligible
domain wins, with subdomains matched on label boundaries. An exact path
beats a wildcard. Mellow breaks ties by preferring more literal characters,
fewer wildcards, then an HTTPS-only rule. It compares the rule keys in
lexical order if there’s still a tie.
The matcher treats the path and query separately and ignores fragments.
A tap on the same site stays in the tab unless it enters a path that
matches a different rule.
Redirects never launch an app. App links require an installed HTTPS handler
for that domain. A recent handoff that returns to the browser opens the
picker. An obsolete picker cannot consume a later request.

## Local access

A dedicated Keystore-backed file stores the set of protected space IDs.
Only a successful Android Class 3 biometric prompt can add or remove a lock
or grant access. The grant lives in memory until the app stops or the user
locks it. Late prompt results cannot authorize a different request.

A locked space never supplies a visible Gecko session. An unlocked space
can still show its own tabs. Finder gets a filtered view while sync retains
the full record tree. Bookmarks, history and recovery need the same
unlock. A space lock does not add a separate Gecko profile or a separate
encryption key for the contents of that space.

## Sidebar and Finder

The same Compose sidebar docks on wide displays and opens over the page on
narrow ones. The current space owns its selection and folder expansion.
Essentials occupy a compact grid above the space name, pinned tabs and
folders. Regular tabs sit below the divider and New Tab button.

During a space swipe, [SpaceMotion](../app/src/main/java/app/mellowbrowser/android/SpaceMotion.kt)
moves the visible list and at most one neighboring list. A peek uses the
filtered sidebar, hides locked content and leaves the active Gecko session
alone. Only a completed swipe selects the destination. Dragging a pin back
to regular tabs follows the same sync rule as the Unpin command. When
regular tabs stay local, confirmation removes the shared ID and gives the
local page a new one.

[SidebarBack](../app/src/main/java/app/mellowbrowser/android/SidebarBack.kt)
handles Android’s system edge gestures while browsing. If a quick Back
arrives without a start event, a recent cancelled edge touch can identify
its side once. When the sidebar is open over the page, a swipe from either
edge goes back one page in the active tab. The sidebar stays open even at
the start of the tab’s history. Android’s Back button still closes it.
With the sidebar closed, swipes on an unassigned edge follow the browser’s
normal Back handler.

Settings use one dialog. Each [navigation entry](../app/src/main/java/app/mellowbrowser/android/PanelHistory.kt)
keeps its parent and scroll position. Back and taps outside the card pop
one entry. The close button clears the path. Locking a space clears
sensitive panels and their parent links.

The [adaptive layout](../core/src/main/kotlin/app/mellowbrowser/core/BrowserLayout.kt)
uses window bounds, text scale, memory headroom and [WindowManager folding
features](https://developer.android.com/develop/ui/compose/layouts/adaptive/foldables/make-your-app-fold-aware).
Each visible pane has its own live Gecko session. The focused pane handles
site prompts, Autofill and extension actions. Resizing and hiding panes change only
the local layout. Saving a split explicitly changes its Zen record and its
parent’s ordered list of children. Tests move a real pair of Gecko
sessions across simulated horizontal and vertical hinges.

[Zen’s address bar styles](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/common/styles/zen-omnibox.css)
and [design tokens](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/tokens/components/urlbar.tokens.json)
inform Finder’s floating surface, fine outline, 60 dp input row and 332 dp
results limit. The layout uses the space remaining above the Android keyboard.
A blank field shows no history. The search index keeps separate tab IDs
across spaces. It ranks local matches by title, address, context and edit
distance. Remote tabs, bookmarks and history only add URLs missing from the index.
The optional suggestions request runs after a pause in typing and is
cancelled when the query changes.

Only visited tabs need a [GeckoSession](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoSession.html).
The session pool considers available memory, visible tabs, media playback
and unfinished forms. It asks Gecko to flush session state before unloading
a tab. A bounded encrypted cache stores history and scrolling separately
from the profile. A tab can reuse that state only if its ID, address and
container match. Each tab’s container GUID maps to a
Gecko context. Related windows normally share this context.

Private browsing uses separate tab maps, a new context ID for each private
session and Gecko’s private mode. In-flight sync operations can only read
and write the regular profile. Profile storage, session journaling and
icon capture exclude private pages. The app asks Android to prevent
screenshots and keyboard personalization in this window.

If Android reclaims a background tab’s renderer, Mellow restores the page
when that tab is next shown in its own window. After a crash, the user
still needs to tap **Try again**. When the user switches back to regular
tabs, the session pool keeps one private Gecko session open and inactive
and sets a high priority hint on it. Unloading the last private session
would make Gecko clear the private cookies. Closing all private tabs
still clears the private session.

Each Glance preview has its own Gecko session in private mode and its
own context ID. Opening it in a private tab closes the preview and loads
only the current web address in the private window. Queued links wait
in memory for the regular window. Switching back never brings pages
from private tabs into regular tabs.

Mellow keeps the original response stream for Glance downloads so they
work with sign-in cookies and files generated by the page. GeckoView 162
cancels private downloads when its last private session closes. When the
user taps **Save as…**, Mellow opens one empty private session for all
Glance downloads. It has its own context ID and never loads a page.
Closing Glance clears the preview’s cookies and storage. The empty session
closes when the last Glance download finishes, fails or is cancelled.

In GeckoView 162, clearing a context can leave its private cookies in
memory while another private session is open ([Mozilla bug 2103688](https://bugzilla.mozilla.org/show_bug.cgi?id=2103688)).
The [build script](../app/build.gradle.kts) adds a cookie removal call
scoped to the same context ID and the private cookie store. It checks
the upstream module’s checksum before applying the change. When updating
GeckoView, test the unmodified engine with
`TemporaryContainerTest.openingGlancePrivatelyClearsOnlyThePreviewContext`.
The test reopens the retired context to check for leftover data. Remove
the workaround once the upstream fix passes this test.

Temporary containers keep a reference per tab, even when Gecko unloads a
document. Closing the last tab retires the partition with
[clearDataForSessionContext](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/StorageController.html).
The app records a random ID before the first load and retries cleanup after
an interrupted shutdown. It never reuses a retired ID. A tab explicitly
opened in temporary storage stays temporary after restore and gets a fresh ID.

Gecko assigns a popup its opener’s origin attributes. When a rule requires a
different container, Mellow opens a separate tab without an opener instead.
Top-level navigations across this boundary start a fresh request without
form data or navigation history. An HTTP fixture checks the cookies sent
on redirects and popups and reopens retired IDs to test cleanup.

## Two sync paths

The [Mozilla account client](https://github.com/mozilla/application-services/tree/v162.0/components/fxa-client)
handles OAuth, PKCE and scoped keys. A private Gecko session limits sign-in
to Mozilla’s account origin. A built-in WebExtension passes account status,
link confirmation and the returned OAuth code and state through the WebChannel.
The app checks the sender, top frame, origin, session and pending state.
It uses the public [Firefox for Android client configuration](https://github.com/mozilla-firefox/firefox/blob/main/mobile/android/fenix/app/src/main/java/org/mozilla/fenix/components/FxaServer.kt).
The availability and naming of that client depend on Mozilla.

**Firefox Sync.** Mozilla’s [Sync Manager](https://github.com/mozilla/application-services/tree/v162.0/components/sync_manager)
runs the optional Places and remote tabs engines. Only explicitly selected
engines participate. The app supplies an empty set of changes to account-wide
engine choices. A user can sync open tabs through Firefox independently of
including regular tabs in the Zen sidebar.

**Zen Sync.** Desktop Zen defines a [version 3 Spaces engine](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/sync/ZenSpacesSync.sys.mjs),
a [record model](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/sync/ZenSpacesSyncModel.sys.mjs)
and [rules for applying records](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/sync/ZenSpacesSyncApplier.sys.mjs).
The stock Kotlin Sync Manager has no Spaces engine. The core module uses the
[Sync 1.5 storage API](https://mozilla-services.readthedocs.io/en/latest/storage/apis-1.5.html)
and [storage format 5](https://mozilla-services.readthedocs.io/en/latest/sync/storageformat5.html)
for this collection. The app expects an initialized desktop sidebar.

The first import backs up the old sidebar and sends no Spaces records.
Subsequent syncs compare the last confirmed state with the local and remote
records. A desktop edit wins if both sides changed the same property. Concurrent
additions to lists are combined. Unknown fields, container definitions, live
folder configuration and split records survive a round trip.

Zen’s [splitter](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/split-view/ZenViewSplitter.mjs)
accepts up to four members. Mellow checks the parent, pin status and membership
of every tab before writing a split. When devices group the same tabs
differently, Mellow keeps the desktop placement. The compatibility test passes
a nested split and custom gradient through Zen’s applier and projects them
again. It simulates the window and browser services.

[Mozilla’s tab commands](https://mozilla.github.io/application-services/kotlin/kotlin-components-docs/mozilla.appservices.fxaclient/-firefox-account-interface/send-single-tab.html)
run independently of Firefox’s open tabs collection. Mellow saves the inbox
before persisting the command cursor. The inbox deduplicates entries by
sender and URL. It never follows commands to close tabs.

Zen Sync starts in download-only mode. A preview never uploads. Restoring a
sidebar backup pauses both sync paths and requires a fresh import to resume.
Only explicit removals can produce deletion records. Sync pauses above 25
removals, or when at least five removals exceed 20% of the collection.
Large removals, a changed
account, an incompatible engine version, missing parents and unexpected
collection resets stop the write. Conditional requests protect paginated
reads and uploads from racing edits. These checks reduce risk. A sync service
cannot serve as a backup of a previous good state.

Before posting a batch, Mellow saves the merged sidebar and the IDs of
unconfirmed removals. The process shares a single profile writer. A
failed save stops the upload. A missing response leaves the collection
timestamp unset, so the next attempt downloads the entire collection.
Only a complete receipt advances the checkpoint. Reopening a tab while
its removal is unconfirmed creates a new ID. Edits made while the server
was processing the batch stay pending.

After the first import, WorkManager schedules a single periodic sync at
[Android’s minimum interval of 15 minutes](https://developer.android.com/reference/androidx/work/PeriodicWorkRequest).
Android can defer the work. The worker and browser window share one
coordinator and encrypted profile. Opening a window during a sync reads
the current profile without waiting for the network. A background sync
can merge desktop changes without starting Gecko or opening a page. It
waits for the profile write and incoming tab check before finishing.

The signed app schedules a separate daily GitHub Releases check. Both
jobs require a network connection and wait if the battery is low. Automatic APK
downloads run as separate work on an unmetered network with enough
storage. The browser and workers use the same release verification code.

Importing a different sidebar moves the previous pre-import backup into
one of five rotating slots. Restoring a readable profile’s sidebar leaves
its settings intact. If the profile itself is unreadable, a separate
recovery screen checks space locks before allowing a replacement. It
tries the original again and verifies the replacement before starting
the browser. See the [security and privacy review](security-review.md)
for the scope of these checks.

## Blocking and extensions

Gecko’s strict protection uses its tracking classifiers and isolates
third-party cookies. A small built-in extension blocks subrequests to a
short list of ad hosts. This filter has no cosmetic rules. Users who want
broader coverage can install uBlock Origin from Mozilla Add-ons.

The tracking parameter switch controls Gecko’s query stripping in regular
and private browsing. The built-in filter also covers four click IDs on cross-site GETs
while Gecko initializes its lists. It preserves the encoding of other fields.
GeckoView [removed its cookie banner API](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/doc-files/CHANGELOG).
The opt-in alternative looks for matching accept and reject buttons on
OneTrust and Cookiebot banners.
It checks the active document, site policy, visibility and rejection text
again before acting. It stops on user input and skips login and checkout
pages it recognizes.

[GeckoView’s WebExtension API](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/consumer/web-extensions.html)
handles installation, signature verification, toolbar actions and extension
pages. Android compatibility in the catalog is a first check. Some extensions
depend on browser features outside the current app. Gecko verifies each
signed package. A foreground check updates enabled extensions in sequence.
New permissions require user approval. Some extensions
[defer an update until they reload](https://developer.mozilla.org/en-US/docs/Mozilla/Add-ons/WebExtensions/API/runtime/onUpdateAvailable).

## Updates

The Android release job signs a message containing a format identifier,
the file name and its SHA-256 checksum. Before parsing a downloaded APK,
Mellow verifies this proof with the installed certificate and checks the
file contents. It checks the package name, signing identity, version name
and increasing version code again before handing the APK to Android.
The app also rechecks cached downloads. An interrupted download can resume
from a partial file in the app cache.

## Verification boundary

Unit tests exercise authenticated records, conflict resolution, deletion
limits, conditional writes and local-only tab handling with synthetic data.
Android tests cover real Gecko sessions, popup containers, site icons, Keystore,
native Places storage, Finder, repeated external links and the extension bridge.
A separate test APK exercises the optimized browser without test hooks.
An upgrade test installs the prior and current optimized APKs on the same
emulator and checks that the new build can read an encrypted space.
Network tests also check Mozilla’s public sign-in handshake and installation,
launch, updates and removal of signed extensions in an isolated emulator.

The [desktop compatibility test](../tools/zen_roundtrip.mjs) uses Zen’s own
Spaces model and applier. It supplies in-memory substitutes for the Firefox
window, preferences and file storage. The Spaces model projects 15 synthetic
records. The Kotlin tests import them and edit a space’s name, icon and
position, then move a pin between nested folders. Zen applies the changes.
A second pass edits the theme and groups two pins into a saved split.
The test compares all 16 resulting records, including the hidden regular
tab. A separate [upgrade fixture](../core/src/test/kotlin/app/mellowbrowser/core/ProfileUpgradeTest.kt)
checks the first sync of a two-way profile saved by 0.5.0.

To repeat this check, use a trusted checkout of
[desktop Zen at the tested revision](https://github.com/zen-browser/desktop/tree/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe).
From the root of Mellow Browser, run the following commands with Node.js 22
or newer.

```sh
./gradlew :core:test --rerun-tasks
node --experimental-vm-modules tools/zen_roundtrip.mjs /path/to/desktop
```

The tests do not sign in to a personal account or modify a live Zen profile.
A complete signed-in round trip with desktop Zen remains to be verified.
Use a disposable test profile and follow the
[Firefox Sync client terms](https://mozilla-services.readthedocs.io/en/latest/tos.html)
for integration testing. Multiple-account tests require a local server.
