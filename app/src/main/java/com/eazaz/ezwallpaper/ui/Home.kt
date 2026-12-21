package com.eazaz.ezwallpaper.ui

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.text.format.DateFormat
import android.os.BatteryManager
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eazaz.ezwallpaper.AppViewModel
import com.eazaz.ezwallpaper.Screen
import com.eazaz.ezwallpaper.wall.ChangeRules
import com.eazaz.ezwallpaper.wall.PowerEffect
import com.eazaz.ezwallpaper.wall.Scene
import com.eazaz.ezwallpaper.wall.TextLines
import com.eazaz.ezwallpaper.wall.WallConfig
import com.eazaz.ezwallpaper.wall.WallService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import kotlin.math.min

// =================== Preview: the real wallpaper drawing, in a small phone ===================

fun screenSize(ctx: Context): Pair<Int, Int> {
    val b = (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).maximumWindowMetrics.bounds
    return b.width() to b.height()
}

fun batteryLevel(ctx: Context): Int {
    val v = (ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    return if (v in 0..100) v else 60
}

/** What the preview should be moving. Values are read while drawing, so only the picture is redrawn, not the whole screen. */
class PreviewPlay {
    var motion by mutableStateOf(Scene.Motion())
    var power by mutableStateOf<PowerEffect?>(null)
    var powerX by mutableStateOf(Scene.STILL)
    var scene by mutableStateOf<Scene?>(null)
}

@Composable
fun PhonePreview(
    vm: AppViewModel,
    cfg: WallConfig,
    id: Long,
    width: Dp,
    level: Int,
    unlocks: Int,
    play: PreviewPlay = remember { PreviewPlay() },
    frame: Boolean = false,
    onMove: ((Float, Float, Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val (sw, sh) = remember { screenSize(ctx) }
    val shape = RoundedCornerShape(22.dp)
    val lines = TextLines.of(cfg, LocalDateTime.now(), DateFormat.is24HourFormat(ctx), level, unlocks)
    val now by rememberUpdatedState(cfg)
    val move by rememberUpdatedState(onMove)
    val dash = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f) } }
    Box(
        Modifier.width(width).height(width * (sh / sw.toFloat())).clip(shape).background(Color(0xFF1B2447))
            .border(4.dp, Color(0xFF1F2430), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .then(
                if (onMove == null) Modifier else Modifier.pointerInput(Unit) {
                    var x = 0f
                    var y = 0f
                    detectDragGestures(
                        onDragStart = { x = now.textX; y = now.textY },
                        onDragEnd = { move?.invoke(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), true) },
                        onDragCancel = { move?.invoke(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), true) },
                    ) { change, by ->
                        change.consume()
                        val t = play.scene?.text
                        if (t != null) {
                            x += by.x / t.freeX; y += by.y / t.freeY
                            move?.invoke(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), false)
                        }
                    }
                },
            ),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            LaunchedEffect(id, cfg.lookKey(id), w, h) {
                if (id == 0L || w <= 0 || h <= 0) { play.scene = null; return@LaunchedEffect }
                val s = withContext(Dispatchers.Default) { Scene.build(vm.repo, id, cfg, w, h, hardware = false) }
                play.power = null
                play.scene = s
            }
            Canvas(Modifier.fillMaxSize()) {
                val s = play.scene ?: return@Canvas
                drawIntoCanvas { k ->
                    val c = k.nativeCanvas
                    val picture: (android.graphics.Canvas) -> Unit = { s.draw(it, cfg, level / 100f, unlocks, lines, play.motion) }
                    val p = play.power
                    if (p != null && play.powerX < PowerEffect.DURATION) { p.draw(c, play.powerX, level, picture); s.drawNeonText(c, cfg, lines, play.powerX) } else picture(c)
                    if (frame && !lines.empty) {
                        s.text.layout(cfg, lines)
                        val b = s.text.rect
                        dash.color = 0xB0000000.toInt(); dash.strokeWidth = 3f
                        c.drawRoundRect(b.left - 8, b.top - 5, b.right + 8, b.bottom + 5, 10f, 10f, dash)
                        dash.color = 0xFFFFFFFF.toInt(); dash.strokeWidth = 1.5f
                        c.drawRoundRect(b.left - 8, b.top - 5, b.right + 8, b.bottom + 5, 10f, 10f, dash)
                    }
                }
            }
        }
    }
}

// =================== First tab ===================

fun openLivePicker(ctx: Context) {
    val i = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(ctx, WallService::class.java))
    try {
        ctx.startActivity(i)
    } catch (_: Exception) {
        try { ctx.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) } catch (_: Exception) {}
    }
}

