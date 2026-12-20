package com.zfl.launcher.settings

import androidx.compose.ui.unit.dp
import com.zfl.launcher.data.libraryConfigFromJson
import com.zfl.launcher.data.toJson
import com.zfl.launcher.ui.glass.GlassMode
import com.zfl.launcher.ui.glass.GraphicsQuality
import com.zfl.launcher.ui.icon.IconAppearance
import org.json.JSONArray
import org.json.JSONObject

/** Current version of [SettingsState.toJson]. */
const val SETTINGS_JSON_VERSION: Int = 1

private const val MAX_SETTINGS_JSON_BYTES = 2 * 1024 * 1024
private const val MAX_STORED_ENTRIES = 2000
private const val MAX_LABEL_LENGTH = 200

/** Serializes all persisted launcher settings to JSON for `.zfl` backups. */
fun SettingsState.toJson(): String {
    val s = sanitized()
    return JSONObject()
        .put("version", SETTINGS_JSON_VERSION)
        .put("hideNavigation", s.hideNavigation)
        .put("swipeSensitivity", s.swipeSensitivity.name)
        .put("blurEffect", s.blurEffect)
        .put("customTextSize", s.customTextSize)
        .put("textScale", s.textScale.toDouble())
        .put("gridMargins", JSONObject()
            .put("side", s.gridMargins.side.value.toDouble())
            .put("top", s.gridMargins.top.value.toDouble())
            .put("bottom", s.gridMargins.bottom.value.toDouble()))
        .put("gridAlignment", s.gridAlignment.name)
        .put("layoutLocked", s.layoutLocked)
        .put("pageTransition", s.pageTransition.name)
        .put("openCloseAnimation", s.openCloseAnimation)
        .put("resumeAnimation", s.resumeAnimation)
        .put("glassTint", s.glassTint.toDouble())
        .put("glassEdge", s.glassEdge)
        .put("glassMode", s.glassMode.name)
        .put("glassRefraction", s.glassRefraction.toDouble())
        .put("glassTiltLight", s.glassTiltLight)
        .put("graphicsQuality", s.graphicsQuality.name)
        .put("homeBlur", s.homeBlur)
        .put("homeBlurRadius", s.homeBlurRadius.toDouble())
        .put("menuDim", s.menuDim.toDouble())
        .put("iconScale", s.iconScale.toDouble())
        .put("iconCorner", s.iconCorner.toDouble())
        .put("showLabels", s.showLabels)
        .put("homeStyle", s.homeStyle.toJsonObject())
        .put("dockStyle", s.dockStyle.toJsonObject())
        .put("folderStyle", s.folderStyle.toJsonObject())
        .put("folders", s.folders.toJsonObject())
        .put("iconAppearance", s.iconAppearance.name)
        .put("iconTintFromWallpaper", s.iconTintFromWallpaper)
        .put("iconTintColor", s.iconTintColor)
        .put("iconTintSaturation", s.iconTintSaturation.toDouble())
        .put("tintCustomIcons", s.tintCustomIcons)
        .put("iconEdge", s.iconEdge)
        .put("badges", s.badges.name)
        .put("showDock", s.showDock)
        .put("dockSlots", s.dockSlots)
        .put("dockBackground", s.dockBackground)
        .put("showPagePill", s.showPagePill)
        .put("homeBehavior", s.homeBehavior.toJsonObject())
        .put("appLibrary", s.appLibrary)
        .put("library", JSONObject(s.library.toJson()))
        .put("hiddenMenuActions", JSONArray(s.hiddenMenuActions.map { it.name }))
        .put("hiddenApps", JSONArray(s.hiddenApps.toList()))
        .put("customLabels", JSONObject(s.customLabels as Map<*, *>))
        .put("customIcons", JSONObject(s.customIcons as Map<*, *>))
        .put("dynamicColor", s.dynamicColor)
        .put("island", s.island.toJsonObject())
        .put("launchTuning", JSONObject(s.launchTuning.storedValues()))
        .put("updates", JSONObject()
            .put("autoCheck", s.updates.autoCheck)
            .put("notify", s.updates.notify)
            .put("wifiOnly", s.updates.wifiOnly)
            .put("skippedVersion", s.updates.skippedVersion ?: JSONObject.NULL))
        .put("onboardingDone", s.onboardingDone)
        .toString()
}

