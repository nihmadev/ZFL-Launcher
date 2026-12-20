# ZFL Launcher on a real phone

These screenshots were captured on December 20, 2026 with the release build
on a POCO X5 running Android 14. Each PNG is a 1080×2400 capture at 375 dpi.
The demo profile uses the same home layout and wallpaper as the primary profile.
Liquid Glass runs on High with 100% refraction and 40 dp of background blur.
The weather widget previews show Warsaw.

## Page transitions

The recordings below each show the same four 350 ms swipes between the same two home
pages, captured from the release build on a POCO X5 with Liquid Glass at High
quality, full refraction, and a 40 dp background blur. The selected transition
was changed through the launcher's settings before each recording. No motion
interpolation was used.

| Effect | GIF preview | 60 fps video |
|---|---|---|
| Default | [GIF](transitions/default.gif) | [MP4](transitions/default.mp4) |
| Rotation | [GIF](transitions/rotation.gif) | [MP4](transitions/rotation.mp4) |
| Flip | [GIF](transitions/flip.gif) | [MP4](transitions/flip.mp4) |
| Zoom In | [GIF](transitions/zoom-in.gif) | [MP4](transitions/zoom-in.mp4) |
| Alpha | [GIF](transitions/alpha.gif) | [MP4](transitions/alpha.mp4) |

Every export contains 360 frames over six seconds. MP4 files are 648×1440
at a constant 60 fps. GIFs are 324×720 and use alternating 10/20 ms frame
delays to average 60 fps; GIF timing has 10 ms precision, and some viewers
slow down short frame delays. Use the MP4 versions for consistent playback.

Android's original recordings come from a 120 Hz display and have variable
frame intervals, including longer holds when the screen is still. The median
interval among source frames less than 25 ms apart was 8.33–8.38 ms across the
five recordings. Constant-rate exports drop or repeat frames where needed.
These captures show the effects; they are not a performance benchmark.

## Home, folders, and apps

| Home screen | Hourly outlook | Today widgets |
|---|---|---|
| ![Home screen](01-home-screen.png) | ![Hourly forecast for Warsaw](04-weather-page.png) | ![Today widgets](05-today-widgets.png) |

| Folder | App menu | App Library |
|---|---|---|
| ![Productivity folder](02-folder.png) | ![App menu](03-app-menu.png) | ![App Library](06-app-library.png) |

| Library category | Library search | Home search |
|---|---|---|
| ![Productivity category](07-library-category.png) | ![Library search](08-library-search.png) | ![Home search](09-home-search.png) |

Search also finds launcher settings. Type “glass” to open Glass & Blur directly.

<img src="39-search-settings.png" alt="Glass and Blur in home search results" width="240">

## Editing and widgets

| Edit mode | Edit actions | Widget gallery |
|---|---|---|
| ![Edit mode](10-edit-mode.png) | ![Edit actions](11-edit-actions.png) | ![Widget gallery](12-widget-gallery.png) |

| World Clock widget | Full Forecast widget |
|---|---|
| ![World Clock](13-clock-widget.png) | ![Warsaw forecast](14-weather-widget.png) |

## Settings

| Settings | More settings | Gestures and navigation |
|---|---|---|
| ![Settings](15-settings.png) | ![More settings](27-settings-more.png) | ![Gestures and navigation](16-general-settings.png) |

| Screen grid | Weather | Import layout |
|---|---|---|
| ![Screen grid](17-grid-settings.png) | ![Warsaw weather settings](18-weather-settings.png) | ![Import layout](19-import-layout.png) |

| Glass and blur | Icons | Home screen and dock |
|---|---|---|
| ![Glass and blur](20-glass-settings.png) | ![Icons](21-icon-settings.png) | ![Home screen and dock](22-home-dock-settings.png) |

| More dock controls | Context menu | Page transitions |
|---|---|---|
| ![More dock controls](23-home-dock-settings-more.png) | ![Context menu](24-menu-settings.png) | ![Page transitions](25-transition-settings.png) |

| App animations | Hidden apps | Custom icons |
|---|---|---|
| ![App animations](26-animation-settings.png) | ![Hidden apps](28-hidden-apps.png) | ![Custom icons](29-custom-icons.png) |

| App names | Language | License |
|---|---|---|
| ![App names](30-app-names.png) | ![Language selection](37-language.png) | ![License](31-license.png) |

| Animation tuning | Blur strength | Island |
|---|---|---|
| ![App card timing and easing](32-animation-tuning.png) | ![Liquid Glass and background blur](38-glass-blur.png) | ![Island settings](36-island.png) |

| Folders | App Library | Backup and restore |
|---|---|---|
| ![Folder appearance](34-folder-settings.png) | ![App Library organization](35-library-settings.png) | ![Backup and restore](33-backup-restore.png) |
