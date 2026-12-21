package com.eazaz.ezwallpaper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.eazaz.ezwallpaper.AppViewModel
import com.eazaz.ezwallpaper.Screen
import com.eazaz.ezwallpaper.data.Thumb
import com.eazaz.ezwallpaper.wall.GlassEffect
import com.eazaz.ezwallpaper.wall.LiquidEffect
import com.eazaz.ezwallpaper.wall.PowerEffect
import com.eazaz.ezwallpaper.wall.Scene
import com.eazaz.ezwallpaper.wall.WallConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// =================== Wallpaper photos ===================

@Composable
fun SourcesScreen(vm: AppViewModel) {
    val c = LocalAppColors.current
    val cfg = vm.wall
    val st = vm.state
    val folders by vm.index.folders.collectAsState()
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("Wallpaper photos", "${fmtNum(st.count)} photos in total", onBack = { vm.back() })
        LazyVerticalGrid(
            columns = GridCells.Fixed(5), modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (st.count > 0) item(span = { GridItemSpan(maxLineSpan) }, key = "progress") {
                val shown = (st.pos + 1).coerceIn(0, st.count)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.field).padding(16.dp)) {
                    Row {
                        Text("${fmtNum(shown)} shown so far", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text("${fmtNum(st.count - shown)} left", fontSize = 14.sp, color = c.subtext)
                    }
                    LinearProgressIndicator(
                        progress = { shown / st.count.toFloat() }, color = c.accent, trackColor = c.divider,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
                    )
                    Text(if (cfg.shuffle) "No photo repeats until all have been shown." else "Shown in folder order, then again from the start.", fontSize = 13.sp, color = c.subtext)
                }
            }
            if (cfg.folders.isEmpty() && cfg.singles.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                Text("Nothing chosen yet. Add folders or single photos below.", fontSize = 15.sp, color = c.subtext, modifier = Modifier.padding(vertical = 24.dp))
            }
            if (cfg.folders.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "h1") { SectionLabel("Folders") }
                items(cfg.folders, span = { GridItemSpan(maxLineSpan) }, key = { "f${it.bucket}" }) { ref ->
                    val f = folders?.firstOrNull { it.bucket == ref.bucket }
                    Row(Modifier.fillMaxWidth().clickable { if (f != null) vm.push(Screen.FolderView(f.bucket)) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)).background(c.placeholder)) {
                            if (f != null) AsyncImage(model = Thumb(f.coverId, f.coverTime), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(ref.path.substringAfterLast('/'), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (f == null) "No photos found" else "${fmtNum(f.count)} photos", fontSize = 13.sp, color = c.subtext)
                        }
                        IconBtn(AppIcons.Close, "Remove folder", c.subtext) { vm.removeFolder(ref) }
                    }
                }
            }
            if (cfg.singles.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "h2") { SectionLabel("Single photos (${fmtNum(cfg.singles.size)}). Tap one to remove it.") }
                items(cfg.singles, key = { "p$it" }) { id ->
                    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(c.placeholder).clickable { vm.removePhoto(id) }) {
                        AsyncImage(model = Thumb(id, 0), contentDescription = "Remove photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
        Box(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) { BigButton("Add folders or photos", AppIcons.Plus) { vm.tab(Screen.Photos) } }
    }
}

// =================== Look ===================

