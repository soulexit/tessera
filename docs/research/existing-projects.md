# Existing WP-Style Android Projects

Research conducted 2026-12-02.

## Landscape Overview

### Commercial Launchers (Play Store)

| App | Developer | Rating | Status | Notes |
|-----|-----------|--------|--------|-------|
| **MetroV Launcher** | tuzkituan | 4.4 | Active | Closest to WP experience per user. Live tiles behind premium paywall. |
| **Square Home** | Total_Apps | 4.5 | Active | Highest rated. "Tile UI" approach, long history. |
| **Launcher 10** | nfwebdev | 4.3 | Active | Solid but limited. |
| **Win-X Launcher** | Internity Labs | 4.4 | Active | Paid "Ultimate" and "Foldables" variants. |
| **Grid - Tile Launcher** | Increment | 4.1 | Active | Tile-focused, less WP-specific. |

**Common problems across all commercial launchers:**
- Live tiles locked behind premium/subscriptions
- Accessibility service abuse for system-level features (battery drain)
- Can't replace SystemUI, notification shade, quick settings, lockscreen
- Stuck as a "skin" — doesn't feel like a real OS
- No hub apps — still depends on stock Android dialer, contacts, etc.

### Open Source Projects (GitHub)

#### 1. MetroWinLauncher (GPL-3.0) ⭐ Most Complete
- **Repo:** developerkenshi-coder/MetroWinLauncher
- **Stars:** 72 | **Commits:** 406 | **Status:** Active (updated within 24h)
- **Tech:** Kotlin, Jetpack Compose, Gradle KTS, JDK 17+, SDK 36
- **Min SDK:** 26 (Android 8.0)

**Features:**
- Flip live tiles on a block grid, up to 3 start pages
- Live tiles: calendar, photos, weather (Open-Meteo), news, music, notifications
- A-Z app list, indexed search, voice commands (EN/IT)
- Action Center, Metro lock screen
- 3 visual modes: Classic, Modern Glass, Modern Droid
- Icon pack support, folders, named layouts, undo
- Built-in apps: phone, messages, mail, calendar, photos, notes, maps
- Encrypted backup sync
- Tile-SDK: apps can update their own tiles (identity-verified)
- Selawik font (SIL OFL 1.1)
- Optional Shizuku integration
- Privacy-conscious: foreground location only, Open-Meteo, OpenStreetMap

**Architecture:** Multi-module: `app/`, `logic/`, `parsers/`, `tile-sdk/`, `sample-tile/`, `benchmark/`

**What they got right:**
- Tile-SDK approach for third-party tile support
- Identity verification for tile updates (security)
- Selawik font choice
- Privacy-first design (no background location, cached requests)
- "Does nothing while off-screen" principle

**Limitations:**
- GPL-3.0 means we can study but not copy code without adopting GPL
- Google Play Protect blocks sideloaded builds
- No SystemUI integration (Action Center is an overlay)
- Italian documentation (`DOCUMENTAZIONE.md`)

#### 2. metro-launcher (MIT) ⭐ Clean Architecture
- **Repo:** danielphingston/metro-launcher
- **Stars:** 5 | **Commits:** 365 | **Status:** Active (updated within hours)
- **Tech:** Kotlin, Jetpack Compose, SDK 31-36
- **Min SDK:** 31 (Android 12+)
- **License:** MIT — we can freely use patterns and approaches

**Features:**
- Live tiles: clock, calendar, weather, photos, people, notification count
- Small/medium/wide/large tiles
- Folders, app list with alphabet scrubber, pull-down search
- Widget hosting inside tiles
- Customizable tile colors and backgrounds
- Turnstile animations
- First-run setup flow
- Paid "Metro Plus": quick settings tiles, assistant, smart search, layouts, gestures, handwriting ink

**Architecture:** Single `app/` module with `docs/`, `tools/`

**Notable technical decisions:**
- Uses `<queries>` instead of `QUERY_ALL_PACKAGES` (privacy)
- Photo picker instead of media permissions
- No background services, wake locks or polling
- NotificationListenerService for notification tiles
- Hourly WorkManager for weather (only when tile pinned)
- Accessibility service with no event types (only global actions)
- Black default background (OLED optimization)
- Roborazzi screenshot tests with 1% tolerance
- Last 4 crash logs kept locally, shared only on user action
- Has a CLAUDE.md file (AI-assisted development)

**What they got right:**
- Minimal permissions approach
- OLED-friendly defaults
- Screenshot testing for visual regression
- Clean Compose architecture
- No unnecessary background work

**Limitations:**
- Portrait only
- MIT but includes paid features via Play Billing
- Android 12+ only (excludes our EMUI 12/Android 10 fallback target)
- Single module (not ideal for our multi-component approach)

#### 3. Factor_Launcher_Reboot
- **Repo:** valkriaine/Factor_Launcher_Reboot
- **Stars:** 82 | **Status:** Likely stale (last updated Mar 2024)
- **Tech:** Java, targets Android 6-12
- **Notes:** Version 0.73, icon packs. Useful only as historical reference.

#### 4. Others
- **royt93/5_MetroPhoneLauncher** — 2 stars, stale (Apr 2024), experimental
- **robotjatek/WPLauncherES** — 3 stars, OpenGL ES based, unknown status
- **nicenightcc/WPLauncher** — 404 (deleted/private)

## Key Takeaways for MetroUI4Android

### What we can learn from existing projects:
1. **Tile-SDK pattern** (MetroWinLauncher) — excellent idea for third-party tile support
2. **NotificationListenerService** is the standard approach for live tile data
3. **WorkManager for periodic updates** (weather, etc.) — only when tiles are pinned
4. **Selawik font** is the community standard choice
5. **Screenshot testing** (metro-launcher) — adopt Roborazzi for visual regression
6. **`<queries>` over QUERY_ALL_PACKAGES** — better privacy, works fine
7. **OLED-first dark theme** — black background default

### Where we differentiate:
1. **SystemUI integration** — nobody does this. Our Magisk module approach is unique.
2. **Full hub apps** — MetroWinLauncher has some built-in apps, but not a cohesive set
3. **System-wide theming via RRO** — nobody does runtime resource overlays for Metro style
4. **Lockscreen replacement** — MetroWinLauncher has one as an overlay, we do it properly
5. **Adaptive tile grid** — 6-8 columns based on screen size, not fixed
6. **Unrooted fallback** — supporting EMUI 12 / Android 10 (Min SDK 29)
7. **No premium paywalls** — open source, full features

### License considerations:
- **MetroWinLauncher (GPL-3.0):** Can study architecture and patterns. If we use any code, our project must be GPL-3.0 too. Their Tile-SDK concept is an idea, not copyrightable.
- **metro-launcher (MIT):** Can freely use patterns, approaches, and even adapt code with attribution.
- **Our choice:** We should decide our license based on this. If we want maximum freedom for the community: **GPL-3.0** for system components (Magisk module, SystemUI) and **Apache-2.0 or MIT** for hub apps.
