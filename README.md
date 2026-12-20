<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png" alt="ZFL Launcher logo" width="160" height="160">
</p>

<h1 align="center">ZFL Launcher</h1>

<p align="center">
  <strong>Zero-Fee Launcher</strong>
  A free, open-source Android launcher with an elegant, iOS-inspired home screen.<br>
  Frosted glass, soft corners, and room to make it yours. No ads. No tracking.
</p>

## A familiar frustration

You find an iOS-style launcher that looks beautiful in screenshots. You install it,
arrange your apps, and try to settle in. Then come the ads, the awkward workarounds,
the glitches, and the crashes. It works—until it doesn't. Sound familiar?

ZFL started with that same frustration. Built by someone tired of the same things
you are, it aims to make a beautiful home screen feel like a comfortable part of
your phone. A launcher is something you use every day; it should be dependable,
pleasant, and leave you alone to enjoy it.

**ZFL stands for Zero-Fee Launcher.** Free to use, open to explore, and built without
ads or trackers. It brings the visual character of iOS to your Android home screen:
translucent glass, softly rounded icons, and familiar ways to organize your apps.

The project is still in early development. There is more to polish, and reliability
is a goal we keep working toward.

## Make yourself at home

- **A softer look.** Frosted glass surfaces, rounded icons, and a translucent dock
  give your wallpaper room to shine.
- **Your own arrangement.** Move apps between pages, keep favorites in the dock,
  and bring related apps together in folders.
- **Apps within reach.** Find apps, app shortcuts, ZFL settings sections, and
  instant calculator answers in local home screen search, or browse the App
  Library when you want to see everything.
- **Useful little details.** Add clocks, calendars, photos, weather, or widgets
  from your installed apps.
- **Personal touches.** Customize icons, labels, and page transitions to make the
  home screen feel like yours.

## On a real phone

Captured on a POCO X5 running the release build with Liquid Glass on High.

<table>
  <tr>
    <td align="center"><img src="etc/01-home-screen.png" alt="Home screen with two folders, app suggestions and a five-icon dock" width="240"><br>Home screen</td>
    <td align="center"><img src="etc/05-today-widgets.png" alt="Today page with app suggestions, calendar, clock and battery widgets" width="240"><br>Today widgets</td>
    <td align="center"><img src="etc/06-app-library.png" alt="App Library with categorized apps" width="240"><br>App Library</td>
  </tr>
  <tr>
    <td align="center"><img src="etc/02-folder.png" alt="Open Productivity folder" width="240"><br>Folders</td>
    <td align="center"><img src="etc/12-widget-gallery.png" alt="Gallery of available widgets" width="240"><br>Widget gallery</td>
    <td align="center"><img src="etc/20-glass-settings.png" alt="Glass and blur customization controls" width="240"><br>Make it yours</td>
  </tr>
  <tr>
    <td align="center"><img src="etc/39-search-settings.png" alt="Home search finding Glass and Blur" width="240"><br>Search settings</td>
    <td align="center"><img src="etc/32-animation-tuning.png" alt="Timing and easing controls for opening apps" width="240"><br>Animation tuning</td>
    <td align="center"><img src="etc/33-backup-restore.png" alt="Backup summary and export to a file" width="240"><br>Backup and restore</td>
  </tr>
</table>

Explore the [full screenshot gallery](etc/README.md) for search, menus, editing,
widget sizes, and settings.

### Page transitions

Five ways to move between your home screen pages, recorded on the same phone
with the release build, Liquid Glass at High quality, and a custom wallpaper.

<table>
  <tr>
    <th>Default</th><th>Rotation</th><th>Flip</th><th>Zoom In</th><th>Alpha</th>
  </tr>
  <tr>
    <td><img src="etc/transitions/default.gif" alt="Default page transition" width="140"></td>
    <td><img src="etc/transitions/rotation.gif" alt="Rotation page transition" width="140"></td>
    <td><img src="etc/transitions/flip.gif" alt="Flip page transition" width="140"></td>
    <td><img src="etc/transitions/zoom-in.gif" alt="Zoom In page transition" width="140"></td>
    <td><img src="etc/transitions/alpha.gif" alt="Alpha page transition" width="140"></td>
  </tr>
</table>

