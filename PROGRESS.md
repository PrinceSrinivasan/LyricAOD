# LyricAOD Development Progress

## Environment Notes
- Workspace initialized at `d:\PROJECTS\LyricAOD` (empty directory at project start).
- Android SDK installed under `C:\Users\princ\AppData\Local\Android\Sdk` (`platform-tools` 37.0.3, `platforms;android-36`, `platforms;android-37.0`, `build-tools;36.0.0`, `build-tools;37.0.0`).
- Build toolchain: Gradle 9.9.2, AGP 9.5.1, Kotlin 2.3.21, KSP 2.3.14, Hilt 2.60.1, JDK 27.0.1 (`jvmTarget = 17`), `minSdk = 29`, `compileSdk = 37`, `targetSdk = 37`.
- Physical Android device is not attached locally; device verification will be documented with explicit manual test steps alongside full automated JVM/integration tests.

## Architectural Decisions
- **Overlay presentation (`SYSTEM_ALERT_WINDOW`) + Lock-Screen Activity**: LyricAOD declares `SYSTEM_ALERT_WINDOW`, adds a Dashboard "Display Over Other Apps" card, and implements `AodOverlayController` (`WindowManager` + fullscreen OLED `ComposeView` rendering `AodScreen`). When Display Over Other Apps is granted, attaching this overlay satisfies Android 14/15 `BAL_ALLOW_SAW_PERMISSION` so `AodActivity` (`setShowWhenLocked(true)`, `setTurnScreenOn(true)`) can wake/resume over lock screens when the screen turns off while Spotify plays, cleanly detaching the overlay on takeover, unlock, pause timeout, or disable.
- **No permanent foreground service**: `SpotifyNotificationListener` (`NotificationListenerService`) is system-bound by Android when notification access is granted, eliminating an unnecessary `FOREGROUND_SERVICE` / `mediaPlayback` service.

## Phase Status

### Phase 1 — Project Setup (Completed)
- [x] Gradle Kotlin DSL + Version Catalog (`libs.versions.toml`) + Hilt + Compose + Material 3 + DataStore + Navigation Compose
- [x] Domain models, `SettingsRepository`, `SettingsDataStore`, `PermissionChecker`, `PositionInterpolator`
- [x] Main Dashboard UI (`MainActivity`, `DashboardScreen`, `DashboardViewModel`) with Header, Master Toggle, Preview AOD button, Connection Status, Permission Management cards, Current Playback card
- [x] Settings Screen (`SettingsScreen`, `SettingsViewModel`) with DataStore persistence
- [x] Initial `AodActivity` preview entry & `SpotifyNotificationListener` manifest declaration
- [x] Phase 1 build & validation (`:app:assembleDebug` succeeded)

### Phase 2 — Spotify Integration (Completed)
- [x] `BitmapUtils` for bounded inline album art copying, Coil URI artwork fallback, and UI-safe `NotificationIconModel` icon bitmap conversion
- [x] `SpotifySessionTracker` managing `MediaSessionManager.OnActiveSessionsChangedListener`, `MediaController.Callback`, session destruction, and reconnects
- [x] `MediaStateRepositoryImpl` with real MediaController commands (`play`, `pause`, `togglePlayPause`, `skipToNext`, `skipToPrevious`, `seekTo`), action validation, and error handling
- [x] `SpotifyNotificationListener` observing master toggle, active Spotify tokens, and non-Spotify notification icons
- [x] Unit & Robolectric integration tests (`PositionInterpolatorTest`, `MediaStateRepositoryTest`, `PermissionCheckerTest`)
- [x] Phase 2 build & unit test validation (`:app:assembleDebug` and `:app:testDebugUnitTest` passed)

### Phase 3 — Word-Level Lyrics Engine (Completed)
- [x] Word-level data models (`LyricWord`, `LyricLine`, `SynchronizedLyrics`, `LyricsSource`, `LyricsSyncState`)
- [x] `LyricsProvider` abstraction + `LrclibLyricsProvider` (`GET /api/get` + smart `GET /api/search` fallback + rate-limit/timeout/offline handling)
- [x] `LrcParser` supporting standard LRC (`[mm:ss.xx]`, `[mm:ss.xxx]`, multi-timestamps, metadata, `[offset:]`, out-of-order sorting, invalid tags) and Enhanced LRC (`<mm:ss.xx>`) word timestamps without inventing fake word timings
- [x] Dual-layer cache: `LyricsLruCache` (normalized keys) + Room `LyricsDatabase` with positive & negative TTLs and request coalescing
- [x] `WordSyncEngine` (binary search for line & word) + `LyricsSyncEngine` (reactive track observation, cancellation, visibility/pause-aware 25ms/100ms ticker)
- [x] Unit & integration tests (`LrcParserTest`, `WordSyncEngineTest`, `LyricsRepositoryAndApiTest`, `LyricsSyncEngineTest`)
- [x] Phase 3 build & unit test validation (`:app:assembleDebug` and `:app:testDebugUnitTest` passed)

