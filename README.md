# Tessera

**A design framework for Android apps inspired by the Metro design language of Windows Phone.**
Live tiles, pivots, bold typography and motion with a purpose, built with Jetpack Compose.

*Clean. Light. Open. Fast.*

<table>
  <tr>
    <td><img src="docs/images/start.png" width="200" alt="Start screen with live tiles"></td>
    <td><img src="docs/images/people.png" width="200" alt="People list with letter groups"></td>
    <td><img src="docs/images/conversation.png" width="200" alt="Messaging conversation with speech bubbles"></td>
    <td><img src="docs/images/date-picker.png" width="200" alt="Date picker with scroll wheels"></td>
  </tr>
  <tr>
    <td align="center">Start screen</td>
    <td align="center">People</td>
    <td align="center">Messaging</td>
    <td align="center">Date picker</td>
  </tr>
</table>

> **Status: early and experimental.** The framework is being extracted from a working launcher, one piece at a time. APIs will change.

## What is Tessera?

Windows Phone's design was typography-first, calm and fast. Its apps felt like one system because they shared the same building blocks. Tessera brings those building blocks to Android, so anyone can make apps in that style.

A *tessera* is a single tile in a mosaic. Each component is one piece, and together they make a complete, consistent look.

Tessera has two parts:

- **The framework:** themes, typography, controls, motion and live tiles you can use in your own Compose app.
- **A reference launcher:** a full start screen with apps built only from Tessera pieces. Every component is designed while building a real app with it, so the framework grows from actual use.

## Built for AI agents, readable by people

Many apps will be built by AI coding agents. Tessera is designed so an agent can build a convincing screen on the first try **and check its own result**:

- **Small, focused docs:** a short index plus one file per component, each with a working example and a screenshot.
- **Recipes by intent:** "settings page", "inbox", "form with pickers", so an agent starts from what it wants to build.
- **Hard-to-misuse APIs:** consistent names, opinionated defaults, and colours and fonts that come only from the theme.
- **Self-checking:** render any screen to an image on your computer, see an animation as a strip of frames, and run one command that flags anything that isn't in the Tessera style.
- **A Claude skill:** drop it in and Claude knows the design rules.

Self-checking works today: `./gradlew tesseraCheck` lists anything off-style with the fix, `./gradlew render` draws every component and animation to images on your computer, no phone needed, and [AGENTS.md](AGENTS.md) tells agents how to use both. Animations come out as filmstrips like this live tile flipping over:

<img src="docs/images/tile-flip.png" alt="A live tile flipping, frame by frame" width="100%">

The rest is on the roadmap below.

## What's inside today

| Module | What it gives you | Status |
|---|---|---|
| `tessera-core` | Theme with accent colours, Selawik typography, 37 icons (`TesseraIcons.all`), notification panel, and shared settings: the theme follows the accent and dark/light background chosen in Tessera Settings, live | Usable, API changing |
| `tessera-controls` | Pages and pivots, the app bar with its ••• button, date and time scroll wheels, list pickers, message boxes, letter headers and the letter-jump grid, text and picker fields, toggle switch | Usable, API changing |
| `tessera-tiles` | Live tiles: small, medium, wide and large sizes, flip and peek animations, press tilt, the turnstile transition, and edit mode with unpin, resize and animation buttons | Usable, API changing |
| `tessera-testing` | Render screens and animation filmstrips to images on your computer, without a phone | Usable |
| `tessera-check` | Style checker: flags hard-coded colours, rounded corners, Material components, missing Selawik and wrong title case | Usable |

### Reference apps

Each one is a separate app in `apps/`, built only from Tessera pieces:

| App | What it does |
|---|---|
| `apps/launcher` | Start screen with live tiles, app list, notification panel |
| `apps/calendar` | Today, calendar and settings pages; add, view, edit and delete appointments |
| `apps/messaging` | Conversation threads and Windows Phone speech bubbles; answers standard "text this number" links |
| `apps/people` | Contacts in alphabetical groups with call, text and email actions |
| `apps/settings` | Tessera Settings: the accent colour and clock format every Tessera app shares |

### Shared settings

Pick an accent colour once in **Tessera Settings** and every Tessera app follows, instantly, just like Windows Phone. Apps don't need any code for this: `TesseraTheme` reads the shared accent, and `TesseraTheme.settings` gives the clock format.

