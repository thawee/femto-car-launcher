<div align="center">

<img src="logo.svg" alt="Goodmiles Cabin logo" width="120">

# Goodmiles Cabin

**The open-source Android cockpit for campervans, motorhomes, and long road trips.**

[![CI](https://github.com/thawee/goodmiles-cabin/actions/workflows/ci.yml/badge.svg)](https://github.com/thawee/goodmiles-cabin/actions/workflows/ci.yml) [![Download APK](https://img.shields.io/badge/Download-Latest_APK-2a5db0?logo=android&logoColor=white)](https://github.com/thawee/goodmiles-cabin/releases/latest) [![Camp Guide](https://img.shields.io/badge/Read-Camp_Guide-0f766e)](docs/src/content/features/camp.mdx) [![Hardware & Tech](https://img.shields.io/badge/Hardware_%26_Tech-TECHNICAL.md-475569)](TECHNICAL.md) [![Android 10+](https://img.shields.io/badge/Android-10%2B_(API_29)-3DDC84?logo=android&logoColor=white)](TECHNICAL.md#hardware--component-requirements)

*Part of the **Goodmiles Campervan Suite** — pairs seamlessly with [**Goodmiles**](https://github.com/thawee/Goodmiles) for live OBD2 engine monitoring.*

</div>

---

[![Goodmiles Cabin overview: live map dashboard, Camp off-grid cockpit, BTHome sensors, Night Clock with Blackout, and Goodmiles OBD integration](infographic/goodmiles-cabin-features.png)](docs/src/content/features/camp.mdx)

---

## Designed for the highway by day and off-grid camp by night

Most car launchers only think about the commute. **Goodmiles Cabin** replaces your Android head unit's home screen with one calm, automotive-grade dashboard built for road trips and overnight camping — with **no account, no ads, no subscriptions, and zero telemetry**.

### On the road
- **Live full-screen map without an API key.** Heading-up OpenStreetMap background (with 3D buildings, optional terrain, and day/night themes) works out of the box; Google Maps is also supported with your own key. Nightly builds add on-device offline routing and saved map regions.
- **Glanceable driving cards.** Large, high-contrast speed, trip distance, average speed, altitude, current address, weather + **PM2.5 air quality**, calendar, now-playing media controls, a built-in player for the music server on your phone, and a **3D trip flythrough** replay with GPX export.
- **Automotive ergonomics by default.** Minimum 64 dp touch targets, 16 sp readable body text, left- and right-hand drive layouts, landscape and portrait support, 16 languages (including Thai and RTL Arabic), and Android 10–16 compatibility.

### At camp (parked-only cockpit)
- **House power & fridge at a glance.** Reads **JK BMS** lithium batteries over Bluetooth (charge %, power, voltage, temperature, time remaining, and **projected charge by sunrise** while discharging overnight) and **Bluetooth compressor fridges** (current temp, setpoint, power mode, supply voltage) — plus a one-tap **Pause 15 min** button in the header whenever you need the manufacturer's phone app.
- **Passive BTHome v2 sensors & water tanks.** Listens to indoor/outdoor temperature & humidity sensors (with optional Android status-bar temperature icon) and fresh/grey water tank sensors with zero Bluetooth pairing required.
- **Tonight weather & PM2.5 — here or at your destination.** Check tonight's low temperature, rain start time, peak wind, sunset, sunrise, and **PM2.5 air quality** for your current location or **any saved camp spot** before you drive there.
- **Offline camp spots & maps.** Save campsites, water, dump points, cooking gas, and laundry spots; bulk-import **GPX or KML** waypoint files; or link a public **Google My Maps** map for automatic offline sync.
- **Van leveler, departure checklist & Night Clock.** Calibrate the pitch-and-roll **van leveler** once on flat ground; tick off your **Before leaving** checklist (ticks survive head-unit restarts and auto-clear at the next camp); use the completion count and **Return to drive** action to leave Camp when your checks are done; and switch to the dim red **Night Clock** with live device readings and one-tap pure-black **Blackout** mode so alarms stay awake with zero cabin glare.
- **Local JSON backup & Phone Remote.** Export and restore your camp links, checklist, devices, spots, and leveler calibration to a USB stick or local storage (also imports legacy Femto camp backups), or tap the **Phone Remote** icon in the Camp header to monitor live power, fridge, sensors, Tonight weather + PM2.5, and the **Van Leveler** from your phone browser or [**Goodmiles Roam**](https://github.com/thawee/goodmiles-roam) over your van's Wi-Fi/hotspot. Phone Remote stays available when you close Camp, open another dashboard panel, or use Night Clock, until you stop it. Missing sensor readings are marked unavailable rather than healthy.

---

## Real screenshots

<table>
  <tr>
    <td align="center" width="50%">
      <img src="app/src/test/screenshots/dashboard-head-unit-853x512-camp-devices-dark.png" alt="Goodmiles Cabin dark dashboard with Goodmiles OBD card and Camp device warnings" width="100%" /><br/>
      <b>Dark dashboard</b> — Live map, Goodmiles OBD card, Camp alerts &amp; media
    </td>
    <td align="center" width="50%">
      <img src="app/src/test/screenshots/dashboard-head-unit-853x512.png" alt="Goodmiles Cabin light dashboard on head unit" width="100%" /><br/>
      <b>Day dashboard</b> — High-contrast speed, weather, calendar &amp; dock
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="app/src/test/screenshots/camp-panel-mainstream-1280x720-devices.png" alt="Camp panel with Tonight weather, JK BMS battery, compressor fridge, and Before leaving checklist" width="100%" /><br/>
      <b>Camp cockpit</b> — Tonight forecast, power, fridge, links &amp; checklist
    </td>
    <td align="center" width="50%">
      <img src="app/src/test/screenshots/camp-panel-mainstream-1280x720-sensors.png" alt="Camp panel with indoor and outdoor BTHome temperature sensors and fresh and grey water tanks" width="100%" /><br/>
      <b>Sensors &amp; water tanks</b> — Indoor/outdoor temp, fresh water &amp; grey tank alerts
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="app/src/test/screenshots/camp-night-clock-mainstream-1280x720.png" alt="Dim red Night Clock with one-tap Blackout button" width="100%" /><br/>
      <b>Night Clock &amp; Blackout</b> — Night-vision red clock + zero-glare Blackout mode
    </td>
    <td align="center" width="50%">
      <img src="app/src/test/screenshots/camp-panel-portrait-412x915.png" alt="Camp panel on a portrait car-mounted phone" width="46%" /><br/>
      <b>Phone mount ready</b> — Adapts cleanly from wide head units to portrait phones
    </td>
  </tr>
</table>

<sub>All screenshots above are generated directly from the project's automated screenshot regression suite.</sub>

---

## Better together: pair with Goodmiles (OBD2)

Install [**Goodmiles**](https://github.com/thawee/Goodmiles) alongside **Goodmiles Cabin** for a complete vehicle + campervan head-unit system:

1. Turn on **Settings → Panels → Goodmiles** in Goodmiles Cabin to see live OBD2 connection status and coolant temperature directly on the home screen.
2. Goodmiles automatically hides its floating speed dial while Goodmiles Cabin is in front, and pops it back over Google Maps or video when you switch apps.
3. Tap the vehicle card for engine readings, fault codes and service reminders. **Engine** opens full gauges. While parked, **Fuel**, **Maintenance** and **Connection** open the corresponding Goodmiles screens, even with OBD inactive. Goodmiles keeps your records and manages the adapter.
4. In **Settings → Updates**, tap **Check for updates** to check both installed apps. Tap **Goodmiles** to use its updater, or **Diagnostics → System health** to review the apps together. Each app installs separately.

---

## Quick start (5 minutes while parked)

1. **Install the APK:** download `goodmiles-cabin.apk` from the [latest release](https://github.com/thawee/goodmiles-cabin/releases/latest) (or run `adb install -r goodmiles-cabin.apk`) and set Goodmiles Cabin as your home app (or boot-up app on an AI box).
2. **Optional — pair with Goodmiles:** install [Goodmiles](https://github.com/thawee/Goodmiles/releases/latest) and enable **Settings → Panels → Goodmiles**.
3. **Add your camp devices:** open **Camp** from the dock while parked, close each device's own phone app first, and tap **Add device** to detect your battery, fridge, temperature sensor, or water tank automatically.
4. **Load your camp spots:** tap the pencil in **Camp** to import a `.gpx` or `.kml` file, or share a public Google My Maps link to **Add to Camp** for offline access. Tap **Here** in **Tonight** to check overnight weather and PM2.5 at any saved spot.
5. **Calibrate & back up:** tap the compass icon on flat ground to zero the van leveler, and tap **Export backup** in edit mode to save a local JSON backup.

---

## Check system health while parked

Open **Settings → System → Diagnostics**, tap **Refresh**, then use the copy button next to **System health** for a short report. The full **Copy report** includes device details and logs. The short report contains only the Cabin version, status and measurements.

Cabin measures activity creation until the splash screen is ready to clear. On Android 11 or later it also checks the last eight recorded exits for crashes, hangs and low-memory kills. MusicMate counts playback errors and buffering after playback starts, excluding initial loading and seeks. Save a copy before restarting Cabin because playback counters reset with the process.

Goodmiles adds connection status and available recovery measurements. Roam can send pending, save failure and crash counts on its existing paired status request. Refresh to see the latest sample. A report older than one minute, a disconnected phone or an older app can leave measurements unavailable.

## Switch music players

On the stable Cabin dashboard, tap **MusicMate** or **YT Music** on the music card. Cabin highlights the selection and remembers it after restart. YouTube Music must be installed. Choosing another installed player from the parked menu replaces the YT Music shortcut while that player is selected.

The music dock opens the selected player. Launching an external player pauses MusicMate. Switching back resumes the current MusicMate queue or tries the last saved track. External playback controls and automatic pausing depend on the selected app accepting an Android media browser connection. External apps can open over the map.

MusicMate retries short network interruptions and temporary server errors on the same track. If the hotspot is down, the last network retry waits up to 30 seconds for a local connection. Pausing or switching players cancels recovery. After a longer outage, tap Play to reconnect.

While parked, tap **•••** on the music card or long-press the music dock to choose another app or edit Cabin settings. When Cabin detects motion, the library and music settings close and the upcoming queue is hidden. The player shortcuts and available playback controls stay on the dashboard.

## Control MusicMate from an iPad

1. Connect the head unit, MusicMate server and iPad to the same trusted Wi-Fi network. The hotspot must allow devices to communicate and multicast discovery.
2. While parked, tap **•••** on the music card and choose **Goodmiles Cabin**. Set a nickname (up to 40 characters, default **Campervan**), enable **Receive music over DLNA** and save.
3. In a UPnP/DLNA controller on the iPad, select MusicMate as the library and the Cabin nickname as the renderer. Choose a track and press Play. This uses DLNA, so it won't appear in the AirPlay picker.

Cabin accepts HTTP audio links with a numeric IPv4 address on the same subnet. Artwork must come from the same host. Remote playback can switch the dashboard from YouTube Music to MusicMate. Turn off automatic switching to require selecting MusicMate first. Optional remote volume changes only MusicMate playback.

Receiving and remote volume start off. DLNA has no PIN. Anyone on that subnet can control playback while receiving is enabled. The setting persists across Wi-Fi networks, so turn it off before joining a shared network.

## Documentation & hardware

- **[Technical & Hardware Guide](TECHNICAL.md)** — compatible head units, JK BMS batteries, Bluetooth fridges, BTHome v2 temp & water tank sensors, architecture, and build/test commands.
- **[Camp & Road-Trips Guide](docs/src/content/features/camp.mdx)** — full walkthrough of camping devices, destination weather & PM2.5, offline maps, leveler, Night Clock, and backups.
- **[Feature Guides](docs/src/content/features/)** — [Live map](docs/src/content/features/live-map.mdx) · [Driving data & trips](docs/src/content/features/driving-data.mdx) · [Glanceable panels](docs/src/content/features/panels.mdx) · [Apps & voice](docs/src/content/features/apps-and-voice.mdx) · [Automotive defaults](docs/src/content/features/made-for-the-car.mdx) · [Privacy & data](docs/src/content/features/privacy.mdx).
- **[Install Guide](docs/src/content/pages/install.mdx)** · **[Settings Reference](docs/src/content/pages/settings.mdx)** · **[Privacy Policy](PRIVACY.md)** · **[Terms of Service](TERMS.md)**.

---

## License & attribution

Goodmiles Cabin is open source under the Apache License, Version 2.0 ([`LICENSE`](LICENSE)), originally forked from [Femto Car Launcher](https://github.com/seijikohara/femto-car-launcher) by Seiji Kohara. Bundled third-party components keep their own licenses, viewable in the app under **Settings → System → Open source licenses**.
