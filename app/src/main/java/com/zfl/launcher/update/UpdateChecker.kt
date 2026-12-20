package com.zfl.launcher.update

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Result of one request to GitHub. */
sealed interface CheckResult {
    /** [release] is null when the latest release offers no APK (draft, prerelease, missing asset). */
    data class Success(val release: ReleaseInfo?, val checkedAt: Long) : CheckResult
    data class Error(val reason: UpdateFailure) : CheckResult
}

/** Bookkeeping of the updater, kept out of the user's settings and backups. */
class UpdateStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("updates", Context.MODE_PRIVATE)

    val lastCheckedAt: Long get() = prefs.getLong(KEY_CHECKED_AT, 0L)
    val etag: String? get() = prefs.getString(KEY_ETAG, null)
    val cachedBody: String? get() = prefs.getString(KEY_BODY, null)
    var notifiedVersion: String?
        get() = prefs.getString(KEY_NOTIFIED, null)
        set(value) = prefs.edit { putString(KEY_NOTIFIED, value) }
    var notificationsAsked: Boolean
        get() = prefs.getBoolean(KEY_ASKED, false)
        set(value) = prefs.edit { putBoolean(KEY_ASKED, value) }
    /** Version name shown once as "Updated to …" after an update, until the screen shows it. */
    var updatedTo: String?
        get() = prefs.getString(KEY_UPDATED_TO, null)
        set(value) = prefs.edit { putString(KEY_UPDATED_TO, value) }

    fun saveResponse(checkedAt: Long, etag: String?, body: String?) = prefs.edit {
        putLong(KEY_CHECKED_AT, checkedAt)
        if (etag != null && body != null) putString(KEY_ETAG, etag).putString(KEY_BODY, body)
        else remove(KEY_ETAG).remove(KEY_BODY)
    }

    fun markChecked(checkedAt: Long) = prefs.edit { putLong(KEY_CHECKED_AT, checkedAt) }

    /**
     * Records the running versionCode; returns true once per update (a higher code than the
     * one stored by the previous run). A fresh install stores its code and returns false.
     */
    fun recordRun(versionCode: Long, versionName: String): Boolean {
        val previous = prefs.getLong(KEY_LAST_RUN_CODE, -1L)
        if (previous == versionCode) return false
        prefs.edit(commit = true) {
            putLong(KEY_LAST_RUN_CODE, versionCode)
            if (previous in 0 until versionCode) putString(KEY_UPDATED_TO, versionName)
        }
        return previous in 0 until versionCode
    }

    private companion object {
        const val KEY_CHECKED_AT = "checked_at"
        const val KEY_ETAG = "etag"
        const val KEY_BODY = "body"
        const val KEY_NOTIFIED = "notified_version"
        const val KEY_ASKED = "notifications_asked"
        const val KEY_UPDATED_TO = "updated_to"
        const val KEY_LAST_RUN_CODE = "last_run_version_code"
    }
}

/**
 * Asks the GitHub Releases API of this repository for the latest release. No token and nothing
 * about the device or the user is sent: only a `User-Agent` with the app version. The ETag of
 * the last answer is sent back, so an unchanged release is an empty `304` answered from the
 * cached body. Checks are throttled ([UpdatePolicy]) far below GitHub's limit of 60
 * unauthenticated requests per hour and address.
 */
class UpdateChecker(private val store: UpdateStore, private val versionName: String) {

    suspend fun check(now: Long = System.currentTimeMillis()): CheckResult = withContext(Dispatchers.IO) {
        try {
            val connection = UpdateHttp.open(ReleaseJson.LATEST_URL, versionName)
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            val cached = store.cachedBody
            store.etag?.takeIf { cached != null }?.let { connection.setRequestProperty("If-None-Match", it) }
            try {
                when (val code = connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        val body = connection.inputStream.use { UpdateHttp.readBounded(it, ReleaseJson.MAX_RESPONSE_BYTES) }
                        val result = toResult(ReleaseJson.parse(body), now)
                        if (result is CheckResult.Success) store.saveResponse(now, connection.getHeaderField("ETag"), body)
                        result
                    }
                    HttpURLConnection.HTTP_NOT_MODIFIED -> toResult(ReleaseJson.parse(cached), now)
                        .also { if (it is CheckResult.Success) store.markChecked(now) }
                    // No release published yet.
                    HttpURLConnection.HTTP_NOT_FOUND -> CheckResult.Success(null, now).also { store.saveResponse(now, null, null) }
                    HttpURLConnection.HTTP_FORBIDDEN, 429 -> {
                        val limited = code == 429 || connection.getHeaderField("X-RateLimit-Remaining") == "0"
                        CheckResult.Error(if (limited) UpdateFailure.RateLimited else UpdateFailure.Network)
                    }
                    else -> {
                        Log.w(TAG, "Release check: HTTP $code")
                        CheckResult.Error(UpdateFailure.Network)
                    }
                }
            } finally {
                connection.disconnect()
            }
        } catch (e: IOException) {
            Log.w(TAG, "Release check failed", e)
            CheckResult.Error(UpdateFailure.Network)
        }
    }

    private fun toResult(parsed: ReleaseParseResult, now: Long): CheckResult = when (parsed) {
        is ReleaseParseResult.Ok -> CheckResult.Success(parsed.release, now)
        is ReleaseParseResult.NotOffered -> CheckResult.Success(null, now).also { Log.i(TAG, "Latest release not offered: ${parsed.reason}") }
        is ReleaseParseResult.Invalid -> CheckResult.Error(UpdateFailure.InvalidRelease).also { Log.w(TAG, "Bad release: ${parsed.message}") }
    }

    private companion object {
        const val TAG = "ZflUpdate"
    }
}

/** Shared `HttpURLConnection` setup of the updater (HTTPS only, bounded reads). */
internal object UpdateHttp {
    const val CONNECT_TIMEOUT_MS: Int = 15_000
    const val READ_TIMEOUT_MS: Int = 30_000

    fun open(url: String, versionName: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.useCaches = false
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ZFL-Launcher/$versionName")
        return connection
    }

    /** Reads at most [maxBytes] as UTF-8; more than that is an error, not a truncation. */
    fun readBounded(input: InputStream, maxBytes: Int): String {
        val buffer = ByteArray(8 * 1024)
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (out.size() + read > maxBytes) throw IOException("Response larger than $maxBytes bytes")
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
