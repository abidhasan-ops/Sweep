<div align="center">
  <img src="docs/screenshots/app_icon.png" alt="Sweep App Icon" width="96" height="96" style="border-radius: 22px;" />

  # Sweep

  **Dual-Mode Root & Non-Root Android System Maintenance and Storage Cleaning Utility**

  Inspired by SD Maid 2/SE · Built with Kotlin, Jetpack Compose, Material 3 (Dynamic Color), Room, DataStore, Shizuku & Coroutines/Flow

  ![Version](https://img.shields.io/badge/Version-v1.1.0-006B5E?style=flat-square)
  ![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024--37)-006B5E?style=flat-square&logo=android&logoColor=white)
  ![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
  ![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square)
  ![CI](https://img.shields.io/badge/CI-GitHub%20Actions-2088FF?style=flat-square&logo=github-actions&logoColor=white)
  ![Ads](https://img.shields.io/badge/Ads%20%26%20Trackers-Zero-139A67?style=flat-square)
</div>

<p align="center">
  <img src="docs/screenshots/hero_banner.jpg" alt="Sweep Banner" width="100%" />
</p>

---

## Screenshots

<p align="center">
  <img src="docs/screenshots/dashboard.jpg" alt="Sweep Dashboard Screen" width="44%" />
  &nbsp;&nbsp;&nbsp;&nbsp;
  <img src="docs/screenshots/setup.jpg" alt="Sweep Setup & Settings Screen" width="44%" />
</p>

| Dashboard (Root Active) | Setup & Privilege Checklist |
| :---: | :---: |
| Live privilege pill, segmented storage bar, Quick Scan & summary rows | Mode switcher (`Auto` / `Force Root` / `Force Non-Root`), 6-point checklist, WorkManager scheduler |

---

## Key Features

### Dual-Mode Privilege Engine (`PrivilegeManager` & `FileOperator`)
Sweep automatically detects, switches, and routes every scanner operation through a unified `FileOperator` abstraction layer:

| Mode | Detection / Backend | Capabilities Unlocked |
| :--- | :--- | :--- |
| **`ROOT ACTIVE`** | `su` binary check + `su -c id` (`uid=0`) with persistent `RootShellSession` | `/data/data`, `/data/user/0`, `/data/user_de/0`, `/data/app`, `/data/log`, `/data/tombstones`, `/data/anr`, `/cache`, silent batch cache wipe, `pm`/`am` app control |
| **`NON-ROOT • SHIZUKU`** | `dev.rikka.shizuku:api` & `provider` IPC | `/Android/data`, `/Android/obb`, and Shizuku-backed `pm`/`am` commands without root |
| **`NON-ROOT • STANDARD`** | Java `File`, `MediaStore`, `StorageStatsManager`, `StatFs`, `AccessibilityService` | User storage cleaning, duplicate scanning, photo compression, swipe triage, automated Settings cache clearing |

Switch anytime in **Setup & Settings** between **Auto (Best Available)**, **Force Root**, and **Force Non-Root**.

---

### All 8 Core Maintenance Modules

| # | Module | Description | Root Bonus |
| :---: | :--- | :--- | :--- |
| 1 | **CorpseFinder** | Cross-references app directories against `PackageManager.getInstalledPackages()` to flag orphaned leftovers with exact recursive byte sizes. | Also scans `/data/data`, `/data/user/0`, `/data/user_de/0`, `/data/media/0/Android/data`, and `/data/app`. |
| 2 | **AppCleaner** | Queries User and System app caches via `StorageStatsManager` & filesystem probing. | Silently purges internal `cache` and `code_cache` in batch; Non-Root uses `CacheCleanerAccessibilityService`. |
| 3 | **SystemCleaner** | Rule-based junk filter covering empty directories, temp files (`.tmp`, `.temp`, `~*`), logs & crash dumps, `.thumbnails`, and orphaned APK installers — plus custom user rules persisted in Room. | Extends scanning into `/data/log`, `/data/tombstones`, `/data/anr`, and `/cache`. |
| 4 | **Deduplicator** | Two-pass duplicate detection engine: **Pass 1** groups by exact byte size; **Pass 2** computes a fast 64 KB head/tail partial SHA-256 hash followed by full SHA-256 verification. Keeps the oldest original copy unchecked. | Full filesystem read speed across scanned media folders. |
| 5 | **StorageAnalyzer** | Interactive drill-down disk explorer sorted by descending size with percentage bars, file counts, MIME-type category totals (Video, Images, Audio, Archives, APKs, Documents), and open/delete actions. | Browse `/` and `/data` partitions directly. |
| 6 | **AppControl** | Searchable, filterable (`All`, `User`, `System`, `Disabled`, `Running`), sortable package manager with detail bottom sheet (UID, version, APK path, sizes) and APK export via `FileProvider`. | Silent Freeze/Enable (`pm disable-user`), Force Stop (`am force-stop`), Clear Data (`pm clear`), Silent Uninstall (`pm uninstall`). |
| 7 | **MediaSqueezer** | Auto-scans large JPEG/PNG/WebP photos above a configurable size threshold on entry. Includes quality slider (50%–95%), max resolution scaling, EXIF metadata preservation (`ExifInterface`), live estimated size savings, and Replace vs. Save Copy actions. | Same high-efficiency local compression. |
| 8 | **Swiper** | Tinder-style drag-gesture media triage card deck for Camera, Screenshots, and WhatsApp/Telegram folders. **Swipe Left** = Mark for Delete, **Swipe Right** = Keep, **Swipe Up** = Skip, with Undo and batch confirmation. | Direct deletion of triaged media. |

> **Transparent Error & Permission Reporting:** All scanners and `StorageStatsHelper` return structured `ScanResult` outcomes (`Success`, `PermissionMissing`, `Error`) rather than silently returning empty lists. Missing `MANAGE_EXTERNAL_STORAGE`, `PACKAGE_USAGE_STATS`, or Root/Shizuku access surfaces an inline banner with a direct button to open the right Android Settings screen.

---

### Exclusions, History & Automation
- **Exclusions Manager (Room DB)**: Manage **Path**, **App Package**, and **Regex Pattern** whitelist rules. Every scanner queries `ExclusionRepository` before flagging any item. Ships with safe defaults (Sweep self-exclusion, `.nomedia` preservation).
- **Scheduled Maintenance (WorkManager)**: Configure `PeriodicWorkRequest` runs (**Daily**, **Every 3 Days**, **Weekly**) with `Requires Charging` and `Battery Not Low` constraints. Root mode cleans silently; Non-Root mode cleans accessible files and sends a notification prompting Accessibility cache clearing.
- **Setup & Permissions Checklist**: Live status indicators and one-tap settings intents for:
  1. Root Access (`su`)
  2. Shizuku Service
  3. All Files Access (`MANAGE_EXTERNAL_STORAGE`)
  4. Usage Access (`PACKAGE_USAGE_STATS`)
  5. Accessibility Service (`CacheCleanerAccessibilityService`)
  6. Notifications (`POST_NOTIFICATIONS`)

---

## Architecture

```text
app/src/main/java/com/example/
├── SweepApplication.kt          # Application entry point & notification channel
├── AppContainer.kt              # Manual dependency injection container
├── MainActivity.kt              # Edge-to-edge host, theme & ViewModel wiring
├── core/
│   ├── privilege/               # AccessMode, RootShellSession, ShizukuBridge, PrivilegeManager
│   ├── fs/                      # FileEntry, FileOperator (Standard, Shizuku, Root, Routing)
│   └── utils/                   # Formatters (bytes, dates, SHA-256), ScanResult, StorageStatsHelper
├── data/
│   ├── db/                      # Room entities, SweepDao, SweepDatabase
│   ├── prefs/                   # SettingsDataStore (Jetpack DataStore Preferences)
│   └── repo/                    # ExclusionRepository & FilterRepository
├── scanner/                     # ScannerModels + all 8 scanners + MasterScannerEngine
├── service/                     # CacheCleanerAccessibilityService & MaintenanceWorker
├── viewmodel/                   # Dashboard, Tools, Exclusions & Setup ViewModels
└── ui/
    ├── theme/                   # Material 3 colors, Dynamic Color, typography & shapes
    ├── components/              # PrivilegeStatusPill, SegmentedStorageBar, ScanStatusBanner, dialogs
    ├── navigation/              # Adaptive NavigationBar / NavigationRail + NavHost
    └── screens/                 # 4 primary screens + 8 module screens
```

### Tech Stack
- **Language & Async**: Kotlin, Coroutines, `StateFlow`, `collectAsStateWithLifecycle`
- **UI**: Jetpack Compose, Material 3 Expressive, Dynamic Color (Material You), `Space Grotesk` + `Plus Jakarta Sans` + `JetBrains Mono` (bundled locally in `res/font/`)
- **Persistence**: Room (`sweep_maintenance.db`, KSP), Jetpack DataStore Preferences
- **Background & IPC**: WorkManager, `AccessibilityService`, Shizuku API (`dev.rikka.shizuku:api` & `provider`)
- **Media**: Coil 2 (`AsyncImage`), `androidx.exifinterface:exifinterface`
- **Navigation**: Navigation Compose (`NavigationBar` on compact, `NavigationRail` on expanded screens)

---

## Building & Persistent Signed Releases (GitHub Actions)

Every release APK built by GitHub Actions is signed with the exact same persistent keystore and receives an incrementing `versionCode` from `GITHUB_RUN_NUMBER`, so updates install cleanly right over previous versions on your phone without signature or package conflicts.

### 1. Required GitHub Repository Secrets
Generate a release keystore once (keep it backed up securely!):
```bash
keytool -genkeypair -v -keystore release.jks \
  -alias sweep -keyalg RSA -keysize 2048 -validity 10000
```

Encode it to base64:
```bash
base64 -w 0 release.jks   # Linux
base64 -i release.jks     # macOS
```

Add these secrets under **GitHub Repository → Settings → Secrets and variables → Actions**:

| Secret Name | Value |
| :--- | :--- |
| `KEYSTORE_BASE64` | Base64-encoded contents of `release.jks` |
| `KEYSTORE_PASSWORD` | Password for the keystore file |
| `KEY_ALIAS` | Key alias (e.g., `sweep`) |
| `KEY_PASSWORD` | Password for the key alias |

### 2. Workflow Triggers (`.github/workflows/build-release.yml`)
- Push to `main`
- Pushing any version tag matching `v*` (e.g., `v1.0.1`)
- Manual trigger via **Actions → Run workflow** (`workflow_dispatch`)

Each run:
1. Decodes and verifies `KEYSTORE_BASE64` via `.github/scripts/decode_keystore.py` (with whitespace/BOM sanitization, `keytool` check, alias auto-detection, and repo `debug.keystore.base64` fallback if secrets are unset/invalid)
2. Runs `./gradlew assembleRelease --no-daemon` with `GITHUB_RUN_NUMBER` as `versionCode`
3. Renames the output to `app-release-v<run_number>.apk`
4. Uploads the APK as a workflow artifact and publishes a **GitHub Release** with the signed APK attached
5. Removes the temporary keystore in `if: always()`

### 3. Local Builds & SDK Requirements
- **Minimum SDK**: API 24 (Android 7.0)
- **Compile / Target SDK**: API 37 (`androidx.core:core-ktx:1.18.0` requires `minCompileSdk=36`; aligned with AGP `9.1.1` & Compose BOM `2026.06.01`)
- Local builds require no secrets — `app/build.gradle.kts` automatically falls back to `debug.keystore` when release signing environment variables are absent:
```bash
./gradlew assembleDebug
./gradlew assembleRelease
```

---

## Permissions Explained

| Permission | Purpose |
| :--- | :--- |
| `MANAGE_EXTERNAL_STORAGE` | Deep storage inspection for CorpseFinder, SystemCleaner, Deduplicator, and StorageAnalyzer |
| `PACKAGE_USAGE_STATS` | Query exact per-app code/data/cache sizes via `StorageStatsManager` |
| `QUERY_ALL_PACKAGES` | Match `/Android/data` & `/data/data` folders against installed packages and list apps in AppControl |
| `REQUEST_DELETE_PACKAGES` | Launch standard uninstall confirmation dialogs in Non-Root mode |
| `BIND_ACCESSIBILITY_SERVICE` | Scoped strictly to `com.android.settings` to automate tapping **Storage & cache → Clear cache** in Non-Root mode |
| `POST_NOTIFICATIONS` | Notify when scheduled background maintenance finishes or finds caches ready to clear |
| `RECEIVE_BOOT_COMPLETED` | Reschedule WorkManager maintenance tasks after device restart |

---

## Changelog

See [CHANGELOG.md](CHANGELOG.md) for the complete release history.

---

## Privacy & Safety
- **Zero ads, zero analytics, zero cloud telemetry.** All scanning, hashing, compression, and exclusion rules run strictly on-device.
- **Hardened privilege execution**: `RootShellSession` enforces strict command timeouts and resets hung shells; `ShizukuBridge` drains stdout/stderr concurrently with timeout protection to prevent deadlocks; `AppControlScanner` validates and shell-quotes every package argument via `RootShellSession.quote()`.
- **Safe Accessibility automation**: `CacheCleanerAccessibilityService` matches case-insensitive labels across 15+ languages plus Settings view IDs while explicitly excluding **Clear storage**, **Clear data**, **Uninstall**, and **Force stop** controls.
- **Protected root path guardrails**: `RootFileOperator` explicitly refuses deletion of critical mount points (`/`, `/system`, `/vendor`, `/data`, `/data/data`, `/storage/emulated/0`, etc.).
- **Batch confirmation dialogs** protect every destructive cleanup action.