@Composable
fun LookScreen(vm: AppViewModel) {
    val c = LocalAppColors.current
    val ctx = LocalContext.current
    val cfg = vm.wall
    val id = vm.state.currentId
    var tab by remember { mutableStateOf("fit") }
    var level by remember { mutableIntStateOf(batteryLevel(ctx)) }
    var unlocks by remember { mutableIntStateOf(45) }
    val play = remember { PreviewPlay() }
    var run by remember { mutableIntStateOf(0) }      // counts up to play the main effect
    var runPower by remember { mutableIntStateOf(0) } // counts up to play Power Up

    LaunchedEffect(run, cfg.effect) {
        if (run == 0) return@LaunchedEffect
        val s = play.scene ?: return@LaunchedEffect
        val glass = cfg.effect == "glass"
        val from = max(0, unlocks - 1)
        val len = when (cfg.effect) { "liquid" -> LiquidEffect.DURATION; "glass" -> max(0.4f, s.crackTime(from, unlocks)); else -> 0f }
        val t0 = withFrameMillis { it }
        while (true) {
            val x = (withFrameMillis { it } - t0) / 1000f
            if (x >= len) break
            play.motion = Scene.Motion(x, max(0f, level / 100f - 0.45f), if (glass) from else -1)
        }
        play.motion = Scene.Motion()
    }
    LaunchedEffect(runPower) {
        if (runPower == 0) return@LaunchedEffect
        val s = play.scene ?: return@LaunchedEffect
        play.power = withContext(Dispatchers.Default) { try { s.power() } catch (_: Throwable) { null } }
        val t0 = withFrameMillis { it }
        while (true) {
            val x = (withFrameMillis { it } - t0) / 1000f
            play.powerX = x
            if (x >= PowerEffect.DURATION) break
        }
        play.power = null
    }

    val (sw, sh) = remember { screenSize(ctx) }
    val w = remember { min(168f, 360f * sw / sh).coerceAtLeast(120f).dp }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("Look", "Changes are used right away", onBack = { vm.back() })
        Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp), contentAlignment = Alignment.Center) {
            if (id == 0L) Text("Choose photos first to see a preview", fontSize = 14.sp, color = c.subtext, modifier = Modifier.padding(40.dp))
            else PhonePreview(vm, cfg, id, w, level, unlocks, play)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Segmented(listOf("fit" to "Fit", "fx" to "Effects", "adj" to "Adjust"), tab) { tab = it }
            when (tab) {
                "fit" -> {
                    SectionLabel("Photo size")
                    Segmented(listOf("full" to "Full photo", "fill" to "Fill screen"), cfg.fit) { v -> vm.option { it.copy(fit = v) } }
                    if (cfg.fit == "full") {
                        SectionLabel("Empty space")
                        Segmented(listOf("blend" to "Colour blend", "blur" to "Blurred copy"), cfg.bg) { v -> vm.option { it.copy(bg = v) } }
                        SectionLabel("Photo position")
                        Segmented(listOf("top" to "Top", "center" to "Centre", "bottom" to "Bottom"), cfg.position) { v -> vm.option { it.copy(position = v) } }
                    }
                    if (cfg.fits[id] != null) Text("This photo has its own size, chosen in Photos.", fontSize = 13.sp, color = c.subtext, modifier = Modifier.padding(top = 12.dp))
                }
                "fx" -> {
                    SectionLabel("Main effect")
                    Segmented(listOf("none" to "None", "liquid" to "Liquid", "glass" to "Glass"), cfg.effect) { v -> vm.option { it.copy(effect = v) }; run++ }
                    when (cfg.effect) {
                        "liquid" -> {
                            Text("Liquid Battery: colour fills your photo up to the battery level.", fontSize = 13.sp, color = c.subtext, modifier = Modifier.padding(top = 10.dp))
                            SectionLabel("Liquid style")
                            Segmented(listOf("glow" to "Glow", "photo" to "Photo", "minimal" to "Minimal", "subtle" to "Subtle"), cfg.liquidStyle) { v -> vm.option { it.copy(liquidStyle = v) }; run++ }
                            Text(
                                when (cfg.liquidStyle) {
                                    "photo" -> "A glowing line in the photo's own colour"
                                    "minimal" -> "One thin line, no glow, calm movement"
                                    "subtle" -> "No line: the colour melts softly into black and white"
                                    else -> "A golden glowing line"
                                },
                                fontSize = 13.sp, color = c.subtext, modifier = Modifier.padding(top = 8.dp),
                            )
                            ValueSlider("Try a battery level", "$level%", level, 0..100) { level = it }
                            TryRow("Watch it rise") { run++ }
                            DurationSlider("Time between animations", cfg.animGapSec, ANIM_STEPS, 0, "Every time") { v -> vm.option { it.copy(animGapSec = v) } }
                            Text(
                                if (cfg.animGapSec < 60) "Plays almost every time you open the home screen. This uses the most battery." else "Plays when you open the home screen, but not more often than this.",
                                fontSize = 13.sp, color = c.subtext, modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        "glass" -> {
                            Text(
                                "Broken Glass: hits land at ${GlassEffect.STEP.joinToString(", ")} unlocks, and cracks grow in between. It repairs itself at midnight.",
                                fontSize = 13.sp, color = c.subtext, modifier = Modifier.padding(top = 10.dp),
                            )
                            ValueSlider("Try a number of unlocks", "$unlocks today", unlocks, 0..120) { unlocks = it }
                            TryRow("Next hit") { unlocks = GlassEffect.STEP.firstOrNull { it > unlocks } ?: GlassEffect.STEP[0]; run++ }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    SwitchRow("Power Up", cfg.powerUp, "Neon light show when you plug in the charger") { v -> vm.option { it.copy(powerUp = v) } }
                    TryRow("Try Power Up") { runPower++ }
                }
                else -> {
                    ValueSlider("Dim", "${cfg.dim}%", cfg.dim, 0..70, onDone = true) { v -> vm.option { it.copy(dim = v) } }
                    ValueSlider("Blur", "${cfg.blur}", cfg.blur, 0..20, onDone = true) { v -> vm.option { it.copy(blur = v) } }
                    Text("Dim or blur the photo a little to make app icons easier to read.", fontSize = 13.sp, color = c.subtext, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun TryRow(text: String, onClick: () -> Unit) {
    Row(Modifier.padding(top = 4.dp, bottom = 6.dp)) { Pill(text, onClick) }
}

/** onDone = report only when the finger is lifted (for changes that redraw the photo). */
@Composable
private fun ValueSlider(label: String, shown: String, value: Int, range: IntRange, onDone: Boolean = false, onChange: (Int) -> Unit) {
    val c = LocalAppColors.current
    var drag by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(shown, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.subtext)
    }
    Slider(
        value = drag, onValueChange = { drag = it; if (!onDone) onChange(it.roundToInt()) },
        onValueChangeFinished = { if (onDone) onChange(drag.roundToInt()) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.divider),
    )
}

// =================== When to change ===================

@Composable
fun TimingScreen(vm: AppViewModel) {
    val cfg = vm.wall
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("When to change", onBack = { vm.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            SwitchRow("On a timer", cfg.timerOn, "Checked only when you see the home screen") { v -> vm.option { it.copy(timerOn = v) } }
            if (cfg.timerOn) {
                DurationSlider("Change every", cfg.intervalSec, CHANGE_STEPS, 30, "") { v -> vm.option { it.copy(intervalSec = v) } }
                if (cfg.intervalSec < 300) Text("Short times load many photos and use more battery.", fontSize = 13.sp, color = LocalAppColors.current.subtext)
            }
            Spacer(Modifier.height(10.dp))
            SwitchRow("When I unlock the phone", cfg.unlockOn, "Show a new photo after unlocking") { v -> vm.option { it.copy(unlockOn = v) } }
            if (cfg.unlockOn) DurationSlider("Not more often than every", cfg.unlockGapSec, GAP_STEPS, 0, "Every unlock") { v -> vm.option { it.copy(unlockGapSec = v) } }
            SectionLabel("Tap the home screen")
            SwitchRow("Double-tap", cfg.doubleTap, "Show the next photo") { v -> vm.option { it.copy(doubleTap = v) } }
            SwitchRow("Triple-tap", cfg.tripleTap, "Open this photo in Fast Gallery") { v -> vm.option { it.copy(tripleTap = v) } }
            SectionLabel("Order")
            ChoiceRow(listOf("s" to "Shuffle, no repeats", "f" to "Folder order"), if (cfg.shuffle) "s" else "f") { vm.setShuffle(it == "s") }
            SectionLabel("Battery")
            SwitchRow("Pause on Battery Saver", cfg.pauseOnSaver, "Keeps the same photo until it is off") { v -> vm.option { it.copy(pauseOnSaver = v) } }
        }
    }
}

// =================== Choosing a time ===================

private val CHANGE_STEPS = listOf(30, 60, 120, 180, 300, 600, 900, 1200, 1800, 2700, 3600, 7200, 10_800, 14_400, 21_600, 28_800, 43_200, 64_800, 86_400)
private val GAP_STEPS = listOf(0, 30, 60, 120, 300, 600, 900, 1800, 3600, 7200, 10_800, 21_600, 43_200, 86_400)
private val ANIM_STEPS = listOf(0, 10, 30, 60, 120, 300, 600, 900, 1800, 3600, 7200, 10_800, 21_600, 43_200, 86_400)

/** Slider with useful steps from seconds to a day; tap the value to type an exact time. */
@Composable
fun DurationSlider(label: String, sec: Int, steps: List<Int>, lowest: Int, zero: String, onChange: (Int) -> Unit) {
    val c = LocalAppColors.current
    val near = steps.indices.minByOrNull { abs(steps[it] - sec) } ?: 0
    var pos by remember(sec) { mutableFloatStateOf(near.toFloat()) }
    var moving by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val shown = if (moving) steps[pos.roundToInt().coerceIn(steps.indices)] else sec
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Pill(if (shown == 0) zero else durText(shown)) { typing = true }
    }
    Slider(
        value = pos, onValueChange = { pos = it; moving = true },
        onValueChangeFinished = { moving = false; onChange(steps[pos.roundToInt().coerceIn(steps.indices)]) },
        valueRange = 0f..(steps.size - 1).toFloat(),
        colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.divider),
    )
    if (typing) TypeTime(label, sec, lowest, { typing = false }) { onChange(it); typing = false }
}

@Composable
private fun TypeTime(label: String, sec: Int, lowest: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val c = LocalAppColors.current
    var unit by remember { mutableIntStateOf(if (sec > 0 && sec % 3600 == 0) 3600 else if (sec > 0 && sec % 60 == 0) 60 else 1) }
    var text by remember { mutableStateOf("${sec / unit}") }
    val value = text.toLongOrNull()?.let { it * unit }
    val ok = value != null && value in lowest.toLong()..WallConfig.DAY.toLong()
    Sheet(onDismiss) {
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = text, onValueChange = { t -> text = t.filter { it.isDigit() }.take(6) }, singleLine = true, isError = !ok,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent),
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        )
        Segmented(listOf("1" to "Seconds", "60" to "Minutes", "3600" to "Hours"), "$unit") { unit = it.toInt() }
        Text(
            if (ok) " " else if (lowest > 0) "Choose from $lowest seconds to 24 hours" else "Choose from 0 to 24 hours",
            fontSize = 13.sp, color = c.danger, modifier = Modifier.padding(vertical = 10.dp),
        )
        BigButton("Save") { if (ok) onSave(value.toInt()) }
    }
}

// =================== Home screen text ===================

@Composable
fun HomeTextScreen(vm: AppViewModel) {
    val c = LocalAppColors.current
    val ctx = LocalContext.current
    val cfg = vm.wall
    val id = vm.state.currentId
    var drag by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    val shown = drag?.let { cfg.copy(textX = it.first, textY = it.second) } ?: cfg
    val unlocks = remember { vm.store.stats().unlocks }
    val (sw, sh) = remember { screenSize(ctx) }
    val w = remember { min(160f, 350f * sw / sh).coerceAtLeast(120f).dp }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("Home screen text", "Drag the text in the preview to move it", onBack = { vm.back() })
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            if (id == 0L) Text("Choose photos first to see a preview", fontSize = 14.sp, color = c.subtext, modifier = Modifier.width(w))
            else PhonePreview(vm, shown, id, w, batteryLevel(ctx), unlocks, frame = true, onMove = { x, y, done ->
                // Snap to the middle, so centring is easy
                val sx = if (abs(x - 0.5f) < 0.02f && done) 0.5f else x
                drag = sx to y
                if (done) { vm.option { it.copy(textX = sx, textY = y) }; drag = null }
            })
            Column(Modifier.weight(1f)) {
                SwitchRow("Clock", cfg.textClock) { v -> vm.option { it.copy(textClock = v) } }
                SwitchRow("Date", cfg.textDate) { v -> vm.option { it.copy(textDate = v) } }
                SwitchRow("Battery %", cfg.textBattery) { v -> vm.option { it.copy(textBattery = v) } }
                SwitchRow("Unlocks", cfg.textUnlocks) { v -> vm.option { it.copy(textUnlocks = v) } }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            ValueSlider("Size", "${cfg.textSize}%", cfg.textSize, 70..200) { v -> if (v != cfg.textSize) vm.option { it.copy(textSize = v) } }
            SectionLabel("Position")
            Segmented(listOf("0.0" to "Left", "0.5" to "Middle", "1.0" to "Right"), "${cfg.textX}") { v -> vm.option { it.copy(textX = v.toFloat()) } }
            SectionLabel("Thickness")
            Segmented(listOf("thin" to "Thin", "regular" to "Regular", "bold" to "Bold"), cfg.textWeight) { v -> vm.option { it.copy(textWeight = v) } }
            SectionLabel("Colour")
            val own = cfg.textColor.startsWith("#")
            Segmented(listOf("auto" to "Auto", "white" to "White", "own" to "Own"), if (own) "own" else cfg.textColor) { v -> vm.option { it.copy(textColor = if (v == "own") "#FFD08A" else v) } }
            if (own) {
                var text by remember { mutableStateOf(cfg.textColor) }
                val good = Regex("#[0-9A-Fa-f]{6}").matches(text)
                OutlinedTextField(
                    value = text, singleLine = true, isError = !good,
                    onValueChange = { t -> text = t.trim().take(7); if (Regex("#[0-9A-Fa-f]{6}").matches(text)) { val v = text.uppercase(); vm.option { it.copy(textColor = v) } } },
                    label = { Text("Hex code, like #FFD08A") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            } else if (cfg.textColor == "auto") Text("Takes a colour from the photo and keeps it easy to read.", fontSize = 13.sp, color = c.subtext, modifier = Modifier.padding(top = 8.dp))
            SectionLabel("Language")
            Segmented(listOf("en" to "English", "bn" to "বাংলা"), cfg.textLang) { v -> vm.option { it.copy(textLang = v) } }
            Text("The text is part of the wallpaper: it shows on every home page. If you see two clocks, remove your phone's clock widget.", fontSize = 13.sp, color = c.subtext, modifier = Modifier.padding(top = 16.dp))
        }
    }
}
