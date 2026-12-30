# Goodmiles Cabin — Technical & Hardware Guide

This document lists the hardware and campervan components required or supported by **Goodmiles Cabin (`v2.0.0`)**, along with its Bluetooth/sensor protocols, network services, architecture, and developer build/test commands.

For an overview and quick start, see the [README](README.md) and the [Camp & Road-Trips Guide](docs/src/content/features/camp.mdx).

---

## Hardware & component requirements

### 1. Android display / head unit

| Requirement | Specification | Notes |
| --- | --- | --- |
| **Android version** | Android 10 (API 29) or later | Tested across Android 10 head units up to Android 16 (API 36). |
| **CPU architecture (ABI)** | 64-bit `arm64-v8a` or `x86_64` | Native Vulkan trip-flyover library ships for `arm64-v8a` / `x86_64`; devices without Vulkan 1.1 fall back gracefully to the 2D Compose renderer. |
| **WebView / GPU** | WebGL 2 support (Chrome 74+ WebView) | Required for the default OpenStreetMap (MapLibre GL) vector map. Google Maps raster mode works without WebGL. |
| **Device classes** | Aftermarket Android head units, CarPlay/AA AI boxes, or car-mounted smartphones | Adapts across 800 × 480 to 2000 × 1200 dp landscape and portrait screens. AI boxes typically launch it via their "boot-up app" setting. |
| **GPS receiver** | Built-in or external USB/BT GPS | Drives live map position, speed readout, trip distance, GPX recording, local weather/PM2.5, and parked-vs-moving gates. |
| **Bluetooth (BLE 4.0+)** | Optional (required for Camp devices) | Needed to connect to camping batteries/fridges and passively listen to BTHome v2 sensors. On Android 10–11, Android requires Location enabled for BLE scans and **Settings → Location → Background ranging** helps keep passive scans alive behind other apps. |
| **Accelerometer (tilt sensor)** | Optional (required for Van Leveler) | The compass leveler button appears automatically in Camp when the device exposes a gravity/accelerometer sensor. |

### 2. Compatible campervan devices & sensors (Camp cockpit)

Goodmiles Cabin is **strictly read-only** with every camping device — it never writes settings or alters BMS/fridge configuration.

