package com.ivanchan.launcher.combined.transitions;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Application;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.os.Build;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;

/**
 * Purpose: Coordinate iLauncher grid-only unlock and MiniOS white-card open/return.
 * Invocation: Exact target launch/options hooks and post-body lifecycle/model-ready hooks.
 * Contract: Main-thread only. Weak Activity ownership outside an active rendering interval;
 * generation invalidates callbacks. LauncherHost remains the only actual launch authority.
 * Snapshot failure returns to that native path before originals are hidden. Issued replay is
 * never repeated on a timeout or exception. Surface selection is from current target state.
 * Verification: Host source/patch checks only; compilation and actual UI remain separately gated.
 * Visual: MiniOS animates a native white icon card; sibling icons retain their snapshot clock.
 */
public final class CombinedTransitionController {
    private static final WeakHashMap<Activity, CombinedTransitionController> owners = new WeakHashMap<>();
    public static final String IGNORE = "com.ivanchan.launcher.combined.SKIP_ANIMATION";
    // Geometry must remain ready across two observations at least 48 ms apart.
    private static final long SETTLE_MS = 48;
    // This bounds optional visuals, never declares the vendor launch failed.
    private static final long VISUAL_WAIT_MS = 1500;
    private final WeakReference<Activity> activity;
    private ViewGroup root;
    private View source;
    private float sourceAlpha;
    private SnapshotGridView grid;
    private IconOverlayView icon;
    // MiniOS Home.itemAnimationStart binding: remember the actual opened cell across app departure.
    private WeakReference<View> lastOpenedSource = new WeakReference<>(null);
    private ValueAnimator animator;
    private ViewTreeObserver.OnPreDrawListener preDraw;
    private Runnable timeout;
    private Intent pendingIntent;
    private Object pendingItem;
    private ActivityOptions options;
    private long generation;
    private boolean resumed;
    private boolean cold = true;
    private boolean departed;
    private boolean issued;
    private boolean replaying;
    private boolean opening;
    private boolean homeIntent;
    private boolean destroyed;
    private NovaGestureContract pendingGesture;
    private NovaGestureSurface gestureSurface;

    private CombinedTransitionController(Activity activity) {
        this.activity = new WeakReference<>(activity);
        homeIntent = isHome(activity.getIntent());
    }

    private static CombinedTransitionController owner(Activity activity) {
        if (!(activity instanceof LauncherHost))
            throw new IllegalArgumentException("Launcher Activity must implement LauncherHost");
        CombinedTransitionController value = owners.get(activity);
        if (value == null) { value = new CombinedTransitionController(activity); owners.put(activity, value); }
        return value;
    }

    public static void install(Application application) {
        UnlockSignalTracker.install(application);
    }

    public static boolean interceptLaunch(Activity activity, View source, Intent intent, Object item) {
        if (Looper.myLooper() != Looper.getMainLooper() || !(activity instanceof LauncherHost))
            return false;
        return owner(activity).intercept(source, intent, item);
    }

    public static ActivityOptions consumeLaunchOptions(Activity activity, View source) {
        CombinedTransitionController value = owners.get(activity);
        if (value == null || !value.replaying || value.source != source) return null;
        ActivityOptions result = value.options; value.options = null; return result;
    }

