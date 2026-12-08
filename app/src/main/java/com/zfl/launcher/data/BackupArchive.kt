package com.zfl.launcher.data

import com.zfl.launcher.settings.LauncherSettings
import com.zfl.launcher.settings.SettingsState
import com.zfl.launcher.settings.settingsFromJson
import com.zfl.launcher.settings.toJson
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

const val BACKUP_FORMAT_VERSION: Int = 1
const val BACKUP_MANIFEST_ENTRY: String = "manifest.json"
const val BACKUP_LAYOUT_ENTRY: String = "layout.json"
const val BACKUP_SETTINGS_ENTRY: String = "settings.json"

private const val BACKUP_ICONS_PREFIX = "icons/"
private const val BACKUP_WIDGETS_PREFIX = "widgets/"
private const val MAX_JSON_BYTES = 2 * 1024 * 1024
private const val MAX_ASSET_BYTES = 10 * 1024 * 1024
private const val MAX_TOTAL_BYTES = 64 * 1024 * 1024
private const val MAX_ZIP_ENTRIES = 2500
private val SAFE_ASSET_NAME = Regex("^[A-Za-z0-9._-]+$")

data class BackupStats(
    val pages: Int,
    val apps: Int,
    val folders: Int,
    val dockItems: Int,
    val builtInWidgets: Int,
    val appWidgets: Int,
    val customIcons: Int,
    val widgetPhotos: Int,
)

data class BackupManifest(
    val formatVersion: Int,
    val appVersionName: String,
    val createdAtMillis: Long,
    val stats: BackupStats,
)

data class BackupPreview(
    val manifest: BackupManifest,
    val missingAppWidgets: Int,
)

class StagedBackup(
    val preview: BackupPreview,
    val layout: LayoutData,
    val settings: SettingsState,
    val stagingDir: File,
)

class UnsupportedBackupVersionException(val version: Int) : IllegalArgumentException("Unsupported backup version: $version")
class InvalidBackupException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)

/** Pure `.zfl` ZIP archive writer, reader, validator, and atomic restorer. */
object BackupArchive {

    fun computeStats(
        layout: LayoutData,
        settings: SettingsState,
        customIconsCount: Int,
        widgetPhotosCount: Int,
    ): BackupStats {
        val allWidgets = layout.allPageWidgets()
        return BackupStats(
            pages = layout.pages.size,
            apps = layout.allAppKeys().size,
            folders = (layout.pages.flatten() + layout.dock).count { it is FolderItem },
            dockItems = layout.dock.size,
            builtInWidgets = allWidgets.count { it is WidgetItem },
            appWidgets = allWidgets.count { it is AppWidgetItem },
            customIcons = customIconsCount,
            widgetPhotos = widgetPhotosCount,
        )
    }

    fun writeBackup(
        output: OutputStream,
        appVersionName: String,
        layout: LayoutData,
        settings: SettingsState,
        iconFileForKey: (String) -> File,
        widgetFileForId: (String) -> File,
        nowMillis: Long = System.currentTimeMillis(),
    ): BackupManifest {
        val cleanSettings = settings.sanitized()
        val iconFiles = linkedMapOf<String, File>()
        for (appKey in cleanSettings.customIcons.keys) {
            val file = iconFileForKey(appKey)
            if (file.isFile) iconFiles.putIfAbsent(file.name, file)
        }
        val widgetFiles = linkedMapOf<String, File>()
        for (widget in layout.allWidgets()) {
            if (widget.kind == WidgetKind.Photo && widget.photo != null) {
                val file = widgetFileForId(widget.id)
                if (file.isFile) widgetFiles.putIfAbsent(file.name, file)
            }
        }
        val manifest = BackupManifest(
            formatVersion = BACKUP_FORMAT_VERSION,
            appVersionName = appVersionName,
            createdAtMillis = nowMillis,
            stats = computeStats(layout, cleanSettings, iconFiles.size, widgetFiles.size),
        )
        ZipOutputStream(output.buffered()).use { zip ->
            zip.putTextEntry(BACKUP_MANIFEST_ENTRY, manifest.toJson())
            zip.putTextEntry(BACKUP_LAYOUT_ENTRY, layout.toJson())
            zip.putTextEntry(BACKUP_SETTINGS_ENTRY, cleanSettings.toJson())
            iconFiles.forEach { (name, file) -> zip.putFileEntry("$BACKUP_ICONS_PREFIX$name", file) }
            widgetFiles.forEach { (name, file) -> zip.putFileEntry("$BACKUP_WIDGETS_PREFIX$name", file) }
        }
        return manifest
    }