### Phase 4 — AOD Interface (Completed)
- [x] `AodActivity` with `setShowWhenLocked(true)`, capability-gated `setTurnScreenOn`, lifecycle-scoped `FLAG_KEEP_SCREEN_ON`, immersive hidden system bars, brightness control, and unlock auto-exit
- [x] `AodScreen` pure `#000000` layout: Track Info Pill (`16.dp` radius, `1.dp` white border, `44.dp` art), `HH:mm`/`h:mm` clock, up to 3 monochrome notification icons + overflow count
- [x] `KaraokeLyricsDisplay` with `AnnotatedString` word-by-word highlighting (when `isWordSynchronized`), animated 3-line transitions, loading/error states, and honest fallback indicator
- [x] `AodProgressSlider` + `m:ss` timestamps + real MediaController transport controls + `AodViewModel` pause timeout & sample preview state
- [x] OLED Burn-in protection (`±6 dp` animated shift on lifecycle-aware interval) & double-tap empty area exit
- [x] `AodActivityTest` Robolectric lifecycle tests
- [x] Phase 4 build & unit test validation (`:app:assembleDebug` and `:app:testDebugUnitTest` passed with zero warnings)

### Phase 5 — Background Behavior (Completed)
- [x] Dynamic `ScreenStateReceiver` (`ACTION_SCREEN_OFF`, `ACTION_SCREEN_ON`, `ACTION_USER_PRESENT`) registered only while active
- [x] `AodFallbackNotifier` posting permitted user-visible quick-launch notification without `setFullScreenIntent` or overlay abuse
- [x] `AodPresentationCoordinator` implementing capability-aware lock-screen strategy (`SMART_LOCK_SCREEN`, `NOTIFICATION_SHORTCUT_ONLY`, `MANUAL_ONLY`)
- [x] `NetworkMonitor` auto-retrying retryable lyric fetch errors upon connectivity restoration
- [x] `SpotifyNotificationListener` orchestrating lifecycle start/stop cleanly across toggle, disconnect, and reboot re-bind
- [x] `ScreenStateAndPresentationTest` Robolectric tests
- [x] Phase 5 build & unit test validation (`:app:assembleDebug` and `:app:testDebugUnitTest` passed, 24/24)

### Phase 6 — Final Validation & Live Device Verification (Completed)
- [x] Debug APK built and installed via ADB on `vivo I2223` (Android 15 / API 35): `app/build/outputs/apk/debug/app-debug.apk` (73,324,448 bytes)
- [x] Word-level providers verified live against real Spotify playback (`WORSHIP` — Asake, DJ Snake -> `Word-synced • LyricsPlus`; `MCBH` — Asake -> `Connected (BetterLyrics)`)
- [x] Redesigned AOD UI verified via live device screenshot: subtle cover-art radial gradient on dominant `#000000` black, clean album art + track/artist header (no star or 3-dots), digital clock + monochrome notification icons in top-right, left-aligned minimalist bold lyrics with blurred previous/upcoming lines and per-word karaoke highlighting
- [x] Unit & Robolectric integration tests passed: 32/32 across 13 suites (`0` failures, `0` errors, `0` skipped)
  - `LyricsPlusProviderTest` (2/2)
  - `LyricsRepositoryAndApiTest` (3/3, `MockWebServer` + in-memory `Room`)
  - `MediaStateRepositoryTest` (4/4)
  - `LrcParserTest` (3/3)
  - `LyricsSyncEngineTest` (1/1)
  - `PositionInterpolatorTest` (4/4)
  - `TtmlLyricsParserTest` (2/2)
  - `WordSyncEngineTest` (2/2)
  - `AodActivityTest` (2/2)
  - `AodViewModelTest` (2/2)
  - `ScreenStateAndPresentationTest` (2/2)
  - `AlbumArtColorExtractorTest` (2/2)
  - `PermissionCheckerTest` (3/3)
- [x] Android Lint passed: `:app:lintDebug` exited 0 (`0` errors)
- [x] Merged `AndroidManifest.xml` verified (`minSdk=29`, `targetSdk=37`, `<queries>com.spotify.music</queries>`, `AodActivity` `singleTask` + `taskAffinity="com.lyricaod.aod"`, minimal permissions)

