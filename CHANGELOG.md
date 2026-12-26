# Releases

## 1.1.11

- Tap a download link in Glance and choose **Save as…**. You can close the
  preview or switch apps while the file downloads.
- Tap the progress notification to open **Downloads**. If only one file is
  downloading, you can cancel it from the notification. The notification
  hides filenames and URLs.
- On Android 13 and later, Mellow may ask for notification permission the
  first time you save a file. Saving still works if you decline. To turn
  notifications on later, go to **Menu → Downloads → Download notifications**.

## 1.1.10

- You can now tap **Unrestricted battery use** under **Menu → Zen Sync** or
  **Settings → Browser updates** if Android delays background sync or update
  checks. Android asks for your approval. Allowing it can use more battery.

## 1.1.9

- Mellow can sync your sidebar, selected Firefox Sync collections and
  received tabs while the browser is closed. After the first import,
  background sync runs about every 15 minutes. Android may delay it to save power.
  Turn it off under **Menu → Zen Sync → Sync in the background**.
- Mellow checks GitHub Releases daily in the background. See when it last
  checked under **Settings → Browser updates**. If you turned on **Download
  automatically**, Mellow can download the update on an unmetered connection
  before you open the browser.

## 1.1.8

- Swiping in from either edge or returning to Mellow could open the menu
  for a link under your finger. That menu now stays closed unless you
  press and hold the link.
- A swipe that starts on **Menu** no longer counts as a tap.

## 1.1.7

- Pull down at the top of a page until the reload icon changes color,
  then release to refresh. This also works in Glance, private tabs and
  split view.
- Check or change your default browser under **Menu → Default browser**.
  Mellow never asks at startup.

## 1.1.6

- After an update, Android 17 could reopen a link from another app,
  even if you had opened it in a private tab from Glance. Mellow now
  leaves that link closed when you open the browser again.

## 1.1.5

- If Android frees up memory while Glance is open, Mellow now restores
  the tab you were viewing when you close the preview or return from
  private tabs. Your sign-in stays intact.
- When you switch back to regular tabs, Mellow now keeps your private
  sign-ins even if it unloads tabs to free up memory.

## 1.1.4

- Tap **Open in private tab** at the bottom of Glance to open the
  current page without the preview’s cookies or navigation history.
  Your existing tabs and sign-ins stay intact.

## 1.1.3

- When the sidebar is open over a page, swipe in from either edge to go
  back one page. The sidebar stays open until you tap outside it or tap a tab.

## 1.1.2

- On older Android devices, a background tab could stay in memory after
  its page finished loading. Mellow now checks again for unfinished forms
  and unloads the tab only if it finds none.

## 1.1.1

- On Android 15, the sidebar now follows your finger as you swipe in from
  an edge. Drag back to the edge to cancel.

## 1.1.0

- Drag the sidebar’s tab list sideways to peek at another space. Drag
  back to cancel, or finish the swipe to switch spaces.
- Drag a pin onto a regular tab or **New Tab** to unpin it. If regular tabs
  stay on this device, Mellow asks before removing the pin from Zen.
- Swipe in from either edge to open the sidebar on that side. On wide
  screens, swipe from the opposite edge to move a docked sidebar.
  Choose **Sidebar edges** under **Gestures and keyboard** to leave one
  edge free for Android’s Back gesture.
- Turn on **Hide bottom toolbar** under **Appearance and layout**.
  The address bar, navigation buttons and menu remain in the sidebar.
- Settings now group related controls. On a nested page, Back or a tap
  outside the panel takes you up one level. The × closes Settings.

## 1.0.1

- Fixed sidebar backups rotating out of order on devices that record file
  timestamps only to the nearest second. Mellow now keeps the five most
  recent copies and won’t restore a different backup if the one you
  selected was replaced.

## 1.0.0

- Use larger touch targets in the toolbar and sidebar. Adjust pane dividers
  with the keyboard. Finder announces the selected result to screen readers.
- Under memory pressure, Mellow checks for unfinished forms before
  unloading tabs. Paused and disconnected accounts no longer run a sync timer.
- If an upload is interrupted, Mellow checks Zen before retrying. Reopening
  a tab during that check keeps it separate from a pending removal.
- Mellow keeps earlier sidebar backups across repeated imports. If the
  encrypted profile won’t open, tap **Try again** or choose a local sidebar
  backup and confirm **Replace profile**. Sync stays off after recovery.
- Site permissions apply only to the requesting page. Mellow marks copied
  links as sensitive to limit clipboard previews and ignores notification
  actions that no longer apply.
- Mellow stops GeckoView from writing page addresses to Android’s debug log.
- Fixed a crash on Android 14 and later when a website asked you to sign
  in with a passkey.

## 0.8.0