    public static void onLauncherCreated(Activity activity) {
        owner(activity).captureHomeIntent(activity.getIntent());
    }
    public static void onLauncherStarted(Activity activity) { owner(activity); }
    public static void onLauncherResumed(Activity activity) {
        CombinedTransitionController value = owner(activity);
        value.resumed = true;
        if (value.departed && value.opening) value.clearVisuals();
        value.requestEntry();
    }
    public static void onLauncherFocused(Activity activity) {
        CombinedTransitionController value = owner(activity);
        if (activity.hasWindowFocus()) {
            if (value.gestureSurface != null) value.gestureSurface.onHostFocused();
            value.requestEntry();
        }
    }
    public static void onLauncherModelReady(Activity activity) { owner(activity).requestEntry(); }
    /** Purpose: Capture HOME before the target reuses its p1 register.
     * Invocation: onNewIntent entry; capture only, post-body/model-ready owns surface creation.
     * Contract: Native Android owns the foreign app window. MiniOS's remembered opened cell owns
     * the placeholder destination; incoming system gesture extras are left untouched.
     * Verification: Original MiniOS Home return and target p1-clobber fixtures; UI unverified.
     */
    public static void recordHomeIntent(Activity activity, Intent intent) {
        owner(activity).captureHomeIntent(intent);
    }
    private void captureHomeIntent(Intent intent) {
        clearVisuals();
        homeIntent = isHome(intent);
        pendingGesture = null;
    }
    public static void onLauncherNewIntent(Activity activity) {
        CombinedTransitionController value = owner(activity);
        // A real HOME action supersedes any not-yet-issued tap after the vendor settles its UI.
        if (value.homeIntent && value.opening && !value.issued) value.clearVisuals();
        value.requestEntry();
    }
    public static void onLauncherPaused(Activity activity) {
        CombinedTransitionController value = owner(activity);
        value.resumed = false;
        value.pendingGesture = null;
        value.closeGestureSurface();
        value.departed = value.issued;
        // Purpose: Preserve the already-issued white card while Home is still visible.
        // Invocation: onPause after vendor launch; stop/destroy/completion still centrally clean up.
        // Contract: Non-launch interruptions cancel normally; pause is not window invisibility.
        // Verification: Original MiniOS launch ordering and Android visibility lifecycle; UI unverified.
        if (!(value.opening && value.issued && value.icon != null)) value.clearVisuals();
    }
    public static void onLauncherStopped(Activity activity) {
        CombinedTransitionController value = owner(activity);
        // Internal settings and permission UI do not acquire an external-app return token.
        value.pendingGesture = null;
        value.departed = value.issued;
        value.clearVisuals();
    }
    public static void onLauncherConfigurationChanged(Activity activity) {
        CombinedTransitionController value = owner(activity);
        value.pendingGesture = null;
        value.clearVisuals();
        value.requestEntry();
    }
    public static void onLauncherDestroyed(Activity activity) {
        CombinedTransitionController value = owners.remove(activity);
        if (value != null) { value.destroyed = true; value.clearVisuals(); }
    }
    static void onUnlocked() {
        for (CombinedTransitionController value : new ArrayList<>(owners.values())) value.requestEntry();
    }
    static void onScreenOff() {
        for (CombinedTransitionController value : new ArrayList<>(owners.values())) {
            value.departed = false; value.issued = false; value.pendingGesture = null; value.clearVisuals();
        }
    }

