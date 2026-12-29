<div align="center">

<img src="logo.svg" alt="Goodmiles Cabin logo" width="128">

# Goodmiles Cabin

**A campervan & road-trip Android home launcher for in-car displays.**

[![CI](https://github.com/thawee/femto-car-launcher/actions/workflows/ci.yml/badge.svg)](https://github.com/thawee/femto-car-launcher/actions/workflows/ci.yml) [![Download APK](https://img.shields.io/badge/download-APK-3B82F6?logo=android&logoColor=white)](https://github.com/thawee/femto-car-launcher/releases/latest) [![Android 10+](https://img.shields.io/badge/Android-10%2B_(API_29)-3DDC84?logo=android&logoColor=white)](https://developer.android.com/about/versions/10)

</div>

Goodmiles Cabin replaces the Android home screen with a single fixed dashboard built for campervans, motorhomes, and long road trips. Designed for automotive viewing distances and touch accuracy, it combines a live map, driving data, weather, calendar, media control, an overnight **Camp** cockpit (Bluetooth batteries, compressor fridges, sensors, water tanks, van leveler, Night Clock, and offline camp maps), and live **Goodmiles** OBD2 integration on one screen.

Goodmiles Cabin targets three hardware classes: aftermarket CarPlay / Android Auto AI boxes that inject Android into a factory display, Android head units (aftermarket units installed in the dashboard), and car-mounted phones. On a phone the launcher also runs as a regular app; making it the default home screen stays optional. It supports Android 10 (API 29) and later. The OpenStreetMap backend requires WebGL 2. No single market is privileged: language, units, and locale-specific behavior adapt per device.

Originally forked from [Femto Car Launcher](https://github.com/seijikohara/femto-car-launcher) by Seiji Kohara under the Apache License 2.0.

<div align="center">

<img src="app/src/test/screenshots/dashboard-head-unit-853x512.png" alt="The dashboard on a head unit in the light theme: a map with the vehicle position marker, clock, calendar and weather cards, media controls, trip readout and the dock" width="820">

<img src="app/src/test/screenshots/dashboard-head-unit-853x512-dark.png" alt="The same dashboard in the dark theme, with the map switched to its dark style" width="820">

<sub>The dashboard on a head-unit display, light and dark. The map style follows the theme. These images are the project's own screenshot-test references. Continuous integration compares them with the current code on every pull request, so a mismatch blocks the merge. The map behind the interface is a still capture of the OpenStreetMap provider: the live map renders in a WebView, which the screenshot harness cannot run (see <a href="app/src/test/resources/README.md">app/src/test/resources</a>).</sub>

</div>

## Features

Each feature page in [`docs/src/content/features/`](docs/src/content/features/) covers the details, the settings behind it, and what happens when a permission or a data source is missing.

- **[Live map](docs/src/content/features/live-map.mdx).** The dashboard background is a map that fills the display, follows the vehicle, and keeps the direction of travel pointing up. OpenStreetMap data works without an account or a key; Google Maps is available with your own API key.
- **[Driving data and trips](docs/src/content/features/driving-data.mdx).** Current speed, trip distance, average speed, altitude, and the address of the current position in high-contrast numerals. The launcher records trips on the device, exports the track history as a GPS Exchange Format (GPX) file, and replays a trip as a three-dimensional flythrough.
- **[Glanceable panels](docs/src/content/features/panels.mdx).** Weather, calendar, now-playing controls for any media app, an optional video window, a **Goodmiles** OBD status card, a **Camp devices** card, a clock, and connectivity and battery status, as floating cards over the map.
- **[Apps and voice](docs/src/content/features/apps-and-voice.mdx).** A dock on any screen edge, a full-screen app panel with search and pinned apps, a destination panel with camping categories that hands places to your navigation app, and a microphone button for the device's assistant.
- **[Camp and road trips](docs/src/content/features/camp.mdx).** A parked-only overnight panel with Tonight weather and PM2.5 air quality (for your current spot or any saved camp spot), Bluetooth camping devices (JK BMS batteries with sunrise charge projection, compressor fridges, BTHome v2 temperature sensors and water tanks), offline Google My Maps spots, GPX/KML waypoint import, a persisted departure checklist, a calibrated van leveler, a dim Night Clock with one-tap Blackout mode and live device readings, and local Camp JSON backup.
- **[Automotive defaults and adjustments](docs/src/content/features/made-for-the-car.mdx).** Text and touch targets sized for the car by default, a layout anchored on the driver's side, landscape and portrait orientations, and settings for display size, colors, fonts, motion, and units. The launcher has no global driving lockout; a few features pause themselves while the vehicle moves.
- **[Privacy and data](docs/src/content/features/privacy.mdx).** No account, no advertising, and no analytics of its own. Calendar, media, camp, Goodmiles, and trip data stay on the device, and location leaves it only inside requests to the services you use.

Nightly builds also carry features that are still being checked on in-car hardware; at present, a route to a destination drawn on the launcher's own map and computed on the device, and saving map regions on the device.

## Road trip & weekend camping quick start

1. **Install Goodmiles Cabin** from the [latest release](https://github.com/thawee/femto-car-launcher/releases/latest) (and optionally [Goodmiles](https://github.com/thawee/Goodmiles/releases/latest) for live OBD2 engine readings).
2. **Enable the Goodmiles card** under **Settings → Panels → Goodmiles**. Goodmiles automatically hides its floating dial while Goodmiles Cabin is in front and shows it again over Maps and other apps.
3. **Open Camp from the dock** while parked: tap **Add device** for your Bluetooth camping battery, fridge, temperature sensor, or water tank (close the device's own phone app first).
4. **Load your camp spots**: tap the pencil in **Camp** to import a `.gpx` or `.kml` file, or share a public Google My Maps link to **Add to Camp** for an offline spot list. Tap **Here** in **Tonight** to check overnight weather at any saved spot before you drive.
5. **Calibrate once & back up**: tap the compass icon on flat ground to zero the van leveler, and use **Export backup** in **Camp** edit mode to save a local JSON backup (legacy Femto camp backups import seamlessly too).

## Documentation

- **[Install guide](docs/src/content/pages/install.mdx)**: downloading a build, making the launcher the home screen, the update flow, the optional Google Maps provider, and building from source.
- **[Settings reference](docs/src/content/pages/settings.mdx)**: every Settings row, its choices, and its default value.
- **[Camp and road trips guide](docs/src/content/features/camp.mdx)**: full walkthrough of camping devices, destination weather, offline maps, leveler, Night Clock, and backups.
- **[Privacy Policy](PRIVACY.md)** and **[Terms of Service](TERMS.md)**: what the app does with data, and the terms of use. Both are also reachable in the app.

## Installation

Download the signed `goodmiles-cabin.apk` from the [latest release](https://github.com/thawee/femto-car-launcher/releases/latest). Open the APK on the device or install it from a computer using `adb install -r goodmiles-cabin.apk`. The app checks this repository's releases for updates.

## Building from source

The build needs a Java Development Kit (JDK) 25, the Android software development kit (SDK), and an Android 10+ device or emulator. The Gradle build provisions Node.js and pnpm on demand for the bundled map page.

```bash
./gradlew assembleStableDebug   # debug APK at app/build/outputs/apk/stable/debug/
./gradlew test lint             # unit tests and Android Lint
```

[`CONTRIBUTING.md`](CONTRIBUTING.md) explains how to report bugs, propose features, and submit changes; the coding rules and verification commands live in [`AGENTS.md`](AGENTS.md) and `.claude/rules/`.

## License

Goodmiles Cabin is licensed under the Apache License, Version 2.0 ([`LICENSE`](LICENSE)), originally forked from [Femto Car Launcher](https://github.com/seijikohara/femto-car-launcher). Bundled third-party components keep their own licenses, listed in the app under **Settings → System → Open source licenses**.