### Phase 7 — Display Over Other Apps Overlay, 60 FPS Sync, Apple Music Controls & Custom Fonts (Completed)
- [x] **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)**: Declared in `AndroidManifest.xml`, exposed via `PermissionState.hasOverlayPermission` + `PermissionChecker.hasOverlayPermission()` / `createOverlaySettingsIntent()`, surfaced on `DashboardScreen` ("Allow Display Over Other Apps") and `SettingsScreen` System Info, and backed by `AodOverlayController` (`WindowManager` `TYPE_APPLICATION_OVERLAY` fullscreen OLED `ComposeView` wired into `AodPresentationCoordinator` and `LyricsSyncEngine`).
- [x] **60 FPS word-by-word animation**: Removed 10-step progress quantization in `KaraokeLyricsDisplay` and added a `Choreographer` `withFrameMillis` interpolation loop in `AodScreen` driving `WordSyncEngine.computeSyncState` + continuous word reveal smoothly at display refresh rate.
- [x] **Typography hierarchy & 15 selectable fonts**: Scaled previous (`0.54x`) and upcoming (`0.62x`/`0.56x`/`0.50x`) lines smaller relative to the active lyric line; bundled 15 fonts in `app/src/main/res/font/` (`Inter Medium` default, plus `Druk Wide` via Unbounded match, `Times New Roman` via Tinos Bold, `Bodoni FLF`, `The Seasons` via Cormorant Garamond match, `Elegant`, `Montega`, `Praise`, `Antry Sans`, `Nofex`, `Threat`, `Montserrat`, `Raptor Text`, `Serial`, `Edition`), persisted via `SettingsDataStore`, with a live word-highlighted **"Change Font"** preview card in `SettingsScreen`.
- [x] **Apple Music player bar redesign**: Replaced slider + track icons in `AodScreen` / `AodProgressSlider` with a single-row pill capsule progress bar flanked by tabular `m:ss` elapsed and `-m:ss` remaining timestamps and centered rounded double-triangle rewind, chunky pause/play, and double-triangle forward controls.
- [x] **Verification**: `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug` passed (`33/33` unit tests across 13 suites with `0` failures/errors/skipped; `:app:lintDebug` exited `0` with `0` errors); APK (`75,632,414` bytes) installed cleanly onto `vivo I2223` (`10BD5H1BLL0003N`) and visually verified across Dashboard, Preview AOD, and Settings -> Change Font screenshots.

### Phase 8 — Curated Fonts, Google Sans App/Clock Typography, YT Music & Apple Music, Smooth Scrolling, Battery/Dot & Control Center Tile (Completed)
- [x] **Font catalog & Google Sans**: Replaced removed fonts (`Times New Roman`, `The Seasons`, `Elegant`, `Montega`, `Praise`, `Threat`, `Raptor Text`, `Serial`, `Edition`) with `Playfair`, `Raleway`, `Lora`, and `Lugrasimo` (`10` curated lyric fonts total, `Inter Medium` default); removed font descriptions in Settings; applied downloaded `Google Sans` (`400`/`500`/`600`/`700`) across `LyricAodTypography` (`Theme.kt`) and the AOD digital clock / headers.
- [x] **YouTube Music & Apple Music**: Added `SupportedMusicApps` (`com.spotify.music`, `com.google.android.apps.youtube.music`, `app.revanced.android.apps.youtube.music`, `app.morphe.android.apps.youtube.music`, `com.apple.android.music`), manifest `<queries>`, `TrackKeyNormalizer` cleanup (`- Topic`, `(Official Video/Audio)`), active-session prioritization in `SpotifySessionTracker`, and generalized Dashboard/AOD/Notification copy.
- [x] **Smooth Vertical Scrolling & Placeholders**: Replaced `AnimatedContent` crossfades in `KaraokeLyricsDisplay` with a fade-masked `LazyColumn` scroll viewport that compensates pre-transition item offset changes and smoothly eases lines vertically; added deterministic per-track no-lyrics messages (`"Lost in the rhythm."`, `"Let the music speak."`, `"Just you and the music."`) with small `"No lyrics available for this song"` subtitle.
- [x] **AOD Battery, Notification Overflow Dot & Control Center Tile**: Replaced `+N` overflow text with a subtle white dot when `>3` notifications exist, added a live `ACTION_BATTERY_CHANGED` battery icon + `%` badge next to notification icons, added [LyricAodTileService.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/service/LyricAodTileService.kt) (`QS_TILE`) + [QuickSettingsTileHelper.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/util/QuickSettingsTileHelper.kt) (`StatusBarManager.requestAddTileService` on Android 13+).

