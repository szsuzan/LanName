# LanName

LanName is a minimal Android app (Kotlin, minSdk 26, targetSdk 36) that
advertises a chosen hostname on the local network with
[JmDNS 3.5.9](https://github.com/jmdns/jmdns). Other devices can then use names
like `ping sonamsec.local`; optional SSH/SFTP and HTTP records help discover
services you already run.

The logo is a simple white "L" with two signal arcs on a teal-to-navy tile,
used for the adaptive launcher icon, in-app header, and notification icon.

## Features

**Core mDNS**
- A record for `<hostname>.local` and PTR/SRV records for a service named
  `<hostname>` under `_http._tcp.local.` (default port 80).
- Automatic rename detection: after probing, the advertised JmDNS hostname is
  read back and shown if JmDNS had to avoid a conflict.
- Network-change recovery: rebinds automatically when the default network or
  its addresses change, and shows "Waiting for network" while offline.
- IPv6 is experimental and off by default (optional toggle in Settings): it
  creates an IPv6 JmDNS instance alongside IPv4 when enabled. IPv4 is the
  verified path. On the TECNO Android 11 test phone, IPv6 scoping/interface
  fixes still produced no packets on the wire, so IPv6 should be treated as
  unsupported on such devices for now.

**Services & options (Settings)**
- Hostname with live preview, validation, recent-name history, and reset to
  default. On first launch the app names itself: `<sanitized Build.MODEL>-<4 hex>`
  where the suffix is derived from Android ID (for example
  `tecno-kg7n-5f2a.local`), and saves it. You can edit it in Settings at any
  time.
- HTTP service toggle, custom HTTP port, and comma-separated `key=value` TXT
  records (default `path=/`).
- Independent SSH and SFTP switches that advertise `_ssh._tcp` and/or
  `_sftp-ssh._tcp` on a shared configurable port (default 22; both off by default).
- Wi-Fi and Ethernet only (default on): pauses on mobile data and VPN networks.
- Start-on-boot toggle (on by default when advertising is enabled).
- Keep alive in sleep (default on): holds a partial wake lock while advertising;
  if the device drops that wake lock after screen-off, a 5-minute alarm
  heartbeat re-announces all records so LAN caches stay fresh under a
  30-minute mDNS TTL.

**UI & sharing**
- Material 3 light/dark UI, edge-to-edge insets for Android 15+, custom logo.
- Live status card with actual advertised name, primary address, services, and
  conflict notice.
- Copy, Share, QR-code dialog, and Diagnostics screen (interface, IPv4/IPv6,
  services, message, recent events, copy diagnostics).
- Foreground service (`START_STICKY`, `specialUse` type) with notification
  actions: Copy, Settings, Stop. Copy uses a non-exported trampoline activity.
- Quick Settings tile to start/stop advertising without opening the app.
- In-app security notice: `.local` names can be spoofed on the LAN; verify SSH
  host keys and use HTTPS/VPN for sensitive access.

**Security hardening**
- Only `MainActivity` is exported as the launcher; `CopyHostnameActivity`,
  Settings, Diagnostics, MDNS service, and boot receiver are not exported. The
  tile service is protected by `BIND_QUICK_SETTINGS_TILE`.
- TXT helper warns against passwords/tokens; hostname and TXT input are
  sanitized and length-limited.
- Service start/stop/foreground notification failure paths are caught and
  surfaced instead of crashing.
- Gradle dependency verification (`gradle/verification-metadata.xml`), OSV
  vulnerability scan (`scripts/check_osv.py`), Dependabot, read-only CI
  permissions, pinned GitHub Action commits, and `SECURITY.md`.

**Reliability & release**
- Holds `WifiManager.MulticastLock` while advertising.
- Android 13+ notification permission prompt (asked once) plus an in-app
  "Allow notifications" button when denied.
- R8 minification and resource shrinking for release builds.
- Release signing configured from a local, gitignored `keystore.properties`.
- Play signing bundle, privacy policy draft, data-safety notes, store listing
  text, icon, feature graphic, screenshots, and GitHub Actions CI.

## Project layout

- `app/src/main/java/com/lanname/app/` — app code
- `app/src/main/res/` — Material 3 layouts, colors, icons, logo
- `docs/privacy-policy.md` — privacy policy to host
- `docs/play-store-listing.md` — Play Console checklist, FGS declaration,
  Data safety answers, Android 17 notes
- `docs/store/` — 512px icon, 1024×500 feature graphic, screenshots
- `.github/workflows/android.yml` — CI: OSV scan, unit tests, lint, debug APK,
  release AAB (read-only permissions, SHA-pinned actions)
- `gradle/verification-metadata.xml` — Gradle dependency checksum verification
- `scripts/check_osv.py` — OSV API scan of direct dependencies
- `SECURITY.md` — vulnerability disclosure policy and threat-model scope

## Build

Requirements: JDK 17+ and Android SDK platform 36 with build-tools 36.0.0
(AGP 8.10.1, Gradle 8.11.1, Kotlin 2.0.21).

Point Gradle at the SDK with `ANDROID_HOME` or `local.properties`:

```properties
sdk.dir=/path/to/android-sdk
```

```bash
./gradlew assembleDebug          # debug APK
./gradlew testDebugUnitTest      # hostname + TXT sanitization tests
./gradlew lintDebug              # Android Lint
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

## Release signing and Play bundle

A local upload keystore was generated for this project:

- `keystore/lanname-upload.jks` (alias `lanname-upload`)
- `keystore.properties` (passwords; both files are gitignored)

**Back these up securely.** Losing the keystore prevents updating the app
unless Play App Signing recovery is configured. To use a different key, replace
the file and properties or run `keytool -genkeypair` again.

```bash
./gradlew bundleRelease   # signed AAB: app/build/outputs/bundle/release/app-release.aab
./gradlew assembleRelease # signed APK for local release testing (1.8 MB)
```

The release build is minified with R8; `proguard-rules.pro` keeps JmDNS and
SLF4J intact. Play App Signing should be enabled when uploading the AAB.

Publishing steps (Play Console setup, Data safety, foreground-service
declaration with demo-video notes, closed-testing requirements for new personal
accounts) are in [`docs/play-store-listing.md`](docs/play-store-listing.md).

## Use

1. Open LanName. On first launch it generates and saves its own name from the
   device model plus a short stable code (for example `tecno-kg7n-5f2a.local`),
   then starts advertising it.
2. Use the switch to pause/resume, or add the **LanName** Quick Settings tile
   and tap it.
3. Tap the sliders icon for Settings: hostname, HTTP (on/off + port + TXT),
   SSH (on/off), SFTP (on/off), shared SSH/SFTP port, Wi-Fi/Ethernet-only,
   IPv6 (experimental), keep alive in sleep, start on boot. Every
   service/option has its own switch; Save re-registers immediately. All feature
   switches default: advertising on, HTTP on (port 80, `path=/`), SSH off,
   SFTP off, Wi-Fi/Ethernet-only on, IPv6 off, keep alive on, start on boot on.
4. Use the overflow menu for **Show QR code** and **Diagnostics**.

## Verify from another device on the same LAN

```bash
ping sonamsec.local
# or
nslookup sonamsec.local
```

`ping <name>.local` is reliable on Linux/macOS/Windows with Bonjour or an
mDNS-aware resolver. Plain `nslookup` only uses mDNS if the resolver forwards
`.local` to mDNS. On Linux:

```bash
avahi-resolve -n sonamsec.local
avahi-browse -rt _http._tcp
avahi-browse -rt _ssh._tcp        # when SSH is switched on
avahi-browse -rt _sftp-ssh._tcp   # when SFTP is switched on
```

Expected A record: the phone's LAN IPv4 address. Watch events with
`adb logcat -s MdnsService`.

## Permissions

- `INTERNET`, `ACCESS_NETWORK_STATE` — sockets and active-network lookup.
- `CHANGE_WIFI_MULTICAST_STATE` — `MulticastLock` for reliable mDNS receive.
- `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` — persistent local
  service advertisement; `specialUse` is declared with a Play justification.
- `POST_NOTIFICATIONS` — optional on Android 13+; advertising works without it.
- `RECEIVE_BOOT_COMPLETED` — optional start-on-boot toggle.
- `WAKE_LOCK` — partial wake lock for “Keep alive in sleep” and short heartbeat locks.
- `SCHEDULE_EXACT_ALARM` — optional 5-minute heartbeat; if Alarms & reminders
  access is not granted, the app falls back to `setAndAllowWhileIdle`.
- No root, no system permissions; `allowBackup=false`, backup rules exclude app
  data, cleartext traffic is disabled, PendingIntents are immutable.

## Security notes

- mDNS is unauthenticated: any device on the same network can see, spoof, or
  DoS the advertised records. Treat `.local` as discovery convenience, not as
  authentication; verify SSH host keys and use TLS/VPN for sensitive traffic.
- Android ID is read locally only to derive the 4-character default name
  suffix; it is not sent anywhere. The resulting hostname itself is broadcast
  on the LAN as usual.
- Do not put passwords, tokens, or serial numbers in TXT records.
- "Wi-Fi and Ethernet only" is on by default, pausing on mobile data/VPN.
- Android 17 (API 37) will require `ACCESS_LOCAL_NETWORK` for raw mDNS when
  targeting API 37; see Play notes.

## Background reliability

JmDNS reads `net.dns.ttl` once at startup; LanName sets it to 1800 seconds
(30 minutes). While advertising, the service holds a `MulticastLock` and, when
“Keep alive in sleep” is on, a `PARTIAL_WAKE_LOCK`. Some OEMs (verified on the
TECNO KG7n/Android 11 test phone) silently release app wake locks about
10–15 seconds after the screen turns off. To handle that, `HeartbeatReceiver`
wakes via `AlarmManager` every 5 minutes (Android may throttle allow-while-idle
alarms to about once per 9 minutes in idle/Doze) and sends a fresh mDNS
announcement containing the A, PTR, SRV, and TXT records. Other devices
therefore keep resolving from cache even while the phone CPU is asleep.

If your device’s battery saver still blocks alarms or networking, set LanName
to **Unrestricted** battery usage in system settings and keep Battery Saver
off. A client that has never cached `sonamsec.local` may wait until the next
heartbeat before its query is answered.

## Tested (TECNO KG7n, Android 11, Wi-Fi LAN)

- Debug and signed release builds advertise `sonamsec.local`; `ping` resolves
  to the phone and the foreground service survives screen-off.
- Fresh install, runtime rename, hostname reset, and settings save.
- HTTP switch/port 8080/TXT `path=/, version=1`; SSH and SFTP independent
  switches verified: SFTP-on-only registers `_http._tcp` + `_sftp-ssh._tcp`
  (Diagnostics shows no `_ssh._tcp`); both enabled earlier were shown by
  `avahi-browse` on port 22. Note: other devices may keep cached old records
  until TTL expiry after a service is switched off.
- QR dialog, Diagnostics screen and copy, Quick Settings tile add/click,
  network-loss recovery (Wi-Fi off → waiting → on → re-advertised), light/dark.
- Hardening verified on the release build: notification Copy uses the
  non-exported `CopyHostnameActivity` and copies correctly; external starts of
  CopyHostnameActivity/DiagnosticsActivity/MdnsService are denied; IPv6 is off
  by default (only IPv4 binds); LAN-only default is on; security notice and TXT
  warning visible in the UI.
- Background reliability verified: after screen-off the OEM released
  `LanName:mDNS` at ~10–15s. A manually triggered heartbeat on the debug build
  sent repeated A+PTR+SRV+TXT announcements while asleep. The signed release
  fired its 5-minute alarm heartbeat with `LanName:heartbeat` and re-announced
  all records while screen-off; `ping sonamsec.local` resolved after 5+ minutes.
  Android/OEM alarm throttling can widen later heartbeat windows, so the TTL is
  30 minutes.
- Signed, R8-minified release APK verified with `apksigner` and tested on the
  phone (JmDNS, ZXing QR, service restart all work).
- `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `bundleRelease` pass;
  `scripts/check_osv.py` reports no known direct-dependency vulnerabilities;
  Gradle verification metadata is enabled for clean/release builds.

## Known limitations

- IPv6 is experimental and off by default. Checked on the TECNO test phone:
  the IPv6 JmDNS instance bound, joined `ff02::fb` on wlan0, and logged AAAA
  announcements, but no IPv6 UDP multicast packets left the phone. Setting the
  scoped group `ff02::fb%wlan0`, `IPV6_MULTICAST_IF`, and `Network.bindSocket`
  did not change it; a raw IPv6 multicast test from the app also produced no
  packet on the LAN, while ICMPv6 ping did. Binding the socket to the interface
  (`SO_BINDTODEVICE`, what system `mdnsd` uses) failed with `EPERM` for this
  unprivileged app on the Android 11 kernel. IPv4 remains the reliable path.
- **Default network interface only** (Wi-Fi or Ethernet). Simultaneous
  multi-interface/hotspot advertising is not implemented.
- **Conflict handling** relies on JmDNS probing; the advertised name is read
  back after probing and shown if JmDNS renames it. A simple `avahi-publish`
  conflict test did not trigger a clean JmDNS probe conflict, so this path has
  not been proven end-to-end.
- The default hostname is generated on first launch as
  `<sanitized Build.MODEL>-<4 hex from Android ID>`; Settings reset returns to
  that generated name.
- Android 13+ runtime notification prompt and start-on-boot are implemented
  but could not be device-tested on the Android 11 phone.
- **Sleeping CPU / alarm throttling:** between heartbeats a deeply sleeping
  phone may not answer new queries immediately; it relies on caches kept fresh
  by the heartbeat (30-minute TTL). Aggressive battery savers or Doze can delay
  alarms up to ~9 minutes or block them; set LanName to Unrestricted battery
  usage if that happens.
- Some OEM Wi-Fi stacks, guest networks, or AP client isolation block multicast.
- LanName does not run an SSH, SFTP, or HTTP server; those records only help
  discovery of servers you already run.
- `nslookup` needs an mDNS-aware resolver; otherwise use `ping`.
- **Android 17 (API 37)**: before raising `targetSdk` to 37, declare and request
  the new `ACCESS_LOCAL_NETWORK` runtime permission; see Play notes.