- Choose a search engine, search suggestions, protection and desktop
  mode for each space. Choose whether Glance previews links to other sites.
- Reassign keyboard shortcuts or change what a horizontal swipe does.
- Press and hold a tab and choose **Select tabs** to move, pin or close
  several tabs together. Review the changes before confirming.
- Match a path such as `/work/*` in a link rule. Use **Check destination**
  without opening the link.
- Lock spaces with Android biometrics. Browse in a space without
  a lock, or unlock to see protected tabs and shared browsing data.
- Export your browser settings and review changes before importing a file.

## 0.7.0

- Edit Zen space gradients, save split groups to Zen and open Live Folders.
- Archive a tab from the sidebar and restore it from **Menu → Archived tabs**.
  You can also archive idle local tabs automatically.
- Send a tab to another device on your Mozilla account. Use **Received tabs**
  to open or dismiss incoming links.
- Choose which links open in Glance. Swipe down on the title to dismiss a
  preview or keep it as a pin or background tab.
- Customize a Mellow Mod, share it or review a preset before applying it.
  Tap **Undo** to reverse a change.

## 0.6.0

- Swipe along the bottom toolbar to switch tabs. Hold Back to choose
  an earlier page in the current tab.
- Mellow remembers split layouts and divider positions for each space.
- Follow a download in **Menu → Downloads** or cancel it while you browse.
- Open PDFs from the web or your device, print a page or save it as a PDF.
- Use **Reader mode** for articles. Adjust the text size with **A−** and **A+**.
- Control playback from Android. Choose **Picture-in-picture** while a
  video is playing to keep watching in a floating window.
- Use passkeys with Android providers that recognize Mellow Browser.

## 0.5.0

- Browse Mozilla Add-ons from Mellow, choose sidebar shortcuts and get
  automatic updates for enabled extensions.
- Open private tabs from the menu. Switch back to regular tabs without
  closing them, or close all private tabs at once.
- Open links in a temporary container. In **Settings → Temporary containers**,
  choose which domains keep site data.
- Control tracking parameter removal in **Protection**. Turn on **Reject
  optional cookies** for supported OneTrust and Cookiebot banners.

## 0.4.0

- Resize the sidebar on a foldable or tablet, collapse it to icons, or swipe
  it in from the edge.
- Drag a tab or Glance preview onto a page to use split view. Resize panes
  with the dividers and drag a pane’s top bar to swap pages.
- Open extension popups beside their buttons on wide screens.
- Send links to a space, folder, Glance or an app with **Settings → Link
  rules**. Check which rule applies, or choose a different destination for one link.

## 0.3.0

- Hold and drag to organize the sidebar. Swipe to switch spaces and use
  the reset arrow to return a pin to its original address.
- Preview a link in Glance before deciding which space or folder to keep it in.
- Use your Zen space colors, try a Mellow Mod or rearrange the bottom toolbar.
- Find a tab by name, address or folder, even with a typo. When you sync other
  devices’ tabs, Finder also shows tabs from those devices that aren’t
  already in the sidebar.
- Switch search engines for one search or add your own. Suggestions are
  optional and can come from a different provider.
- Paste and go, copy the current address or scan a QR code in Finder.

## 0.2.1

- Fixed a problem that left Mozilla’s sign-in page stuck after you
  entered your email address.

## 0.2.0

**Zen Sync now starts in download-only mode.** After upgrading, open
**Zen Sync → Review changes** to turn two-way sync back on. Firefox Sync
keeps its own settings.

- Review pending sidebar changes, pause sync or restore a local backup.
  Large batches of removals pause sync automatically.
- Resume browsing after a restart, undo a closed tab and find text on a page.
- Tap the icon in the address field to manage site permissions, protection,
  app links and **Desktop site**. Use your Android Autofill provider on web forms.
- Press and hold the app icon to start recovery mode without loading saved
  tabs. You can preview tabs and keep a troublesome extension disabled.
- Check **Settings → Browser updates** for signed releases. Automatic
  downloads and installation are optional. Android may ask for confirmation.

## 0.1.0

The first standalone release of Mellow Browser runs on GeckoView. It installs
alongside Mellow and starts with a fresh profile.

- Switch spaces from the sidebar, organize pinned tabs in nested folders and
  keep Essentials in the sidebar.
- Open Finder over any page to search, enter an address or switch tabs.
- Bring your desktop sidebar to Android with Zen Sync. Choose separately
  whether to sync Firefox bookmarks, history and open tabs.
- Use built-in ad and tracker blocking or install optional extensions from
  Mozilla Add-ons.

This release is experimental. Back up your desktop Zen profile before using
two-way sync. Read the [privacy policy](PRIVACY.md) and [setup instructions](README.md#zen-sync).
