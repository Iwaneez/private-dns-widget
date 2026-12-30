# Private DNS Switch

[![Build](https://github.com/Iwaneez/private-dns-widget/actions/workflows/build.yml/badge.svg)](https://github.com/Iwaneez/private-dns-widget/actions/workflows/build.yml)
[![Latest release](https://img.shields.io/github/v/release/Iwaneez/private-dns-widget)](https://github.com/Iwaneez/private-dns-widget/releases/latest)
[![Licence: MIT](https://img.shields.io/badge/licence-MIT-blue.svg)](LICENSE)
![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84)

A small Android app that switches the system **Private DNS** setting between your custom
hostname (for example AdGuard DNS or NextDNS) and **Automatic** with one tap, and can do
it by itself whenever a VPN connects or disconnects.

It exists because a Private DNS hostname and VPN apps such as Tailscale get in each
other's way: with a custom hostname set, the VPN fails to connect until Private DNS is
put back to Automatic by hand in Settings, and switched back again afterwards. Android
has no quick toggle for it, and Samsung's Modes and Routines has no action for it either.

<p align="center">
  <img src="docs/screenshots/app.png" width="240" alt="The app: status, hostname, VPN switch and colours">
  <img src="docs/screenshots/widget.png" width="240" alt="The widget on the home screen">
  <img src="docs/screenshots/setup.png" width="240" alt="The one-time setup">
</p>

## Features

- **Home screen widget** that shows the current mode; tap it to switch. It resizes down
  to 1×1; holding it and choosing its settings opens the app.
- **Quick Settings button** with the same switch, lit while the custom DNS is on.
- **Automatic switching with VPN**: while any VPN is connected, Private DNS is on
  Automatic; when the last VPN disconnects, the custom hostname is restored.
- **Setup on the phone itself.** The permission the app needs is normally granted from a
  computer over ADB. The app can grant it to itself through the phone's own Wireless
  debugging instead.
- **Your choice of colours**: the app's own green or the phone's colour palette
  (Material You), applied to the app and the widget alike.
- No ads, no analytics, no account. The app never connects to the internet.
- English and Slovak.

## Requirements

- Android 12 or newer.
- A Wi‑Fi connection during the one-time setup (Wireless debugging needs it), or a
  computer with ADB.
- No root.

Developed for and used on a Samsung Galaxy S25 (One UI); also tested on stock Android 14.

## Install

1. Download `private-dns-switch-<version>.apk` from the
   [latest release](https://github.com/Iwaneez/private-dns-widget/releases/latest) and
   open it on the phone. Android asks once to allow installing from that source.
2. Open the app and go through the one-time setup below.
3. Check the hostname (the app takes over the one already set in system settings), add
   the widget or the Quick Settings button from the app's *Shortcuts* section, and turn
   on *Switch automatically with VPN* if you want it.

Updates are installed the same way, over the existing app; the setup does not have to be
repeated.

Release APKs are signed with a certificate whose SHA‑256 fingerprint is

```
ae80ff19b6ed6adba3927c72e7cdfed65dc4038e3e8a23fc55fe236b5d8cf9e9
```

which `apksigner verify --print-certs private-dns-switch-<version>.apk` lets you check.

## One-time setup

Changing Private DNS takes the `WRITE_SECURE_SETTINGS` permission. Android has no dialog
through which an app could ask for it; it can only be granted over ADB, the debugging
interface. The app does that itself, on the phone:

Connect to Wi‑Fi, open the app and tap **Start**. Settings opens, and a notification from
the app says what to do there, one thing at a time. It follows along as you go and never
mentions what is already in place:

- turn on *Developer options* (*About phone → Software information*, tap *Build number*
  seven times),
- turn on **Wireless debugging** inside them,
- tap the words *Wireless debugging* and then **Pair device with pairing code**,
- expand the notification, tap **Enter code** and type or paste the 6‑digit code.

<p align="center">
  <img src="docs/screenshots/pairing.png" width="340" alt="The pairing code is entered in the app's notification">
</p>

The code goes into the notification because Android closes the pairing dialog, and cancels
its code, as soon as anything else comes to the front. For the same reason the setup
needs the app's notifications to be allowed.

The app then pairs with the phone's own ADB service and grants itself the permission. The
setup screen disappears for good, and Wireless debugging is switched off again if it was
off before.

### With a computer instead

Enable *USB debugging*, connect the phone and run:

```sh
adb shell pm grant io.github.iwaneez.privatedns android.permission.WRITE_SECURE_SETTINGS
```

Either way this is needed once. The permission survives reboots and updates of the app.

## Good to know

**Automatic switching needs the app to stay alive.** It keeps a small foreground service
running for it. When you enable the option the app asks to be exempt from battery
optimisation; on Samsung also make sure the app is not listed under *Battery → Background
usage limits → Sleeping apps*.

**Some VPN apps check before they connect.** The switch happens the moment the VPN tunnel
comes up. A VPN app that looks at Private DNS before it even starts connecting still needs
a tap on the widget first.

**"Automatic" is not "off".** In Automatic mode Android still uses encrypted DNS whenever
the network's DNS server offers it; it just no longer insists on your hostname.

**Taking the permission away again.** Uninstalling the app removes it. To keep the app
but revoke the permission, run
`adb shell pm revoke io.github.iwaneez.privatedns android.permission.WRITE_SECURE_SETTINGS`.

## How it works

Private DNS lives in two `Settings.Global` values, `private_dns_mode`
(`off` / `opportunistic` / `hostname`) and `private_dns_specifier` (the hostname). With
`WRITE_SECURE_SETTINGS` the app writes them directly — the same thing the Settings screen
does. VPN detection uses a `ConnectivityManager` network callback for `TRANSPORT_VPN`, so
it works with any VPN app. The switch happens the moment the VPN tunnel comes up; a VPN app
that checks Private DNS *before* it even starts connecting still needs a tap on the widget first.

The on-device setup is a small ADB client inside the app: it finds the phone's own
Wireless debugging service over mDNS, pairs with it using the code you enter, connects over
TLS and runs the same `pm grant` command you would run from a computer. Its key pair stays
in the app's private storage.

### Permissions and privacy

- `WRITE_SECURE_SETTINGS` – to change Private DNS (granted during setup, see above).
- `INTERNET` – only to talk to the ADB service on the phone itself during setup. The app
  never contacts any server and collects nothing.
- `POST_NOTIFICATIONS` – for the setup notification the pairing code can be typed into. It also
  makes the silent "watching for VPN" notification visible; you can turn that category off
  in the app's notification settings.
- `FOREGROUND_SERVICE` / `RECEIVE_BOOT_COMPLETED` – to keep watching for VPN connections.

## Building from source

```sh
./gradlew testDebugUnitTest lintRelease assembleRelease
```

Requires JDK 17 or newer and the Android SDK (platform 37). The app is written in Kotlin
with Jetpack Compose and Material 3; one dependency is fetched from JitPack. The APK ends
up in `app/build/outputs/apk/release/`.

Without a release key the APK is signed with the debug key. A release key is picked up
from `signing/release.keystore` (git-ignored) together with the `SIGNING_STORE_PASSWORD`,
`SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` environment variables. The GitHub Actions
workflow reads the same values from repository secrets (`SIGNING_KEYSTORE_BASE64` holds
the base64-encoded keystore) and publishes a release for every `v*` tag.

## Contributing

Bug reports, ideas and pull requests are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md).
Security problems are reported privately, as described in [SECURITY.md](SECURITY.md).
What changed in which version is in the [changelog](CHANGELOG.md).

## Licence

[MIT](LICENSE). The libraries the app is built on keep their own licences:

- [libadb-android](https://github.com/MuntashirAkon/libadb-android) – ADB client, used
  under the Apache License 2.0 (dual-licensed GPL-3.0-or-later OR Apache-2.0).
- [spake2-java](https://github.com/MuntashirAkon/spake2-java) – SPAKE2 for ADB pairing,
  pulled in by libadb-android, LGPL-3.0.
- [Conscrypt](https://github.com/google/conscrypt) – TLS 1.3 provider, Apache License 2.0.
- [Bouncy Castle](https://www.bouncycastle.org/) – certificate encoding, MIT-style licence.
