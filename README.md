# BarbWire

**System-wide DNS ad blocker for Android. No root. No subscription. Fully private.**

Blocks ads in every app on your phone — YouTube, Instagram, games, browsers — using a local VPN DNS filter. All filtering happens on-device. No data leaves your phone.

---

## How It Works

BarbWire creates a local VPN tunnel that intercepts DNS queries from all apps. When an app tries to load an ad domain (e.g. `ads.google.com`), BarbWire returns `NXDOMAIN` (domain not found) — the ad never loads. All other traffic passes through normally.

```
App → DNS query → BarbWire (local) → Blocked? → NXDOMAIN ✗
                                    → Allowed? → 1.1.1.1 → Internet ✓
```

---

## Features

- Blocks ads system-wide across all apps
- 500+ domains bundled, 100k+ after one-tap update
- Live counter: ads blocked this session
- No external server required
- No root required
- Auto-start on boot (optional)
- Kill switch: VPN permission auto-revokes if service crashes

---

## Install

1. Download the latest `BarbWire-vX.X.X.apk` from [Releases](../../releases)
2. On your phone: Settings → Security → **Install unknown apps** → enable for your browser/Files app
3. Open the downloaded APK and install
4. Open BarbWire → tap **Turn On**
5. Accept the VPN permission prompt
6. (Optional) tap **Update Blocklist** for the full 100k+ domain list

---

## Requirements

| Requirement | Value |
|---|---|
| Android version | 8.0+ (API 26+) |
| Permissions | VPN, Internet, Foreground Service |
| Root required | No |
| Internet for setup | Yes (for blocklist update) |

---

## Blocklist Sources

- **Bundled**: 500+ most common ad/tracking domains (always available offline)
- **Update**: [StevenBlack/hosts](https://github.com/StevenBlack/hosts) — 100,000+ domains (downloaded on demand)

---

## Build From Source

```bash
git clone https://github.com/ehansih/barbwire
cd barbwire
./gradlew assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

Requires Java 17+ and Android SDK.

---

## Architecture

```
MainActivity.kt         — UI, VPN permission flow, stats
AdBlockVpnService.kt    — Android VpnService, TUN interface, packet loop
DnsPacketProcessor.kt   — DNS packet parser, NXDOMAIN builder, IP/UDP wrapper
BlocklistManager.kt     — Domain blocklist, HashSet lookup, network updater
BootReceiver.kt         — Auto-start on device boot
```

---

## Privacy

- No network requests except DNS forwarding to `1.1.1.1` (Cloudflare)
- No analytics, no telemetry, no accounts
- All filtering is local and on-device
- Source code is fully open

---

## Version History

| Version | Changes |
|---|---|
| v1.0.0 | Initial release |

---

**Built by [@ehansih](https://github.com/ehansih)**
