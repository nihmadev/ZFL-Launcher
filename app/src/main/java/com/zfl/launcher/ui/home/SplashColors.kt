package com.zfl.launcher.ui.home

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.ColorDrawable
import android.util.LruCache
import android.util.TypedValue
import androidx.compose.ui.graphics.Color
import com.zfl.launcher.data.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Purpose: the background colour Android will paint behind an app's own splash screen, so the
 * app card (AppLaunchOverlay) is already that colour when the app's splash appears over it.
 * Invocation: RegisterAppLaunchSource resolves it off the main thread for each visible icon;
 * AppLaunchTransitions.start reads the result. Tap time never does I/O.
 * Contract (same order as the platform's starting window): the launched activity's theme
 * (`ActivityInfo.themeResource`, falling back to the application theme) ->
 * `android:windowSplashScreenBackground` if opaque -> else `android:windowBackground` if it is an
 * opaque plain colour -> else null, and the caller uses Tokens.AppCardColor. Image/gradient
 * window backgrounds are not sampled. Resources come from the app as installed for the icon's own
 * user (PackageManager.getResourcesForApplication with its ApplicationInfo), so work-profile apps
 * resolve too. Keyed by component, user, app version and the whole Configuration (any resource
 * qualifier); a bounded LRU drops old versions/configurations. A missing colour is cached as NONE,
 * but transient failures (package or profile not available) are not cached and are retried later.
 * Needs package visibility (QUERY_ALL_PACKAGES, already declared).
 * Verification: needs a device; host tests cannot resolve another app's theme.
 */
internal object SplashColors {
    private const val NONE = 0
    private const val MAX_ENTRIES = 256
    /** Thread-safe (LruCache synchronizes); bounded so app updates and configurations age out. */
    private val cache = LruCache<String, Int>(MAX_ENTRIES)

    suspend fun resolve(context: Context, app: AppInfo, configKey: Int): Color? {
        val key = "${app.component.flattenToString()}|${app.user.hashCode()}|${app.iconVersion}|$configKey"
        val argb = cache.get(key)
            ?: withContext(Dispatchers.IO) { read(context, app) }?.also { cache.put(key, it) }
            ?: return null
        return if (argb == NONE) null else Color(argb)
    }

    /** The colour, NONE when the app has no usable plain colour, or null on a transient failure. */
    private fun read(context: Context, app: AppInfo): Int? = try {
        val activity = app.info.activityInfo
        val res = context.packageManager.getResourcesForApplication(app.info.applicationInfo)
        val theme = res.newTheme().apply { applyStyle(activity.themeResource, true) }
        // One attribute at a time through the theme (no TypedArray indices).
        val value = TypedValue()
        val splash = if (theme.resolveAttribute(android.R.attr.windowSplashScreenBackground, value, true)) {
            when {
                value.isColorType -> value.data
                value.resourceId != 0 -> res.getColor(value.resourceId, theme)
                else -> NONE
            }
        } else NONE
        when {
            opaque(splash) -> splash
            !theme.resolveAttribute(android.R.attr.windowBackground, value, true) -> NONE
            value.isColorType -> if (opaque(value.data)) value.data else NONE
            value.resourceId != 0 -> {
                val window = res.getDrawable(value.resourceId, theme)
                if (window is ColorDrawable && window.alpha == 255 && opaque(window.color)) window.color else NONE
            }
            else -> NONE
        }
    } catch (e: PackageManager.NameNotFoundException) {
        null // Removed, or its profile is not available right now: try again later.
    } catch (e: Resources.NotFoundException) {
        NONE // The theme points at something the app does not have: no usable colour.
    } catch (e: RuntimeException) {
        null
    }

    private fun opaque(argb: Int) = argb ushr 24 == 0xFF
}
