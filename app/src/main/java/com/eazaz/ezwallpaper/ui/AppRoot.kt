package com.eazaz.ezwallpaper.ui

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eazaz.ezwallpaper.AppViewModel
import com.eazaz.ezwallpaper.Screen

/** The screen on top plus how deep the stack is, so we know if we went forward or back. */
private data class Entry(val screen: Screen, val depth: Int)

private val ease = FastOutSlowInEasing
private const val DUR = 300

private fun AnimatedContentTransitionScope<Entry>.screenTransition(from: Entry, to: Entry): ContentTransform {
    val forward = to.depth >= from.depth
    val media = to.screen is Screen.Viewer
    val leavingMedia = from.screen is Screen.Viewer
    val tabs = from.screen.isTab() && to.screen.isTab()
    return when {
        tabs -> fadeIn(tween(180)) togetherWith fadeOut(tween(120))
        // Opening a photo: zoom + fade in, like expanding from the grid.
        forward && media ->
            (fadeIn(tween(220, easing = ease)) + scaleIn(tween(DUR, easing = ease), initialScale = 0.92f)) togetherWith
                fadeOut(tween(220, delayMillis = 80))
        // Closing a photo: shrink + fade out back to the grid.
        !forward && leavingMedia ->
            fadeIn(tween(180)) togetherWith
                (fadeOut(tween(200, easing = ease)) + scaleOut(tween(250, easing = ease), targetScale = 0.92f))
        // Normal screens: slide in from the right; going back slides the other way.
        forward ->
            (slideInHorizontally(tween(DUR, easing = ease)) { it / 3 } + fadeIn(tween(DUR, easing = ease))) togetherWith
                (slideOutHorizontally(tween(DUR, easing = ease)) { -it / 6 } + fadeOut(tween(200, easing = ease)))
        else ->
            (slideInHorizontally(tween(DUR, easing = ease)) { -it / 6 } + fadeIn(tween(DUR, easing = ease))) togetherWith
                (slideOutHorizontally(tween(DUR, easing = ease)) { it / 3 } + fadeOut(tween(200, easing = ease)))
    }.apply {
        // the screen we go to is drawn on top
        targetContentZIndex = if (forward) to.depth.toFloat() else -1f
    }.using(SizeTransform(clip = false))
}

@Composable
fun AppRoot(vm: AppViewModel, activity: ComponentActivity) {
    val s = vm.settings.state
    val colors = remember(s.cAppBg, s.cText, s.cAccent, s.cViewerBg, s.cBarBg, s.cBarText) {
        AppColors(
            appBg = parseHex(s.cAppBg) ?: DefaultColors.appBg,
            text = parseHex(s.cText) ?: DefaultColors.text,
            accent = parseHex(s.cAccent) ?: DefaultColors.accent,
            viewerBg = parseHex(s.cViewerBg) ?: DefaultColors.viewerBg,
            barBg = parseHex(s.cBarBg) ?: DefaultColors.barBg,
            barText = parseHex(s.cBarText) ?: DefaultColors.barText,
        )
    }
    val top = if (!vm.hasPermission || !s.setupDone) Screen.Setup else vm.stack.lastOrNull() ?: Screen.Wallpaper
    // Status/navigation bar icons: dark on light backgrounds, light on dark ones.
    val barColor = if (top is Screen.Viewer) colors.barBg else colors.appBg
    LaunchedEffect(barColor) {
        val t = android.graphics.Color.TRANSPARENT
        val style = if (barColor.luminance() < 0.5f) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    AppTheme(colors) {
        Column(Modifier.fillMaxSize().background(colors.appBg)) {
            val holder = rememberSaveableStateHolder()
            BackHandler(enabled = vm.stack.size > 1) { vm.back() }
            AnimatedContent(
                targetState = Entry(top, vm.stack.size),
                contentKey = { it.screen.toString() },
                transitionSpec = { screenTransition(initialState, targetState) },
                label = "screens",
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) { e ->
                val scr = e.screen
                Box(Modifier.fillMaxSize().background(if (scr is Screen.Viewer) colors.viewerBg else colors.appBg)) {
                    holder.SaveableStateProvider(scr.toString()) {
                        when (scr) {
                            Screen.Wallpaper -> WallpaperScreen(vm)
                            Screen.Photos -> PhotosScreen(vm)
                            Screen.Settings -> SettingsScreen(vm)
                            is Screen.FolderView -> FolderScreen(vm, scr.bucket)
                            is Screen.Viewer -> ViewerScreen(vm, scr.bucket, scr.index, scr.id)
                            Screen.Sources -> SourcesScreen(vm)
                            Screen.Look -> LookScreen(vm)
                            Screen.Timing -> TimingScreen(vm)
                            Screen.HomeTextView -> HomeTextScreen(vm)
                            Screen.Colors -> ColorsScreen(vm)
                            Screen.LeftOut -> LeftOutScreen(vm)
                            Screen.Setup -> SetupScreen(vm)
                        }
                    }
                }
            }
            if (top.isTab()) TabBar(top) { vm.tab(it) }
        }
    }
}

private fun Screen.isTab() = this == Screen.Wallpaper || this == Screen.Photos || this == Screen.Settings

@Composable
private fun TabBar(on: Screen, onPick: (Screen) -> Unit) {
    val c = LocalAppColors.current
    Column(Modifier.fillMaxWidth().background(c.appBg).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
        Row(Modifier.fillMaxWidth().height(68.dp)) {
            listOf(
                Triple(Screen.Wallpaper, AppIcons.Wallpaper, "Wallpaper"),
                Triple(Screen.Photos, AppIcons.Grid, "Photos"),
                Triple(Screen.Settings, AppIcons.Sun, "Settings"),
            ).forEach { (scr, icon, label) ->
                val sel = scr == on
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable { onPick(scr) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.clip(RoundedCornerShape(16.dp)).background(if (sel) c.chipBg else c.appBg).padding(horizontal = 18.dp, vertical = 4.dp)) {
                        Icon(icon, null, tint = if (sel) c.accent else c.subtext, modifier = Modifier.size(22.dp))
                    }
                    Text(label, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) c.accent else c.subtext, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }
}
