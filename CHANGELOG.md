# Changelog

All notable changes to **Sweep** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.1.0] - 2026-12-25

### Added
- **Structured Scan Status (`ScanResult`) & Permission Helper (`core/utils/ScanResult.kt`)**
  - Replaced silent empty-list fallbacks across `StorageStatsHelper`, `StorageAnalyzerScanner`, `AppCleanerScanner`, `CorpseFinderScanner`, `SystemCleanerScanner`, `DeduplicatorScanner`, and `MasterScannerEngine` with explicit `Success`, `PermissionMissing`, and `Error` outcomes (plus non-fatal `warnings`).
  - Added reusable `ScanStatusBanner` with direct **Grant / Open Settings**, **Open Setup**, and **Retry** actions across Dashboard and all 5 scanner module screens.
  - Added `RequiredPermission.createSettingsIntent()` / `openSettings()` with safe OEM intent fallbacks.
  - Added scheduled-scan notification alerts in `MaintenanceWorker` when missing permissions or errors block cleanup.
- **About & Version Card** in **Setup & Settings** displaying `BuildConfig.VERSION_NAME`, `VERSION_CODE`, active Android API level, and privacy summary.
- **Automatic Media Loading**: Added `LaunchedEffect` auto-scan on entry to `MediaSqueezerScreen` with active scanning indicator and `mediaScanning` guard (verified auto-load already active on `StorageAnalyzerScreen`, `AppControlScreen`, and `SwiperScreen`).

### Security & Hardening
- **`RootShellSession`**: Enforced strict `timeoutMs` handling in both `testRootAccess()` and `exec()` using non-blocking `ready()` polling and process-liveness checks; hung or unexpectedly exited shells are now killed and reset via `closeLocked()` with explicit error reporting.
- **`ShizukuBridge`**: Added timeout protection (`15s` default) and concurrent stdout/stderr coroutine draining (`async` + `withTimeoutOrNull` + `destroyForcibly()`) to eliminate pipe buffer deadlocks.
- **`AppControlScanner`**: Validated package names against strict Android package regex and shell-quoted all arguments with `RootShellSession.quote()` before invoking `pm`/`am` commands.
- **`CacheCleanerAccessibilityService`**: Upgraded matching from exact English strings to case-insensitive multilingual labels (15+ languages) plus resource view-ID fallbacks, with explicit exclusion lists preventing accidental taps on **Clear storage**, **Clear data**, **Uninstall**, or **Force stop**.

### Fixed
- **Release CI Keystore Decoding**: Added `.github/scripts/decode_keystore.py` with base64 sanitization, `keytool` verification, alias auto-detection, safe diagnostics, and fallback to repo `debug.keystore.base64`; added blank env-var guards in `app/build.gradle.kts`.
- **Dashboard Performance & Accuracy**: Prevented redundant `su -c id` probes on unrelated DataStore setting updates and stopped showing `"Everything looks spotless."` when permissions are missing or scan errors occur.
- **Deprecation Cleanup**: Resolved deprecation warnings in `PrivilegeManager`, `MediaSqueezerScanner` (`TAG_PHOTOGRAPHIC_SENSITIVITY`), `StorageAnalyzerScreen` (`Icons.AutoMirrored.Rounded.OpenInNew`), and removed unused imports in `FileOperator`.

### Changed
- Bumped `versionName` to `1.1.0` and default local `versionCode` to `2` (CI continues to auto-increment via `GITHUB_RUN_NUMBER`).
- Documented SDK compatibility requirement: `androidx.core:core-ktx:1.18.0` requires `minCompileSdk=36`; `compileSdk`/`targetSdk` remain at `37` matching the environment's installed SDK platform and AGP `9.1.1`.

## [1.0.0] - 2026-12-25

