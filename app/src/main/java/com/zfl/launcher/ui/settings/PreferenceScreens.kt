package com.zfl.launcher.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zfl.launcher.R
import com.zfl.launcher.data.AppInfo
import com.zfl.launcher.settings.PageTransition
import com.zfl.launcher.ui.home.pageTransition
import com.zfl.launcher.ui.icon.AppIconImage
import com.zfl.launcher.ui.shape.ContinuousRoundedShape
import com.zfl.launcher.ui.shape.shapeBorder
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// region Transition effect

/** Page swipe effect, with an animated preview that replays on every change. */
@Composable
fun TransitionSettingsScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val apps by vm.repository.apps.collectAsStateWithLifecycle()

    SettingsPage(title = stringResource(R.string.row_transition), onBack = onBack) {
        item { TransitionPreview(settings.pageTransition, apps) }
        item { SectionHeader(stringResource(R.string.transition_section)) }
        item {
            SettingsCard {
                PageTransition.entries.forEach { effect ->
                    CheckRow(stringResource(effect.labelRes), effect == settings.pageTransition) {
                        vm.settings.setPageTransition(effect)
                    }
                }
            }
        }
    }
}

/** Three mini home screen pages that swipe to the next page and back using [effect]. */
@Composable
internal fun TransitionPreview(effect: PageTransition, apps: List<AppInfo>) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(effect) {
        progress.snapTo(0f)
        delay(250)
        progress.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        delay(700)
        progress.animateTo(0f, tween(900, easing = FastOutSlowInEasing))
    }
    val pageWidth = 128.dp
    val pageWidthPx = with(LocalDensity.current) { pageWidth.toPx() }

    SettingsCard {
        Box(
            Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            for (page in -1..2) {
                MiniPage(
                    apps = apps.drop((page + 1) * MINI_PAGE_ICONS).take(MINI_PAGE_ICONS),
                    modifier = Modifier
                        .offset { IntOffset(((page - progress.value) * pageWidthPx).roundToInt(), 0) }
                        .pageTransition(effect) { page - progress.value }
                        .size(pageWidth - 12.dp, 210.dp),
                )
            }
        }
    }
}

private const val MINI_PAGE_ICONS = 16

@Composable
private fun MiniPage(apps: List<AppInfo>, modifier: Modifier = Modifier) {
    val shape = ContinuousRoundedShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.07f))
            .shapeBorder(1.dp, Color.White.copy(alpha = 0.15f), shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        apps.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { AppIconImage(it, size = 20.dp) }
            }
        }
    }
}

// endregion

// region App animations

@Composable
fun AnimationSettingsScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    SettingsPage(title = stringResource(R.string.row_animations), onBack = onBack) {
        item {
            SettingsCard {
                SwitchRow(
                    title = stringResource(R.string.animations_resume),
                    description = stringResource(R.string.animations_resume_description),
                    checked = settings.resumeAnimation,
                    onCheckedChange = vm.settings::setResumeAnimation,
                )
                SwitchRow(
                    title = stringResource(R.string.animations_open_close),
                    description = stringResource(R.string.animations_open_close_description),
                    checked = settings.openCloseAnimation,
                    onCheckedChange = vm.settings::setOpenCloseAnimation,
                )
            }
        }
    }
}

// endregion
