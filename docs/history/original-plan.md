# MetroUI4Android

Bringing the Windows Phone 8.1 / 10 Metro design language to Android.

**Clean. Light. Open. Fast.**

## Vision

Windows Phone's design language was ahead of its time — typography-driven, information-dense without clutter, and brutally efficient on resources. This project recreates that experience on Android, not as a skin but as a cohesive system.

## Architecture

```
┌─ SYSTEM LAYER (Magisk/KernelSU module + RROs) ─────────────┐
│  SystemUI overlay    → status bar, nav bar, quick settings,  │
│                        volume flyout, lockscreen              │
│  RRO theme pack      → font, colors, shapes, corner radii   │
│  Boot animation      → Metro-style boot sequence             │
│  System sounds       → WP notification, ringtone, keyboard   │
│  Wallpapers          → accent-color solids + classic WP set  │
└──────────────────────────────────────────────────────────────┘

┌─ SHELL LAYER (custom apps) ─────────────────────────────────┐
│  Launcher (Home)     → start screen tiles, A-Z app list,    │
│                        search, accent color picker           │
│  Action Center       → WP 8.1 notification center style     │
│  Hub Apps            → Phone, People, Messaging, Photos,    │
│                        Camera, Calendar, Clock, Settings,    │
│                        Files                                 │
└──────────────────────────────────────────────────────────────┘

┌─ SERVICES LAYER ────────────────────────────────────────────┐
│  Live Tile Service   → NotificationListenerService-based    │
│  Theme Engine        → accent color + dark/light switching  │
│  Tile Data Providers → per-app tile content adapters        │
└──────────────────────────────────────────────────────────────┘

┌─ FALLBACK MODE (unrooted devices) ──────────────────────────┐
│  Launcher APK only   → tiles + app list + hub apps          │
│  Accessibility nav   → navbar hide/color (best-effort)      │
│  Notification tiles  → live tiles via listener (limited)    │
└──────────────────────────────────────────────────────────────┘
```

## Approach

**Primary:** Magisk/KernelSU module targeting AOSP-based ROMs (LineageOS first), replacing SystemUI components, launcher, and shipping hub apps + theme.

**Fallback:** Standalone launcher + hub apps APK for unrooted devices (including EMUI/OneUI/etc). Reduced fidelity but usable daily.

## Reference Device

**Samsung Galaxy A51** (Exynos 9611) running LineageOS 21 (Android 14)

## Design Principles

Taken directly from the Metro design language:

1. **Typography over chrome** — text is the UI, not boxes and gradients
2. **Content before navigation** — show the data, let the user act on it
3. **Motion with purpose** — every animation communicates hierarchy and direction
4. **Authentically digital** — no skeuomorphism, embrace the screen as a medium
5. **Alive and in motion** — live tiles, subtle transitions, the UI breathes

## Roadmap

### Phase 1: Foundation
- [ ] Project scaffolding (Kotlin, Gradle multi-module)
- [ ] Design system: typography scale, color tokens, spacing grid, motion specs
- [ ] Accent color palette (10 classic + modern/pastel extended set)
- [ ] Font integration (Selawik with Turkish/Latin Extended, Noto Sans fallback)
- [ ] Tile rendering engine (small, medium, wide, large)
- [ ] Tile animation system (flip, peek, cycle)

### Phase 2: Launcher (Start Screen + App List)
- [ ] Start screen with draggable, resizable tiles
- [ ] A-Z app list with letter jump
- [ ] Search (apps + on-device content)
- [ ] Live tile service (NotificationListenerService)
- [ ] Tile templates: iconic, flip, cycle, badge
- [ ] Accent color picker + dark/light theme toggle
- [ ] Wallpaper behind tiles (WP 8.1 parallax style)

### Phase 3: Hub Apps
- [ ] Phone / Dialer — pivot tabs, call history timeline
- [ ] People — contact list with photo tiles, letter grouping
- [ ] Messaging — threaded conversations, Metro typography
- [ ] Photos / Gallery — grid + album pivots, pinch-to-zoom
- [ ] Calendar — month/agenda/day pivots, live tile with date
- [ ] Clock / Alarms — world clock, timer, stopwatch
- [ ] Files — simple file manager

