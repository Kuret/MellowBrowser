# Mellow Browser roadmap

See the [changelog](CHANGELOG.md) for released versions. The
milestones below build on the original six phases. Keep new features
local where possible and run background work only when it serves an
active request. Each milestone lists what still needs a hands-on check.

**0.5.0** covers all six phases. Tests exercise imports, pending
changes and two-way sync on a simulated storage service. On an Android 15
emulator, the signed 0.2.1 app resumed a paused download, installed 0.5.0
automatically and reopened an encrypted test space. Early use of two-way
Zen Sync on a foldable went well. We still need to check conflicting edits on
a disposable signed-in profile and website matching with 1Password.

See [research and design decisions](docs/roadmap-notes.md) for Zen themes,
Zen Mods, Mellow Mods, desktop tabs, 1Password and updates.

## 0.6.0 — Everyday browsing

Android 15 tests cover a video playing in picture-in-picture, cancelling
the system print dialog, PDF files, background transfers and media controls.
Passkey tests cover requests, cancellation and unavailable providers.
A real sign-in needs a credential provider that recognizes Mellow Browser.

- [x] **Downloads.** Show progress, allow cancellation and keep transfers
  running when the app is in the background. Handle a lost connection and
  remove incomplete files where the destination allows it.
- [x] **PDFs and printing.** Read PDFs in Mellow, print pages and save a
  copy as a PDF. Check the system print dialog and cancellation.
- [x] **Video and audio.** Add picture-in-picture and background media
  controls. Keep the controls attached to the matching tab and keep private
  titles out of notifications.
- [x] **Reader mode.** Show the article with adjustable text. Return to the
  original page without losing the reading position.
- [x] **Passkeys.** Use GeckoView and Android Credential Manager for
  website sign-in. Test cancellation, origin prompts and unavailable providers.
- [x] **Persistent splits.** Restore each space’s panes and divider positions
  after a restart. Keep the focused tab visible when fewer panes fit.
- [x] **Toolbar swipes.** Swipe along the bottom toolbar to switch tabs
  without interfering with the page or the sidebar.
- [x] **Tab history.** Hold Back to choose an earlier page in the current tab.

## 0.7.0 — Zen integration

The desktop compatibility test now includes a saved split in a nested
folder and a theme change. Android tests cover a public Atom feed,
archiving, a Glance swipe with the keyboard open and undoing a preset.
Device command tests simulate the other device. Live delivery between
two signed-in devices still needs a check.

- [x] **Space themes.** Create and edit synced colors and gradients on
  mobile. Keep desktop fields that Mellow doesn’t edit.
- [x] **Two-way splits.** Send intentional split changes to Zen. Keep
  adjustments for the current screen local. Check conflicting changes.
- [x] **Live Folders.** Open and refresh Zen Live Folders. Keep their source
  and desktop settings intact. Handle offline and unavailable sources.
- [x] **Tab archive.** Archive and restore regular tabs and offer optional
  automatic archiving. Protect pins, unfinished work and private tabs.
- [x] **Send to device.** Send a tab directly to another signed-in device
  and receive tabs through the Mozilla account. Handle offline devices.
- [x] **Glance controls.** Let people choose how to open, dismiss and keep
  previews. Check gestures with the keyboard open.
- [x] **Shareable Mellow Mods.** Share, preview and import appearance
  presets. Reject invalid content and keep a way to undo the change.

## 0.8.0 — Personalization and organization

Android tests cover inherited settings, shortcut conflicts, bulk changes,
link matching, settings previews and access to locked tabs after switching
apps. They simulate biometric results. We still need to check the Android
prompt with an enrolled fingerprint on a physical device.

- [x] **Space preferences.** Override search, protection and browsing
  settings per space. Make inheritance and reset clear.
- [x] **Gestures and keyboard.** Configure gestures and keyboard shortcuts,
  detect conflicts and restore defaults.
- [x] **Bulk actions.** Select multiple tabs to move, organize or close.
  Preview destructive changes and keep sync safeguards in place.
- [x] **Link rules.** Match paths and URL patterns. Explain which rule
  wins and support a one-time destination.
- [x] **Space locks.** Require biometrics to open selected spaces on this
  device. Cover alternate entry points, previews and app switching.
- [x] **Settings transfer.** Export, inspect and import a versioned settings
  file. Exclude credentials, space locks and browsing data.

## 1.0.0 — Stability and polish

Tests use 200% text size, keyboard controls, simulated memory pressure
and interrupted sync batches. A profile saved by 0.5.0 keeps two-way sync
on and sends only the pending rename in the upgrade test. The browser
also checks the encrypted profile again before replacing it with a
sidebar backup. See the [security and privacy review](docs/security-review.md)
and [performance checks](docs/performance.md). Battery life and a
full TalkBack walkthrough still need checking on real devices.

