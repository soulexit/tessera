# Tessera: notes for AI agents

Tessera is a Jetpack Compose design framework inspired by the Metro design language of
Windows Phone, plus reference apps built only from it. Read this before changing UI.

## Map

| Path | What it is |
|---|---|
| `tessera-core` | `TesseraTheme` (colours, Selawik typography, shared settings), `TesseraIcons`, `TesseraQuickActions` (action center catalog), `TesseraBackgrounds`, phone shell pieces: `TesseraStatusBar`, `TesseraVolumeBar`, `NotificationPanel` (action center), `TesseraNavBar`, `LockScreen` |
| `tessera-controls` | `TesseraPage`, `TesseraPivot`, `TesseraPanorama`, `TesseraAppBar`, `TesseraAppBarButton`, `TesseraDatePickerPage`, `TesseraTimePickerPage`, `TesseraScrollWheel`, `TesseraListPickerPage`, `TesseraMessageBox`, `TesseraContextMenu`, `TesseraSoundPickerPage`, `TesseraPhotoViewer` (swipe-through pictures, shared by Files and Gallery), `TesseraButton`, `TesseraLetterHeader`, `TesseraIconHeader`, `TesseraLetterPicker`, fields, `TesseraToggleSwitch` |
| `tessera-tiles` | `TileGrid`, `Tile`, `TileData`: live tiles, edit mode, turnstile; `TileBackdrop` for photo backgrounds |
| `tessera-contacts` | `Contacts` (contacts, favourites, number lookup, WhatsApp check), `CallHistory`, `ContactPhoto`: shared by People and Phone |
| `tessera-weather` | `WeatherScene` (animated skies), `Forecast`, `OpenMeteo` (forecast and place search, no key), `SharedWeather` (the Weather app's forecast for the launcher's tile and lock screen) |
| `tessera-testing` | `TesseraRender`: renders UI and animations to PNG on the computer |
| `tessera-check` | Style checker behind `./gradlew tesseraCheck` |
| `apps/*` | Reference apps: launcher, calculator, calendar, camera (Lumia Camera on CameraX: pro dials, silent shutter), clock (Clock & Alarms), files, gallery, messaging, music (local songs and Radio Browser stations, Media3 session), people, phone, settings, weather. The launcher also hosts `NavBarService`, the accessibility service that draws the shell's status bar, action center, navigation bar, volume bar and lock screen over Android's (no root) |

## Build

JDK 17 and the Android SDK (`ANDROID_HOME` or `sdk.dir` in `local.properties`).

```bash
./gradlew assembleDebug
```

## Check your work without a phone

```bash
./gradlew render
```

Renders every module's previews and animation filmstrips to `<module>/build/tessera-renders/*.png`
and prints the list. **Look at the PNGs after any UI change.** Renders are deterministic: time is
controlled, so the same code gives the same pixels.

To add one, write a Robolectric test in the module's `src/test` (copy `TileRenders.kt` or
`ControlRenders.kt`):

```kotlin
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class MyRenders {
    @get:Rule val tessera = TesseraRender()

    @Test fun inbox() = tessera.render("inbox") { InboxScreen() }

    @Test fun tileFlip() = tessera.filmstrip("tile-flip", startMs = 5000, durationMs = 600, frames = 7) {
        Tile(myTile, cellSize = 60.dp)
    }
}
```

- `render(name) { … }`: one image, after entrance animations settle.
- `filmstrip(name, durationMs, frames, startMs) { … }`: the animation as one strip, each frame labelled with its time.
- `trigger = { tessera.compose.onNodeWithText("Maps").performClick() }` starts tap-driven animations.
- Several renders may share one test; reuse the same content lambda to keep state (e.g. an opened app bar).
- Try a narrow screen too (`w320dp`); clipping bugs appear there first.

## Check the style

```bash
./gradlew tesseraCheck
```

Checks every module's `src/main` Kotlin against the rules below and prints one line per problem,
`file:line:column: [rule] message Fix: …`, failing if there are any. **Run it after any UI change.**

| Rule | Flags |
|---|---|
| `hard-coded-color` | `Color.White`, `Color.Black`, `Color.Gray…`, `Color(0x…)` |
| `rounded-corners` | `RoundedCornerShape`, `CircleShape`, `CutCornerShape` |
| `material-component` | Material imports with a Tessera equivalent (`Switch` → `TesseraToggleSwitch`, `AlertDialog` → `TesseraMessageBox`, …) |
| `text-font` | `Text(…)` without `fontFamily =` or `style =` |
| `title-case` | Lowercase app titles, or capitals in page, pivot and message box titles |

When breaking a rule is right (an always-dark lock screen, a Metro circle), say why in a comment
ending `tessera-check: allow <rule>` on the line or the line above; `allow-file <rule>` covers a
whole file. Don't use it just to silence the checker.

Also run Android lint on the modules you touched (e.g. `./gradlew :apps:launcher:lintDebug`). Tessera
supports Android 10 (API 29), and lint's `NewApi` check is what catches calls that only exist on
newer Android; an Android 10 phone crashed on one (`ContentProvider.requireContext()`, API 30).

## Rules

