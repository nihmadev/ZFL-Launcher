package com.zfl.launcher.update

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseJsonTest {
    private val base = "https://github.com/nihmadev/ZFL-Launcher/releases/download/v0.5.0/"

    private fun asset(name: String, size: Long, url: String = base + name): JSONObject =
        JSONObject().put("name", name).put("size", size).put("browser_download_url", url)

    private fun release(
        tag: String = "v0.5.0",
        draft: Boolean = false,
        prerelease: Boolean = false,
        body: String = "**ZFL Launcher 0.5.0** (versionCode 5)\n\n## What's Changed\n* Faster folders",
        assets: List<JSONObject> = listOf(asset("ZFL-Launcher-0.5.0.apk", 3_656_095), asset("ZFL-Launcher-0.5.0.apk.sha256", 89)),
    ): String = JSONObject()
        .put("tag_name", tag)
        .put("draft", draft)
        .put("prerelease", prerelease)
        .put("published_at", "2026-10-21T12:27:22Z")
        .put("html_url", "https://github.com/nihmadev/ZFL-Launcher/releases/tag/$tag")
        .put("body", body)
        .put("assets", JSONArray(assets))
        .toString()

    @Test
    fun readsANormalRelease() {
        val result = ReleaseJson.parse(release()) as ReleaseParseResult.Ok
        val info = result.release
        assertEquals("0.5.0", info.version)
        assertEquals(5L, info.versionCode)
        assertEquals(3_656_095L, info.apkSize)
        assertEquals(base + "ZFL-Launcher-0.5.0.apk", info.apkUrl)
        assertEquals(base + "ZFL-Launcher-0.5.0.apk.sha256", info.sha256Url)
        assertEquals("https://github.com/nihmadev/ZFL-Launcher/releases/tag/v0.5.0", info.pageUrl)
        assertEquals(1_792_585_642_000L, info.publishedAt)
    }

    @Test
    fun draftsAndPrereleasesAreNotOffered() {
        assertEquals(ReleaseParseResult.NotOffered(ReleaseParseResult.NotOffered.Reason.Draft), ReleaseJson.parse(release(draft = true)))
        assertEquals(ReleaseParseResult.NotOffered(ReleaseParseResult.NotOffered.Reason.Prerelease), ReleaseJson.parse(release(prerelease = true)))
    }

    @Test
    fun missingOrMisnamedApkIsNotOffered() {
        val noApk = release(assets = listOf(asset("ZFL-Launcher-0.5.0.apk.sha256", 89)))
        assertEquals(ReleaseParseResult.NotOffered(ReleaseParseResult.NotOffered.Reason.NoApk), ReleaseJson.parse(noApk))
        val wrongName = release(assets = listOf(asset("app-release.apk", 100), asset("ZFL-Launcher-0.4.0.apk", 100)))
        assertEquals(ReleaseParseResult.NotOffered(ReleaseParseResult.NotOffered.Reason.NoApk), ReleaseJson.parse(wrongName))
    }

    @Test
    fun missingChecksumIsNotOffered() {
        val parsed = ReleaseJson.parse(release(assets = listOf(asset("ZFL-Launcher-0.5.0.apk", 100))))
        assertEquals(ReleaseParseResult.NotOffered(ReleaseParseResult.NotOffered.Reason.NoChecksum), parsed)
    }

    @Test
    fun foreignDownloadHostsAreRejected() {
        val evil = release(assets = listOf(
            asset("ZFL-Launcher-0.5.0.apk", 100, "https://evil.example/ZFL-Launcher-0.5.0.apk"),
            asset("ZFL-Launcher-0.5.0.apk.sha256", 89),
        ))
        assertTrue(ReleaseJson.parse(evil) is ReleaseParseResult.Invalid)
        val otherRepo = release(assets = listOf(
            asset("ZFL-Launcher-0.5.0.apk", 100, "https://github.com/someone/fork/releases/download/v0.5.0/ZFL-Launcher-0.5.0.apk"),
            asset("ZFL-Launcher-0.5.0.apk.sha256", 89),
        ))
        assertTrue(ReleaseJson.parse(otherRepo) is ReleaseParseResult.Invalid)
    }

    @Test
    fun brokenJsonAndBadTagsAreInvalid() {
        assertTrue(ReleaseJson.parse(null) is ReleaseParseResult.Invalid)
        assertTrue(ReleaseJson.parse("") is ReleaseParseResult.Invalid)
        assertTrue(ReleaseJson.parse("{\"tag_name\": ") is ReleaseParseResult.Invalid)
        assertTrue(ReleaseJson.parse("[]") is ReleaseParseResult.Invalid)
        assertTrue(ReleaseJson.parse(release(tag = "nightly")) is ReleaseParseResult.Invalid)
    }

    @Test
    fun hugeFieldsAreBoundedOrRejected() {
        val longNotes = ReleaseJson.parse(release(body = "x".repeat(100_000))) as ReleaseParseResult.Ok
        assertEquals(ReleaseJson.MAX_NOTES_LENGTH, longNotes.release.notes.length)
        assertTrue(ReleaseJson.parse(release(body = "x".repeat(ReleaseJson.MAX_RESPONSE_BYTES))) is ReleaseParseResult.Invalid)
        val hugeApk = release(assets = listOf(asset("ZFL-Launcher-0.5.0.apk", ReleaseJson.MAX_APK_BYTES + 1), asset("ZFL-Launcher-0.5.0.apk.sha256", 89)))
        assertTrue(ReleaseJson.parse(hugeApk) is ReleaseParseResult.Invalid)
        val hugeChecksum = release(assets = listOf(asset("ZFL-Launcher-0.5.0.apk", 100), asset("ZFL-Launcher-0.5.0.apk.sha256", 1_000_000)))
        assertTrue(ReleaseJson.parse(hugeChecksum) is ReleaseParseResult.Invalid)
        val tooLongTag = release(tag = "v" + "1.".repeat(40) + "0")
        assertTrue(ReleaseJson.parse(tooLongTag) is ReleaseParseResult.Invalid)
    }

    @Test
    fun versionCodeIsOptional() {
        val info = (ReleaseJson.parse(release(body = "Just fixes")) as ReleaseParseResult.Ok).release
        assertNull(info.versionCode)
        assertEquals(12L, ReleaseJson.versionCodeFromNotes("**ZFL Launcher 1.0** (versionCode 12)"))
    }

    @Test
    fun readsSha256Files() {
        val hex = "747eab7f0d4bd9823fdf7f9581681d543c647297ea642cb8d2d13a5b3fa437fc"
        assertEquals(hex, ReleaseJson.parseSha256File("$hex  ZFL-Launcher-0.3.0.apk\n", "ZFL-Launcher-0.3.0.apk"))
        assertEquals(hex, ReleaseJson.parseSha256File("${hex.uppercase()} *ZFL-Launcher-0.3.0.apk", "ZFL-Launcher-0.3.0.apk"))
        assertEquals(hex, ReleaseJson.parseSha256File(hex, "ZFL-Launcher-0.3.0.apk"))
        assertNull(ReleaseJson.parseSha256File("$hex  other.apk", "ZFL-Launcher-0.3.0.apk"))
        assertNull(ReleaseJson.parseSha256File("not a digest", "ZFL-Launcher-0.3.0.apk"))
        assertNull(ReleaseJson.parseSha256File(hex.dropLast(1), "ZFL-Launcher-0.3.0.apk"))
        assertNull(ReleaseJson.parseSha256File("x".repeat(5000), "ZFL-Launcher-0.3.0.apk"))
    }
}
