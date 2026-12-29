<p align="center">
  <img src="images/icon.png" width="112" alt="SSTPWhale Icon" />
</p>

<h1 align="center">SSTPWhale</h1>

<p align="center">
  A modern <strong>Material 3 Expressive</strong> Android MS-SSTP VPN client built with Jetpack Compose,<br/>
  forked and modernized from <a href="https://github.com/kittoku/Open-SSTP-Client">Open-SSTP-Client</a>.
</p>

<p align="center">
  <img src="images/screenshot_home.png" width="23%" alt="Home Screen" />
  <img src="images/screenshot_profiles.png" width="23%" alt="Profiles Screen" />
  <img src="images/screenshot_settings.png" width="23%" alt="Settings Screen" />
  <img src="images/screenshot_log_viewer.png" width="23%" alt="In-App Session Log Viewer" />
</p>

---

## Highlights & Improvements

- **Dual Protocol: MS-SSTP + WireGuard / AmneziaWG**
  - Dedicated **WireGuard** tab alongside **SSTP** in the floating navigation bar.
  - Import standard **WireGuard** and **AmneziaWG** (`.conf`, including `Jc`/`Jmin`/`Jmax`/`S1`–`S4`/`H1`–`H4`/`I1`–`I5` obfuscation parameters) via file picker or paste editor, with live validation, multi-tunnel switching, handshake tracking, live download/upload speeds, persistent status notification, and automatic handoff with SSTP.
- **Material 3 Expressive UI (Jetpack Compose + Material 3 1.5.0)**
  - Uses `MaterialExpressiveTheme` with `MotionScheme.expressive()` spring animations, `SegmentedListItem` cards, shape-morphing `ToggleButton`, `LoadingIndicator`, and `LinearWavyProgressIndicator`.
  - **Dynamic Color (Material You)** on Android 12+ with an expressive Teal & Coral tonal palette fallback, plus an Android 13+ monochrome themed adaptive icon.
  - **Organized Settings Hub & Submenus**: All configuration options are cleanly grouped into 5 drill-down submenus (*TLS & Security*, *HTTP Proxy*, *PPP & Protocol*, *DNS & Routing*, and *Reconnection & Diagnostics*) with live active-parameter summaries and animated Material 3 Expressive transitions.
  - **English & Russian Localization**: Full English and Russian UI + notification translations with an in-app language switcher (**Settings → App & Updates → Language**: *System default* / *English* / *Русский*) synced with Android 13+ per-app language settings.
  - **Android Backup & Restore**: Enabled (`android:allowBackup="true"`) so saved VPN profiles and settings can be backed up and restored across devices.
  - **Auto-hiding floating navigation bar** (`HorizontalFloatingToolbar`) that hides while scrolling (and inside Settings submenus) and smoothly springs back when you stop.
- **Adjustment of TCP MSS & MTU Presets**
  - Bidirectional TCP `SYN` / `SYN-ACK` MSS clamping for both IPv4 (`MTU − 40`) and IPv6 (`MTU − 60`) with RFC 1624 incremental checksum recalculation.
  - One-tap MTU presets (`1280`, `1360`, `1400`, `1440`, `1500`) alongside custom input.
- **Configurable SSL Timeout & Hardened TLS Handshake**
  - Configurable **SSL Timeout** (`1–300s`) under **Settings → TLS & Security**, applied to both TCP connect and TLS/HTTP handshake.
  - Multi-IP DNS resolution with IPv4-first fallback, explicit SNI for domain hostnames, dynamic `SSLEngine` buffer sizing, and full `NEED_TASK`/`FINISHED` handshake handling.
- **Built-In Live Session Log Viewer**
  - Live monospace log preview card on **Home** and full-screen **Session Log** viewer with search, **Errors only**, **Auto-scroll**, **Copy**, and **Clear**—no external folder required (optional `.txt` file export still supported).
- **Persistent Status Notification & Silent Alerts**
  - Ongoing foreground notification displays live connection status (`Connecting…` / `Connected • host`), live download/upload speeds (`↓` / `↑`), transferred totals, a running session timer, and a quick **Disconnect** action.
  - Connection error and reconnect notifications are completely silent and automatically dismiss once the tunnel reconnects.
- **Built-In GitHub Auto-Updater**
  - Checks [GitHub Releases](https://github.com/PatheticNeatness/SSTPWhale/releases) automatically on startup and on demand under **Settings → Updates & Maintenance**, with HTTPS-enforced APK download, package verification, progress indicator, and one-tap install.
- **Full SSTP Feature Parity**
  - SoftEther / VPN Azure / MikroTik / Windows RRAS SSTP support, PAP / MS-CHAPv2 / EAP-MSCHAPv2, HTTP Proxy, Custom SNI, Custom CA certificates, Cipher Suite picker with search, Split Tunneling (Allowed/Disallowed Apps with search), Auto-Reconnect, Quick Settings Tile, and JSON Profile Import/Export.

---

## Building from Source

### Requirements
- Android Studio (or Gradle 9.7+) with **JDK 21**
- **Android SDK 37.1** (`compileSdk 37.1`, `targetSdk 36`, `minSdk 24`)

### Build Commands
```bash
# Debug APK
./gradlew assembleDebug

# Minified Release APK
./gradlew assembleRelease
```

To sign release builds locally, create a gitignored `keystore.properties` file in the project root:
```properties
storeFile=/path/to/your-release-keystore.jks
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

---

## Attribution & License

SSTPWhale is based on [kittoku/Open-SSTP-Client](https://github.com/kittoku/Open-SSTP-Client).  
Licensed under the [MIT License](LICENSE). Use at your own risk.
