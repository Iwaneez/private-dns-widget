# Security

## Supported versions

Only the [latest release](https://github.com/Iwaneez/private-dns-widget/releases/latest)
is supported. Fixes are published as a new release.

## Reporting a vulnerability

Please do not open a public issue for a security problem. Report it privately through
GitHub instead: on the repository's **Security** tab choose **Report a vulnerability**
([direct link](https://github.com/Iwaneez/private-dns-widget/security/advisories/new)).

Say what the problem is, how it can be reproduced and which app version and Android
version you used. You can expect a first answer within a week.

If GitHub does not offer that option, open an issue that only asks for a private contact
and leave the details out of it.

## What the app can do

Worth knowing when judging a report:

- The app holds `WRITE_SECURE_SETTINGS`, granted once over ADB. It uses the permission to
  write `private_dns_mode` and `private_dns_specifier`, and to switch Wireless debugging
  off again after the setup.
- During the setup the app is an ADB client of the phone it runs on. Its ADB key pair is
  kept in the app's private storage and is used for one command, `pm grant`.
- The app makes no connections to the internet.
