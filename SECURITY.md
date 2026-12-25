# Security Policy

LanName is a local-network discovery utility. mDNS advertisements are visible
to other devices on the same network and are not authenticated; see the
Security notes in `README.md` for the threat model.

## Reporting a vulnerability

Please do not open a public issue for a security problem. Use the repository's
private vulnerability reporting / GitHub Security Advisory feature once the
source is hosted, or contact the developer email shown on the Google Play
listing. Include the app version, Android version, steps to reproduce, and any
captured diagnostics (remove your local IP addresses if you prefer).

We aim to acknowledge reports within 7 days.

## Supported versions

Security fixes are provided for the latest LanName release (currently 1.0.x,
application ID `com.lanname.app`).

## Security measures in the current release

- Only the launcher activity is exported; notification copy uses a non-exported
  trampoline activity; the tile service requires `BIND_QUICK_SETTINGS_TILE`.
- Backups and device-transfer of app data are disabled; cleartext traffic is
  disabled; PendingIntents are immutable.
- Hostname and TXT inputs are normalized, limited, and sanitized; TXT helper
  warns against secrets; all service/option toggles (HTTP, SSH, SFTP, IPv6,
  Wi-Fi/Ethernet only, keep alive in sleep, start on boot) can reduce exposure.
- Background heartbeat uses a 5-minute alarm, a short 12-second wake lock, and
  a 30-minute mDNS TTL; the continuous partial wake lock is switchable.
- Gradle dependency checksum verification, OSV direct-dependency scanning,
  Dependabot, read-only CI permissions, SHA-pinned actions, and R8 release
  minification.

## Scope

In scope: app code in this repository, manifest/exported components,
notification/Quick Settings actions, signing/CI configuration, and dependency
issues in the release build.

Out of scope: spoofing or denial of service that is inherent to unauthenticated
mDNS on a shared LAN, Wi-Fi networks that block multicast, and services (SSH,
HTTP, SFTP) that LanName only advertises but does not run.