/**
 * Parses [SettingsState.toJson] output; returns null when [json] is missing, oversized,
 * or not a valid JSON object. Unknown or missing keys fall back to defaults and [SettingsState.sanitized].
 */
fun settingsFromJson(json: String?): SettingsState? {
    if (json == null || json.length > MAX_SETTINGS_JSON_BYTES) return null
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
    val d = SettingsState()
    val marginsObj = root.optJSONObject("gridMargins")
    val gridMargins = if (marginsObj == null) d.gridMargins else GridMargins(
        side = marginsObj.floatOr("side", d.gridMargins.side.value).dp,
        top = marginsObj.floatOr("top", d.gridMargins.top.value).dp,
        bottom = marginsObj.floatOr("bottom", d.gridMargins.bottom.value).dp,
    )
    return SettingsState(
        hideNavigation = root.boolOr("hideNavigation", d.hideNavigation),
        swipeSensitivity = SwipeSensitivity.fromStored(root.optString("swipeSensitivity")),
        blurEffect = root.boolOr("blurEffect", d.blurEffect),
        customTextSize = root.boolOr("customTextSize", d.customTextSize),
        textScale = root.floatOr("textScale", d.textScale),
        gridMargins = gridMargins,
        gridAlignment = enumOrNull<GridAlignment>(root.optString("gridAlignment")) ?: d.gridAlignment,
        layoutLocked = root.boolOr("layoutLocked", d.layoutLocked),
        pageTransition = enumOrNull<PageTransition>(root.optString("pageTransition")) ?: d.pageTransition,
        openCloseAnimation = root.boolOr("openCloseAnimation", d.openCloseAnimation),
        resumeAnimation = root.boolOr("resumeAnimation", d.resumeAnimation),
        glassTint = root.floatOr("glassTint", d.glassTint),
        glassEdge = root.boolOr("glassEdge", d.glassEdge),
        glassMode = GlassMode.fromStored(root.optString("glassMode", ""), d.glassMode),
        glassRefraction = root.floatOr("glassRefraction", d.glassRefraction),
        glassTiltLight = root.boolOr("glassTiltLight", d.glassTiltLight),
        graphicsQuality = GraphicsQuality.fromStored(root.optString("graphicsQuality", ""), d.graphicsQuality),
        homeBlur = root.boolOr("homeBlur", d.homeBlur),
        homeBlurRadius = root.floatOr("homeBlurRadius", d.homeBlurRadius),
        menuDim = root.floatOr("menuDim", d.menuDim),
        iconScale = root.floatOr("iconScale", d.iconScale),
        iconCorner = root.floatOr("iconCorner", d.iconCorner),
        showLabels = root.boolOr("showLabels", d.showLabels),
        homeStyle = areaStyleFromJson(root.optJSONObject("homeStyle")),
        dockStyle = areaStyleFromJson(root.optJSONObject("dockStyle")),
        folderStyle = areaStyleFromJson(root.optJSONObject("folderStyle")),
        folders = folderPrefsFromJson(root.optJSONObject("folders")),
        iconAppearance = IconAppearance.fromStored(root.optString("iconAppearance", "")),
        iconTintFromWallpaper = root.boolOr("iconTintFromWallpaper", d.iconTintFromWallpaper),
        iconTintColor = root.intOr("iconTintColor", d.iconTintColor),
        iconTintSaturation = root.floatOr("iconTintSaturation", d.iconTintSaturation),
        tintCustomIcons = root.boolOr("tintCustomIcons", d.tintCustomIcons),
        iconEdge = root.boolOr("iconEdge", d.iconEdge),
        badges = BadgeStyle.fromStored(root.optString("badges", "")),
        showDock = root.boolOr("showDock", d.showDock),
        dockSlots = root.intOr("dockSlots", d.dockSlots),
        dockBackground = root.boolOr("dockBackground", d.dockBackground),
        showPagePill = root.boolOr("showPagePill", d.showPagePill),
        homeBehavior = homeBehaviorFromJson(root.optJSONObject("homeBehavior")),
        appLibrary = root.boolOr("appLibrary", d.appLibrary),
        library = libraryConfigFromJson(root.optJSONObject("library")?.toString()),
        hiddenMenuActions = root.optJSONArray("hiddenMenuActions").stringSet()
            .mapNotNull { enumOrNull<MenuAction>(it) }.toSet(),
        hiddenApps = root.optJSONArray("hiddenApps").stringSet(),
        customLabels = root.optJSONObject("customLabels").stringMap(),
        customIcons = root.optJSONObject("customIcons").longMap(),
        dynamicColor = root.boolOr("dynamicColor", d.dynamicColor),
        island = islandPrefsFromJson(root.optJSONObject("island")),
        launchTuning = root.optJSONObject("launchTuning")?.let { obj ->
            LaunchTuning.fromStored(LaunchTuning().storedValues().mapValues { (key, _) ->
                val value = obj.opt(key)
                if (value is Number) value.toFloat() else value
            })
        } ?: LaunchTuning(),
        updates = updatePrefsFromJson(root.optJSONObject("updates")),
        onboardingDone = root.boolOr("onboardingDone", d.onboardingDone),
    ).sanitized()
}

