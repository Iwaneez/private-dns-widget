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
2. Grant the one permission Android does not let apps request on their own. Enable
   *Developer options → USB debugging*, connect the phone to a computer with
   [platform-tools](https://developer.android.com/tools/releases/platform-tools) and run:

   ```sh
   adb shell pm grant io.github.iwaneez.privatedns android.permission.WRITE_SECURE_SETTINGS
   ```

   This is needed once; it survives reboots and app updates signed with the same key.
   No root is required. USB debugging can be turned off again afterwards.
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

The app has no internet permission and collects nothing.

## Build

```sh
./gradlew assembleRelease
```

Requires JDK 17+ and the Android SDK (platform 36). The APK is signed with the debug key
unless a release key is provided via `signing/release.keystore` (git-ignored) plus the
`SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` environment
variables. The GitHub Actions workflow reads the same values from repository secrets
(`SIGNING_KEYSTORE_BASE64` holds the base64-encoded keystore) and publishes a release for
every `v*` tag.
