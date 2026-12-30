# Contributing

Bug reports, ideas and pull requests are welcome.

## Reporting a problem

Open an [issue](https://github.com/Iwaneez/private-dns-widget/issues/new/choose). The
phone model, the Android (and One UI, MIUI, …) version and the app version shown at the
bottom of the app's main screen make a report much easier to act on. For anything
security-related see [SECURITY.md](SECURITY.md) instead.

## Building

```sh
./gradlew testDebugUnitTest lintRelease assembleRelease
```

You need JDK 17 or newer and the Android SDK with platform 37. Without a signing key the
APK is signed with the debug key, which is fine for development. An APK signed with a
different key cannot be installed over a released version; uninstall that one first.

## Pull requests

- Keep a change focused on one thing and say in the description what it does and how you
  tried it (device, Android version).
- The command above has to pass: unit tests, and lint with no new warnings.
- User-visible text lives in `app/src/main/res/values/strings.xml` (English) and
  `values-sk/strings.xml` (Slovak). Add new strings to both; an English text in the Slovak
  file is fine if you do not speak Slovak, just say so.
- Note the change under a new heading at the top of [CHANGELOG.md](CHANGELOG.md).
- The app talks to nothing but the phone it runs on. Changes that add analytics, ads or
  any other network traffic will not be merged.

## Releasing (maintainers)

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts` and add the version to
   `CHANGELOG.md`.
2. Tag the commit on `main` as `v<versionName>` and push the tag.
3. The *Build* workflow builds the APK, signs it with the release key from the repository
   secrets and publishes a GitHub release with the changelog section as its notes.