### Phase 9 — Local FONTS Import, Google Font Additions, Enhanced Lyric Glow & Bottom-Left Brightness Controls (Completed)
- [x] **Expanded Font Catalog (23 fonts)**: Removed `Nofex` (and confirmed previous removals absent); added `Special Gothic Expanded One`, `BBH Bartle`, `Krona One` from Google Fonts and bundled all 11 families from `d:\PROJECTS\LyricAOD\FONTS` (`Hagrid`, `Aresink`, `Brice SemiExpanded`, `Cooper BT`, `Helsa Display`, `Kabisat`, `Kiltier`, `Mister Firley`, `Racing Sans One`, `Retropix`, `Superglue`) alongside kept fonts (`Inter Medium` default, `Druk Wide`, `Bodoni FLF`, `Antry Sans`, `Montserrat`, `Playfair`, `Raleway`, `Lora`, `Lugrasimo`).
- [x] **Enhanced Lyric & Word Glow**: Upgraded `CurrentLyricText` in `KaraokeLyricsDisplay` with density-scaled luminous shadows (`12.dp` peak blur / `0.95` peak alpha on active words, smooth handoff & `9.dp` sustained glow across already-sung current-line words and line-synced lines) plus matching glow in `SettingsScreen`'s live font preview.
- [x] **Bottom-Left AOD Brightness (`±2%`) Controls**: Added small bottom-left `BrightnessLow` (`-2%`) and `BrightnessHigh` (`+2%`) controls in `AodScreen` backed by `adjustBrightnessByPercent` in `AodViewModel` and `AodOverlayController`, updating `screenBrightness` (`1%..100%` clamp across `SettingsDataStore`, `AodActivity`, `AodOverlayController`, and `SettingsScreen`) and showing a temporary `%` indicator on tap.
- [x] **Verification**: `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug` passed (`36/36` unit tests across 13 suites with `0` failures/errors/skipped; `:app:lintDebug` exited `0` with `0` errors and `17` benign dependency/version/ObsoleteSdkInt/UseKtx warnings); built [app-debug.apk](file:///d:/PROJECTS/LyricAOD/app/build/outputs/apk/debug/app-debug.apk) (`78,877,088` bytes); no Android device was attached over ADB during this build.

### Phase 10 — Font Prune & Bold Weights, All-Caps Option, Background Modes (Black / Static / Apple Music Moving) & Bold Clock (Completed)
- [x] **18 Bold Fonts**: Removed `Kabisat`, `Helsa Display`, `Mister Firley`, `Retropix`, and `Superglue` (`res/font/` cleaned along with unused `Hagrid Regular` / `Cooper Medium` weights); forced Bold (`700` variation / bold TTFs / Android synthetic Bold on regular single-file faces) across all 18 `LyricFont` styles in [LyricFonts.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/presentation/theme/LyricFonts.kt).
- [x] **All-Caps Lyrics Option**: Added `lyricsUppercase` persisted in DataStore (`SettingsDataStore`) and toggled via **All Caps Lyrics** in [SettingsScreen.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/presentation/settings/SettingsScreen.kt), transforming word/line lyrics and Settings font preview cleanly.
- [x] **Background Style Options**: Added `AodBackgroundMode` (`NONE` pure `#000000`, `STATIC_GRADIENT`, `MOVING_GRADIENT` Apple Music-style multi-tone orbital ambient blobs powered by 3-tone cover color extraction in [AlbumArtColorExtractor.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/util/AlbumArtColorExtractor.kt)).
- [x] **Bold Digital Clock**: Switched the AOD digital clock to `FontWeight.Bold` in `GoogleSansFontFamily` in [AodScreen.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/presentation/aod/AodScreen.kt).

### Phase 11 — Commercial-Safe SIL OFL 1.1 Font Replacement & Repository Publish (Completed)
- [x] **Licensed Font Audit & Replacements**: Verified SFNT metadata/OFL files and removed all non-commercial/proprietary font files (`Antry Sans`, `Aresink`, `Brice`, `Cooper BT`, `Hagrid`, `Kiltier`) along with replaced `Druk Wide` (`Unbounded`) and `Bodoni FLF`. Bundled `Archivo Black`, `Caprasimo`, `Bodoni Moda`, `Cormorant Garamond`, `Bricolage Grotesque`, `Syne`, `Anton`, and `Fraunces` from `d:\PROJECTS\LyricAOD\FONTS` plus `Pirata One` and `Space Grotesk` (`20` lyric fonts total, all SIL OFL 1.1 alongside `Google Sans`).
- [x] **Verification**: `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug` passed (`37/37` unit tests across 13 suites with `0` failures/errors/skipped; `:app:lintDebug` exited `0` with `0` errors and `18` warnings); built [app-debug.apk](file:///d:/PROJECTS/LyricAOD/app/build/outputs/apk/debug/app-debug.apk) (`78,876,332` bytes).
- [x] **GitHub Repository**: Initialized local Git repository on `main` and published to `https://github.com/PrinceSrinivasan/LyricAOD`.

### Phase 12 — ExtraBold (Weight 800) Font Upgrade (Completed)
- [x] **Weight 800 Typography**: Upgraded variable fonts (`Inter`, `Montserrat`, `Fraunces` with `opsz=72`) to `FontVariation.weight(800)`, replaced static TTFs with native `800` ExtraBold builds where supported (`Bodoni Moda`, `Bricolage Grotesque`, `Syne`, `Playfair`, `Raleway`), and set all 20 `LyricFont` styles in [LyricFonts.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/presentation/theme/LyricFonts.kt) to `FontWeight.ExtraBold` (`800`).

### Phase 13 — Horizontal / Landscape AOD Mode & Clean Lyrics Canvas (Completed)
- [x] **Home Screen Orientation Selector**: Added `AodOrientationMode` (`VERTICAL` / `HORIZONTAL`) persisted in [SettingsDataStore.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/data/local/SettingsDataStore.kt) and surfaced directly on the Home screen ([DashboardScreen.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/presentation/dashboard/DashboardScreen.kt)) as well as [SettingsScreen.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/presentation/settings/SettingsScreen.kt).
- [x] **Landscape AOD Layout & Sync Badge Removal**: Wired `SCREEN_ORIENTATION_PORTRAIT` / `SCREEN_ORIENTATION_SENSOR_LANDSCAPE` across [AodActivity.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/presentation/aod/AodActivity.kt), [AodOverlayController.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/service/AodOverlayController.kt), and [AndroidManifest.xml](file:///d:/PROJECTS/LyricAOD/app/src/main/AndroidManifest.xml); built split `AodLandscapeContent` in [AodScreen.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/presentation/aod/AodScreen.kt) (top-left digital clock, left album cover + title/artist + player controls + brightness controls underneath, right full-height scrolling lyrics) and removed the `Word-synced • ...` source label in [KaraokeLyricsDisplay.kt](file:///d:/PROJECTS/LyricAOD/app/src/main/java/com/lyricaod/presentation/aod/KaraokeLyricsDisplay.kt).
- [x] **Verification & Publish**: `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug` passed (`39/39` unit tests across 13 suites with `0` failures/errors/skipped; `:app:lintDebug` exited `0` with `0` errors and `18` warnings); built [app-debug.apk](file:///d:/PROJECTS/LyricAOD/app/build/outputs/apk/debug/app-debug.apk) (`79,243,492` bytes).

## Documented Android Platform Limitations
1. **Android 15 Background Activity Launch (BAL) & Vivo Funtouch OS 15**: Verified on `vivo I2223` (`dumpsys activity starter` showed `mDoResume=false`, `SYSTEM_ALERT_WINDOW: default`). Without OEM **Autostart** + **Background Pop-up / Display on Lock Screen** + **Unrestricted Battery** enabled in App Info (via Dashboard's **Open App Info & Lock-Screen Permissions** button), Android 15 / Funtouch OS 15 suppresses bringing background-started activities over the lock screen/launcher and falls back to the interactive `AodFallbackNotifier` notification.
2. **Screen physically off**: Third-party Android apps cannot render onto a powered-off display panel; automatic screen-off presentation attempts to wake `AodActivity` (`setTurnScreenOn(true)`) onto a pure black OLED canvas only when OS/OEM background-launch rules permit.
3. **Word-Level Timing Coverage**: `BetterLyrics` (TTML) and `LyricsPlus` (`syllabus`) supply genuine word-level timings across supported tracks; tracks without word-level timings on either service fall back honestly to line-synced `BetterLyrics` / `LRCLIB`.

## Device Verification Notes (`vivo I2223` — Android 15)
- Verified live Spotify detection, Notification Access binding (`SpotifyNotificationListener`), real-time album art + cover color extraction, live word-by-word karaoke highlighting, and zero `E Icon` / crash exceptions in Logcat after install.
- Screen-off (`ACTION_SCREEN_OFF`) and screen-on (`ACTION_SCREEN_ON`) dispatch and `AodPresentationCoordinator` launch attempts were observed in Logcat/dumpsys; automatic foreground resumption when screen is off/locked depends on granting Vivo's **App Info -> Permissions -> Autostart / Floating / Background Pop-up / Lock Screen** permissions on the phone.
