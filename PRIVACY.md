# Mellow Browser privacy policy

Effective December 26, 2026

Mellow Browser is an independent Android browser. It has no Mellow account,
analytics service or advertising network. The app does not send your browsing
history, bookmarks or sync data to the project maintainer.

## On your device

For regular browsing, Mellow Browser saves open tabs, spaces, pins, folders, settings, site icons,
bookmarks, up to 500 recent local pages and 24 recently closed tabs.
With **Remember history** on, a separate cache can restore navigation and
scrolling for up to 64 tabs. It omits form fields. The browser encrypts the
profile, navigation cache, sidebar backups and Mozilla account state with keys
held by Android Keystore. The app excludes its files from Android cloud backup
and device transfer.

Android bug reports can include links that other apps open in Mellow.
Earlier versions of Mellow could also write page addresses to Android’s
local debug log. Review bug reports before sharing them.

Gecko stores cookies, site storage, cache and extension data in the app’s
private storage. Optional Firefox Sync features use Mozilla’s SQLite databases
there. These databases rely on Android’s app isolation and device encryption.
They do not have a separate Mellow Browser encryption key.

Optional space locks use Android’s biometric prompt. Mellow receives the
result of the check. Biometric data stays with Android. Mellow stores the
protected space IDs in a separate encrypted file on this device. Spaces stay
unlocked until you lock them again or Mellow goes into the background.
Space names remain visible.
Locks restrict what you can open in Mellow. They do not change cookie
isolation, extension access or sync with other devices.

When you export settings, Mellow writes a readable JSON file to the location
you choose. It contains layout, Reader, gesture, shortcut, Glance
and search settings. It excludes accounts, credentials, browsing data,
space locks, custom search engines, site settings and link rules.

Downloaded files go to a location you choose. They can remain after you
uninstall the app. Mellow holds the download list in memory. Active downloads
can continue in the background. The progress notification shows the amount
downloaded. It hides filenames and URLs. Websites need their own permission
to show notifications.

Opening a local PDF uses a separate session.
Printing sends the document to Android’s print service. Reader mode extracts
article text on your device. During regular playback, Android can display
the page title in media controls.

Copying or sharing a link sends it to the Android clipboard
or the app you select. Mellow marks copied links as sensitive to limit
clipboard previews. Apps you paste into still receive the full link.
Opening a link in another app sends the URL to that
app. Link rules stay on this device. You can remember a destination for
a domain, its subdomains or a path pattern. A rule for an app can open matching links
in that app automatically. A rule for a folder creates pinned tabs,
which can sync to desktop Zen if you enable two-way sync.

Websites can request your location, camera, microphone and permission to show
notifications. Android may also ask for permission. Use the site settings
in the address field to review or reset access. When you enable Android
Autofill, the provider you choose can see website and form information so it
can suggest or save credentials. Passkey requests tell Android and your
credential provider which site the request is for. Review your provider’s
privacy settings.

## Browsing and search

Websites and their service providers receive ordinary web requests, including
your IP address, browser headers and any applicable cookies. The browser
loads icons from the page or its own origin. Gecko may contact Mozilla and
its service providers for browser functions such as security checks, certificate
information, remote settings and tracking protection lists.