| Category | Protocol / Interface | What Goodmiles Cabin Reads | Hardware Compatibility Notes |
| --- | --- | --- | --- |
| **House lithium battery (BMS)** | **JK BMS Bluetooth** (software version **6.0 or newer**) | State of charge (%), instantaneous power (W), pack voltage (V), temperature (°C), estimated time left / time to full, **projected charge by sunrise** while discharging, BMS fault flags | Connects over BLE GATT. Most JK BMS units allow one active BLE client at a time — close the vendor phone app before adding, or tap **Pause 15 min** in Camp to hand BLE back temporarily. |
| **External battery monitor (no BMS BLE)** | **BTHome v2** unencrypted passive BLE advertisements | Voltage (object `0x0C`), power (object `0x5C`), battery % (object `0x01`) | Works with any open BTHome v2 shunt/current transmitter; configure pack capacity (Ah) in the device dialog for runtime and sunrise charge projections. |
| **Compressor fridge / cool box** | BLE GATT service **`1234`** | Current cabin temp, target setpoint temp, power mode (Eco/Max), supply voltage (12 V / 24 V) | Standard Bluetooth service exposed by many 12 V / 24 V portable compressor fridges. Warns if temp stays > 5 °C above setpoint for 30 min without cooling or supply drops under threshold (12.0 V default, doubled on 24 V). |
| **Temperature & humidity sensors** | **BTHome v2** unencrypted passive BLE advertisements | Temperature, humidity, sensor battery % | Passive listen-only — requires **no pairing** and does not block the sensor's own app. Encryption must be disabled on the sensor. Supports indoor/outdoor roof badge and Android status-bar temperature icon. Compatible with off-the-shelf BTHome v2 sensors or popular BLE hygrometers flashed with open BTHome v2 firmware. |
| **Fresh & grey water tank sensors** | **BTHome v2** unencrypted passive BLE advertisements | Fresh water volume storage (object `0x55`, litres + % of configured tank size), grey tank moisture/full flag (object `0x20`), probe contradiction/problem flag (object `0x26`) | Passive listen-only; ideal for low-power ESP32 / nRF52 ultrasonic, pressure, or float-switch tank nodes broadcasting standard BTHome v2 payloads. |
| **Vehicle OBD2 telemetry** | Local Android `ContentProvider` via [**Goodmiles**](https://github.com/thawee/Goodmiles) | OBD connection status (`inactive`, `connecting`, `connected`, `lost`), coolant temp (°C), confirmed ATF temp (°C) | Requires Goodmiles `0.7.23-pilot` or later + an ELM327 adapter (Bluetooth Classic, bonded BLE, or Wi-Fi). See [Goodmiles Technical Guide](https://github.com/thawee/Goodmiles/blob/main/TECHNICAL.md). |

---

## Architecture & tech stack

- **Application ID:** `io.github.thawee.goodmiles.cabin` (`io.github.thawee.goodmiles.cabin.nightly` for nightly builds).
- **Internal Kotlin namespace:** Kept as `io.github.seijikohara.femto` so upstream Femto Car Launcher improvements can be merged cleanly without package-wide conflicts.
- **Language & UI:** Kotlin, Jetpack Compose Material 3 (`FemtoTheme` automotive overrides: ≥ 64 dp touch targets, ≥ 16 sp body floor), Kotlin Coroutines & StateFlow, Kotlinx Serialization.
- **Toolchains & SDKs:** JDK 25 toolchain (Java 11 bytecode target), `minSdk = 29` (Android 10), `targetSdk = 36`, `compileSdk = 37.1`, NDK `27.2.12479018` (native C++ / Vulkan 1.1 trip flythrough in `app/src/main/cpp/`).
- **Embedded live map (`webmap/`):** TypeScript + Vite + MapLibre GL JS targeting `chrome74` (stock Android 10 WebView), bundled into APK assets at build time via Gradle's `node-gradle` plugin.
- **Offline routing (`brouter/`):** Vendored BRouter engine (`:brouter` module) for on-device route computation in nightly builds.
- **Persistence & backup:**
  - Room database for local trip track history (GPX exportable, excluded from Android Auto Backup).
  - Jetpack DataStore for display settings, dock layout, saved places, camp links, checklist, persisted departure ticks, camp devices, and van leveler zero calibration.
  - Camp JSON backup (`goodmiles-cabin-camp-backup` v1) exports and restores links, checklist, devices, leveler zero, and camp spots via Android's file picker — and accepts legacy `femto-camp-backup` v1 files seamlessly.
- **Goodmiles companion handshake:**
  - Reads `content://apincer.android.dashboard.telemetry/v1/snapshot` locally.
  - Notifies Goodmiles in `MainActivity.onStart` / `onStop` via `ContentResolver.call(..., "launcher_foreground", "true" | "false", null)` so Goodmiles auto-hides its floating mini-dial over Goodmiles Cabin.
- **Phone Remote API (`CampRemoteServer.kt`):**
  - Temporary local-network HTTP server bound to the Wi-Fi/hotspot IPv4 interface while the **Phone remote** dialog is open, gated by an 80-bit random URL token and advertised over mDNS/NSD as `_goodmiles-cabin._tcp.` (`token` TXT attribute).
  - Serves an offline mobile web dashboard (`GET /<token>/`), live JSON status (`GET /<token>/api/status`), Camp backup download (`GET /<token>/api/backup`), and POST endpoints for checklist toggle (`/api/checklist`), camp links (`/api/link`), camp spots (`/api/spot`), GPX/KML uploads (`/api/places`), and backup restore (`/api/backup`).

---

## Network endpoints & privacy boundaries

All personal data (calendar, media, trip logs, saved places, camp devices, checklist, leveler zero, Goodmiles snapshots) stays on the device. Outgoing network calls are limited to:

| Feature | Default Endpoint | Notes |
| --- | --- | --- |
| **Weather forecast** | `https://api.met.no/` (MET Norway Locationforecast 2.0 complete) | Coordinates rounded to 4 decimals (~11 m grid); HTTP disk-cached; respects `Expires` & `429 Retry-After`. |
| **Air quality (PM2.5)** | `https://air-quality-api.open-meteo.com/v1/air-quality` | Coordinates rounded to 4 decimals; keyless CC BY 4.0; degrades silently to `null` offline. |
| **OpenStreetMap tiles** | `https://tiles.openfreemap.org` (+ `https://tiles.mapterhorn.com` when Terrain is enabled) | Keyless volunteer hosts; configurable in **Settings → Map → Tile host** or `local.properties`. |
| **Google Maps (optional)** | `https://maps.googleapis.com` | Inactive until you enter your own Google Maps Platform API key in **Settings → Map**. |
| **Google My Maps (optional)** | `https://www.google.com/maps/d/kml` | Fetches KML only for public My Maps links you add to Camp; cached offline on device. |
| **In-app updates** | `https://github.com/thawee/goodmiles-cabin/releases` | Checks `goodmiles-cabin-update.json` (size + SHA-256 verification before install). |

All default service URLs can be overridden at build time in `local.properties` (`WEATHER_BASE_URL`, `AIR_QUALITY_BASE_URL`, `MAP_TILE_HOST`, `GEOCODER_BASE_URL`, `UPDATE_FEED_BASE_URL`, etc.). See [`PRIVACY.md`](PRIVACY.md) for the complete disclosure.

---

## Build, test & release

### Prerequisites

- **JDK 25** (pinned in `gradle/gradle-daemon-jvm.properties`)
- Android SDK + NDK `27.2.12479018`
- Node.js & pnpm are provisioned automatically by Gradle for `webmap/`

### Common commands

```bash
# Build debug APK (app/build/outputs/apk/stable/debug/)
./gradlew assembleStableDebug

# Code style, Android Lint (warnings as errors), and full unit / i18n test suite
./gradlew spotlessCheck lint test

# Roborazzi screenshot regression verification (Camp / Dashboard / Settings)
./gradlew verifyRoborazziStableDebug

# Co-change rule check (enforces docs / settings / privacy / permission audit parity)
node scripts/check-co-changes.mjs --base origin/develop --head HEAD
```

### Docs website (`docs/`)

The Astro 7 + MDX project site lives under `docs/`:

```bash
pnpm --dir docs run check   # astro check + tsc + oxfmt + oxlint + vitest
pnpm --dir docs run build   # static build + dist link checker
```

### CI releases

Pushing a version tag (e.g. `v2.0.0`) triggers [`.github/workflows/tag-release.yml`](.github/workflows/tag-release.yml), which runs `spotlessCheck lint test`, signs the stable APK with repository signing secrets (`RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`), generates `goodmiles-cabin-update.json`, and publishes `goodmiles-cabin.apk` + the update manifest to GitHub Releases. See [`.github/RELEASING.md`](.github/RELEASING.md) and [`AGENTS.md`](AGENTS.md) for full contributor conventions.
