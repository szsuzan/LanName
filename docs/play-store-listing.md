# LanName — Google Play release pack

## App identity

- **App name:** LanName
- **Application ID:** `com.lanname.app`
- **Version:** 1.0.0 (versionCode 1)
- **Category:** Tools
- **Suggested short description (80 chars):** Custom local hostname for your Android device with mDNS
- **Full description draft:**

  LanName names itself on first launch from the device model plus a short
  stable code (for example `pixel-7-1a2b.local`); you can choose any valid local hostname with live preview and recent-name history.

  Other devices on the same Wi-Fi or Ethernet network can use `ping <name>.local` or `ssh <name>.local` instead of remembering an IP address. LanName advertises the hostname using multicast DNS. HTTP (with custom port and TXT records), SSH, and SFTP advertisement are optional and can each be switched on or off independently.

  Features:
  - Choose any valid local hostname with live preview and recent-name history
  - Works in the background with an ongoing foreground-service notification
  - Every service/option has an on/off switch: HTTP, SSH, SFTP, IPv6 (experimental), Wi-Fi/Ethernet only, keep alive in sleep, start on boot
  - Background heartbeat keeps `.local` announcements fresh after screen-off
  - Quick Settings tile, copy/share, and QR code for the hostname
  - Automatic recovery when the network changes and optional start on boot
  - IPv4 advertisement plus optional experimental IPv6
  - Diagnostics screen with interface, addresses, services, and recent events
  - Security notice and TXT warning; no accounts, analytics, ads, or cloud service

  LanName does not include an SSH, SFTP, or HTTP server; those services are reachable only when you already run them on the device. Other devices need an mDNS-aware resolver to use `.local` names. Some Wi-Fi networks block multicast or client-to-client traffic. `.local` names can be spoofed on an untrusted LAN; verify SSH host keys and use HTTPS or a VPN for sensitive access.

## Store assets in this repo

- `docs/store/play-icon-512.png` — 512 × 512 app icon
- `docs/store/feature-graphic-1024x500.png` — feature graphic
- `docs/store/screenshots/` — final phone screenshots (main, settings services,
  settings options, diagnostics, QR)
- `docs/privacy-policy.md` — privacy policy text to host at a public URL

## Security and quality checks

- Only the launcher activity is exported; copy-from-notification uses a
  non-exported trampoline activity; Settings, Diagnostics, the mDNS service, and
  boot receiver are not exported; the Quick Settings tile is protected by
  `BIND_QUICK_SETTINGS_TILE`.
- Backups disabled, backup rules exclude app data, cleartext traffic disabled,
  immutable PendingIntents, no WebView/ads/analytics/cloud calls.
- Hostname/TXT input is sanitized and length-limited; TXT helper warns against
  secrets. Background refresh uses a bounded 5-minute alarm heartbeat and a
  12-second wake lock (30-minute TTL); “Keep alive in sleep” is switchable.
- `lintDebug` has 0 errors; unit tests cover hostname and TXT sanitization.
- Gradle dependency checksum verification, OSV direct-dependency scan, Dependabot,
  SHA-pinned GitHub Actions, read-only CI permissions, and `SECURITY.md`.
- Not yet completed: full MobSF/MASTG penetration test, emulator tests on
  API 33/36, and on-device verification of Android 13+ notification prompts and
  boot/start-on-boot. mDNS spoofing/DoS on an untrusted LAN is inherent and out
  of scope for app fixes.

## Play Console setup checklist

1. Create the app in Play Console with package `com.lanname.app`.
2. Upload `app/build/outputs/bundle/release/app-release.aab` to Internal testing first.
3. Complete **App content**:
   - **Privacy policy:** host `docs/privacy-policy.md` and paste the public URL.
   - **Data safety:** No data collected, no data shared, no data types; data is
     not transmitted off the device. The app does not use cookies or ads.
   - **Ads:** No ads.
   - **Content rating:** Utility; complete the questionnaire (no objectionable content).
   - **Target audience:** 13+ / general utility (not designed for children).
   - **App access:** All functionality is available without login.
   - **Exact alarms (Android 12+):** used only for the optional periodic mDNS
     refresh heartbeat. If Alarms & reminders access is not granted, LanName
     falls back to an inexact allow-while-idle alarm; declare this use in Play
     Console if the exact-alarm permission form is shown.
   - **Foreground service declaration (Android 14+):**
     - Type: `specialUse`
     - Use case: persistent local-network mDNS hostname/service advertisement that must keep running while the app is backgrounded or the screen is off.
     - User impact if deferred: other LAN devices cannot resolve `<name>.local` until advertising starts.
     - Video: show enabling the switch, the more options menu → Diagnostics, a successful `ping <name>.local` from another device, then disabling the switch.
4. Store listing: upload icon, feature graphic, at least 2 phone screenshots, short/full description.
5. Testing:
   - Internal testing track: add testers and verify install from the Play link.
   - New personal developer accounts (created after Nov 13, 2023): run a closed
     test with at least 12 testers opted in continuously for 14 days before
     requesting production access. Organization accounts are exempt.
6. Review the **Pre-launch report** and resolve crashes, accessibility issues,
   and security warnings, then promote to production.

## Current target API requirements (as of December 2026)

Google Play requires new apps and updates to target Android 16 (API level 36).
This project uses `compileSdk = 36`, `targetSdk = 36`, and `minSdk = 26`.

## Android 17 (API 37) note

Android 17 enforces a new `ACCESS_LOCAL_NETWORK` runtime permission for apps
targeting API 37+ that use raw sockets for mDNS. LanName targets API 36, so
local network access is currently covered by `INTERNET`. Before raising
`targetSdk` to 37:

- Add `<uses-permission android:name="android.permission.ACCESS_LOCAL_NETWORK" />`.
- Request it from `MainActivity` before enabling advertising and gate
  `MdnsService.start()` on the grant.
- Add a rationale and re-test on Android 17.

## Signing

`keystore.properties` and `keystore/` are gitignored. Back up
`keystore/lanname-upload.jks` and its passwords securely; losing them prevents
updating the Play listing unless Play App Signing recovery is available.

Build signed outputs:

```bash
./gradlew bundleRelease   # app/build/outputs/bundle/release/app-release.aab
./gradlew assembleRelease # app/build/outputs/apk/release/app-release.apk (test only)
```
