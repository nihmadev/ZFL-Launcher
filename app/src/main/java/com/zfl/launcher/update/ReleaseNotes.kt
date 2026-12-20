package com.zfl.launcher.update

/** A run of text in release notes; [bold] for `**text**`. */
data class NoteSpan(val text: String, val bold: Boolean = false)

/** One line of the change list shown on the Software Update screen. */
sealed interface NoteBlock {
    data class Heading(val text: String) : NoteBlock
    data class Bullet(val spans: List<NoteSpan>) : NoteBlock
    data class Paragraph(val spans: List<NoteSpan>) : NoteBlock
}

/**
 * A small Markdown subset of GitHub release notes: headings, bullet lists, bold, links shown as
 * their text. Code blocks, HTML comments, the checksum and version lines the release workflow
 * writes, and the "New Contributors" / "Full Changelog" parts are left out.
 */
object ReleaseNotes {
    private const val MAX_BLOCKS = 200
    private val LINK = Regex("\\[([^\\]]*)]\\((?:[^)]*)\\)")
    private val GENERATED_SUFFIX = Regex("\\s+by @[A-Za-z0-9-]+(?:\\[bot])? in https://\\S+$")
    private val BARE_PR = Regex("\\s+in https://github\\.com/\\S+/pull/\\d+$")
    private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
    private val BULLET = Regex("^[*+-]\\s+(.*)$")
    private val HTML_COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val DIGEST_LINE = Regex("^[0-9a-fA-F]{64}\\b.*")

    fun parse(markdown: String): List<NoteBlock> {
        val blocks = ArrayList<NoteBlock>()
        var inCode = false
        var skippingSection = false
        for (rawLine in HTML_COMMENT.replace(markdown, "").lineSequence()) {
            if (blocks.size >= MAX_BLOCKS) break
            val line = rawLine.trim()
            if (line.startsWith("```") || line.startsWith("~~~")) {
                inCode = !inCode
                continue
            }
            if (inCode || line.isEmpty() || isServiceLine(line)) continue
            val heading = HEADING.matchEntire(line)
            if (heading != null) {
                val text = plain(heading.groupValues[2])
                skippingSection = text.equals("New Contributors", ignoreCase = true)
                if (!skippingSection && text.isNotEmpty()) blocks += NoteBlock.Heading(text)
                continue
            }
            if (skippingSection) continue
            val bullet = BULLET.matchEntire(line)
            if (bullet != null) {
                val text = bullet.groupValues[1].replace(GENERATED_SUFFIX, "").replace(BARE_PR, "")
                spans(text).takeIf { it.isNotEmpty() }?.let { blocks += NoteBlock.Bullet(it) }
            } else {
                spans(line).takeIf { it.isNotEmpty() }?.let { blocks += NoteBlock.Paragraph(it) }
            }
        }
        return blocks
    }

    /** Lines written for people checking files on GitHub, not for the change list. */
    private fun isServiceLine(line: String): Boolean {
        val text = plain(line)
        return text.startsWith("SHA-256", ignoreCase = true) ||
            text.startsWith("Full Changelog", ignoreCase = true) ||
            text.contains("versionCode", ignoreCase = true) ||
            DIGEST_LINE.matches(text)
    }

    private fun plain(text: String): String = spans(text).joinToString("") { it.text }.trim()

    /** Splits `**bold**` runs and replaces links with their text; other markers are dropped. */
    private fun spans(text: String): List<NoteSpan> {
        val clean = LINK.replace(text) { it.groupValues[1] }.replace("`", "").replace("__", "**")
        val result = ArrayList<NoteSpan>()
        clean.split("**").forEachIndexed { index, part ->
            if (part.isNotEmpty()) result += NoteSpan(part, bold = index % 2 == 1)
        }
        return result
    }
}
