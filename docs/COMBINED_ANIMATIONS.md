# Combined launcher animations

This draft integrates the native View animation runtime from
[launcher-combined-animations](https://github.com/IvanChanPing/launcher-combined-animations)
at `bb805b27d50fa607b593b691afad709d9831097e` into ZFL.

## Renderer boundary

`NativeTransitionCell` embeds the original HomeIcon content in a real `ComposeView`
through `AndroidView`. The native runtime can therefore draw a complete cell and
temporarily change its alpha without substituting invisible placeholder Views.
Settings, badges, haptics and icon cache access inherit the parent composition.
Views are not recycled across app identities, and disposal unregisters each cell.

`IconGrid` supplies its actual packed cell positions and measured geometry. Only
the current eligible page participates. The page pill and dock share one native
strip, so dock icons are not also registered as grid flights. Empty grids are
registered independently of cells. Selected artwork comes from ZFL's existing
styled bitmap cache; missing artwork uses the ordinary launch path.

`MainActivity` implements `LauncherHost` and forwards lifecycle and Home events.
Its existing `LauncherApps.startMainActivity` route still owns component/profile
checks and launch statistics. A handled tap does not also execute the immediate
launch. The native handoff consumes its prepared ActivityOptions once.

The existing open/close preference controls interception; the existing resume
preference controls native entry. Unsupported library/search/widget/shortcut
sources keep their ordinary launch path. The old Compose resume effect remains
available when the current surface is not the native workspace. The animation adapter
adds no settings, permissions, diagnostics transport or network dependencies.
The separate interface appearance selector is documented in [APPEARANCE.md](APPEARANCE.md).

The only runtime API extension is `shouldAnimateEntry`, with a default of true.
ZFL opts out for unsupported surfaces before pre-draw suppression; loading is
checked first so the initial entry token is not consumed before layout exists.
The reference motion tables and selected-card animators are unchanged.

## Boundaries

- This is a white launcher-owned card, not control over another app's live window.
- The runtime uses rounded-rectangle card clipping; ZFL's baked icon can use
  continuous corners. Device review must assess that boundary rather than claim
  exact mask parity.
- The selected source must still be attached and visible on return. A dismissed
  folder has no persistent cell destination; the engine then uses grid-only entry.
- MainActivity keeps lifecycle and launch authority together. It and the imported
  controller are above the 450-line target but remain below the 550-line ceiling.
- Preserve the source provenance and existing Apache notices in the runtime.
  The source repository has no repository-wide license file at the pinned revision;
  contributor licensing must be resolved before merge or redistribution.

## Validation and acceptance

This is a **source-only draft**, not a release. Android compilation, lint,
installation, actual UI interactions and device performance have not been run.
The PR commit skips CI because Android compilation was not authorized in this work.
Remove that skip with an authorized follow-up commit before merge.

Source validation uses the existing Kotlin parser and JDK Java parser, without
Android compilation. The reference host-only tests exercise actual MotionMath
return endpoints, monotonicity and 60/90/120 Hz frame sampling, plus source contracts.

Before marking ready:

1. Run ZFL's normal debug build, lint and unit tests, then its gated release build.
2. Install without clearing layout data. Test unlock, workspace and dock launches,
   Home button and Home gesture return, and an empty home page with a dock.
3. Test folder launch, repeated taps, interrupted launch, configuration change,
   app removal, profile pause and both animation preferences disabled.
4. Verify long-press, drag, paging, labels, notification badges, custom icons,
   icon sizing, RTL, glass and accessibility after the new View boundaries.
5. Check App Library, search, shortcuts and widgets retain their existing launch
   behavior and do not wait on native pre-draw eligibility.
6. Capture actual ComposeView software-snapshot output and compare before/after
   release frame timing with ZFL's documented `dumpsys gfxinfo` procedure.
