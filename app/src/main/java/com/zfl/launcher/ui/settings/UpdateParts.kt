package com.zfl.launcher.ui.settings

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zfl.launcher.R
import com.zfl.launcher.update.ManualReason
import com.zfl.launcher.update.NoteBlock
import com.zfl.launcher.update.NoteSpan
import com.zfl.launcher.update.ReleaseInfo
import com.zfl.launcher.update.ReleaseNotes
import com.zfl.launcher.update.UpdateFailure
import com.zfl.launcher.update.UpdateState
import com.zfl.launcher.ui.onboarding.AppLogo
import com.zfl.launcher.ui.theme.LocalAccent
import java.text.DateFormat
import java.util.Date

/** Lines of the change list before "More". */
private const val COLLAPSED_NOTE_LINES = 8

/** "Updated to 0.5.0", shown once after an update. */
@Composable
internal fun UpdatedLine(version: String) {
    Row(
        Modifier.fillMaxWidth().padding(start = SettingsStyle.RowPadding, end = SettingsStyle.RowPadding, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SettingsStyle.Tile.Green, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.update_updated_to, version), color = Color.White, fontSize = 15.sp)
    }
}

/** App icon with a title and up to two lines under it. */
@Composable
private fun VersionCard(title: String, lines: List<String>) {
    SettingsCard {
        SettingsRow(onClick = null, modifier = Modifier.padding(vertical = 6.dp)) {
            AppLogo(size = 58.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                lines.forEach {
                    Spacer(Modifier.height(2.dp))
                    Text(it, color = SettingsStyle.SecondaryText, fontSize = 15.sp)
                }
            }
        }
    }
}

/** A new version: its number, download size and release date. */
@Composable
internal fun ReleaseCard(release: ReleaseInfo) {
    val context = LocalContext.current
    val size = remember(release.apkSize) { Formatter.formatShortFileSize(context, release.apkSize) }
    val date = remember(release.publishedAt) {
        release.publishedAt.takeIf { it > 0L }?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) }
    }
    VersionCard(
        title = stringResource(R.string.update_version_title, release.version),
        lines = listOf(listOfNotNull(size, date).joinToString(" · ")),
    )
}

/** No new version: up to date (with the time of the last check), or just the current version. */
@Composable
internal fun CurrentVersionCard(versionName: String, state: UpdateState) {
    val upToDate = state as? UpdateState.UpToDate
    val lines = buildList {
        add(stringResource(R.string.update_current_version, versionName))
        if (upToDate != null && upToDate.checkedAt > 0L) {
            val ago = DateUtils.getRelativeTimeSpanString(
                upToDate.checkedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
            ).toString()
            add(stringResource(R.string.update_last_checked, ago))
        }
    }
    VersionCard(
        title = if (upToDate != null) stringResource(R.string.update_up_to_date) else stringResource(R.string.app_name),
        lines = lines,
    )
}

/** The change list, collapsed to a few lines with "More". */
@Composable
internal fun ReleaseNotesCard(notes: String) {
    val text = remember(notes) { ReleaseNotes.parse(notes).toAnnotatedString() }
    if (text.isEmpty()) return
    var expanded by rememberSaveable(notes) { mutableStateOf(false) }
    var overflows by remember(notes) { mutableStateOf(false) }
    SettingsCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = SettingsStyle.RowPadding, vertical = 12.dp)) {
            Text(
                text,
                color = Color.White,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_NOTE_LINES,
                onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
            )
            if (overflows && !expanded) {
                TextLink(
                    stringResource(R.string.update_more),
                    onClick = { expanded = true },
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

private fun List<NoteBlock>.toAnnotatedString(): AnnotatedString = buildAnnotatedString {
    fun spans(list: List<NoteSpan>) = list.forEach { span ->
        if (span.bold) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(span.text) } else append(span.text)
    }
    this@toAnnotatedString.forEachIndexed { index, block ->
        if (index > 0) append('\n')
        when (block) {
            is NoteBlock.Heading -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(block.text) }
            is NoteBlock.Bullet -> {
                append("•  ")
                spans(block.spans)
            }
            is NoteBlock.Paragraph -> spans(block.spans)
        }
    }
}

/** A thin progress bar with the percentage, and "Cancel". */
@Composable
internal fun DownloadProgress(state: UpdateState.Downloading, onCancel: () -> Unit) {
    val percent = (state.progress * 100).toInt()
    val label = stringResource(R.string.update_downloading, percent)
    Column(Modifier.fillMaxWidth().padding(horizontal = SettingsStyle.RowPadding)) {
        LinearProgressIndicator(
            progress = { state.progress },
            modifier = Modifier.fillMaxWidth().height(4.dp).semantics { stateDescription = label },
            color = LocalAccent.current.primary,
            trackColor = Color.White.copy(alpha = 0.15f),
            drawStopIndicator = {},
        )
        Spacer(Modifier.height(8.dp))
        Text(label, color = SettingsStyle.SecondaryText, fontSize = 13.sp)
    }
    TextLink(stringResource(R.string.action_cancel), onClick = onCancel)
}

internal val UpdateFailure.messageRes: Int
    get() = when (this) {
        UpdateFailure.Network -> R.string.update_error_network
        UpdateFailure.RateLimited -> R.string.update_error_rate_limited
        UpdateFailure.InvalidRelease -> R.string.update_error_invalid
        UpdateFailure.MeteredNetwork -> R.string.update_error_metered
        UpdateFailure.NotEnoughSpace -> R.string.update_error_space
        UpdateFailure.ChecksumMismatch -> R.string.update_error_checksum
        UpdateFailure.WrongPackage -> R.string.update_error_package
        UpdateFailure.BackupFailed -> R.string.update_error_backup
        UpdateFailure.InstallFailed -> R.string.update_error_install
    }

internal val ManualReason.messageRes: Int
    get() = when (this) {
        ManualReason.DebugBuild -> R.string.update_manual_debug
        ManualReason.DifferentSignature -> R.string.update_manual_signature
    }
