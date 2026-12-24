# Mellow Browser privacy policy

Effective December 24, 2026

Mellow Browser is an independent Android browser. It has no Mellow account,
analytics service or advertising network. The app does not send your browsing
history, bookmarks or sync data to the project maintainer.

## On your device

Mellow Browser saves open tabs, spaces, pins, folders, settings, site icons,
bookmarks and up to 500 recent local pages. It encrypts this profile, the
pre-import sidebar backup and Mozilla account state with keys held by Android
Keystore. The app excludes its files from Android cloud backup and device
transfer.

Gecko stores cookies, site storage, cache and extension data in the app’s
private storage. Optional Firefox Sync features use Mozilla’s SQLite databases
there. These databases rely on Android’s app isolation and device encryption.
They do not have a separate Mellow Browser encryption key.

Downloaded files go to a location you choose. They can remain after you
uninstall the app. Copying or sharing a link sends it to the Android clipboard
or the app you select.

## Browsing and search

Websites and their service providers receive ordinary web requests, including
your IP address, browser headers and any applicable cookies. The browser
loads icons from the page or its own origin. Gecko may contact Mozilla and
its service providers for browser functions such as security checks, certificate
information, remote settings and tracking protection lists.

Finder matches tabs, bookmarks and history on your device. It sends a search
only when you submit it. The default provider is [DuckDuckGo](https://duckduckgo.com/privacy).
Settings also offer [Google](https://policies.google.com/privacy),
[Brave](https://brave.com/privacy/browser/) and [Kagi](https://kagi.com/privacy).
The selected provider receives your query and standard connection information.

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
sidebar. Later syncs can update or remove records on your other devices.

You can also turn on Firefox Sync for bookmarks, history or open tabs. New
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

Installing or updating an extension contacts Mozilla Add-ons. The catalog
receives the requested identifier and connection information. An extension
can read or change data allowed by its permissions and may contact its own
services. Review the developer’s privacy policy before granting access.

Opening project documents or downloading an APK contacts GitHub. See the
[GitHub privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).

## Your controls

- Turn off **Remember history** in Settings to stop recording new visits.
  Use History to remove visits or clear local history. Removing an individual
  synced visit or bookmark can also remove it on other devices.
- Use **Protection → Clear cookies and site data** to clear site data and cache.
  Use **Extensions** to disable or remove an extension.
- **Zen Sync → Disconnect** removes local sync credentials and cached Firefox
  collections. Your current sidebar stays on this device. The pre-import copy
  stays available until restored, replaced by another import or erased with
  the app’s data. You can also [manage connected services at Mozilla](https://accounts.firefox.com/settings/clients).
- Clear Mellow Browser’s storage in Android settings or uninstall it to remove
  its private local data. This does not delete data already stored on other
  devices or Mozilla’s servers.

For questions about this policy, use the [project issue tracker](https://github.com/Kuret/MellowBrowser/issues).
It is public. Do not post passwords, tokens, private URLs or browsing records.