[Watch the 60 fps videos](etc/README.md#page-transitions) for smoother playback.

## Gestures and Home

Open **Settings → Gestures and Home**. Swipe up, swipe down, double tap on empty
space and pressing Home again each have a saved assignment. Choose no action,
Search, App Library, an installed app (activity and profile), Settings,
Notifications, Quick Settings, or Lock Screen. Repeat Home also offers
**Main home page**. App Library is offered only while its page is enabled;
disabling the page later preserves its assignment and shows it as unavailable.
It does not enable itself again. Notifications, Quick Settings, and Lock Screen
run via `AccessibilityService.performGlobalAction(...)` through ZFL's
accessibility service when enabled by the user.

| Setting | Default |
| --- | --- |
| Swipe down | Search |
| Swipe up / empty-space double tap | No action |
| Repeat Home | Main home page |
| Return from a launched app | Keep the current page |
| Main home page | First home page |
| Today / launcher haptics | Enabled |

Reset on this settings screen restores these defaults. Existing search direction
settings migrate once: Down assigns Search only to swipe down, Up only to swipe
up, Disabled to neither. The older swipe-down boolean is honored when no valid
direction was saved. New assignment keys win, including unknown values (which
safely behave as No action). Legacy keys are removed after migration.

Home closes the top menu, dialog, editor, search, folder or edit mode before any
Repeat Home action can run. A separate Home press on the exposed desktop runs the
assignment once. **No action** leaves the page as it is. Return navigation and the
existing return animation are separate from Repeat Home: returning from a launched
app follows the chosen return policy; Settings and permission-screen resumes do
not become repeat presses. A background HOME Intent also follows the return policy.

The main page is a home-page ordinal, independent of Today and the library. If that
page disappears, its ordinal is clamped to the nearest existing home page (or the
first if none remain). This does not reorder apps or save the layout while paging.
Hiding Today removes its UI from the pager while preserving its saved widgets,
photos and hosted widget IDs, including stack contents. Re-enabling it restores
them. Disabling a page while viewing it selects the main home page.

| Input priority | Owner |
| --- | --- |
| Open overlay/editor, active drag, edit mode | Existing local interaction; global assignments disabled |
| Horizontal axis after touch slop | Home pager |
| Vertical gesture on scrollable hosted content | The widget |
| Other vertical gesture on a Smart Stack, including its edges | The stack |
| Remaining vertical page gesture | Assigned swipe |
| Double tap outside all occupied grid spans | Empty-space assignment |

The swipe region remains the home page, including icons where the child does not
consume the drag. Near-diagonal starts get a short window to settle. In **Gestures
and Home → Swipe sensitivity**, Low, Standard and High require 56, 40 and 28 dp
respectively. A quick flick (900 dp/s) can trigger at half distance after twice
the system touch slop. Actions run once on release. Consumed sequences, extra fingers,
cancellation, focus loss and removal of the handler invalidate it. An ordinary app
tap does not wait for a double-tap timeout.

App targets retain the exact component and profile, never a label or arbitrary
Intent URI. Missing apps and unavailable profiles do nothing; the assignment stays
visible and can be replaced or reset. Targets are checked again by LauncherApps
before launch. Haptics controls ZFL's lift, tick, threshold and switch feedback,
including the long press created by its widget host; platform haptic preferences
still apply. It does not control vibration inside another app or widget.

## Island

**Settings → Island** enables an optional music capsule above other apps. It is off
on fresh installs and updates. Grant **Display over other apps** and **Notification
access for music** using the buttons on that page. Returning from a permission
screen rechecks the actual grants; leaving or cancelling the screen grants nothing.
The music button opens Android's special notification-access list. On Android 13+
an APK installation can additionally be blocked by Restricted Settings; this must
be allowed in the system's app information UI before notification access can be
enabled. ZFL cannot grant this access itself.
Charging events also require the music listener to be connected.

The system-bound `IslandListenerService` owns a single `TYPE_APPLICATION_OVERLAY`
window, independently of Home. No foreground service or background Activity launch
keeps it alive. With Island off, it has no media subscriptions, receivers or window.
The system and OEM control listener binding; force-stop and battery restrictions
are respected, so automatic startup is not guaranteed.

Compatible platform MediaSessions provide the artwork, title, artist, playback
state and supported play/pause/previous/next controls. Sessions retain their token
identity, including multiple sessions from one player. Playing sessions take
priority; within a priority the current session is retained. Paused music remains
for 30 seconds. Tap the capsule to expand; use the collapse button or wait 12 seconds.
Seek is enabled only with a known position, duration and seek action. Otherwise a
known position is an indicator. Tapping the artwork/title opens the player only
when its session provides an Activity PendingIntent; Android launch restrictions
still apply, and a platform-blocked launch may not report a failure to ZFL.

Optional charging indication shows a new unplugged-to-plugged transition for four
seconds. The initial battery snapshot is a baseline, and repeated broadcasts do
not extend it. Charging cannot interrupt expanded music controls. Screen off,
Keyguard, disabled settings and revoked access remove the window and cancel delayed
presentation. Unlock starts compact with live data. Runtime data is not saved.

The window stays below the status bar/cutout, leaves other apps focused, and uses
only the bounds of the capsule/card. Collapse is explicit or timed; there is no
full-screen outside-touch catcher. Landscape uses the compact presentation;
insufficient space hides Island. Apps that hide overlays and protected system
surfaces remain outside its control.

Island reuses ZFL's glass contour and highlight with a readable translucent dark
body. It does not sample wallpaper or capture/blur another app. Artwork is limited
to an owned 192-pixel thumbnail (at most 144 KiB of ARGB pixels), decoded off the
main thread from session bitmaps; artwork URIs are never loaded. Only visible,
expanded progress ticks at 1 Hz while playback advances. No sensor or animation
loop runs in a settled capsule.

The first implementation has JVM policy/regression coverage, but its Android
window lifecycle, player interoperability, touch behavior, morph appearance and
idle/frame performance still require validation on a connected device. It does
not integrate calls, messages, navigation, third-party timers or other notifications.

## Graphics quality

Glass, the blur behind folders and menus, and page effects are the heaviest things a
launcher draws. **Settings → Glass and blur → Graphics quality** picks how much of the
GPU they may use:

| Choice | What you get |
| --- | --- |
| **Auto** (default) | The launcher starts from what the phone reports and watches the GPU time of the frames it actually draws. When animations keep missing the display's frame budget, it steps down one tier, once the screen is idle (never in the middle of an animation). It never steps back up on its own: a cheaper tier is always faster, so its frames can't show that a richer one would fit. The learned tier is kept for this phone, its system build and the app version; nothing else is recorded and nothing leaves the phone. |
| **High** | Always the full look. |
| **Efficient** | Always the cheapest tier, easiest on the battery. |

The tiers keep the same shapes, tint, edge highlight and light:

| Tier | Liquid glass | Glass on moving content (a swiped page, the dock sliding away, a folder opening) |
| --- | --- | --- |
| High | The full lens, with chromatic aberration on the rim | Samples the wallpaper where it is in every frame |
| Medium | The lens without chromatic aberration | Reuses the lens rendered at its resting place while it moves |
| Low | Drawn as Frosted glass | Reuses its resting place too |

Auto starts at Low on Android Go and phones with less than 3 GB of RAM, at Medium with
about 4 GB, and at High otherwise (and always when the phone declares the Android 13
media performance class or newer). While the phone reports severe thermal throttling,
Auto draws one tier lower and returns when it cools down.

## Backup & Restore

Open **Settings → Backup & Restore** to export your entire setup into a single
versioned `.zfl` ZIP archive (`manifest.json`, `layout.json`, `settings.json`,
`icons/*`, and `widgets/*`) using Android's system file picker (Storage Access
Framework). Restoring a `.zfl` file previews its creation date, app version,
and counts before replacing your pages, dock, folders, App Library configuration,
settings, custom labels, custom icons, and widget photos. Built-in widgets and
Smart Stacks are preserved; third-party app widgets (`AppWidgetItem`) whose
host IDs are unavailable on another device or after reinstallation are cleanly
skipped with a preview warning.

