package com.eazaz.ezwallpaper.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eazaz.ezwallpaper.AppViewModel
import com.eazaz.ezwallpaper.Screen
import com.eazaz.ezwallpaper.data.AppSettings
import com.eazaz.ezwallpaper.wall.PhotoRepo
import com.eazaz.ezwallpaper.wall.WallStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// =================== First setup ===================

private fun openAppSettings(ctx: Context) {
    try { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))) } catch (_: Exception) {}
}

/** Xiaomi / HyperOS: the page where an app may start by itself. */
private fun openAutostart(ctx: Context) {
    val i = Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
    try { ctx.startActivity(i) } catch (_: Exception) { openAppSettings(ctx) }
}

private fun openBattery(ctx: Context) {
    try { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) { openAppSettings(ctx) }
}

private val isXiaomi: Boolean get() = Build.MANUFACTURER.equals("xiaomi", ignoreCase = true)

@Composable
fun SetupScreen(vm: AppViewModel) {
    val c = LocalAppColors.current
    val ctx = LocalContext.current
    var refused by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.onResume()
        if (!PhotoRepo.canRead(ctx)) refused++
    }
    val chosen = vm.wall.folders.isNotEmpty() || vm.wall.singles.isNotEmpty()
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        Spacer(Modifier.height(28.dp))
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(c.chipBg), contentAlignment = Alignment.Center) {
            Icon(AppIcons.Wallpaper, null, tint = c.accent, modifier = Modifier.size(32.dp))
        }
        Text("Your photos, always fresh on your home screen", fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
        SetupStep(1, "Allow photos", "EZ Wallpaper can only read them. It never edits or deletes.", vm.hasPermission) {
            if (refused > 0) Text("Please choose \"Allow all\", not only some photos.", fontSize = 13.sp, color = c.danger, modifier = Modifier.padding(top = 8.dp))
            BigButton(if (refused > 1) "Open app settings" else "Allow photos") {
                if (refused > 1) openAppSettings(ctx)
                else ask.launch(if (Build.VERSION.SDK_INT >= 34) arrayOf(PhotoRepo.permission, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED") else arrayOf(PhotoRepo.permission))
            }
        }
        SetupStep(2, "Choose folders or photos", if (chosen) sourcesText(vm.wall) else "You can change these at any time.", chosen) {
            if (vm.hasPermission) BigButton("Choose photos", AppIcons.Folder) { vm.settings.update { it.copy(setupDone = true) }; vm.tab(Screen.Photos) }
        }
        SetupStep(3, "Turn on the live wallpaper", "On the Wallpaper tab, tap \"Turn on the live wallpaper\" and confirm in Android's preview.", vm.active) {}
        if (isXiaomi) SetupStep(4, "Xiaomi settings", "In Settings, allow Autostart and remove the battery limit, so the wallpaper is never stopped.", false) {}
        if (vm.hasPermission) {
            Spacer(Modifier.height(16.dp))
            BigButton("Skip setup", primary = false) { vm.settings.update { it.copy(setupDone = true) } }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun SetupStep(n: Int, title: String, text: String, done: Boolean, action: @Composable () -> Unit) {
    val c = LocalAppColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(if (done) c.accent else c.chipBg), contentAlignment = Alignment.Center) {
            if (done) Icon(AppIcons.Check, "Done", tint = Color.White, modifier = Modifier.size(17.dp))
            else Text("$n", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.accent)
        }
        Column(Modifier.weight(1f).padding(start = 16.dp, top = 5.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(text, fontSize = 14.sp, color = c.subtext, modifier = Modifier.padding(top = 3.dp, bottom = if (done) 0.dp else 10.dp))
            if (!done) action()
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
}

// =================== Settings ===================

@Composable
private fun SettingRow(label: String, value: String, action: String? = null, onClick: (() -> Unit)? = null) {
    val c = LocalAppColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 15.sp)
            Text(value, fontSize = 12.sp, color = c.subtext)
        }
        if (action != null) Text(action, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.accent)
    }
}

@Composable
private fun StepperRow(label: String, value: Int, range: IntRange, display: (Int) -> String = { it.toString() }, onChange: (Int) -> Unit) {
    val c = LocalAppColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 15.sp, modifier = Modifier.weight(1f))
        IconBtn(AppIcons.Back, "Less", if (value > range.first) c.text else c.divider) { if (value > range.first) onChange(value - 1) }
        Text(display(value), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(72.dp), color = c.text,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        IconBtn(AppIcons.Next, "More", if (value < range.last) c.text else c.divider) { if (value < range.last) onChange(value + 1) }
    }
}

@Composable
private fun Group(title: String) {
    val c = LocalAppColors.current
    Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.accent, modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 2.dp))
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    val c = LocalAppColors.current
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(c.field).padding(12.dp)) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Light)
        Text(label, fontSize = 12.sp, color = c.subtext)
    }
}

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val c = LocalAppColors.current
    val ctx = LocalContext.current
    val s = vm.settings.state
    val progress by vm.index.progress.collectAsState()
    val folders by vm.index.folders.collectAsState()
    var stats by remember { mutableStateOf(WallStats()) }
    var cacheBytes by remember { mutableLongStateOf(-1L) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick, vm.state) { stats = withContext(Dispatchers.IO) { vm.store.stats() } }
    LaunchedEffect(tick) { cacheBytes = withContext(Dispatchers.IO) { vm.thumbs.sizeBytes() } }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        TopBar("Settings", large = true)
        Group("Battery check, today")
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(fmtNum(stats.draws), "times drawn", Modifier.weight(1f))
            Stat(fmtNum(stats.loads), "photos loaded", Modifier.weight(1f))
            Stat(if (stats.workMs < 10_000) "%.1f s".format(stats.workMs / 1000f) else "${stats.workMs / 1000} s", "total work time", Modifier.weight(1f))
        }
        Text("Work time under a minute a day means the wallpaper is asleep almost all the time.", fontSize = 13.sp, color = c.subtext, modifier = Modifier.padding(horizontal = 20.dp))

        Group("Setup")
        SettingRow("Live wallpaper", if (vm.active) "EZ Wallpaper is active" else "Not active yet", if (vm.active) null else "Turn on") { openLivePicker(ctx) }
        if (isXiaomi) SettingRow("Autostart", "Xiaomi: let EZ Wallpaper start by itself", "Open") { openAutostart(ctx) }
        SettingRow("Battery limit", "Set EZ Wallpaper to \"No restrictions\"", "Open") { openBattery(ctx) }
        SettingRow("App permissions", if (isXiaomi) "For triple-tap, allow opening windows in the background" else "Photos and other permissions", "Open") { openAppSettings(ctx) }

        Group("Photos")
        SettingRow("Left-out folders", if (s.excludes.isEmpty()) "All folders are shown" else "${s.excludes.size} not shown in Photos", "Change") { vm.push(Screen.LeftOut) }
        SettingRow(
            "Look for new photos",
            if (progress.running) "Reading… ${fmtNum(progress.photos)} photos" else "${fmtNum(folders?.size ?: 0)} folders, ${fmtNum(folders?.sumOf { it.count } ?: 0)} photos",
            if (progress.running) null else "Refresh",
        ) { if (!progress.running) vm.rescan() }

        Group("App")
        SettingRow("Colours", "Background, text and accent by hex code", "Edit") { vm.push(Screen.Colors) }
        StepperRow("Folder columns", s.folderCols, 2..6) { n -> vm.settings.update { it.copy(folderCols = n) } }
        StepperRow("Photo columns", s.imageCols, 2..8) { n -> vm.settings.update { it.copy(imageCols = n) } }
        SettingRow("Thumbnail storage", if (cacheBytes < 0) "Calculating…" else "${fmtSize(cacheBytes)} used, limit ${fmtSize(s.cacheLimitMb * 1024L * 1024L)}", "Clear") { vm.clearThumbs { tick++ } }
        StepperRow("Storage limit", (s.cacheLimitMb / 500).coerceIn(1, 10), 1..10, display = { "%.1f GB".format(it * 0.5) }) { n -> vm.settings.update { it.copy(cacheLimitMb = n * 500) } }
    }
}

