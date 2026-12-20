package com.zfl.launcher

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zfl.launcher.ui.glass.glassStyle
import com.zfl.launcher.ui.glass.LocalGlassSource
import com.zfl.launcher.ui.glass.LocalGlassStyle
import com.zfl.launcher.ui.glass.WallpaperBlur
import com.zfl.launcher.settings.AppLanguage
import com.zfl.launcher.settings.LocalSettingsState
import com.zfl.launcher.island.IslandAccess
import com.zfl.launcher.ui.icon.IconLoader
import com.zfl.launcher.ui.icon.LocalIconLoader
import com.zfl.launcher.ui.onboarding.OnboardingFlow
import com.zfl.launcher.ui.onboarding.OnboardingMode
import com.zfl.launcher.ui.settings.SettingsActions
import com.zfl.launcher.ui.settings.SettingsApp
import com.zfl.launcher.ui.settings.SettingsRoute
import com.zfl.launcher.ui.settings.SettingsViewModel
import com.zfl.launcher.ui.theme.AccentColors
import com.zfl.launcher.ui.theme.LocalAccent
import com.zfl.launcher.ui.theme.Tokens
import kotlin.math.roundToInt

/**
 * Launcher settings. This is the activity behind the "ZFL Launcher" icon in the app grid,
 * the same way iOS27L exposes its settings as a regular app.
 */
class SettingsActivity : ComponentActivity(), SettingsActions {

    private val vm: SettingsViewModel by viewModels()
    private val roleManager: RoleManager by lazy { getSystemService(RoleManager::class.java) }

    override var isDefaultHome: Boolean by mutableStateOf(false)
        private set
    override var hasWallpaperAccess: Boolean by mutableStateOf(false)
        private set
    override var isHomeRoleAvailable: Boolean by mutableStateOf(true)
        private set
    override val versionName: String by lazy {
        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
    }

