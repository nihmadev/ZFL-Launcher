package com.zfl.launcher.update

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** A published release of ZFL Launcher that carries an installable APK. */
data class ReleaseInfo(
    /** Version from the tag, without the leading `v` (`v0.5.0` → `0.5.0`). */
    val version: String,
    /** `versionCode N` from the release notes, when they state it. */
    val versionCode: Long?,
    /** Publication time in epoch milliseconds, 0 when unknown. */
    val publishedAt: Long,
    /** Release notes (Markdown), capped at [ReleaseJson.MAX_NOTES_LENGTH]. */
    val notes: String,
    val apkUrl: String,
    val apkSize: Long,
    val sha256Url: String,
    /** The release page on GitHub. */
    val pageUrl: String,
)

/** Outcome of reading a GitHub "latest release" response. */
sealed interface ReleaseParseResult {
    data class Ok(val release: ReleaseInfo) : ReleaseParseResult

    /** A well-formed release that is not offered as an update. */
    data class NotOffered(val reason: Reason) : ReleaseParseResult {
        enum class Reason { Draft, Prerelease, NoApk, NoChecksum }
    }

    data class Invalid(val message: String) : ReleaseParseResult
}

/**
 * Strict reader of `GET /repos/{owner}/{repo}/releases/latest`. Only assets named exactly
 * `ZFL-Launcher-<version>.apk` (and its `.sha256`) hosted under this repository's release
 * downloads are accepted; every size and string is bounded.
 */
object ReleaseJson {
    const val REPOSITORY: String = "nihmadev/ZFL-Launcher"
    const val RELEASES_PAGE: String = "https://github.com/$REPOSITORY/releases"
    const val LATEST_URL: String = "https://api.github.com/repos/$REPOSITORY/releases/latest"
    private const val DOWNLOAD_PREFIX = "https://github.com/$REPOSITORY/releases/download/"
    private const val PAGE_PREFIX = "$RELEASES_PAGE/"

    /** Responses larger than this are rejected before parsing. */
    const val MAX_RESPONSE_BYTES: Int = 512 * 1024
    const val MAX_NOTES_LENGTH: Int = 32 * 1024
    const val MAX_APK_BYTES: Long = 100L * 1024 * 1024
    const val MAX_CHECKSUM_BYTES: Long = 1024
    private const val MAX_ASSETS = 50
    private const val MAX_URL_LENGTH = 2048

    private val VERSION_CODE = Regex("\\bversionCode\\s*[:=]?\\s*(\\d{1,10})\\b")
    private val SHA256_LINE = Regex("^([0-9a-fA-F]{64})(?:\\s+\\*?(\\S.*))?$")

    fun apkName(version: String): String = "ZFL-Launcher-$version.apk"

    fun parse(json: String?): ReleaseParseResult {
        if (json.isNullOrEmpty()) return ReleaseParseResult.Invalid("Empty response")
        if (json.length > MAX_RESPONSE_BYTES) return ReleaseParseResult.Invalid("Response too large")
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return ReleaseParseResult.Invalid("Not a JSON object")
        if (root.optBoolean("draft", false)) return ReleaseParseResult.NotOffered(ReleaseParseResult.NotOffered.Reason.Draft)
        if (root.optBoolean("prerelease", false)) return ReleaseParseResult.NotOffered(ReleaseParseResult.NotOffered.Reason.Prerelease)

        val tag = root.opt("tag_name") as? String ?: return ReleaseParseResult.Invalid("No tag")
        if (AppVersion.parse(tag) == null) return ReleaseParseResult.Invalid("Unreadable tag")
        // The tag is the source of truth for the asset name; keep its exact spelling.
        val version = tag.trim().removePrefix("v").removePrefix("V")

        val assets = root.optJSONArray("assets") ?: JSONArray()
        val apkName = apkName(version)
        var apk: JSONObject? = null
        var checksum: JSONObject? = null
        for (i in 0 until minOf(assets.length(), MAX_ASSETS)) {
            val asset = assets.optJSONObject(i) ?: continue
            when (asset.opt("name") as? String) {
                apkName -> apk = asset
                "$apkName.sha256" -> checksum = asset
            }
        }
        if (apk == null) return ReleaseParseResult.NotOffered(ReleaseParseResult.NotOffered.Reason.NoApk)
        if (checksum == null) return ReleaseParseResult.NotOffered(ReleaseParseResult.NotOffered.Reason.NoChecksum)

        val apkUrl = downloadUrl(apk, apkName) ?: return ReleaseParseResult.Invalid("Unexpected APK URL")
        val sha256Url = downloadUrl(checksum, "$apkName.sha256") ?: return ReleaseParseResult.Invalid("Unexpected checksum URL")
        val apkSize = (apk.opt("size") as? Number)?.toLong() ?: return ReleaseParseResult.Invalid("No APK size")
        if (apkSize <= 0 || apkSize > MAX_APK_BYTES) return ReleaseParseResult.Invalid("APK size out of range")
        val checksumSize = (checksum.opt("size") as? Number)?.toLong() ?: 0L
        if (checksumSize > MAX_CHECKSUM_BYTES) return ReleaseParseResult.Invalid("Checksum file too large")

        val notes = (root.opt("body") as? String).orEmpty().take(MAX_NOTES_LENGTH)
        val pageUrl = (root.opt("html_url") as? String)
            ?.takeIf { it.length <= MAX_URL_LENGTH && it.startsWith(PAGE_PREFIX) }
            ?: RELEASES_PAGE
        val publishedAt = (root.opt("published_at") as? String)
            ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L

        return ReleaseParseResult.Ok(
            ReleaseInfo(
                version = version,
                versionCode = versionCodeFromNotes(notes),
                publishedAt = publishedAt,
                notes = notes,
                apkUrl = apkUrl,
                apkSize = apkSize,
                sha256Url = sha256Url,
                pageUrl = pageUrl,
            ),
        )
    }

    /** `versionCode N` as written by the release workflow, null when absent or out of range. */
    fun versionCodeFromNotes(notes: String): Long? =
        VERSION_CODE.find(notes)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it in 1..Int.MAX_VALUE.toLong() }

    /**
     * The lowercase hex digest from a `sha256sum` line (`<hex>  <name>` or `<hex> *<name>`).
     * Null when no line has a digest, or when a named line names another file than [expectedName].
     */
    fun parseSha256File(text: String?, expectedName: String): String? {
        if (text == null || text.length > MAX_CHECKSUM_BYTES) return null
        for (line in text.lineSequence()) {
            val match = SHA256_LINE.matchEntire(line.trim()) ?: continue
            val name = match.groupValues[2].trim()
            if (name.isNotEmpty() && name != expectedName) return null
            return match.groupValues[1].lowercase()
        }
        return null
    }

    private fun downloadUrl(asset: JSONObject, name: String): String? {
        val url = asset.opt("browser_download_url") as? String ?: return null
        if (url.length > MAX_URL_LENGTH || !url.startsWith(DOWNLOAD_PREFIX) || !url.endsWith("/$name")) return null
        return url
    }
}