// =================== Left-out folders ===================

@Composable
fun LeftOutScreen(vm: AppViewModel) {
    val c = LocalAppColors.current
    val s = vm.settings.state
    val folders by vm.index.folders.collectAsState()
    val list = remember(folders) { (folders ?: emptyList()).sortedBy { it.name.lowercase() } }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("Left-out folders", "Turn off folders you don't want to see in Photos", onBack = { vm.back() })
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            items(list, key = { it.bucket }) { f ->
                SwitchRow(f.name, f.path !in s.excludes, "${fmtNum(f.count)} photos") { on ->
                    vm.settings.update { it.copy(excludes = if (on) it.excludes - f.path else it.excludes + f.path) }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
            }
        }
    }
}

// =================== Colours ===================

@Composable
fun ColorsScreen(vm: AppViewModel) {
    val s = vm.settings.state
    val c = LocalAppColors.current
    val d = AppSettings()
    data class Field(val label: String, val hint: String, val get: (AppSettings) -> String, val set: (AppSettings, String) -> AppSettings)
    val fields = listOf(
        Field("App background", "All app screens", { it.cAppBg }, { a, v -> a.copy(cAppBg = v) }),
        Field("Text color", "Titles and labels", { it.cText }, { a, v -> a.copy(cText = v) }),
        Field("Accent color", "Buttons and selection", { it.cAccent }, { a, v -> a.copy(cAccent = v) }),
        Field("Viewer background", "Behind the full-screen photo", { it.cViewerBg }, { a, v -> a.copy(cViewerBg = v) }),
        Field("Viewer bar background", "Top and bottom bars in viewer", { it.cBarBg }, { a, v -> a.copy(cBarBg = v) }),
        Field("Viewer bar text", "Icons and text on viewer bars", { it.cBarText }, { a, v -> a.copy(cBarText = v) }),
    )
    // Text being typed (may be invalid); valid values are saved immediately.
    val drafts = remember { mutableStateOf(fields.map { it.get(s) }) }
    var resetTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(resetTick) { if (resetTick > 0) drafts.value = fields.map { it.get(vm.settings.state) } }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("Colors", onBack = { vm.back() }) {
            Text(
                "Reset", fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                    vm.settings.update {
                        it.copy(cAppBg = d.cAppBg, cText = d.cText, cAccent = d.cAccent, cViewerBg = d.cViewerBg, cBarBg = d.cBarBg, cBarText = d.cBarText)
                    }
                    resetTick++
                }.padding(horizontal = 14.dp, vertical = 12.dp),
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            // Live preview
            Row(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, c.divider, RoundedCornerShape(16.dp))) {
                Column(Modifier.weight(1f).fillMaxSize().background(c.appBg).padding(10.dp)) {
                    Text("Album_003", color = c.text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        listOf(0xFFC9D6DF, 0xFFE3D5CA, 0xFFB8C4B0).forEach { col ->
                            Box(Modifier.size(42.dp).clip(RoundedCornerShape(4.dp)).background(Color(col)))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Name · A→Z", color = c.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f).fillMaxSize().background(c.viewerBg), verticalArrangement = Arrangement.SpaceBetween) {
                    Text("img_0042.webp", color = c.barText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().background(c.barBg).padding(8.dp))
                    Box(Modifier.fillMaxWidth().height(50.dp).padding(horizontal = 8.dp).background(Color(0xFFA7BBC7)))
                    Row(Modifier.fillMaxWidth().background(c.barBg).padding(8.dp), horizontalArrangement = Arrangement.SpaceAround) {
                        Text("Set as wallpaper", color = c.accent, fontSize = 10.sp); Text("Add", color = c.barText, fontSize = 10.sp)
                    }
                }
            }
            Text("Left: app screens · Right: photo viewer", fontSize = 12.sp, color = c.subtext, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))

            fields.forEachIndexed { i, f ->
                val text = drafts.value[i]
                val parsed = parseHex(text)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.label, fontSize = 15.sp)
                        Text(if (parsed == null) "Not a valid hex code" else f.hint, fontSize = 12.sp, color = if (parsed == null) c.danger else c.subtext)
                    }
                    Box(
                        Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(parsed ?: parseHex(f.get(s)) ?: Color.Gray)
                            .border(1.dp, c.divider, RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { v ->
                            val t = v.trim().take(7)
                            drafts.value = drafts.value.toMutableList().also { it[i] = t }
                            if (parseHex(t) != null) vm.settings.update { a -> f.set(a, t.uppercase()) }
                        },
                        singleLine = true,
                        isError = parsed == null,
                        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp, color = c.text),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent),
                        modifier = Modifier.width(130.dp),
                    )
                }
            }
            Text(
                "Type a hex code like #000000. Changes apply immediately everywhere in the app.",
                fontSize = 12.sp, color = c.subtext, modifier = Modifier.padding(top = 10.dp, bottom = 24.dp),
            )
        }
    }
}