    fun readBackup(
        input: InputStream,
        stagingDir: File,
        isAppWidgetAlive: (Int) -> Boolean = { false },
    ): Result<StagedBackup> = runCatching {
        if (stagingDir.exists()) stagingDir.deleteRecursively()
        val stagedIcons = File(stagingDir, "icons").apply { mkdirs() }
        val stagedWidgets = File(stagingDir, "widgets").apply { mkdirs() }

        var manifestJson: String? = null
        var layoutJson: String? = null
        var settingsJson: String? = null
        var totalBytes = 0L
        var entriesCount = 0

        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entriesCount++
                if (entriesCount > MAX_ZIP_ENTRIES) throw InvalidBackupException("Too many archive entries")
                val name = entry.name
                validateEntryPath(name)
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                when {
                    name == BACKUP_MANIFEST_ENTRY -> {
                        if (manifestJson != null) throw InvalidBackupException("Duplicate manifest")
                        val bytes = readBoundedBytes(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        manifestJson = bytes.toString(Charsets.UTF_8)
                    }
                    name == BACKUP_LAYOUT_ENTRY -> {
                        if (layoutJson != null) throw InvalidBackupException("Duplicate layout")
                        val bytes = readBoundedBytes(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        layoutJson = bytes.toString(Charsets.UTF_8)
                    }
                    name == BACKUP_SETTINGS_ENTRY -> {
                        if (settingsJson != null) throw InvalidBackupException("Duplicate settings")
                        val bytes = readBoundedBytes(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        settingsJson = bytes.toString(Charsets.UTF_8)
                    }
                    name.startsWith(BACKUP_ICONS_PREFIX) -> {
                        val fileName = safeAssetFileName(name.removePrefix(BACKUP_ICONS_PREFIX))
                        totalBytes = writeBoundedFile(zip, safeChild(stagedIcons, fileName), MAX_ASSET_BYTES, totalBytes)
                    }
                    name.startsWith(BACKUP_WIDGETS_PREFIX) -> {
                        val fileName = safeAssetFileName(name.removePrefix(BACKUP_WIDGETS_PREFIX))
                        totalBytes = writeBoundedFile(zip, safeChild(stagedWidgets, fileName), MAX_ASSET_BYTES, totalBytes)
                    }
                }
                zip.closeEntry()
            }
        }

        val manifest = parseManifest(manifestJson ?: throw InvalidBackupException("Missing manifest.json"))
        if (manifest.formatVersion !in 1..BACKUP_FORMAT_VERSION) {
            throw UnsupportedBackupVersionException(manifest.formatVersion)
        }
        val settings = settingsFromJson(settingsJson ?: throw InvalidBackupException("Missing settings.json"))
            ?: throw InvalidBackupException("Invalid settings.json")
        val layout = layoutFromJson(layoutJson ?: throw InvalidBackupException("Missing layout.json"), GridSpec.Default)
            ?: throw InvalidBackupException("Invalid layout.json")

        val presentIcons = settings.customIcons.keys.count { File(stagedIcons, LauncherSettings.customIconFileName(it)).isFile }
        val presentPhotos = layout.allWidgets().count {
            it.kind == WidgetKind.Photo && it.photo != null && File(stagedWidgets, WidgetPhotos.photoFileName(it.id)).isFile
        }
        val verifiedManifest = manifest.copy(stats = computeStats(layout, settings, presentIcons, presentPhotos))
        val missingWidgets = layout.allPageWidgets().count { it is AppWidgetItem && !isAppWidgetAlive(it.appWidgetId) }
        StagedBackup(BackupPreview(verifiedManifest, missingWidgets), layout, settings, stagingDir)
    }.onFailure {
        stagingDir.deleteRecursively()
    }

    suspend fun applyBackup(
        staged: StagedBackup,
        iconsDir: File,
        widgetsDir: File,
        isAppWidgetAlive: (Int) -> Boolean,
        onLayoutApplied: (Set<Int>) -> Unit = {},
        saveLayout: suspend (LayoutData) -> Unit,
        saveSettings: (SettingsState) -> Unit,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val cleanedLayout = staged.layout.withoutDeadAppWidgets(isAppWidgetAlive, staged.settings.dockSlots)

        val stagedIcons = File(staged.stagingDir, "icons")
        iconsDir.mkdirs()
        val restoredIcons = LinkedHashMap<String, Long>()
        val keepIconFiles = HashSet<String>()
        var iconOffset = 0L
        for (appKey in staged.settings.customIcons.keys) {
            val fileName = LauncherSettings.customIconFileName(appKey)
            val source = File(stagedIcons, fileName)
            if (source.isFile) {
                copyAtomically(source, File(iconsDir, fileName))
                keepIconFiles += fileName
                restoredIcons[appKey] = nowMillis + (iconOffset++)
            }
        }
        iconsDir.listFiles()?.forEach { existing ->
            if (existing.isFile && existing.name !in keepIconFiles) existing.delete()
        }

        val stagedWidgets = File(staged.stagingDir, "widgets")
        widgetsDir.mkdirs()
        val restoredPhotos = LinkedHashMap<String, Long>()
        val keepWidgetFiles = HashSet<String>()
        var photoOffset = 0L
        for (widget in cleanedLayout.allWidgets()) {
            if (widget.kind == WidgetKind.Photo && widget.photo != null) {
                val fileName = WidgetPhotos.photoFileName(widget.id)
                val source = File(stagedWidgets, fileName)
                if (source.isFile) {
                    if (keepWidgetFiles.add(fileName)) {
                        copyAtomically(source, File(widgetsDir, fileName))
                    }
                    restoredPhotos[widget.id] = nowMillis + (photoOffset++)
                }
            }
        }
        widgetsDir.listFiles()?.forEach { existing ->
            if (existing.isFile && existing.name !in keepWidgetFiles) existing.delete()
        }

        val finalLayout = cleanedLayout.withRestoredWidgetPhotos(restoredPhotos)
        val finalSettings = staged.settings.copy(customIcons = restoredIcons).sanitized()
        saveLayout(finalLayout)
        saveSettings(finalSettings)
        onLayoutApplied(finalLayout.usedAppWidgetIds())
    }

    private fun validateEntryPath(name: String) {
        if (name.isEmpty() || name.startsWith('/') || '\\' in name || '\u0000' in name) {
            throw InvalidBackupException("Unsafe archive path: $name")
        }
        val segments = name.split('/')
        if (segments.any { it == ".." || it == "." }) {
            throw InvalidBackupException("Path traversal in archive: $name")
        }
    }

    private fun safeAssetFileName(relative: String): String {
        if ('/' in relative || !SAFE_ASSET_NAME.matches(relative) || relative == "." || relative == "..") {
            throw InvalidBackupException("Invalid asset name: $relative")
        }
        return relative
    }

    private fun safeChild(parent: File, fileName: String): File {
        val target = File(parent, fileName)
        val parentCanonical = parent.canonicalPath + File.separator
        if (!target.canonicalPath.startsWith(parentCanonical)) {
            throw InvalidBackupException("Path escapes target dir: $fileName")
        }
        return target
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int, currentTotal: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var entryTotal = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            entryTotal += read
            if (entryTotal > maxBytes || currentTotal + entryTotal > MAX_TOTAL_BYTES) {
                throw InvalidBackupException("Archive exceeds size limit")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun writeBoundedFile(input: InputStream, target: File, maxBytes: Int, currentTotal: Long): Long {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        var entryTotal = 0L
        try {
            tmp.outputStream().use { out ->
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    entryTotal += read
                    if (entryTotal > maxBytes || currentTotal + entryTotal > MAX_TOTAL_BYTES) {
                        throw InvalidBackupException("Archive exceeds size limit")
                    }
                    out.write(buffer, 0, read)
                }
            }
            check(tmp.renameTo(target)) { "Couldn't write ${target.name}" }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
        return currentTotal + entryTotal
    }

    private fun copyAtomically(source: File, target: File) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        try {
            source.inputStream().use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            check(tmp.renameTo(target)) { "Couldn't replace ${target.name}" }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    private fun ZipOutputStream.putTextEntry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun ZipOutputStream.putFileEntry(name: String, file: File) {
        putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(this) }
        closeEntry()
    }

    private fun BackupManifest.toJson(): String = JSONObject()
        .put("formatVersion", formatVersion)
        .put("appVersionName", appVersionName)
        .put("createdAtMillis", createdAtMillis)
        .put("stats", JSONObject()
            .put("pages", stats.pages)
            .put("apps", stats.apps)
            .put("folders", stats.folders)
            .put("dockItems", stats.dockItems)
            .put("builtInWidgets", stats.builtInWidgets)
            .put("appWidgets", stats.appWidgets)
            .put("customIcons", stats.customIcons)
            .put("widgetPhotos", stats.widgetPhotos))
        .toString()

    private fun parseManifest(json: String): BackupManifest = runCatching {
        val root = JSONObject(json)
        if (!root.has("formatVersion")) throw InvalidBackupException("Missing formatVersion")
        val version = root.getInt("formatVersion")
        val statsObj = root.optJSONObject("stats")
        val stats = BackupStats(
            pages = statsObj?.optInt("pages", 0) ?: 0,
            apps = statsObj?.optInt("apps", 0) ?: 0,
            folders = statsObj?.optInt("folders", 0) ?: 0,
            dockItems = statsObj?.optInt("dockItems", 0) ?: 0,
            builtInWidgets = statsObj?.optInt("builtInWidgets", 0) ?: 0,
            appWidgets = statsObj?.optInt("appWidgets", 0) ?: 0,
            customIcons = statsObj?.optInt("customIcons", 0) ?: 0,
            widgetPhotos = statsObj?.optInt("widgetPhotos", 0) ?: 0,
        )
        BackupManifest(
            formatVersion = version,
            appVersionName = root.optString("appVersionName", ""),
            createdAtMillis = root.optLong("createdAtMillis", 0L),
            stats = stats,
        )
    }.getOrElse { error ->
        if (error is InvalidBackupException) throw error
        throw InvalidBackupException("Invalid manifest.json", error)
    }

    private fun LayoutData.withRestoredWidgetPhotos(stamps: Map<String, Long>): LayoutData {
        fun updateWidgetItem(item: PageWidget): PageWidget = when (item) {
            is WidgetItem -> if (item.kind == WidgetKind.Photo) item.copy(photo = stamps[item.id]) else item
            is WidgetStack -> item.copy(items = item.items.map(::updateWidgetItem))
            is AppWidgetItem -> item
        }
        fun updateHomeItem(item: HomeItem): HomeItem = if (item is PageWidget) updateWidgetItem(item) else item
        return copy(
            pages = pages.map { page -> page.map(::updateHomeItem) },
            today = today.map(::updateWidgetItem),
        )
    }
}