Before installing an update, ZFL also writes a backup on its own to app-private
storage (`pre-update-<old>-to-<new>.zfl`, the two newest are kept). They are listed
under **Before Updates** on the same screen and restore like any other backup.

## Software Update

ZFL updates itself from this repository's
[GitHub Releases](https://github.com/nihmadev/ZFL-Launcher/releases). Open
**Settings → System → Software Update** to see the current version, the new one
with its size and changes, and a single **Download and Install** button.

- **Finding updates.** About once a day (Android `JobScheduler`, only with a network,
  and only on Wi-Fi with **Download on Wi-Fi Only**), when you open the settings and
  the last check is older than 12 hours, and when you tap **Check for Updates**. The
  home screen itself never checks. Drafts and pre-releases are never offered.
- **Notifications.** One quiet notification per new version on the low-importance
  "Software updates" channel; tapping it opens Software Update. **Skip This Version**
  silences a version. Android 13+ asks for the notification permission only when you
  turn on **Update Notifications** or first tap **Check for Updates**.
- **Verification.** Only the asset named `ZFL-Launcher-<version>.apk` in this
  repository's release downloads is used. Before installing, ZFL checks its size
  and SHA-256 against the published `.sha256` file, and that the APK is
  `com.zfl.launcher` with a higher `versionCode`, signed with the same certificate
  as the installed app. A file failing any check is deleted and nothing is installed.
- **Installing.** Your settings and layout are saved and backed up first, then the
  system installer (`PackageInstaller`) takes over; Android asks you to allow
  **Install unknown apps** for ZFL once and usually to confirm the first update.
  The launcher restarts on the new version with your setup.
- **Manual updates.** Debuggable builds, and releases signed with another key than
  the installed app, can't be installed in place: Software Update says so and opens
  the release page instead.

## Privacy comes with it

No advertising SDKs, trackers, analytics, crash reporters, Firebase, or Google Play
Services. Your layout and settings are stored on your phone.

The optional weather feature uses Open-Meteo for city searches and forecasts,
sending the city query or forecast coordinates needed for those requests. It needs
no account or API key. Choosing **Current Location** requires approximate location
access; you can choose a city manually instead. Web searches open in an external app.

Software Update contacts `api.github.com` to read the latest release of this
repository (with automatic checks, about once a day; you can turn them off) and
`github.com` (with its download host) only when you tap **Download and Install**.
The requests carry no token and nothing about your device or you: only a
`User-Agent` of `ZFL-Launcher/<version>` and, to keep repeat checks small, the
`ETag` of the previous answer.

Choose **Settings → Glass and blur → Glass background** or pick a source during setup.

- **Private** (recommended) uses the system picker. ZFL stores one resized copy
  locally, outside backups. It does not set the system wallpaper. Choose a matching
  photo again after changing wallpapers. You can replace or delete the copy in settings.
- **Automatic** follows the system wallpaper using **All files access**. ZFL uses
  this grant only for the wallpaper bitmap. Existing grants keep working. Live
  wallpapers and unavailable images fall back to a translucent tint.
- **Tint only** skips image loading. Switching modes retains your private copy
  until you delete it. Revoke an existing Android grant in system settings if desired.

The Home suggestion can be hidden permanently. The source remains available in settings.

Backup & Restore uses the system file picker (Storage Access Framework) and does not
request extra storage permissions. Calendar access is requested when you choose
to show upcoming events in a widget.
Island's optional notification access is used only to query/control MediaSessions;
notification delivery types are filtered out and ordinary notification payloads
are not read. It stores no tracks, session tokens, PendingIntents or artwork, and
does not use the network. ZFL's optional accessibility service (`IslandWindowService`)
receives no accessibility events and cannot read screen content; it is used only
for the Island overlay window and user-assigned system gestures (Notifications,
Quick Settings, Lock Screen).

## Try it

ZFL runs on **Android 12 or newer**. To build it, use JDK 17 and the Android SDK,
or open the project in Android Studio. With your Android device connected, run:

```bash
./gradlew :app:installDebug
```

Press Home and choose **ZFL Launcher** as your home app.

### Build modes

- `./gradlew :app:assembleDebug` keeps debugging and Compose tooling available,
  skips R8, resource shrinking, and PNG crunching. Gradle caches task outputs and
  configuration for repeated builds; avoid `clean` during normal development.
- `./gradlew :app:assembleRelease` enables R8 full mode with strict keep rules,
  code shrinking, obfuscation, optimization, integrated resource shrinking, and
  PNG crunching. Classes may be repackaged and access widened for optimization.
  Release also removes Kotlin Intrinsics null checks: invalid nulls passed from
  Java/platform code may fail later, or no longer fail at the original boundary.
  Debug retains those checks. See the [R8 global options](https://developer.android.com/topic/performance/app-optimization/global-options).

The R8 modes above are already defaults in AGP 9.4; the project pins them
explicitly. Dependency keep rules and release stack-trace mapping are retained.
The release APK currently uses the development debug signing key.

Gradle uses up to two workers and the Kotlin daemon has a 1 GiB heap limit to
bound memory use. On a larger machine, override these in your user-level
`~/.gradle/gradle.properties` or use `--max-workers=4`.

## Help shape ZFL

Bug reports, thoughtful suggestions, translations, and pull requests are welcome.
If something feels awkward or breaks in everyday use, that is worth fixing.

For code contributions, keep comments and identifiers in English and put interface
text in `res/values/strings.xml`, with translations in `values-xx/`. Preserve the
project's privacy principles: contributions adding ads, analytics, or trackers
will not be accepted.

## License

ZFL Launcher is free software under the
[GNU General Public License v3.0 or later](LICENSE) (`GPL-3.0-or-later`).
