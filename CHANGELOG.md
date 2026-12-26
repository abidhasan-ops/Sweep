# Changelog

All notable changes to **Sweep** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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
