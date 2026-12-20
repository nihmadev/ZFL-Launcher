package com.zfl.launcher.update

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesTest {
    @Test
    fun keepsChangesAndHidesServiceLines() {
        val notes = """
            **ZFL Launcher 0.3.0** (versionCode 3)

            SHA-256:
            ```
            747eab7f0d4bd9823fdf7f9581681d543c647297ea642cb8d2d13a5b3fa437fc  ZFL-Launcher-0.3.0.apk
            ```
            <!-- Release notes generated using configuration in .github/release.yml -->
            ## What's Changed
            * Add **backup** and [restore](https://example.com) by @nihmadev in https://github.com/nihmadev/ZFL-Launcher/pull/12
            - Faster folders

            ## New Contributors
            * @someone made their first contribution in https://github.com/nihmadev/ZFL-Launcher/pull/9

            **Full Changelog**: https://github.com/nihmadev/ZFL-Launcher/compare/v0.2.0...v0.3.0
        """.trimIndent()
        val expected = listOf(
            NoteBlock.Heading("What's Changed"),
            NoteBlock.Bullet(listOf(NoteSpan("Add "), NoteSpan("backup", bold = true), NoteSpan(" and restore"))),
            NoteBlock.Bullet(listOf(NoteSpan("Faster folders"))),
        )
        assertEquals(expected, ReleaseNotes.parse(notes))
    }

    @Test
    fun emptyNotesGiveNothing() {
        assertEquals(emptyList<NoteBlock>(), ReleaseNotes.parse(""))
        assertEquals(emptyList<NoteBlock>(), ReleaseNotes.parse("```\ncode only\n```"))
    }
}
