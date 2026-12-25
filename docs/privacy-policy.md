# LanName Privacy Policy

Effective date: December 18, 2026

LanName is a local-network utility that advertises a hostname you choose (for
example `sonamsec.local`) on your local network using multicast DNS (mDNS).

## Data we collect

**None.** LanName has no accounts, analytics, advertising, crash reporting, or
telemetry. The app does not send information to the developer or to any server.

## Data processed on your device

- **Hostname and service settings** (hostname, ports, TXT records, feature
  toggles) are stored only in the app's private storage on your device.
- **Android ID** is read locally on first launch only to derive a short stable
  suffix for the automatically generated hostname. It is not transmitted to
  the developer or any server; the chosen hostname is broadcast on the LAN.
- **Local network information** (local IP addresses, interface name, and
  service status) is read on the device to run mDNS and is shown in the app's
  Diagnostics screen.
- **Recent events** are kept in memory only while the app process is running.

## Background heartbeat

While advertising, LanName keeps a Wi-Fi multicast lock, optionally a partial
CPU wake lock (“Keep alive in sleep”), and schedules a periodic alarm to refresh
its local mDNS announcements. This uses only the hostname, LAN IP, and service
records you configured; no information leaves your local network or is sent to
the developer.

## Local network broadcast

While advertising is enabled, LanName sends multicast DNS messages on your
local network containing the hostname and service records you configured (and
the device's local IP address), as required for other devices on that network
to reach it. These messages stay on the local network and are not sent to the
developer. Other devices on the same network can see them, so do not put
passwords, tokens, or other secrets in the hostname or TXT records.

You choose which records are published: HTTP, SSH, and SFTP each have an
independent on/off switch, and IPv6 is off by default. "Wi-Fi and Ethernet only"
is on by default and pauses advertising on mobile data and VPN networks.

## Permissions

- **Internet / network state / Wi-Fi multicast:** required to join multicast
  DNS and read the active network.
- **Foreground service:** keeps advertising active while the app is in the
  background or the screen is off.
- **Notifications:** optional; shows the ongoing status notification on
  Android 13 and newer.
- **Start on boot:** optional; resumes advertising after a restart if enabled.
- **Wake lock / exact alarms:** used only to keep local mDNS announcements
  refreshed while the screen is off; exact-alarm access is optional and
  requested through Android’s Alarms & reminders settings when available.
- LanName does **not** request location permission and does not read Wi-Fi SSID
  or BSSID names.

You can stop advertising at any time with the in-app switch, the notification
action, or the Quick Settings tile. Each service and option can be disabled
individually in Settings, including “Keep alive in sleep”. Clearing the app's
storage removes all saved settings.

## Contact

Use the developer contact email shown on LanName's Google Play store listing.