@Composable
fun WallpaperScreen(vm: AppViewModel) {
    val c = LocalAppColors.current
    val ctx = LocalContext.current
    val cfg = vm.wall
    val st = vm.state
    val info = vm.current
    val (sw, sh) = remember { screenSize(ctx) }
    // The phone picture stays under 400 dp high, also on a wide tablet
    val previewW = remember { min(176f, 400f * sw / sh).coerceAtLeast(120f).dp }
    val unlocks = remember(st) { vm.store.stats().unlocks }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        TopBar("EZ Wallpaper", large = true)
        if (!vm.active) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(c.chipBg)
                    .clickable { openLivePicker(ctx) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Phone, null, tint = c.accent, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Turn on the live wallpaper", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("Your settings start working after this step", fontSize = 13.sp, color = c.subtext)
                }
                Icon(AppIcons.Next, null, tint = c.subtext, modifier = Modifier.size(20.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            PhonePreview(vm, cfg, st.currentId, previewW, batteryLevel(ctx), unlocks) { vm.push(Screen.Look) }
            Column(Modifier.weight(1f).heightIn(min = 300.dp)) {
                if (st.count == 0 && st.currentId == 0L) {
                    Text("No photos yet", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Choose folders or photos for your wallpaper.", fontSize = 14.sp, color = c.subtext, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
                    BigButton("Choose photos", AppIcons.Folder) { vm.tab(Screen.Photos) }
                } else {
                    Text("Now showing", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.subtext)
                    Text(info?.name?.substringBeforeLast('.') ?: "Photo", fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    Text(info?.folder?.let { "$it folder" } ?: "", fontSize = 13.sp, color = c.subtext, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(16.dp))
                    val wait = ChangeRules.waitMs(cfg, st, now)
                    when {
                        cfg.paused -> Text("Paused", fontSize = 26.sp, fontWeight = FontWeight.Light)
                        wait != null -> {
                            Text("Next photo in", fontSize = 13.sp, color = c.subtext)
                            Text(waitText(wait), fontSize = 26.sp, fontWeight = FontWeight.Light)
                        }
                        else -> Text(if (cfg.unlockOn) "Changes when you unlock" else "Changes when you tap Next", fontSize = 14.sp, color = c.subtext)
                    }
                    Spacer(Modifier.height(20.dp))
                    BigButton("Next", AppIcons.Skip) { vm.next() }
                    Spacer(Modifier.height(10.dp))
                    BigButton("Previous", AppIcons.Prev, primary = false) { vm.prev() }
                    Spacer(Modifier.height(10.dp))
                    BigButton(if (cfg.paused) "Resume" else "Pause", if (cfg.paused) AppIcons.Next else AppIcons.Pause, primary = false) { vm.option { it.copy(paused = !it.paused) } }
                }
            }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            LinkRow(AppIcons.Folder, "Photos", sourcesText(cfg)) { vm.push(Screen.Sources) }
            LinkRow(AppIcons.Look, "Look", lookText(cfg)) { vm.push(Screen.Look) }
            LinkRow(AppIcons.Text, "Home screen text", textText(cfg)) { vm.push(Screen.HomeTextView) }
            LinkRow(AppIcons.Clock, "When to change", timingText(cfg), line = false) { vm.push(Screen.Timing) }
        }
    }
}

private fun waitText(ms: Long): String {
    val sec = ((ms + 999) / 1000).toInt()
    val min = (sec + 59) / 60
    return when {
        sec <= 0 -> "Now"
        sec < 60 -> "$sec sec"
        min < 60 -> "$min min"
        else -> "${min / 60} h" + if (min % 60 > 0) " ${min % 60} min" else ""
    }
}

private fun plural(n: Int, one: String) = "${fmtNum(n)} $one" + if (n == 1) "" else "s"

fun sourcesText(cfg: WallConfig): String {
    val a = cfg.folders.size; val b = cfg.singles.size
    return when {
        a == 0 && b == 0 -> "Nothing chosen yet"
        b == 0 -> plural(a, "folder")
        a == 0 -> plural(b, "single photo")
        else -> plural(a, "folder") + " and " + plural(b, "single photo")
    }
}

fun lookText(cfg: WallConfig): String {
    val fit = if (cfg.fit == "fill") "Fill screen" else "Full photo"
    val fx = when (cfg.effect) { "liquid" -> "Liquid Battery"; "glass" -> "Broken Glass"; else -> if (cfg.powerUp) "Power Up" else "no effect" }
    return "$fit, $fx"
}

/** 45 -> "45 sec", 5400 -> "1 h 30 min" */
fun durText(sec: Int): String {
    val h = sec / 3600; val m = sec % 3600 / 60; val s = sec % 60
    if (h > 0 && m == 0 && s == 0) return if (h == 1) "1 hour" else "$h hours"
    return listOfNotNull(if (h > 0) "$h h" else null, if (m > 0) "$m min" else null, if (s > 0 || sec == 0) "$s sec" else null).joinToString(" ")
}

fun textText(cfg: WallConfig): String =
    listOfNotNull(if (cfg.textClock) "Clock" else null, if (cfg.textDate) "date" else null, if (cfg.textBattery) "battery" else null, if (cfg.textUnlocks) "unlocks" else null)
        .joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { "Off" }

fun timingText(cfg: WallConfig): String {
    val t = if (!cfg.timerOn) null else when (cfg.intervalSec) { 3600 -> "Every hour"; 86_400 -> "Every day"; else -> "Every " + durText(cfg.intervalSec) }
    return when {
        t != null && cfg.unlockOn -> "$t, and on unlock"
        t != null -> t
        cfg.unlockOn -> "On unlock"
        cfg.doubleTap -> "Only when you double-tap"
        else -> "Only by hand"
    }
}

// ---------- shared pieces ----------

@Composable
fun BigButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier.fillMaxWidth(), primary: Boolean = true, onClick: () -> Unit) {
    val c = LocalAppColors.current
    val fg = if (primary) Color.White else c.accent
    Row(
        modifier.height(50.dp).clip(RoundedCornerShape(14.dp)).background(if (primary) c.accent else c.chipBg).clickable(onClick = onClick).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun LinkRow(icon: ImageVector, title: String, sub: String, line: Boolean = true, onClick: () -> Unit) {
    val c = LocalAppColors.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.chipBg), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.accent, modifier = Modifier.size(21.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, fontSize = 13.sp, color = c.subtext)
        }
        Icon(AppIcons.Next, null, tint = c.subtext, modifier = Modifier.size(20.dp))
    }
    if (line) Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
}