On an Android 15 emulator, the signed 0.5.0 app paused and resumed its
download of 1.0.0, handled a cancelled installation and reopened an
encrypted test space after the update. In the signed 1.0.0 app, a test
credential provider checked the website origin on passkey sign-in and
registration requests. The Google Play services fallback for passkeys
rejected Mellow’s signing certificate.
[Browser recognition](docs/roadmap-notes.md#browser-recognition) still
needs a provider review.

- [x] **Accessibility and consistency.** Check labels, focus, touch targets,
  contrast, reduced motion and large text across phone and tablet layouts.
- [x] **Battery and memory.** Measure idle work and memory pressure. Reduce
  avoidable wakeups and release resources without interrupting playback or forms.
- [x] **Sync and recovery.** Exercise interrupted writes, conflicting moves,
  repeated imports, offline changes, backups and recovery with uploads paused.
- [x] **Performance checks.** Compare startup, first page paint, tab switching
  and APK size against repeatable baselines in CI.
- [x] **Security and privacy review.** Review account and site boundaries,
  external inputs, permissions, private data, backups, logs and updates.
  Document findings, fixes and limits before calling the release stable.

## 1.1.0 — Sidebar and Settings

- [x] Follow the finger when switching spaces. Keep the current page active
  until the swipe completes. Support cancellation and reduced motion.
- [x] Drag tabs in and out of the pinned section, even with no regular tabs.
  Ask before removing a pin from Zen when regular tabs stay local.
- [x] Open the sidebar from either edge. Let the opposite edge move a
  docked sidebar. Offer a choice of edges and the option to hide the bottom
  toolbar.
- [x] Group Settings by task. Return one level with Back or an outside tap.
  Keep access to the menu and Find in page when the toolbar is hidden.

**Check on hardware.** On a Fold, try slow swipes and quick flicks on both
screens, including with one edge reserved for Back. Check the hidden toolbar
with TalkBack and the keyboard.

## Phase 1 — Everyday browsing and recovery

- [x] **Sync safety.** Add a download-only mode for Zen Sync, a preview
  of pending changes and rotating encrypted sidebar snapshots. Pause
  batches above the proportional limit or 25 removals, whichever is lower.
  Show affected items and allow a fresh import. Keep Firefox Sync choices
  separate and explain which collections can still upload.
- [x] **Session persistence.** Restore back and forward history and scroll
  position after a tab unloads or Android stops the process. Store supported
  session state locally under encryption. Fall back to the saved URL when
  state is missing or incompatible. Preserve the original pinned address.
- [x] **Recently closed tabs.** Offer Undo, a bounded local list and
  Ctrl+Shift+T. Restore the original space, folder and container where
  possible. Ask for a destination if one disappeared. Respect history
  clearing and keep private sessions out of the list.
- [x] **Site permissions.** Handle camera, microphone, location and
  notification requests with the requesting origin visible. Coordinate
  Android and site permissions. Allow one-time access, denial and revocation.
- [ ] **Password managers.** Prioritize [1Password](docs/roadmap-notes.md#1password)
  with Android Autofill. Test filling and saving on unrelated sites with
  the signed app. Verify that suggestions follow the website after a tab
  switch. Keep password storage in the chosen manager. On an Android 15
  emulator, a test Autofill service filled forms on two local sites in
  the signed 1.0.0 app. The save request contained the second site’s host.
  We still need to verify website matching with 1Password.
- [x] **Find in page.** Add Ctrl+F and a menu action, match highlighting,
  a match count and previous and next controls. Clear highlights on close.
- [x] **App links.** Support opening eligible links in installed apps,
  staying in Mellow and remembering a site choice. Handle missing apps,
  redirects and links that bounce back to the browser.
- [x] **Per-site protections.** Add site exceptions to tracking protection
  and the built-in ad filter. Show what is disabled and let the user
  restore defaults or clear site data with the affected scope visible.
- [x] **Automatic updates.** Check GitHub Releases, offer automatic downloads
  and verify the signed APK before invoking Android’s installer. Handle
  confirmation, cancellation, interrupted downloads and failed verification.
  Keep existing profiles intact when upgrading.
- [x] **Background sync and updates.** Sync about every 15 minutes and
  check GitHub Releases daily when Mellow is closed. Let users turn off
  each schedule separately. Keep automatic downloads on unmetered connections.
  Let users request unrestricted battery use from Zen Sync or Browser updates.
- [x] **Site settings.** Open [one panel](docs/roadmap-notes.md#site-settings-and-recovery)
  from the address field. Show the space, container, permissions,
  protection, routing and **Desktop site** choice. Allow a one-time
  override. Let people forget site settings without clearing cookies.
- [x] **Recovery launch.** Start on a blank tab with sync paused,
  the default appearance and user-installed extensions disabled. Preserve the
  session. Let people reopen tabs individually, disable a troublesome
  customization or return to their previous session.

**Test before moving on.** Exercise offline edits on both devices, conflicting
moves, a server reset, a bulk removal and a restore with uploads paused.
Verify a real signed-in round trip on a test profile. Reopen an unloaded
tab after process death. Upgrade from the previous signed APK and check that
spaces, extensions and settings survive.

## Phase 2 — Sidebar and Glance

- [x] **Drag and drop.** Reorder tabs, folders, Essentials and spaces.
  Drop tabs into folders or another space, with edge scrolling, cancellation,
  Undo and accessible menu actions. Preserve container identity.
- [x] **Zen Glance.** Preview links over the current page. For incoming
  links, offer Glance first, then dismiss back to the source app or promote
  to a tab in a chosen space or a pin in a folder. Keep previews out of
  sync, history and recently closed tabs until promoted. Reopen the URL
  when changing containers so cookies stay separate.
- [x] **Swipe between spaces.** Swipe across the sidebar or its row of space
  icons. Keep page gestures, drag and drop and Android Back distinct.
  Remember the active tab and sidebar position for each space.
- [x] **Space themes.** Render [synced Zen colors and gradients](docs/roadmap-notes.md#space-themes).
  Provide a neutral option and local overrides. Preserve desktop theme
  fields even when the phone cannot render them.
- [x] **Animated sidebar.** Follow the finger as the sidebar opens and
  closes. Support gesture cancellation and reduced motion.
- [x] **Pinned tab reset.** Add a direct reset gesture alongside the
  existing menu action. Return to the original address without removing
  the pin or changing its position.
- [x] **Configurable toolbar.** Show, hide and reorder actions. Keep an
  accessible way to reach hidden actions and restore the default layout.
- [x] **Research Zen Mods.** [Catalog and implementation review](docs/roadmap-notes.md#zen-mods)
  completed. Zen’s styles depend on desktop UI elements that Compose
  does not expose.
- [x] **Evaluate Mellow Mods.** Prototype a few reversible appearance
  presets. Test whether a restricted, shareable mobile format adds enough
  value beyond ordinary settings before committing to a catalog.

**Test before moving on.** Move a pin between nested folders and verify the
order on desktop. Cancel a drag without creating a sync edit. Open two
external links in quick succession and verify that each Glance can be
dismissed or promoted exactly once. Switch themes with large text enabled.

## Phase 3 — Finder and the search toolbar

- [x] **Fuzzy matching.** Rank title and host matches, tolerate small
  typos and keep exact matches easy to reach. Preserve direct URL entry.
- [x] **Search across spaces.** Show the space icon, folder and container
  when needed. Selecting a result switches to that tab and reveals its
  folder. Keep identical URLs in different spaces distinguishable.
- [x] **Custom search engines.** Support URL templates, typed shortcuts
  and a tappable engine icon. Let a one-off choice leave the default intact.
- [x] **Suggestions.** Let people turn suggestions off, use the selected
  engine or choose a separate [suggestions provider](docs/roadmap-notes.md#search-and-suggestions).
  Show local matches immediately and discard late responses.
- [x] **Quick actions.** Add Paste and go, Copy URL and QR code scanning.
  Read the clipboard on request. Show a scanned destination before opening.
- [x] **Desktop tabs.** Search the synced sidebar first. When **Tabs on
  other devices** is enabled, include [remote-only results](docs/roadmap-notes.md#what-finder-should-show)
  with a device label. Avoid offering a second copy of an existing tab.

**Test before moving on.** Search for a site open in two containers and a
tab available only through Firefox Sync. Test **Sync regular tabs** in
Mellow and the matching option in desktop Zen, both on and off. Verify
that disabling suggestions stops all suggestion requests and that the
selected search engine receives the submitted query.

## Phase 4 — Phones, foldables and tablets

Use [available window size](https://developer.android.com/develop/ui/compose/layouts/adaptive/use-window-size-classes)
and hinge position to choose a layout. Support resizing, split-screen use,
rotation and transitions between cover and inner displays.

- [x] **Navigation.** Refine the compact bottom toolbar on narrow screens.
  Allow the permanent sidebar on wide screens to collapse to an icon rail.
- [x] **Sidebar sizing.** Keep swipe-in access on narrow screens. Add a
  draggable resize handle on wide screens and remember layout preferences.
- [x] **Page layout.** Keep one page on small screens. Start with two
  live panes on larger displays and test a responsive grid. **Leave the
  maximum undecided** until we measure memory use, legibility, keyboard
  space and interaction latency on a foldable and a tablet.
- [x] **Previews and splits.** Float previews on narrow screens. Allow
  dragging Glance or a tab into a split, moving dividers and swapping
  panes. Preserve desktop split records when a layout cannot be displayed.
- [x] **Extension popups.** Use full-screen popups on phones and anchor
  them to their toolbar buttons when space allows. Preserve focus on resize.

**Verification.** Emulator tests cover split views with live pages, hinge
changes, Finder input and a real extension popup. Physical fold transitions,
media playback and a practical pane limit still need device testing.

**Test before moving on.** Fold, unfold, rotate and resize during navigation,
text entry, playback and an extension popup. Verify that focus follows the
active pane, tabs keep their sessions and controls stay clear of the hinge.

## Phase 5 — Smarter links and spaces

- [x] **Routing rules.** Map a domain to a space, a folder, Glance, an
  external app or the space picker. Offer “Remember for this site” alongside
  a one-time destination. Make subdomain matching explicit.
- [x] **Rule management.** List, edit, test and forget rules. Use the most
  specific matching rule. Show why a link opened there and offer a way to
  reopen elsewhere. Fall back to the picker if a destination disappears.
- [x] **Incoming links.** Route shared, tapped and scanned links through
  the same decision logic. Honor an explicit one-time choice first. Keep
  app handoff and private or temporary storage choices independent.

**Test before moving on.** Cover similar-looking domains, subdomains,
redirects, stale folders, app loops and repeated Android intents. Verify
that a link opens once and the picker closes after selection.

## Phase 6 — Extensions and privacy

- [x] **Extension updates.** Check automatically, install compatible
  updates and ask before granting additional permissions. Retain manual
  update, disable and remove controls.
- [x] **Extension catalog.** Browse Android-compatible Mozilla Add-ons in
  Mellow. Show publisher, permissions and compatibility before installation.
- [x] **Extension shortcuts.** Choose which buttons appear in the sidebar
  and reorder them. Keep all enabled extensions reachable from the menu.
- [x] **Private browsing.** Isolate private sessions. Exclude them from
  history, sync, suggestions, backups, diagnostics and recently closed tabs.
  Close all private tabs in one action.
- [x] **Temporary containers.** Give a temporary session its own cookies
  and site storage. Clear them when the last related tab closes and clean
  up orphaned contexts after an interrupted shutdown. Support both rule
  modes below and an explicit one-time override.
- [x] **Per-site desktop mode.** Automatically remember the **Desktop
  site** toggle for the current domain. In Settings, let people add
  domains or forget remembered choices. Keep private overrides temporary.
- [x] **Tracking parameters and cookie banners.** Expose a switch for
  Gecko’s existing parameter stripping. Offer separate, optional banner
  handling that rejects nonessential cookies where supported. Leave
  ambiguous choices to the user and test sign-in and checkout flows.

| Temporary container policy | Listed sites | Other sites |
| --- | --- | --- |
| Allowlist of sites that may keep data | Persistent | Temporary |
| Blocklist of sites that must forget data | Temporary | Persistent |

**Test before moving on.** Check both policies across redirects, popups,
restarts and the last tab closing. Confirm private browsing always wins over
a persistent rule. Test an extension update with new permissions and a
desktop-mode exception that is later removed.

## Maintenance throughout

- [x] **GeckoView updates.** Check stable releases automatically. Allow a
  [dedicated engine maintenance release](docs/roadmap-notes.md#engine-and-application-updates)
  between feature releases. Test the Mozilla dependencies together and
  keep the source notices current.
- [x] **Emulator tests in GitHub Actions.** Run repeatable phone and
  wide-screen tests, including checks on an optimized build, before
  publishing. Keep signing secrets in the separate release job. Run
  external-service checks separately.
- [x] **Desktop compatibility.** Run the [Zen round trip](tools/zen_roundtrip.mjs)
  against the pinned revision and check newer Zen releases automatically.
  Isolate upstream code from credentials. Flag changes to the protocol,
  ordering, themes, containers or split records.
- [x] **Adaptive memory use.** Replace the fixed six-session limit with
  a budget based on available RAM and memory pressure. Give visible panes,
  active playback and unfinished work priority. Save state before unloading.
- [x] **Size and speed.** Track signed APK size, cold startup, time to
  first page paint and tab-switch latency on consistent devices. Record a
  baseline before setting regression thresholds. The [0.2.0 run](https://github.com/Kuret/MellowBrowser/actions/runs/51637643234)
  measured 104,970,993 bytes, a 1,343 ms launch, a 2,540 ms first paint
  and a 35 ms tab switch on the API 35 phone emulator.
- [x] **Local diagnostics.** Show app and engine versions, sync status,
  reasons for paused uploads and extension errors. Exclude URLs, titles, credentials
  and account identifiers. Let the user inspect any report before sharing.
