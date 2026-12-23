<p align="center">
  <img src="assets/rear_charge_icon.png" width="88" alt="Rear Charge icon">
</p>

<h1 align="center">Rear Charge · 背屏充电</h1>

<p align="center"><a href="README.md">简体中文</a> | <strong>English</strong></p>

<p align="center">Turn the rear display on your Xiaomi phone into a customizable charging dashboard.</p>

<p align="center">Rootless Shizuku · Direct Root access · LSPosed · Camera rings · Temperature alerts</p>

<p align="center">
  <a href="#version-history">Version history</a> ·
  <a href="#previews">Previews</a> ·
  <a href="#installation-and-use">Installation</a> ·
  <a href="docs/BUILDING.md">Build guide (中文)</a> ·
  <a href="docs/UPSTREAM.md">Project origins (中文)</a>
</p>

**Rear Charge** is an Android charging app derived from MRSS's rear-display controls. It provides its own main-screen battery dashboard and rear-display charging page. Connecting a charger triggers the page; disconnecting closes it. With the keep-on option enabled, the app maintains or restores the rear charging page when the front screen is locked.

The current stable release is **1.3.8 (version code 2026)**. [Download the ARM64 APK](https://github.com/NiToot/RearCharge/releases/download/v1.3.8/RearCharge-1.3.8-arm64.apk) · [Release notes (中文)](docs/RearCharge-1.3.8-更新说明.md) · [Control options (中文)](docs/RearCharge-1.3.8-背屏控制方式.md)

Rear Charge targets Xiaomi 17 and 18 series phones with a rear display. Camera ring positions use the Xiaomi 17 Pro as a reference. You can fine-tune them directly on the rear display of other models. Display behavior and lock-screen recovery depend on the model, firmware and background settings.

## Version history

### [v1.3.8](https://github.com/NiToot/RearCharge/releases/tag/v1.3.8) · Rear-screen ring alignment and three control options

One APK supports Shizuku, direct Root access and a built-in LSPosed module. Move both camera rings together or adjust each position and radius on the rear display. This release adds timer presets and charging-page entry and exit animations. It fixes water and ring color saving and preserves timer state when the service restarts.

### [v1.3.7](https://github.com/NiToot/RearCharge/releases/tag/v1.3.7) · Rear display controls and effects

Adds a display timer and independent cover detection. An expired timer keeps the display off after uncovering. Optional water level and camera rings show battery level, temperature, and live power. The About screen can save WeChat or Alipay support QR codes.

### [v1.3.6](https://github.com/NiToot/RearCharge/releases/tag/v1.3.6) · Lock-screen recovery

Improves rear-display recovery after reconnecting while locked and fixes brief-display timing and retries when monitoring has stopped. The dashboard now shows actual display status and offers Retry and app settings shortcuts.

### [v1.3.5](https://github.com/NiToot/RearCharge/releases/tag/v1.3.5) · Adaptive chart preview

Embeds the power chart below the live wattage and scales it to valid samples from the last two minutes. Missing samples break the line, and stable readings stay flat.

### [v1.3.4](https://github.com/NiToot/RearCharge/releases/tag/v1.3.4) · Rear charging preview

Adds rootless plug-in display and unplug dismissal through Shizuku, with three single-page layouts, custom RGB colors, battery-side power, estimated charging time, and temperature alerts.

## Previews

The app renders these previews with demo data. The rear display effects preview uses the Xiaomi 17 Pro camera positions. The shared examples show the Chinese UI, including some 1.3.7 screens.

### Water level and camera rings

![Rear charging readings overlaid with blue water and two camera rings](docs/images/rear-effects-1.3.7.png)

### Display timer and cover detection

<p align="center"><img src="docs/images/rear-controls-1.3.7.png" width="370" alt="The cover detection switch and countdown in the main dashboard"></p>

| Power trend and temperature alert | Battery ring |
| --- | --- |
| ![The status and temperature turn orange when the battery is hot](docs/images/rear-temperature.png) | ![Battery ring with charging information on a single page](docs/images/rear-ring.png) |

### Main-screen battery dashboard

<p align="center"><img src="docs/images/dashboard.png" width="340" alt="Main-screen battery dashboard with demo data"></p>

## Features

| Feature | Behavior |
| --- | --- |
| Show on charger connection | Controls the rear display using the selected method. Disconnecting closes the charging page and resets session statistics |
| Keep on while charging | Reuses a prepared rear task to attempt recovery after locking; after bounded retries, waits for system events instead of continuously waking the device. With this option off, shows the page for about 8 seconds |
| Display timer | Choose 5, 10, 15, 20, 30, 45 or 60 minutes, type a duration or adjust it in one-minute steps. Saving a default only stores the duration. Start the timer separately while charging |
| Cover detection | On devices with a rear proximity sensor, independently pause while covered and resume when uncovered during charging. Off by default. An expired timer takes priority |
| Runtime status | The dashboard shows the connection status and rear page visibility separately. Check the connection, retry the display or open app settings |
| Single-page readings | Power, battery level, temperature, current, voltage, peak power, 3-second average, elapsed charging time and time to full |
| Selectable layouts | Power trend and battery ring. Upgrades preserve a previously selected large-text layout until the user switches |
| Rear-screen effects | Enable full-screen water level and camera rings independently. Water follows charge level and tilt, with gentle ripples at rest. Both effects have customizable colors and controls for restoring their defaults |
| Ring alignment | Enable camera rings under rear display appearance and select **Ring alignment**. Tap or hold the arrows on the rear display to move both rings, or adjust each ring's position and radius separately. Tap **Apply** to save |
| Customization | Visible readings, font size, instantaneous / 3-second / 5-second power, and RGB / HEX colors; settings are saved separately for each preset |
| Power chart | Two-minute curve embedded beneath the wattage, with adaptive scaling, subtle fill and an endpoint marker; no axis labels or grid, and missing samples break the line |
| Time to full | Uses a valid system estimate first; otherwise estimates from battery-level growth during the current session and labels the source |
| Temperature alerts | Coordinated rear-display, main-screen and system notification alerts, with an adjustable threshold and notification test |
| Support RearCharge | Open About from the dashboard to switch between WeChat and Alipay, then save the selected original QR image |

The main screen focuses on battery features. Upstream app launching on the rear display, DPI controls, screen recording and notification forwarding are not part of this app's user flow. Some underlying upstream code remains in the repository for traceability.

## Installation and use

GitLab mirror: [yodo.nitoot/RearCharge](https://gitlab.com/yodo.nitoot/RearCharge), with [releases and APK downloads](https://gitlab.com/yodo.nitoot/RearCharge/-/releases). [GitHub Actions](https://github.com/NiToot/RearCharge/actions/workflows/sync-gitlab.yml) synchronizes source, tags and release attachments one way. See the [sync guide](docs/GITLAB_SYNC.md#english) for triggers, credentials and limitations.

Download `RearCharge-1.3.8-arm64.apk`, the source archive and verification records from the [1.3.8 stable release](https://github.com/NiToot/RearCharge/releases/tag/v1.3.8). Install over an earlier release with the same signature to keep your settings. You can also [build from source (中文)](docs/BUILDING.md).

All three options use the same APK. Choose one under **Rear display control** on the dashboard. A switch takes effect once the connection check and save both succeed. If the switch fails, the current working connection stays active.

| Method | First-time setup |
| --- | --- |
| Shizuku (default, root optional) | Install and start [Shizuku](https://github.com/RikkaApps/Shizuku), then tap **Request Shizuku access** on the dashboard |
| Direct Root access | On a rooted device, tap **Request Root access** and approve in the root manager. Request access again if the connection drops |
| LSPosed | Requires Android 14 or later and a framework supporting modern Xposed API 101. Disable the old standalone module if present. Enable the built-in **Rear Charge** module and select only **Rear Screen Center** (`com.xiaomi.subscreencenter`) in its scope. Reboot the phone and tap **Check module and switch** |

Direct Root access and LSPosed work without Shizuku. The APK already includes the LSPosed module. See the [setup and troubleshooting guide (中文)](docs/RearCharge-1.3.8-背屏控制方式.md).

1. In system app settings, allow lock-screen display and set battery policy to unrestricted. Check background pop-ups and autostart. Enable automatic display on charger connection (「插电自动显示」). To keep the rear page visible after locking the front screen, also enable keep-on while charging (「充电期间常亮」).
2. Use the rear display controls to set a timer or enable cover detection. Open rear display appearance (「背屏外观」) to change the layout or add either effect. Tap **Apply** after changing colors or restoring their defaults.
3. Connect a charger and check the readings. Lock the front screen and confirm that the rear display keeps updating. Disconnect the charger and confirm that the page closes. If you also use the original MRSS, disable its charging animation to avoid competing for the display.
4. After rebooting the phone, restart Shizuku if you use that method. For other methods, check the connection on the dashboard.

After a reboot, force stop or system removal of the rear task, unlock and reopen the app to prepare it again. A persistent notification alone does not mean the rear page is visible; check the dashboard status and retry. Recovery yields to other rear-display apps.

The chart's vertical scale changes automatically; use the numeric wattage to compare absolute power. Stable readings are not turned into artificial swings.

## Understanding the readings

- **Power is measured at the battery.** It is calculated from system current and voltage and displayed as a magnitude, not charger input power. Charging status comes from the system state, so a negative current reported by a vendor is not automatically treated as discharging.
- **Calibration affects the display only.** The default multiplier is 1.00. Cell count is a manual note; the app does not multiply by it or guess it from the device model.
- **Time estimates identify their source.** A valid system value is labeled as a system estimate; the fallback is labeled as an app estimate. Insufficient samples show a learning state rather than an invented minute count. The fallback needs at least two percentage points of growth after a complete percentage boundary, observed over at least 60 seconds.
- **Temperature means battery temperature.** The default alert triggers after 10 seconds at or above 45°C. The threshold is adjustable from 35–60°C. The alert clears after 30 seconds at least 2°C below the threshold. Alerts do not change system thermal controls or automatically disconnect charging.
- Readings may be unavailable if the system does not expose the required data. Denying notification permission or having the monitoring service stopped by the system affects notifications and background behavior.

## Development and testing

Verified toolchain: Flutter **3.32.8**, Dart **3.8.1**, JDK **17**, Android SDK **35** and NDK **27.0.12077973**. See the [build guide (中文)](docs/BUILDING.md) for setup, signing and preview generation.

```sh
flutter pub get --enforce-lockfile
flutter analyze --no-pub
flutter test --no-pub
pwsh -File scripts/Test-Core.ps1
flutter build apk --release --split-per-abi --target-platform android-arm64 --no-pub
```

In Windows PowerShell, you can run `./scripts/Test-Core.ps1` directly. The APK is written to `build/app/outputs/flutter-apk/app-arm64-v8a-release.apk`.

The release verification attachment includes SHA-256 checksums. See [GitHub Actions](https://github.com/NiToot/RearCharge/actions/workflows/build.yml) for automated tests and builds, and the [control options guide (中文)](docs/RearCharge-1.3.8-背屏控制方式.md#真机验收要点) for device test steps. Earlier results remain in the [1.3.7 user guide (中文)](docs/RearCharge-1.3.7-使用说明.md) and [1.3.4 validation record (中文)](docs/charging-1.3.4-validation.md).

```text
lib/                        Main dashboard, appearance settings and previews
android/app/src/main/        Native rear display, control switching and battery sessions
android/lsp/                 Built-in LSPosed module and compile-time API
android/rear-api/            Communication interfaces for the app and module
assets/                     App icon
scripts/                    Local build and Java tests
test/                       Flutter tests
tests/                      Java logic tests and Android stubs
docs/                       Usage, build, origins, licenses and validation
docs/images/                Shared preview images for both README languages
.github/                    GitHub Actions and contribution guide
README.md / README.en.md    Chinese / English project entry points
```

The detailed usage, build, origins, validation and contribution guides are currently in Chinese. Both README files cover the same core features, installation steps and limitations.

## Credits and related projects

| Project | Role in Rear Charge |
| --- | --- |
| [MiRearScreenSwitcher (MRSS)](https://github.com/AntiOblivionis/MiRearScreenSwitcher) | **Code foundation.** Rear-display controls, Shizuku service and parts of lifecycle handling are inherited from the MRSS V3.3.2 working baseline |
| [ChargeMeter](https://github.com/123xxss/ChargeMeter) | **Design reference.** Inspired the large power reading, organization of current / voltage / temperature / peak readings, and charts. Rear Charge's data-handling rules are described above |
| [Shizuku](https://github.com/RikkaApps/Shizuku) / [Shizuku API](https://github.com/RikkaApps/Shizuku-API) | Default control method. Enables rootless rear-display control after user authorization |
| [libxposed API](android/lsp/libs/README.md) | Compile-time API for the built-in module. LSPosed supplies this API at runtime |
| [Flutter](https://github.com/flutter/flutter) | Main-screen UI, settings and preview framework |

Thanks to MRSS author **AntiOblivionis**, the upstream testers and contributors, and the maintainers of these projects. Baseline commits, attribution and license references are documented in [UPSTREAM.md (中文)](docs/UPSTREAM.md). Rear Charge is an independent derivative project, with no official affiliation with or endorsement from Xiaomi or the projects above.

## License and contributions

The project retains **GPL-3.0**; see [LICENSE](LICENSE). Upstream copyright notices are preserved. Third-party dependency and historical resource attribution is documented in [project origins (中文)](docs/UPSTREAM.md) and [third-party notices](docs/THIRD_PARTY_NOTICES.md).

Issues and pull requests are welcome. Include the device model, HyperOS / Android versions, app version, selected control method, connection status and steps to reproduce. Remove personal information from logs before sharing. See the [contribution guide (中文)](.github/CONTRIBUTING.md) and [release steps (中文)](docs/BUILDING.md#发布版本). Keep both README languages in sync when updating features or limitations.