    private static boolean isHome(Intent intent) {
        return intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_HOME);
    }

    private boolean eligible(Activity a) {
        return resumed && a.hasWindowFocus() && gestureEligible(a);
    }

    // Nova handles the contract from onNewIntent without waiting for Home to gain focus:
    // the system needs the destination while it is still animating the outgoing app.
    private boolean gestureEligible(Activity a) {
        KeyguardManager keyguard = a.getSystemService(KeyguardManager.class);
        PowerManager power = a.getSystemService(PowerManager.class);
        return !destroyed && !a.isFinishing()
                && (keyguard == null || !keyguard.isKeyguardLocked())
                && (power == null || power.isInteractive());
    }

    private static boolean animations(Activity a) {
        return Settings.Global.getFloat(a.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
    }

    private boolean intercept(View tapped, Intent intent, Object item) {
        Activity a = activity.get();
        if (replaying) return false;
        if (opening) return true;
        clearVisuals();
        pendingGesture = null;
        if (a == null || tapped == null || intent == null || !eligible(a)
                || !((LauncherHost) a).shouldAnimateLaunch(tapped, intent, item)
                || intent.hasExtra(IGNORE) || !animations(a)) return false;
        if (intent.getComponent() != null && a.getPackageName().equals(intent.getComponent().getPackageName()))
            return false;
        if (a.getPackageName().equals(intent.getPackage())) return false;
        if (("android.intent.action.CALL".equals(intent.getAction())
                || "android.intent.action.CALL_PRIVILEGED".equals(intent.getAction()))
                && a.checkSelfPermission("android.permission.CALL_PHONE") != PackageManager.PERMISSION_GRANTED)
            return false;
        try {
            if (((LauncherHost) a).isTransitionBinding()) return false;
            LauncherScene scene = ((LauncherHost) a).captureTransitionScene(tapped);
            if (scene == null || !LauncherGeometry.visible(tapped)) return false;
            scene.sourceInStrip = scene.isInStrip(tapped);
            icon = new IconOverlayView(a, scene.root, tapped, scene.cellHeight,
                    ((LauncherHost) a).transitionIconBounds(tapped), ((LauncherHost) a).transitionIconDrawable(tapped));
            grid = new SnapshotGridView(scene, tapped);
            root = scene.root; source = tapped; sourceAlpha = tapped.getAlpha();
            pendingIntent = new Intent(intent); pendingItem = item;
            opening = true; issued = false;
            grid.attach(false); icon.attach(); source.setAlpha(0f);
            long token = ++generation;
            // First renderer draw owns time zero; layout was captured synchronously from this tap.
            preDraw = () -> {
                removePreDraw();
                removeTimeout();
                if (token == generation) {
                    icon.open(() -> {
                        if (token == generation && !issued) replay(token);
                    });
                    if (token == generation) runClock(MotionMath.OPEN_MS, false, token);
                }
                return true;
            };
            root.getViewTreeObserver().addOnPreDrawListener(preDraw);
            // Optional rendering has a bounded chance to draw. Re-read actual eligibility before
            // one native replay at the visual deadline; never retry a previously issued launch.
            timeout = () -> {
                Activity current = activity.get();
                if (token == generation) {
                    if (current != null && eligible(current) && !issued) replay(token);
                    clearVisuals();
                }
            };
            root.postDelayed(timeout, VISUAL_WAIT_MS);
            root.invalidate();
            return true;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            clearVisuals(); return false;
        }
    }

    /** Purpose: Wait for actual binding completion and stable layout before entry snapshots.
     * Invocation: Resume, focus, model-ready and unlock notification converge here.
     * Contract: No cold/unlock token consumed while loading. Deadline only skips optional motion;
     * disappearance during handover is observed again, never treated as an app-launch failure.
     * Verification: Hook-order and gate source checks; timing on OEMs remains device-unverified.
     */
    private void requestEntry() {
        Activity a = activity.get();
        if (a == null || !(pendingGesture == null ? eligible(a) : gestureEligible(a))
                || opening || grid != null || preDraw != null) return;
        boolean unlock = pendingGesture == null && (UnlockSignalTracker.pending() || (cold && homeIntent));
        if (!unlock && !departed && pendingGesture == null) return;
        // A loading host has not chosen a final surface yet: retain its cold/return token.
        if (((LauncherHost) a).isTransitionBinding()) return;
        // Host preference is a deliberate visual opt-out, not evidence of launch failure.
        // Consume this entry before installing a pre-draw listener so disabled motion never
        // holds a frame. Launch interception and its one-shot replay remain independent.
        if (!((LauncherHost) a).shouldAnimateEntry()) {
            cold = false; departed = false; issued = false;
            lastOpenedSource.clear();
            if (unlock) UnlockSignalTracker.consume();
            return;
        }
        try {
            if (((LauncherHost) a).isTransitionBinding()) return; // F() notifies after actual model completion.
            root = ((LauncherHost) a).transitionRoot();
            if (root == null || !root.isAttachedToWindow()) { root = null; return; }
            long token = ++generation, began = SystemClock.uptimeMillis();
            long[] stable = {0};
            int[] dimensions = {-1, -1};
            int delay = unlock ? MotionMath.UNLOCK_DELAY_MS : MotionMath.RETURN_DELAY_MS;
            preDraw = () -> {
                Activity current = activity.get();
                if (token != generation || current == null) { clearVisuals(); return true; }
                long now = SystemClock.uptimeMillis();
                try {
                    boolean ready = (pendingGesture == null ? eligible(current) : gestureEligible(current))
                            && !((LauncherHost) current).isTransitionBinding()
                            && root.isLaidOut() && !root.isLayoutRequested();
                    if (!ready || dimensions[0] != root.getWidth() || dimensions[1] != root.getHeight()) {
                        stable[0] = now; dimensions[0] = root.getWidth(); dimensions[1] = root.getHeight();
                    } else if (now - stable[0] >= SETTLE_MS && now - began >= delay) {
                        LauncherScene scene = ((LauncherHost) current).captureTransitionScene(null);
                        if (scene != null && (!unlock || (scene.home && homeIntent))) {
                            removePreDraw(); removeTimeout();
                            if (animations(current)) {
                                prepareReturnVisuals(current, scene, unlock, true);
                                if (icon != null) icon.applyReturnRemaining(1f);
                                runClock(grid.duration, true, token);
                            } else if (pendingGesture != null) {
                                prepareReturnVisuals(current, scene, false, false);
                                clearVisuals(true);
                            } else clearVisuals();
                            cold = false; departed = false; issued = false; pendingGesture = null;
                            if (unlock) UnlockSignalTracker.consume();
                            return true;
                        }
                    }
                    if (now - began >= VISUAL_WAIT_MS) {
                        pendingGesture = null;
                        clearVisuals();
                        return true;
                    }
                    root.postInvalidateOnAnimation();
                    return false; // Do not expose a static Home frame before the fly-in snapshot.
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    clearVisuals();
                }
                return true;
            };
            root.getViewTreeObserver().addOnPreDrawListener(preDraw);
            timeout = () -> {
                if (token == generation) {
                    pendingGesture = null; clearVisuals();
                }
            };
            root.postDelayed(timeout, VISUAL_WAIT_MS + SETTLE_MS);
            root.postInvalidateOnAnimation();
        } catch (RuntimeException failure) {
            clearVisuals();
        }
    }

    /**
     * Purpose: Bind MiniOS's original selected-icon return to the white card and iLauncher grid.
     * Invocation: Returning to Home after the vendor has prepared the visible surface.
     * Contract: Use the actual remembered source only while it belongs to the current window and
     * remains visible. Exclude that cell from the siblings and dock shot; retain its landed card
     * until the grid releases the originals. Preparation attaches without starting motion;
     * requestEntry starts one clock for both layers; the card has no independent return animator.
     * Unlock has no selected card and starts its grid clock directly.
     * Verification: Original Home.onResume/Home$3 and grid exclusion source checks; UI unverified.
     * Visual: Full white icon card shrinks into its cell while the other icons fly in.
     */
    private void prepareReturnVisuals(Activity current, LauncherScene scene, boolean unlock,
            boolean animateGrid) throws ReflectiveOperationException {
        View landing = unlock ? null : lastOpenedSource.get();
        if (landing != null && (!LauncherGeometry.visible(landing)
                || landing.getRootView() != scene.root.getRootView())) landing = null;
        if (landing != null) {
            scene.sourceInStrip = scene.isInStrip(landing);
            icon = new IconOverlayView(current, scene.root, landing, scene.cellHeight,
                    ((LauncherHost) current).transitionIconBounds(landing), ((LauncherHost) current).transitionIconDrawable(landing));
            source = landing; sourceAlpha = landing.getAlpha();
        }
        if (animateGrid) {
            grid = new SnapshotGridView(scene, landing);
            grid.attach(true);
        }
        if (icon != null) {
            icon.attach();
            source.setAlpha(0f);
        }
        lastOpenedSource.clear();
    }

    private void closeGestureSurface() {
        NovaGestureSurface previous = gestureSurface;
        gestureSurface = null;
        if (previous != null) previous.abort();
    }

    /** Purpose: Use one frame clock and completion callback for the two return layers.
     * Invocation: Opening or prepared Home entry, including grid-only unlock.
     * Contract: Return writes grid time and card transforms in the same update. The card reuses
     * the grid's outer-ring easing normalized to its scene endpoint; no second return animator.
     * Opening handoff remains in the original growth-end callback. Generation guards and
     * central cancellation restore both layers together, including skipped frames.
     * Verification: Shared-clock source checks and host math tests; phone rendering unverified.
     * Visual: The white card and surrounding-icon entrance finish in the same frame.
     */
    private void runClock(int duration, boolean inward, long token) {
        ValueAnimator clock = ValueAnimator.ofFloat(0f, 1f);
        animator = clock; clock.setDuration(duration); clock.setInterpolator(value -> value);
        clock.addUpdateListener(value -> {
            if (token != generation) return;
            float elapsed = clock.getAnimatedFraction() * duration;
            if (grid != null) grid.progress(elapsed);
            if (inward && icon != null && grid != null)
                icon.applyReturnRemaining(grid.cardRemaining(elapsed));
        });
        clock.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (token == generation) {
                    if (!inward && issued) {
                        // Purpose: Finish sibling motion while retaining the filled launch card.
                        // Contract: Grid completion is not evidence that the foreign app covers Home.
                        // Invocation: Original sibling clock end after MiniOS launch handoff.
                        // Verification: onPause/onStop visibility contract; UI unverified.
                        // Visual: White card stays full until Home is hidden or an interruption occurs.
                        if (grid != null) { grid.release(); grid = null; }
                        animator = null;
                    } else clearVisuals(inward);
                }
            }
        });
        clock.start();
    }

    /** Purpose: Hand off the opening transition to the existing vendor launch once.
     * Invocation: MiniOS growth-end callback or the existing bounded pre-draw fallback.
     * Contract: Issued remains claimed before the vendor call so an uncertain launch cannot repeat.
     * Verification: Source hook/one-shot checks; Android compilation and device UI remain unverified.
     */
    private void replay(long token) {
        Activity a = activity.get();
        if (token != generation || a == null || source == null || pendingIntent == null) {
            clearVisuals(); return;
        }
        issued = true; // Claim before invoking vendor code; no exception can cause a second launch.
        try {
            Rect rect = icon.launchBounds();
            options = ActivityOptions.makeClipRevealAnimation(root, rect.left, rect.top,
                    Math.max(1, rect.width()), Math.max(1, rect.height()));
            if (Build.VERSION.SDK_INT >= 33) options.setSplashScreenStyle(1);
            replaying = true;
            boolean accepted = ((LauncherHost) a).launchFromTransition(source, pendingIntent, pendingItem);
            if (accepted) lastOpenedSource = new WeakReference<>(source);
            if (!accepted) { issued = false; pendingGesture = null; clearVisuals(); }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            pendingGesture = null;
            clearVisuals();
        } finally {
            replaying = false; options = null; pendingIntent = null; pendingItem = null;
        }
    }

    private void removePreDraw() {
        if (root != null && preDraw != null && root.getViewTreeObserver().isAlive())
            root.getViewTreeObserver().removeOnPreDrawListener(preDraw);
        preDraw = null;
    }
    private void removeTimeout() {
        if (root != null && timeout != null) root.removeCallbacks(timeout);
        timeout = null;
    }

    /** Purpose: Central reversible visual teardown, not a semantic launch-failure decision.
     * Invocation: Pause/stop/destroy/configuration, capture failure, completion and new gestures.
     * Contract: Increment generation before cancel; restore grid/open alpha and release their
     * snapshots, callbacks and strong references. An issued opening card stays full after the
     * sibling clock ends and is removed when Home stops or the existing interruption paths run.
     * Return completion restores the selected source after the sibling grid finishes.
     * Verification: Ownership/source audit; interruption behavior remains a UI test requirement.
     */
    private void clearVisuals() { clearVisuals(false); }

    private void clearVisuals(boolean gridCompletedNormally) {
        generation++;
        removePreDraw(); removeTimeout();
        if (animator != null) {
            ValueAnimator old = animator; animator = null;
            old.removeAllUpdateListeners(); old.removeAllListeners(); old.cancel();
        }
        if (grid != null) { grid.release(); grid = null; }
        if (gridCompletedNormally) {
            if (gestureSurface != null) gestureSurface.releaseGridHold();
        } else {
            closeGestureSurface();
        }
        if (icon != null) { icon.release(); icon = null; }
        if (source != null) source.setAlpha(sourceAlpha);
        root = null; source = null; pendingIntent = null; pendingItem = null; options = null;
        opening = false;
    }
}