### Phase 4: System Integration (rooted)
- [ ] Magisk module packaging
- [ ] SystemUI overlay: status bar, navigation bar
- [ ] Quick Settings panel (WP 8.1 Action Center style)
- [ ] Volume flyout overlay
- [ ] Lockscreen replacement
- [ ] RRO theme: system-wide font, colors, shapes
- [ ] Boot animation
- [ ] System sounds pack

### Phase 5: Camera
- [ ] Lumia Camera-inspired manual controls
- [ ] Hold-to-focus, tap-to-capture
- [ ] Pro mode: ISO, shutter speed, white balance, focus
- [ ] Simple post-processing

### Phase 6: Polish & Compatibility
- [ ] Multi-device testing (A51, Pixel, common LineageOS devices)
- [ ] Unrooted fallback mode testing (EMUI 12, OneUI, stock)
- [ ] Performance profiling & battery optimization
- [ ] Accessibility (screen readers, high contrast)
- [ ] Localization (Turkish, English as initial set)

## Typography

| Role | Font | Fallback |
|------|------|----------|
| Primary UI | Selawik | Noto Sans |
| Monospace | Cascadia Code | Noto Sans Mono |

> **Note:** Selawik Turkish/Latin Extended support needs verification. If coverage is incomplete, Noto Sans becomes primary.

## Accent Colors

### Classic 10 (from Windows Phone)
| Name | Hex | | Name | Hex |
|------|-----|-|------|-----|
| Lime | `#A4C400` | | Cobalt | `#0050EF` |
| Green | `#60A917` | | Indigo | `#6A00FF` |
| Emerald | `#008A00` | | Violet | `#AA00FF` |
| Teal | `#00ABA9` | | Pink | `#F472D0` |
| Cyan | `#1BA1E2` | | Magenta | `#D80073` |

### Extended Modern (pastel variants + new additions)
To be designed — softer palette for AMOLED-friendly dark theme usage.

## Tech Stack

| Component | Technology |
|-----------|-----------|
| Language | Kotlin |
| UI Framework | Jetpack Compose (hub apps) + Custom Views (tile engine, transitions) |
| Build System | Gradle (multi-module) |
| Min SDK | API 29 (Android 10) — for EMUI 12 fallback |
| Target SDK | API 34 (Android 14) |
| System Integration | Magisk Module + RRO (Runtime Resource Overlay) |
| Live Tiles | NotificationListenerService + WorkManager |
| Tile Persistence | Room (local tile layout database) |

### Why Compose + Custom Views?

Jetpack Compose for most UI — fast iteration, declarative, good for Metro's flat layouts. Custom Views for the tile engine and WP-specific transitions (pivot swipe, page entrance animations) where precise control over draw calls and touch handling matters.

## Project Structure

```
MetroUI4Android/
├── app/                          # Main launcher application
├── core/
│   ├── design-system/            # Typography, colors, spacing, motion
│   ├── tile-engine/              # Tile rendering, layout, animations
│   └── theme-engine/             # Accent colors, dark/light, RRO generation
├── hub/
│   ├── phone/                    # Dialer app
│   ├── people/                   # Contacts app
│   ├── messaging/                # SMS/MMS app
│   ├── photos/                   # Gallery app
│   ├── camera/                   # Camera app
│   ├── calendar/                 # Calendar app
│   ├── clock/                    # Clock/Alarms app
│   ├── files/                    # File manager
│   └── settings/                 # Metro-style settings
├── services/
│   ├── live-tiles/               # NotificationListenerService + tile updates
│   └── tile-providers/           # Per-app tile data adapters
├── system/
│   ├── magisk-module/            # Magisk module packaging
│   ├── systemui-overlay/         # SystemUI patches
│   ├── rro-theme/                # Runtime Resource Overlays
│   └── assets/                   # Sounds, wallpapers, boot animation
└── docs/
    ├── design/                   # UI specs, motion specs, screenshots
    └── architecture/             # Technical decisions, API designs
```

## Contributing

This project is in early planning. Contributions welcome once the foundation is laid.

## License

TBD — leaning toward GPLv3 for system components, Apache 2.0 for apps.

---

*Inspired by the design team at Microsoft who created something truly special with Windows Phone.*