- Colours come only from `TesseraTheme.colors` (accent and dark/light follow Tessera Settings). Never hard-code `Color.White`/`Color.Black`: use `textPrimary`, `textSecondary`, `textTertiary`, and `textOnAccent` on accent backgrounds.
- Check both themes: `tessera.render("light-…", darkTheme = false) { … }`. Always-dark screens (lock screen) call `TesseraSystemBars(dark = true)`.
- Use `TesseraPage` for full screens: uppercase app title, lowercase page title.
- Text uses `TesseraFontFamily`. Titles and labels are lowercase, as in Windows Phone.
- No rounded corners on tiles, fields or buttons, except the round app bar buttons.
- Put anything a second app needs into a framework module, not into an app.
- Text people see goes in string resources (`values/strings.xml`), with Turkish in `values-tr/`. Tessera's own language setting (Settings > language+region) reaches Compose through `TesseraTheme`, so use `stringResource`; outside Compose (tiles, services, notifications) use `TesseraLanguage.string(context, id)`. Render Turkish with the `tr-` qualifier (`@Config(qualifiers = "tr-w360dp-h800dp-xxhdpi")`); its words run longer.

## Gotchas we hit

- **Other apps' glyphs live in the launcher.** `AppGlyphs` gives each app a one-colour icon: Tessera's own glyph, else its own icon without colours (`IconMask`: the themed icon on Android 13+, else the white logo of its adaptive icon), else a popular app's logo (Simple Icons, `ic_brand_*`), else a Fluent glyph for its Android role. Add brands there, not to `TesseraIcons`.
- **Android's vector parser misreads packed arc flags.** SVG paths like `a1 1 0 01-2 0` (flags `0` and `1` run together) draw mangled shapes; write the flags out (`a 1 1 0 0 1 -2 0`) when converting icons.
- **Icons fill their box.** `TesseraIcons` are Fluent UI System Icons on a 24×24 grid: filled for tiles and apps, outlined for actions. They fill the size you give them, so keep them modest (about 40dp on a medium tile, 18–20dp in bars and lists). Add new icons from the same set and list them in `TesseraIcons.all`.
- **Taps outside a parent's bounds are ignored.** A child drawn beyond its parent (like tile corner buttons) only receives taps inside the parent's area, so make the parent cover it.
- **Overlapping siblings swallow taps.** Only the topmost sibling under the finger gets the touch; disable full-width overlays when they're not needed.
- **Big numbers clip.** Font line boxes are taller than the digits, and fixed sizes clip on smaller screens. Scale with the available size, as `Tile` does with `cellSize`.
- **One transform, one pivot.** Don't combine animations with different pivots in one `graphicsLayer`; give each its own.
- **Locale-aware casing.** `"I".lowercase(Locale("tr"))` is `"ı"`. Use the user's locale for people's names and `Locale.ROOT` for app names.
- **Lifecycle calls belong on the main thread.** Removing a lifecycle observer from a timeout callback crashes; poll `lifecycle.currentState` from a coroutine instead.
- **`captureToImage` hangs under Robolectric here.** `TesseraRender` draws the window itself; use it instead.
- **State changed from a test needs a nudge.** With the clock under manual control, Compose may not notice a state write from test code until a frame later; call `Snapshot.sendApplyNotifications()` after writing (`TesseraRender` does this for its own content swaps).
- **Pagers centre short pages.** `HorizontalPager` centres page content vertically by default; `TesseraPivot` aligns it to the top, as Windows Phone did.
- **Overlays outside an activity need a frame clock.** Compose animations started from a service's own coroutine scope crash ("A MonotonicFrameClock is not available"); use `AndroidUiDispatcher.Main`. `NotificationPanelState` does this itself.
- **Android's shade wins the top edge.** System UI catches pulls from the top before any overlay; `NavBarService` sees the full-height shade window appear, closes it and opens Tessera's action center (never while the phone is locked). Only an untitled System UI window counts as the shade: the power menu is full-screen too (titled on One UI, owned by `android` on EMUI), and swapping it out once left both phones unable to restart.
- **Force-stopping the launcher turns the system bars off.** Android removes a force-stopped app's accessibility service from the enabled list; reinstalling keeps it. Test with `adb install -r`, not `am force-stop`.
- **EMUI doesn't reconnect the notification listener after an update.** The launcher works around it (`TesseraNotificationService.rebindIfNeeded`: turns its own listener component off and on); check `dumpsys notification` "Live notification listeners" if the action center is empty.
- **Install Tessera Weather before the launcher.** The launcher reads the forecast with `tessera.permission.READ_WEATHER`, a signature permission Weather declares; same rule as below.
- **EMUI won't start Tessera Settings for another app's background work.** Just after Settings is reinstalled, the launcher's service couldn't read the shared settings (Settings wasn't running, and EMUI didn't start it), so the bars fell back to the dark defaults. `TesseraSettings.read` now falls back to the last values that app read, and `rememberTesseraSettings` retries until Settings answers.
- **Install Tessera Settings before the apps that change shared settings.** `tessera.permission.CHANGE_SETTINGS` is a signature permission Tessera Settings declares; an app installed before it doesn't get it until reinstalled.
- **`uiautomator dump` pauses accessibility services.** It takes over Android's accessibility connection, so Tessera's system bars and lock screen vanish while it runs. Don't use it to test them; tap by coordinates from a screenshot instead.
- **Judge speed on release builds.** Debug builds run Compose unoptimised: on the A51 the start screen had 22% janky frames in debug and under 8% in release. Install `./gradlew :apps:<app>:assembleRelease` (signed with the debug key, so it replaces a debug install) before judging performance, and check `adb shell dumpsys gfxinfo <package>`.
- **Read moving values late.** Positions and angles that change every frame (drags, slides, flips) belong in `Modifier.offset { }` / `graphicsLayer { }` lambdas or a `derivedStateOf`, not in composition, or every frame rebuilds the tiles. Cache drawable-to-bitmap conversions with `remember`.
- **Apps can't bring themselves back from the background.** Since Android 10 a background app can't start an activity, even with a foreground service. Tessera's accessibility service can, so the shell does it: `NavBarService` reopens a ringing alarm's full-screen page after an unlock, by sending that notification's `fullScreenIntent`.