private fun AreaStyle.toJsonObject(): JSONObject = JSONObject().apply {
    iconScale?.let { put("iconScale", it.toDouble()) }
    labelScale?.let { put("labelScale", it.toDouble()) }
    showLabels?.let { put("showLabels", it) }
}

private fun areaStyleFromJson(obj: JSONObject?): AreaStyle = if (obj == null) AreaStyle.Inherit else AreaStyle(
    iconScale = (obj.opt("iconScale") as? Number)?.toFloat(),
    labelScale = (obj.opt("labelScale") as? Number)?.toFloat(),
    showLabels = obj.opt("showLabels") as? Boolean,
)

private fun FolderPreferences.toJsonObject(): JSONObject = JSONObject()
    .put("width", width.toDouble())
    .put("height", height.toDouble())
    .put("radius", radius.toDouble())
    .put("dim", dim.toDouble())
    .put("showTitle", showTitle)
    .put("titleScale", titleScale.toDouble())
    .put("showPages", showPages)
    .put("customGlass", customGlass)
    .put("tint", tint.toDouble())
    .put("edge", edge)

private fun folderPrefsFromJson(obj: JSONObject?): FolderPreferences {
    val d = FolderPreferences()
    if (obj == null) return d
    return FolderPreferences(
        width = obj.floatOr("width", d.width),
        height = obj.floatOr("height", d.height),
        radius = obj.floatOr("radius", d.radius),
        dim = obj.floatOr("dim", d.dim),
        showTitle = obj.boolOr("showTitle", d.showTitle),
        titleScale = obj.floatOr("titleScale", d.titleScale),
        showPages = obj.boolOr("showPages", d.showPages),
        customGlass = obj.boolOr("customGlass", d.customGlass),
        tint = obj.floatOr("tint", d.tint),
        edge = obj.boolOr("edge", d.edge),
    ).sanitized()
}

private fun HomeBehavior.toJsonObject(): JSONObject = JSONObject()
    .put("swipeUp", HomeActionCodec.encode(swipeUp))
    .put("swipeDown", HomeActionCodec.encode(swipeDown))
    .put("emptyDoubleTap", HomeActionCodec.encode(emptyDoubleTap))
    .put("repeatHome", HomeActionCodec.encode(repeatHome))
    .put("returnPolicy", returnPolicy.name)
    .put("mainPage", mainPage)
    .put("showToday", showToday)
    .put("haptics", haptics)

private fun homeBehaviorFromJson(obj: JSONObject?): HomeBehavior {
    val d = HomeBehavior()
    if (obj == null) return d
    return HomeBehavior(
        swipeUp = if (obj.has("swipeUp")) HomeActionCodec.decode(obj.optString("swipeUp", "")) else d.swipeUp,
        swipeDown = if (obj.has("swipeDown")) HomeActionCodec.decode(obj.optString("swipeDown", "")) else d.swipeDown,
        emptyDoubleTap = if (obj.has("emptyDoubleTap")) HomeActionCodec.decode(obj.optString("emptyDoubleTap", "")) else d.emptyDoubleTap,
        repeatHome = if (obj.has("repeatHome")) HomeActionCodec.decode(obj.optString("repeatHome", "")) else d.repeatHome,
        returnPolicy = enumOrNull<HomeReturn>(obj.optString("returnPolicy")) ?: d.returnPolicy,
        mainPage = obj.intOr("mainPage", d.mainPage),
        showToday = obj.boolOr("showToday", d.showToday),
        haptics = obj.boolOr("haptics", d.haptics),
    ).sanitized()
}