### Added
- **Dual-Mode Privilege Engine (`PrivilegeManager` & `FileOperator`)**
  - `AccessMode.Root`: Persistent interactive `su` shell session (`RootShellSession`) with sentinel framing for fast batch `find`, `du -sb`, `stat`, and `rm -rf` operations on `/data/data`, `/data/user/0`, `/data/app`, `/storage/emulated/0/Android/data`, `/Android/obb`, and `/cache`.
  - `AccessMode.Shizuku`: Integrated Shizuku API (`dev.rikka.shizuku:api` & `provider`) with binder listeners, permission flow, and privileged shell execution for `/Android/data`, `/Android/obb`, and `pm`/`am` commands without root.
  - `AccessMode.Standard`: Zero-root fallback using Java `File`, `MediaStore`, `StorageStatsManager`, `StatFs`, `MANAGE_EXTERNAL_STORAGE`, and automated `AccessibilityService` cache clearing.
  - Live mode switcher in Setup & Settings (`Auto`, `Force Root`, `Force Non-Root`) with dynamic dashboard capability badge.
- **Material 3 Expressive UI & Adaptive Navigation**
  - Dynamic Color (Material You) support on Android 12+ with custom Mineral Teal light/dark fallback theme.
  - Local bundled typography: `Space Grotesk` (display), `Plus Jakarta Sans` (body), and `JetBrains Mono` (paths, sizes, hashes).
  - Adaptive navigation chrome (`NavigationBar` on phones, `NavigationRail` on tablets/foldables) across Dashboard, Tools, Exclusions, and Setup.
  - Custom adaptive launcher icon and edge-to-edge layout.
- **All 8 Core Maintenance Modules**
  - **CorpseFinder**: Orphaned app data detector scanning external `/Android/*` in Non-Root mode and extending to `/data/data`, `/data/user/0`, `/data/user_de/0`, `/data/media/0/Android/data`, and `/data/app` in Root mode.
  - **AppCleaner**: App cache cleaner with Root silent batch removal and Non-Root `CacheCleanerAccessibilityService` queue automation with live progress overlay.
  - **SystemCleaner**: Rule-based junk filter (empty dirs, temp files, logs/crash dumps, thumbnails, orphaned APKs) plus Room-persisted custom filter rules.
  - **Deduplicator**: Two-pass duplicate finder (exact byte size grouping, then 64 KB head/tail partial SHA-256 and full SHA-256 verification) protecting the oldest original copy.
  - **StorageAnalyzer**: Interactive descending-size disk explorer with MIME category breakdowns and Root partition switcher (`/`, `/data`, Internal Storage).
  - **AppControl**: App manager with search, filter tags, sort orders, APK export via `FileProvider`, and mode-aware actions (Root/Shizuku Freeze, Force Stop, Clear Data, Silent Uninstall; Standard Intents).
  - **MediaSqueezer**: Large image scanner & compressor (JPEG/PNG/WebP) with quality slider (50%–95%), max resolution scaling, EXIF preservation (`ExifInterface`), live size estimate, and replace/copy options.
  - **Swiper**: Gesture-driven media triage card deck (Left = Delete, Right = Keep, Up = Skip) with undo stack, folder filters, and batch deletion summary.
- **Exclusions Manager, History & DataStore Preferences**
  - Room database (`sweep_maintenance.db`) storing path, package, and regex exclusions, custom junk filter rules, and reclaimed-space history.
  - Jetpack DataStore Preferences persisting privilege mode preference, theme mode, Dynamic Color toggle, MediaSqueezer defaults, quick scan module toggles, and WorkManager schedule settings.
- **WorkManager Scheduler & Setup Checklist**
  - Periodic background maintenance (`Daily`, `Every 3 Days`, `Weekly`) with `Requires Charging` and `Battery Not Low` constraints.
  - Silent auto-clean in Root mode; safe accessible cleanup plus notification handoff in Non-Root mode.
  - Interactive 6-item Setup Checklist covering Root (`su`), Shizuku, All Files Access, Usage Access, Accessibility Service, and Notifications.
- **Persistent Release Signing & GitHub Actions CI/CD**
  - Configured `app/build.gradle.kts` with fixed `applicationId`, CI-driven `versionCode` via `GITHUB_RUN_NUMBER`, and environment-driven `release` signing with safe local fallback to `debug.keystore`.
  - Added `.github/workflows/build-release.yml` to decode `KEYSTORE_BASE64`, build signed release APKs, upload workflow artifacts, and publish GitHub Releases on `main`, `v*` tags, or manual dispatch.
