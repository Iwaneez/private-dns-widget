# Changelog

All notable changes to Private DNS Switch are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the version numbers follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

1.3.0 is the first version published as a release. The earlier ones are listed for the
record.

## [1.3.0] - 2026-12-29

### Added

- A **Colours** setting: the app's own green (the default) or the phone's colour palette
  (Material You). The choice applies to the whole app and to the widget.
- The setup notification is now a guide. It names the one thing to do next, follows along
  as Developer options, Wi‑Fi and Wireless debugging change, and never mentions what is
  already in place. Tapping it opens the settings page it talks about.
- A pairing code can be pasted, and may be grouped ("123 456").
- An app that was paired on an earlier occasion is granted its permission as soon as
  Wireless debugging is on, with no code.

### Changed

- The setup screen shows a single instruction instead of a numbered checklist, and says
  up front what is still ahead on this phone.
- Settings opens full screen during the setup. The pairing code goes into the
  notification only.
- Being on Wi‑Fi is detected even when the Wi‑Fi network is not the phone's route to the
  internet.

### Removed

- Entering the pairing code in the app next to Settings in split screen.

## 1.2.1 - 2026-12-29

### Changed

- The widget and the status card are green again while the custom DNS is on.

### Added

- Holding the widget and choosing its settings opens the app.

## 1.2.0 - 2026-12-29

### Changed

- The app was rebuilt with Jetpack Compose and Material 3.
- Wireless debugging is switched off again after the setup if it was off before.

### Added

- The pairing code can be typed in the app while it is shown next to Settings in split
  screen.
- Setup steps tick themselves off as they are completed.

## 1.1.1 - 2026-12-28

### Changed

- The pairing code is easier to enter: the notification says where the code goes, and
  tapping it no longer leaves Settings.

## 1.1.0 - 2026-12-27

### Added

- One-time setup on the phone itself: the app pairs with the phone's own Wireless
  debugging and grants itself the permission. A computer is no longer needed.

### Removed

- Storage and phone-state permissions that a library had pulled in.

## 1.0.0 - 2026-12-27

### Added

- Home screen widget and Quick Settings button that switch Private DNS between a custom
  hostname and Automatic.
- Automatic switching while a VPN is connected.

[1.3.0]: https://github.com/Iwaneez/private-dns-widget/releases/tag/v1.3.0