private fun IslandPreferences.toJsonObject(): JSONObject = JSONObject()
    .put("enabled", enabled)
    .put("charging", charging)
    .put("timers", timers)
    .put("alwaysOn", alwaysOn)
    .put("blur", blur)
    .put("artworkTint", artworkTint)
    .put("compactWidth", compactWidth.toDouble())
    .put("sideMargin", sideMargin.toDouble())
    .put("topOffset", topOffset.toDouble())
    .put("collapseSeconds", collapseSeconds.toDouble())

private fun islandPrefsFromJson(obj: JSONObject?): IslandPreferences {
    val d = IslandPreferences()
    if (obj == null) return d
    return IslandPreferences(
        enabled = obj.boolOr("enabled", d.enabled),
        charging = obj.boolOr("charging", d.charging),
        timers = obj.boolOr("timers", d.timers),
        alwaysOn = obj.boolOr("alwaysOn", d.alwaysOn),
        blur = obj.boolOr("blur", d.blur),
        artworkTint = obj.boolOr("artworkTint", d.artworkTint),
        compactWidth = obj.floatOr("compactWidth", d.compactWidth),
        sideMargin = obj.floatOr("sideMargin", d.sideMargin),
        topOffset = obj.floatOr("topOffset", d.topOffset),
        collapseSeconds = obj.floatOr("collapseSeconds", d.collapseSeconds),
    ).sanitized()
}

private fun updatePrefsFromJson(obj: JSONObject?): UpdatePreferences {
    val d = UpdatePreferences()
    if (obj == null) return d
    return UpdatePreferences(
        autoCheck = obj.boolOr("autoCheck", d.autoCheck),
        notify = obj.boolOr("notify", d.notify),
        wifiOnly = obj.boolOr("wifiOnly", d.wifiOnly),
        skippedVersion = obj.opt("skippedVersion") as? String,
    ).sanitized()
}

private inline fun <reified E : Enum<E>> enumOrNull(name: String): E? =
    enumValues<E>().firstOrNull { it.name == name }

private fun JSONObject.boolOr(key: String, fallback: Boolean): Boolean =
    opt(key) as? Boolean ?: fallback

private fun JSONObject.intOr(key: String, fallback: Int): Int =
    (opt(key) as? Number)?.toInt() ?: fallback

private fun JSONObject.floatOr(key: String, fallback: Float): Float =
    (opt(key) as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: fallback

private fun JSONArray?.stringSet(): Set<String> {
    if (this == null) return emptySet()
    val result = LinkedHashSet<String>()
    for (i in 0 until length()) {
        if (result.size >= MAX_STORED_ENTRIES) break
        val value = opt(i) as? String ?: continue
        if (value.isNotEmpty()) result += value
    }
    return result
}

private fun JSONObject?.stringMap(): Map<String, String> {
    if (this == null) return emptyMap()
    val result = LinkedHashMap<String, String>()
    for (key in keys()) {
        if (result.size >= MAX_STORED_ENTRIES) break
        if (key.isBlank()) continue
        val raw = opt(key) as? String ?: continue
        val label = raw.trim().take(MAX_LABEL_LENGTH)
        if (label.isNotEmpty()) result[key] = label
    }
    return result
}

private fun JSONObject?.longMap(): Map<String, Long> {
    if (this == null) return emptyMap()
    val result = LinkedHashMap<String, Long>()
    for (key in keys()) {
        if (result.size >= MAX_STORED_ENTRIES) break
        if (key.isBlank()) continue
        val value = (opt(key) as? Number)?.toLong()?.takeIf { it > 0L } ?: continue
        result[key] = value
    }
    return result
}
