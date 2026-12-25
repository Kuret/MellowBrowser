# Decisions for the next Mellow Browser releases

These notes describe the 0.1.0 baseline and the choices to test next. The
[architecture notes](architecture.md) cover the first release and its tests.

## Space themes

**Use Zen as the source for each space’s colors.** The desktop
[Spaces model](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/sync/ZenSpacesSyncModel.sys.mjs#L675-L693)
includes a theme in each space record. The
[desktop applier](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/sync/ZenSpacesSyncApplier.sys.mjs#L311-L364)
uses it when updating a workspace. Mellow already keeps that data when it
[renames or reorders a space](../core/src/test/kotlin/app/mellowbrowser/core/ZenDesktopTest.kt).

Start by reading the primary color and gradient stops. Apply them to the
active space, sidebar and Finder with a legible foreground and a neutral
fallback. Keep a mobile override local. Preserve the full desktop payload
through edits, including unfamiliar fields and texture settings.

The existing test covers preservation. For rendering, add examples with
the actual [gradient structure](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/spaces/ZenGradientGenerator.mjs#L2010-L2022)
and [desktop test data shape](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/tests/spaces/browser_theme_algorithm.js#L6-L24).
Cover a null theme, custom colors, multiple stops and an unknown algorithm.
Verify that switching spaces and changing the mobile override produce zero
outgoing theme changes. Consider editing desktop themes from mobile only
after those checks pass.

## What Finder should show

There are two independent ways a desktop tab can reach Mellow.

- **Zen Spaces** carries the sidebar structure and tab identity. Zen
  [filters regular tabs](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/sync/ZenSpacesSyncModel.sys.mjs#L354-L369)
  using its [normal-tabs preference](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/sync/ZenSpacesSyncModel.sys.mjs#L25-L30).
  Mellow’s [Sync regular tabs setting](../core/src/main/kotlin/app/mellowbrowser/core/Profile.kt)
  defaults to off. Turn it on in Mellow and enable the matching option in
  desktop Zen to share regular tabs.
- **Firefox Sync** offers a separate [list of tabs by device](https://support.mozilla.org/en-US/kb/view-synced-tabs-other-devices).
  Mellow’s [Firefox library](../app/src/main/java/app/mellowbrowser/android/FirefoxLibrary.kt)
  also shares this device’s open tabs when enabled. That includes regular
  tabs even if the Zen setting is off. Keep this choice explicit.

Finder should switch to an existing tab by ID and reveal its folder. Keep
two tabs at the same URL in different spaces or containers selectable.
Show a Firefox Sync result only for an address missing locally. Label the
device and choose a destination before opening it. If all the addresses
are already in the sidebar, omit the Firefox Sync section. Keep Firefox
tab sharing opt-in even when Finder could use the extra results.

## Zen Mods

**Direct loading is impractical.** On December 24, 2026, all 77 entries in
the [pinned Zen Mods catalog](https://github.com/zen-browser/theme-store/blob/7173dba5d060417fd65764b706856ae609496e31/themes.json)
referenced `chrome.css`. Of those, 37 also linked a preferences file.
[Zen’s loader](https://github.com/zen-browser/desktop/blob/77ebce8eda35a5ee6ce422364bdb8511f6cca5fe/src/zen/mods/ZenMods.mjs)
applies styles to desktop browser controls. Mellow draws those controls in
[Compose](../app/src/main/java/app/mellowbrowser/android/SidebarView.kt).
Injecting the CSS into GeckoView would target websites and leave the native
sidebar unchanged.

| Desktop example | What a mobile equivalent could do |
| --- | --- |
| [Big Essentials](https://github.com/zen-browser/theme-store/blob/7173dba5d060417fd65764b706856ae609496e31/themes/9bbaab67-a2c8-4d79-837f-90cd72a8932a/chrome.css) | Adjust tile and icon size while keeping large touch targets. |
| [Tab Text Size](https://github.com/zen-browser/theme-store/blob/7173dba5d060417fd65764b706856ae609496e31/themes/d868eaf4-cefc-4f41-8f1c-1f603726d2fa/preferences.json) | Set a relative size that respects Android font scaling. |
| [Left Side Glance Buttons](https://github.com/zen-browser/theme-store/blob/7173dba5d060417fd65764b706856ae609496e31/themes/20e8cc78-3dac-4db0-81a4-814672fb50af/chrome.css) | Place preview controls within thumb reach. |
| [Sidebar Expand on Hover](https://github.com/zen-browser/theme-store/blob/7173dba5d060417fd65764b706856ae609496e31/themes/bd92a9a0-1c00-4187-a66e-94c389fa5a59/chrome.css) | Expand on tap for touchscreens and on hover for pointers. |

Try a few built-in presets first. If sharing them is useful, prototype
**Mellow Mods** as small, versioned data files. Limit them to approved
appearance settings, validate ranges, show a preview and offer one-tap
reset. Keep security indicators, permission prompts and the address visible.
Exclude scripts, arbitrary CSS, remote assets and access to browsing data.
Keep the presets local and out of Zen Sync.

## Search and suggestions

Let people choose a default search engine, a one-off engine and a separate
suggestions provider. For example, someone could search with Kagi and
request suggestions from DuckDuckGo if a supported endpoint is available.
Check each provider’s terms and endpoint before offering it.

Start with local matches. Make remote suggestions optional and identify
which provider receives partial queries. Cancel stale requests. Keep
addresses, pasted links, private searches and local matches out of those
requests. Only send the submitted search to the selected search engine.

## 1Password

Use [Android Autofill through GeckoView](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoView.html#setAutofillEnabled(boolean)).
The version bundled with 0.1.0 already enables this API by default.
[1Password’s Android guide](https://support.1password.com/android-autofill/)
lists supported browsers and does not name Mellow Browser. Treat reliable
website matching as an open compatibility question.

Test the release package with dummy accounts on two unrelated sites.
Check filling, saving, keyboard suggestions and sign-in after switching
tabs. If 1Password only recognizes the app, document the limitation and
pursue browser recognition with 1Password. Avoid linking unrelated website
credentials to the Mellow app identity. Test passkeys separately.

### Browser recognition

Mellow uses the Android [privileged app API](https://developer.android.com/identity/sign-in/privileged-apps)
so a website can request a passkey for its own origin. Credential providers
decide which browsers to recognize. Google Password Manager has a
[browser approval form](https://docs.google.com/forms/d/e/1FAIpQLScRuk9tTg0QPfSWl9SbpbIorX8xx2FCXlmoUYftCX2MxG4qyg/viewform).
For 1Password, ask [1Password Support](https://1password.com/contact-support)
separately about website matching in Android Autofill and about passkey requests.

Use the [signed APK](https://github.com/Kuret/MellowBrowser/releases/latest)
and the [privacy policy](../PRIVACY.md) for a provider review. The package
name is `app.mellowbrowser.android`. Its signing certificate has this
SHA-256 fingerprint in [Google’s format](https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json).

```text
92:C2:5B:72:91:65:9B:10:CC:3E:6B:EE:F1:CA:DC:E1:18:A0:34:78:3A:07:3E:FA:48:44:B5:60:13:C6:7F:AD
```

Only request recognition for the `release` build. The fingerprint identifies
the public certificate. Keep the keystore and signing password private.

## Engine and application updates

**Check GeckoView independently and ship it in the signed browser APK.**
[Mozilla distributes GeckoView as an embedded library](https://mozilla.github.io/geckoview/).
The [app build](../app/build.gradle.kts) pins the engine, Application Services
and Android Components. A dedicated dependency check can propose an
engine-only maintenance release between feature releases. Test the related
libraries together and update the source notices for every changed dependency.

Keep the existing automated signing workflow. On the device, verify the
package, signing identity, version and download before installation. Handle
[Android’s request for user action](https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams#setRequireUserAction(int))
when required. Keep extension updates separate and ask before granting
additional permissions.

## Site settings and recovery

**One place for site settings.** Open a site panel from the address field.
Show which space and container are in use, what permissions the site has,
whether protection is active for this site and which rules affected this
visit. As routing and desktop mode arrive, show the matching route and
remembered **Desktop site** choice. Offer a one-time override. Let people
forget a site’s choices without clearing its cookies or site data or
affecting other sites.

**A recovery launch option.** Offer a way to start with a blank tab,
user-installed extensions disabled and the default appearance. Keep sync
uploads paused and preserve the original session. Someone could then turn
off a problematic customization or reopen tabs individually without clearing
the entire browser profile.