    private val requestHomeRole = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refreshSystemState()
        // Some OEM builds (MIUI included) ignore the role request: fall back to the system picker.
        if (!isDefaultHome) runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
    }

    /** An update step waiting for "Install unknown apps" to be allowed in system settings. */
    private var pendingUpdateStep: (() -> Unit)? = null

    private val requestUnknownSources = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val step = pendingUpdateStep
        pendingUpdateStep = null
        if (vm.updates.canInstall()) step?.invoke()
    }

    private val requestNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        val iconSizePx = (Tokens.IconSize.value * resources.displayMetrics.density).roundToInt()
        val iconLoader = IconLoader(this, iconSizePx, vm.settings)
        val initialRoute = resolveSettingsRoute(intent.getStringExtra(EXTRA_ROUTE))

        setContent {
            val settings by vm.settings.state.collectAsStateWithLifecycle()
            val glass by vm.glass.collectAsStateWithLifecycle()
            CompositionLocalProvider(
                LocalSettingsState provides settings,
                LocalGlassSource provides glass,
                LocalIconLoader provides iconLoader,
                LocalGlassStyle provides settings.glassStyle(),
                LocalAccent provides AccentColors.resolve(settings.dynamicColor, iconLoader.wallpaperColor),
            ) {
                // First launch: the setup, unless opened on a given screen (e.g. from a widget).
                Crossfade(settings.onboardingDone || initialRoute != null, label = "onboarding") { setUp ->
                    if (setUp) {
                        SettingsApp(vm, actions = this, initialRoute = initialRoute)
                    } else {
                        OnboardingFlow(vm, actions = this, OnboardingMode.Full, onFinish = ::completeOnboarding)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val hadAccess = hasWallpaperAccess
        refreshSystemState()
        if (hadAccess != hasWallpaperAccess) vm.refreshGlass()
        // A quiet check when the last one is older than 12 hours; nothing on the home screen does this.
        vm.updates.checkIfDue()
    }

    private fun refreshSystemState() {
        isDefaultHome = roleManager.isRoleHeld(RoleManager.ROLE_HOME)
        isHomeRoleAvailable = roleManager.isRoleAvailable(RoleManager.ROLE_HOME)
        hasWallpaperAccess = WallpaperBlur.hasAccess()
        IslandAccess.refresh(this)
    }

    override fun requestDefaultHome() {
        if (isDefaultHome || !roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } else {
            requestHomeRole.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME))
        }
    }

    override fun requestWallpaperAccess() {
        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, "package:$packageName".toUri())
        runCatching { startActivity(intent) }
            .onFailure { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    }

    override fun setAppLanguage(tag: String?) {
        AppLanguage.set(this, tag)
    }

    override fun requestIslandWindowAccess(): Unit {
        // Apps can only open the list; the Island service is under "Downloaded apps" there.
        openIslandAccess(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    override fun openIslandAppInfo(): Unit {
        openIslandAccess(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
    }

    override fun requestIslandMusicAccess(): Unit {
        // Not granted yet: the special-access list, including the OEM's entry flow. Granted: the
        // listener's own page, where the allowed notification types (ongoing, alerting) live.
        val granted = IslandAccess.read(this).notifications
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, IslandAccess.component(this).flattenToString())
        if (granted && detail.resolveActivity(packageManager) != null) openIslandAccess(detail)
        else openIslandAccess(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    override fun reconnectIsland(): Unit {
        runCatching { IslandAccess.requestConnection(this) }
            .onFailure { android.widget.Toast.makeText(this, R.string.island_access_unavailable, android.widget.Toast.LENGTH_SHORT).show() }
    }

    private fun openIslandAccess(intent: Intent) {
        runCatching { startActivity(intent) }
            .onFailure { android.widget.Toast.makeText(this, R.string.island_access_unavailable, android.widget.Toast.LENGTH_SHORT).show() }
    }

    override fun requestUpdateNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun downloadUpdate(): Unit = withInstallPermission(vm.updates::download)

    override fun installUpdate(): Unit = withInstallPermission(vm.updates::install)

    /** Runs [step] now, or after the user allows "Install unknown apps" for ZFL and comes back. */
    private fun withInstallPermission(step: () -> Unit) {
        if (vm.updates.canInstall()) return step()
        pendingUpdateStep = step
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:$packageName".toUri())
        runCatching { requestUnknownSources.launch(intent) }.onFailure {
            pendingUpdateStep = null
            android.widget.Toast.makeText(this, R.string.update_install_permission_unavailable, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    override fun openReleasePage(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)) }
            .onFailure { android.widget.Toast.makeText(this, R.string.update_no_browser, android.widget.Toast.LENGTH_SHORT).show() }
    }

    /**
     * Saves that the setup is done and shows the home screen when ZFL is the home app. Otherwise
     * Home would open another launcher, so the settings stay open (with "Finish Setting Up").
     */
    override fun completeOnboarding() {
        vm.settings.completeOnboarding()
        if (isDefaultHome) {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    companion object {
        /** Opens settings on a given screen, e.g. from a widget or Spotlight search. */
        const val EXTRA_ROUTE: String = "com.zfl.launcher.extra.ROUTE"
        const val ROUTE_WEATHER: String = "weather"
        /** Software Update, opened from the update notification. */
        const val ROUTE_UPDATE: String = "update"
    }
}

/**
 * Resolves a string extra from [SettingsActivity.EXTRA_ROUTE] into a safe [SettingsRoute].
 * Unknown values, `Main`, and editor-only routes return `null` so settings open at [SettingsRoute.Main].
 */
internal fun resolveSettingsRoute(raw: String?): SettingsRoute? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    if (value.equals(SettingsActivity.ROUTE_WEATHER, ignoreCase = true)) return SettingsRoute.Weather
    val route = SettingsRoute.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: return null
    return route.takeIf { it != SettingsRoute.Main && it != SettingsRoute.LibraryCategory }
}