Any app can read these settings (they're only about the look), and only Tessera Settings can change them. Without Tessera Settings installed, apps use the defaults.

## A quick look

```kotlin
TesseraTheme(darkTheme = true) {
    TileGrid(
        tiles = listOf(
            TileData("mail", "Mail", TileSize.Wide, TesseraIcons.Email,
                liveContent = "3 new messages", animation = TileAnimation.Peek),
            TileData("calendar", "Calendar", TileSize.Medium,
                frontTitle = "3", frontSubtitle = "december"),
        ),
        onTileClick = { tile -> /* open the app */ },
    )
}
```

Tiles tilt when pressed, swing away in a turnstile when opened, and go into edit mode on long-press.

## The reference apps in more detail

- **Start screen:** live tiles in four sizes. The Calendar tile shows today's date and your next event, from whichever calendar app you use.
- **App list:** alphabetical, with a letter-jump grid.
- **Calendar:** your real events across today, calendar and settings pages.
- **Messaging:** works with your real texts; picture messages aren't supported yet.
- **People:** letter groups follow your language's alphabet, including Turkish.
- **Notification panel:** quick toggles and notifications.

They are developed and tested on a Samsung Galaxy A51 running LineageOS 21 (Android 14). The minimum is Android 10.

## Building

You need JDK 17 and the Android SDK (set `ANDROID_HOME`, or add `sdk.dir` to `local.properties`).

```bash
./gradlew assembleDebug
```

Install the launcher and the apps you want:

```bash
./gradlew :apps:launcher:installDebug :apps:calendar:installDebug :apps:messaging:installDebug :apps:people:installDebug :apps:settings:installDebug
```

After installing, choose **Tessera** as your home app.

To see components and animations without a phone:

```bash
./gradlew render
```

Images land in each module's `build/tessera-renders/` folder.

To check that code follows the Tessera style (theme colours, square corners, Selawik, title case, no Material look-alikes):

```bash
./gradlew tesseraCheck
```

## Design principles

1. **Typography over chrome:** text is the interface, not boxes and gradients.
2. **Content before navigation:** show the information and let people act on it.
3. **Motion with purpose:** every animation explains where you came from and where you're going.
4. **Authentically digital:** flat, honest, no imitation of real materials.
5. **Alive:** live tiles and subtle motion make the screen feel awake, never busy.

## Roadmap

- [x] Theme, typography, accent colours
- [x] Live tiles: sizes, flip, peek, tilt, turnstile, edit mode
- [x] Pages, app bar and alphabetical lists in the framework; each reference app is its own app
- [x] Shared settings: one accent colour and clock format for every Tessera app
- [x] Light theme (dark, light or follow phone, chosen in Tessera Settings)
- [x] System-wide status bar, action center and navigation bar without root (an accessibility service; turn it on in Tessera Settings > system bars)
- [x] Tessera's lock screen on every wake, in front of Android's own lock (which still guards the phone if it has a PIN); it steps aside for calls and alarms
- [x] Action center: choose which quick actions fill its slots and in what order; 3 or 4 rows when expanded
- [x] Backgrounds as on Windows Phone: start (theme colour, photo through tiles, full-screen photo) and lock screen (none, photo, Bing image of the day)
- [x] Fingerprint: unlocking Android's own lock (fingerprint or PIN) also clears Tessera's lock screen
- [x] Tessera PIN for the lock screen (Windows Phone keypad), stepping aside only for calls and alarms
- [x] Clock & Alarms app: alarms (Windows Phone 8.1 style, ringing over the lock screen with snooze/dismiss), timer and stopwatch
- [x] Pivots, scroll wheels, date and time pickers, list pickers and the message box in the framework
- [ ] Our own text and icon basics, so Material styles never leak in
- [x] Icons with a clear license: all icons are now Fluent UI System Icons (MIT)
- [x] Render screens and animation filmstrips on the computer (`./gradlew render`)
- [x] A style checker that flags anything off-style (`./gradlew tesseraCheck`)
- [x] `AGENTS.md` with the rules and the render check
- [ ] Per-component docs, recipes and a Claude skill
- [ ] A gallery app showing every component
- [ ] Tile API so other apps can publish their own live tiles
- [ ] First published release

## License

Tessera is licensed under the [Apache License 2.0](LICENSE).

It bundles:

- the [Selawik](https://github.com/microsoft/Selawik) font, unmodified, under the [SIL Open Font License 1.1](licenses/Selawik-OFL.txt);
- icons from [Fluent UI System Icons](https://github.com/microsoft/fluentui-system-icons) under the [MIT License](licenses/FluentUI-System-Icons-MIT.txt).

## Not affiliated with Microsoft

Tessera is an independent project inspired by the Metro design language. Windows Phone, Metro and Selawik are trademarks of Microsoft Corporation. This project is not endorsed by or affiliated with Microsoft.