Finder matches tabs, bookmarks and history on your device. If you have enabled
sync for tabs on other devices, Finder also searches the local copy of those tabs.
The default search provider is [DuckDuckGo](https://duckduckgo.com/privacy).
Settings also offer [Google](https://policies.google.com/privacy),
[Brave](https://brave.com/privacy/browser/) and [Kagi](https://kagi.com/privacy).
You can also add your own provider. The search provider receives the query
you submit and standard connection information.

Search suggestions are off by default. If you turn them on under **Settings →
Search**, the suggestions provider receives partial search terms as you type,
even if you never submit a search. You can use a separate provider. Partial text
can also be sent while you type an address, until Finder recognizes it as a URL.

Finder reads the clipboard when you choose **Paste and go**. QR scanning
uses your camera with permission or an image you choose. Mellow decodes
the image on the device and shows the address for confirmation.

Each Glance preview has its own cookies and site storage. Mellow clears
them when you close the preview or open it in a tab. The preview stays
out of history, sync and recently closed tabs. Opening the page in a tab
loads the current address again, so the site receives another request.
**Open in private tab** loads the page with any cookies you already have
in private browsing. Your regular tabs, sign-ins and history stay intact.

The tab archive stays encrypted on this device. Archiving a synced tab can
close it on other devices through sync. Automatic archiving uses local
timestamps and skips synced tabs. Sharing a Mellow Mod sends only its layout
settings to the app you choose.

Mellow requests a Live Folder’s feed when you choose to load or refresh it.
The request goes to the feed provider without your browser cookies. Mellow
holds recent results in memory. GitHub folders open on GitHub in your space.

Private tabs use a separate in-memory profile. Mellow leaves them out of
history, recently closed tabs, backups, diagnostics and sync. It turns off
search suggestions, Autofill and user-installed extensions in these tabs.
Private tabs share a separate set of cookies. Switching to regular tabs keeps the
private session open. Closing all private tabs or ending the browser process
discards it. Websites still receive requests, including searches you submit.

A temporary container separates cookies and site storage in a regular tab.
The tab’s address and title can appear in history and sync. Mellow records a
random storage identifier so it can clear leftover data after an interrupted
shutdown. Container rules and one-time choices stay on this device.

**Remove tracking parameters** can strip known tracking IDs from links to
other sites. If you turn on **Reject optional cookies**, a built-in script
looks for a visible rejection button on supported OneTrust and Cookiebot
banners. The site receives the same choice as if you pressed the button.
You can turn this off for a site in the address field’s site settings.

## Mozilla accounts and sync

Sync is optional. When you sign in, you enter your credentials on Mozilla’s
website in a separate sign-in session. Mozilla handles authentication.
Mellow Browser receives an authorization code and uses Mozilla’s libraries to
obtain and store account tokens and encryption keys. It uses Firefox for
Android’s public OAuth client configuration. Mozilla may display that client
name. The sync device name is Mellow Browser.

Zen’s Spaces collection includes space names and order, containers, folder
structure, Essentials, pinned addresses, titles, icons, desktop metadata and
any regular tabs you choose to sync. The first import replaces the local
sidebar. Download-only mode keeps local sidebar changes on this device.
Two-way sync can update or remove records on your other devices.

After the first import, Mellow can contact Mozilla about every 15 minutes
even when the browser is closed. Background sync is on by default and
uses your Zen and Firefox Sync settings. It skips private browsing and
recovery mode. Turn it off under **Menu → Zen Sync → Sync in the background**
to sync only while you use Mellow.

If you allow **Unrestricted battery use**, Android is less likely to delay
background sync and update checks. This setting applies to the whole app.
It does not change what Mellow syncs or turn on automatic updates.

**Send tab to device** sends the selected title and address through Mozilla’s
device commands. Mellow checks for incoming tabs during sync, including in
the background, or when you open **Received tabs**. It keeps up to 100
received links and their sender names in an encrypted inbox on this device.
Disconnecting clears the inbox. Private and temporary tabs have no send action.

You can also turn on Firefox Sync for bookmarks, history or open tabs.
These choices can send data even when Zen Sync is in download-only mode. New
bookmarks and visits then go to the corresponding Firefox collections. Existing
local bookmarks and history stay local. Sharing open tabs with Firefox sends
addresses and titles across spaces, including regular tabs. Containers keep
cookies separate and do not limit which selected records sync.

The browser encrypts synced browsing records before upload to Mozilla.
Mozilla can observe account and device information, IP addresses, request
timing, collection names, record identifiers and sizes. Devices connected to
the account can decrypt the shared records. See [Mozilla’s privacy notice](https://www.mozilla.org/privacy/firefox/)
and [service terms](https://www.mozilla.org/en-US/about/legal/terms/services/).

## Extensions and external services

Browsing the extension catalog contacts Mozilla Add-ons. Mozilla receives
search terms you submit, requested extension identifiers and connection
information. Gecko checks for updates to enabled extensions once a day
while you use Mellow. Turn off **Automatic extension updates** in
**Extensions** to manage updates yourself. An extension
can read or change data allowed by its permissions and may contact its own
services. Review the developer’s privacy policy before granting access.

Opening project documents, checking for updates and downloading an APK
contact GitHub. The signed app checks for updates daily, even when the
browser is closed. To stop these checks, turn off **Check automatically** in
**Settings → Browser updates**. Automatic downloads and installation are
optional. Automatic downloads use unmetered connections and can run in the
background. The diagnostics screen keeps its report local unless you copy it.
See the
[GitHub privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).

## Your controls

- To stop recording new visits, turn off **Remember history** under
  **Settings → Privacy and security**.
  Clearing local history also clears recently closed tabs and the navigation cache.
  Removing an individual synced visit or bookmark can also remove it on
  other devices.
- Use **Protection → Clear cookies and site data** to clear site data and cache.
  Use **Extensions** to disable or remove an extension.
- **Zen Sync → Disconnect** removes local sync credentials and cached Firefox
  collections. Your current sidebar, the copy saved before import and up
  to five earlier sidebar backups stay on this device. Importing again moves
  the previous copy saved before import into those backups. Use **Delete all backups**
  in Zen Sync to remove the copies. You can also [manage connected services at Mozilla](https://accounts.firefox.com/settings/clients).
- Clear Mellow Browser’s storage in Android settings or uninstall it to remove
  its private local data. This does not delete data already stored on other
  devices or Mozilla’s servers.

For questions about this policy, use the [project issue tracker](https://github.com/Kuret/MellowBrowser/issues).
It is public. Do not post passwords, tokens, private URLs or browsing records.
