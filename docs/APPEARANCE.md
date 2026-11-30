# Interface appearance

The main Settings page has an Appearance selector: System, Light and Dark.
It persists through the existing LauncherSettings store as `app_theme`; a missing
or unrecognized value uses System. Icon artwork appearance remains a separate choice.

Both Activities provide the selected Material theme and an immutable custom palette.
Shared settings colors and panel tokens read that composition-scoped palette.
Drawing callbacks capture their colors in composition; they do not call composables
from Canvas callbacks. No global mutable palette or new dependency is introduced.

The palette covers settings and alerts, home-screen controls, dock/folder glass,
menus, search, App Library, widget sheets and built-in widget text, plus onboarding.
Photos, app artwork, weather skies and clock faces keep their own content colors.
White wallpaper labels and the camera Island's black capsule keep local contrast
independent of the interface palette. Third-party widgets still own their content.

Light glass has an 80% white floor. With the selected secondary text color, the
flat sRGB calculation over a black backdrop gives 4.90:1 contrast. The tint slider
continues to vary opacity above that floor. Liquid and Frosted share the policy;
the Liquid tone cache includes the resolved tint, so a theme change invalidates it.
AndroidX ColorUtils darkens accents only as far as needed for 4.5:1 against that
minimum light background. These calculations are not a rendered-pixel audit.

The access notice uses actual wallpaper permission, not whether a wallpaper image
has finished loading. This avoids showing an incorrect header that takes height
from the icon grid when access is already granted.

## Verification boundary

Kotlin/Java syntax checks, pure JVM theme-policy tests, XML checks and translation
coverage checks can run without an Android build. They do not establish that the
Compose bridge or final colors render correctly on a phone. Android compilation,
lint, installation, real UI and performance checks remain pending for this draft.

Before merging, exercise System/Light/Dark from the real selector, reopen both
Activities and restart the app. Change Android's system theme while System is
selected. Check settings fields and dialogs, search, folders, dock, long-press
menus, onboarding and widget sheets over both bright and dark wallpapers, with
Frosted/Liquid and blur disabled. Confirm icon-artwork choices and saved layout
remain unchanged. Verify the access notice disappears with an existing grant,
including while the wallpaper image is unavailable, and check the resulting grid.
