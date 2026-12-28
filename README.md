# Private DNS Switch

A tiny Android app that flips the system **Private DNS** setting between your custom
hostname (e.g. AdGuard DNS) and **Automatic** with one tap — and can do it by itself
whenever a VPN connects or disconnects.

It exists because a strict Private DNS hostname and VPN apps (Tailscale and others) get in
each other's way on Android, and One UI offers no quick toggle, no home screen shortcut and
no Modes and Routines action for the setting.

## What you get

- **Home screen widget** – shows the current mode, tap to switch. Resizable down to 1×1.
- **Quick Settings button** – same switch in the quick panel; lit while the custom DNS is on.
- **Automatic switching with VPN** – while any VPN is connected Private DNS is set to
  Automatic; when the last VPN disconnects the custom hostname is restored.

The hostname is taken from what is already set in system settings and can be changed in the app.

## Install

1. Install the APK (from the [Releases](../../releases) page or a workflow run's artifacts).
2. Allow the app to change Private DNS. Android does not let an app ask for this permission
   in a normal dialog, so it has to be granted once through ADB. The app can do that itself,
   on the phone, with no computer and no second app:

   1. Connect to Wi‑Fi, open the app and tap **Start setup on this phone**. Allow
      notifications when asked.
   2. In *Developer options* open **Wireless debugging** and turn it on. (No Developer
      options yet? *Settings → About phone → Software information*, tap *Build number*
      seven times.)
   3. Tap **Pair device with pairing code** and stay on that screen. Android closes the
      dialog, and cancels the code, as soon as Settings goes to the background.
   4. Pull down the notification shade, drag the *Private DNS Switch* notification
      downwards, tap **Enter code** and type the 6‑digit code. (Tapping the notification
      itself only shows a hint, so that it cannot close the dialog.)

   With the app and Settings side by side in split screen, the code can be typed into the
   app instead.

   The app pairs with the phone's own ADB service, grants itself the permission and tells
   you when it is done. Wireless debugging can be turned off again afterwards.

   Prefer a computer? Enable *USB debugging*, connect the phone and run:

   ```sh
   adb shell pm grant io.github.iwaneez.privatedns android.permission.WRITE_SECURE_SETTINGS
   ```

   Either way this is needed once; it survives reboots and app updates signed with the same
   key. No root is required.
3. Open the app, check the hostname, add the widget / quick panel button, and turn on
   *Switch automatically with VPN* if you want it.

For automatic switching the app keeps a small foreground service running. When you enable
it the app asks to be exempt from battery optimisation; on Samsung also make sure the app
is not in *Battery → Background usage limits → Sleeping apps*.

## How it works

Private DNS lives in two `Settings.Global` values, `private_dns_mode`
(`off` / `opportunistic` / `hostname`) and `private_dns_specifier` (the hostname). With
`WRITE_SECURE_SETTINGS` the app writes them directly — the same thing the Settings screen
does. VPN detection uses a `ConnectivityManager` network callback for `TRANSPORT_VPN`, so
it works with any VPN app. The switch happens the moment the VPN tunnel comes up; a VPN app
that checks Private DNS *before* it even starts connecting still needs a tap on the widget first.

The on-device setup is a small ADB client inside the app: it finds the phone's own
Wireless debugging service over mDNS, pairs with it using the code you type, connects over
TLS and runs the same `pm grant` command you would run from a computer. Its key pair stays
in the app's private storage.

### Permissions and privacy

- `WRITE_SECURE_SETTINGS` – to change Private DNS (granted during setup, see above).
- `INTERNET` – only to talk to the ADB service on the phone itself during setup. The app
  never contacts any server and collects nothing.
- `POST_NOTIFICATIONS` – for the setup notification you type the pairing code into. It also
  makes the silent "watching for VPN" notification visible; you can turn that category off
  in the app's notification settings.
- `FOREGROUND_SERVICE` / `RECEIVE_BOOT_COMPLETED` – to keep watching for VPN connections.

## Build

```sh
./gradlew assembleRelease
```

Requires JDK 17+ and the Android SDK (platform 36). One dependency is fetched from JitPack. The APK is signed with the debug key
unless a release key is provided via `signing/release.keystore` (git-ignored) plus the
`SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` environment
variables. The GitHub Actions workflow reads the same values from repository secrets
(`SIGNING_KEYSTORE_BASE64` holds the base64-encoded keystore) and publishes a release for
every `v*` tag.

## Third-party code

- [libadb-android](https://github.com/MuntashirAkon/libadb-android) – ADB client, used
  under the Apache License 2.0 (dual-licensed GPL-3.0-or-later OR Apache-2.0).
- [spake2-java](https://github.com/MuntashirAkon/spake2-java) – SPAKE2 for ADB pairing,
  pulled in by libadb-android, LGPL-3.0.
- [Conscrypt](https://github.com/google/conscrypt) – TLS 1.3 provider, Apache License 2.0.
- [Bouncy Castle](https://www.bouncycastle.org/) – certificate encoding, MIT-style licence.
