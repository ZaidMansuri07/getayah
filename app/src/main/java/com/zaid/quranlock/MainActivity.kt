package com.zaid.quranlock

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Gold = Color(0xFFC9A227)
private val Ink = Color(0xFF070C11)
private val Hair = Color(0xFF1C2932)
private val Bright = Color(0xFFEDF1F3)
private val Mid = Color(0xFF9FB0B9)
private val Faint = Color(0xFF5B6B75)

private val AppColors = darkColorScheme(
    primary = Gold, onPrimary = Ink, background = Ink, onBackground = Bright,
    surface = Ink, onSurface = Bright, outline = Hair,
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) dumpPreview()
        try {
            setContent { MaterialTheme(colorScheme = AppColors) { Screen() } }
        } catch (t: Throwable) {
            CrashLog.write(this, t, "setContent")
            setContentView(android.widget.ScrollView(this).apply {
                addView(android.widget.TextView(this@MainActivity).apply {
                    setPadding(32, 64, 32, 32); setTextIsSelectable(true)
                    text = "getayah failed to start\n\n${CrashLog.read(this@MainActivity)}"
                })
            })
        }
    }
}

private fun ComponentActivity.dumpPreview() = kotlin.concurrent.thread {
    runCatching {
        val bmp = WallpaperTest.render(this, Quran.hourly(this))
        java.io.File(filesDir, "preview.png").outputStream()
            .use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}

private fun Context.safeStart(vararg intents: Intent): Boolean {
    for (i in intents) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (_: Exception) {}
    }
    return false
}

private fun until(ms: Long): String {
    val m = (ms / 60_000L).coerceAtLeast(0)
    return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
}

// ------------------------------------------------------------------ atoms

/** The Rub el Hizb mark, drawn rather than shipped as an asset so it stays crisp. */
@Composable
private fun Rosette(modifier: Modifier = Modifier, color: Color = Gold) {
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val s = size.minDimension * 0.30f
        val d = s * 1.414f
        val w = size.minDimension * 0.075f
        val sq = Path().apply {
            moveTo(c.x - s, c.y - s); lineTo(c.x + s, c.y - s)
            lineTo(c.x + s, c.y + s); lineTo(c.x - s, c.y + s); close()
        }
        val di = Path().apply {
            moveTo(c.x, c.y - d); lineTo(c.x + d, c.y)
            lineTo(c.x, c.y + d); lineTo(c.x - d, c.y); close()
        }
        drawPath(sq, color, style = Stroke(width = w, join = StrokeJoin.Miter))
        drawPath(di, color, style = Stroke(width = w, join = StrokeJoin.Miter))
    }
}

@Composable
private fun Rule(top: Int = 0, bottom: Int = 0) {
    Box(
        Modifier.fillMaxWidth().padding(top = top.dp, bottom = bottom.dp)
            .height(1.dp).background(Hair)
    )
}

@Composable
private fun Eyebrow(text: String) {
    Text(text.uppercase(), color = Faint, fontSize = 10.sp, letterSpacing = 2.2.sp, fontWeight = FontWeight.Medium)
}

/** A flat, full-width action. No pill, no fill — a rule and a label. */
@Composable
private fun Action(text: String, accent: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        color = when {
            !enabled -> Faint
            accent -> Gold
            else -> Mid
        },
        fontSize = 14.sp,
        letterSpacing = 0.4.sp,
        fontWeight = if (accent) FontWeight.Medium else FontWeight.Normal,
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick).padding(vertical = 13.dp),
    )
}

@Composable
private fun Toggle(title: String, note: String? = null, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) Bright else Faint, fontSize = 15.sp)
            if (note != null) Text(note, color = Faint, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Switch(
            checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Ink, checkedTrackColor = Gold, checkedBorderColor = Gold,
                uncheckedThumbColor = Faint, uncheckedTrackColor = Color.Transparent, uncheckedBorderColor = Hair,
            ),
        )
    }
}

@Composable
private fun Fold(title: String, summary: String, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = Bright, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(summary, color = Faint, fontSize = 13.sp)
            Spacer(Modifier.size(10.dp))
            Text(if (open) "−" else "+", color = Gold, fontSize = 16.sp)
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(bottom = 14.dp)) { content() }
        }
        Rule()
    }
}

@Composable
private fun Mono(text: String) {
    if (text.isNotBlank()) Text(text, color = Faint, fontSize = 11.sp, fontFamily = FontFamily.Monospace, lineHeight = 16.sp)
}

// ------------------------------------------------------------------ screen

@Composable
private fun Screen() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    val loaded = remember { runCatching { Quran.hourly(ctx) } }
    loaded.exceptionOrNull()?.let { err ->
        CrashLog.write(ctx, err, "loading Quran asset")
        Box(Modifier.fillMaxSize().background(Ink).safeDrawingPadding().padding(28.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Could not load the Quran data", color = Bright, fontSize = 17.sp)
                Mono("${err.javaClass.simpleName}: ${err.message}")
                Mono(CrashLog.deviceInfo())
            }
        }
        return
    }

    var verse by remember { mutableStateOf(loaded.getOrThrow()) }
    var crash by remember { mutableStateOf(CrashLog.read(ctx)) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }

    var tick by remember { mutableStateOf(0) }
    val times = remember(tick) { runCatching { Prayers.today(ctx) }.getOrElse { emptyList() } }
    val next = remember(tick, now) { runCatching { Prayers.next(ctx, now) }.getOrNull() }

    var wallStatus by remember { mutableStateOf("") }
    var permStatus by remember { mutableStateOf("") }
    var transStatus by remember { mutableStateOf("") }
    var locNote by remember { mutableStateOf(if (Prayers.hasFix(ctx)) "your saved location" else "default location") }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var downloading by remember { mutableStateOf(false) }

    var activeTrans by remember { mutableStateOf(Translations.active(ctx)) }
    var usmaniReady by remember { mutableStateOf(Translations.isDownloaded(ctx)) }
    var running by remember { mutableStateOf(with(Hourly) { ctx.running }) }
    var notifOn by remember { mutableStateOf(with(Hourly) { ctx.notifOn }) }
    var wallOn by remember { mutableStateOf(with(Hourly) { ctx.wallpaperOn }) }
    var lastRun by remember { mutableStateOf(with(Hourly) { ctx.lastRun }) }
    var widgets by remember { mutableStateOf(0) }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permStatus = if (it) "notifications allowed" else "notifications denied"
    }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        locNote = if (Prayers.storeLastKnownLocation(ctx)) "your saved location"
        else "no GPS fix yet — open Maps once"
        tick++
    }

    Column(
        Modifier.fillMaxSize().background(Ink).safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 26.dp),
    ) {
        // ---------- masthead
        Row(Modifier.fillMaxWidth().padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Rosette(Modifier.size(22.dp))
            Spacer(Modifier.size(10.dp))
            Text("getayah", color = Bright, fontSize = 15.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            next?.let { Text("${it.name} ${until(it.at - now)}", color = Gold, fontSize = 12.sp, letterSpacing = 0.5.sp) }
        }

        Rule(top = 18)

        crash?.let { report ->
            Column(Modifier.padding(vertical = 14.dp)) {
                Eyebrow("previous crash")
                Spacer(Modifier.height(8.dp))
                Mono(report.take(600))
                Row {
                    Action("Copy") {
                        ctx.getSystemService(android.content.ClipboardManager::class.java)
                            .setPrimaryClip(android.content.ClipData.newPlainText("crash", report))
                    }
                    Spacer(Modifier.size(22.dp))
                    Action("Dismiss") { CrashLog.clear(ctx); crash = null }
                }
            }
            Rule()
        }

        // ---------- the verse
        Spacer(Modifier.height(40.dp))
        Text(
            verse.ar,
            color = Bright, fontSize = 27.sp, lineHeight = 54.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(26.dp))
        Text(
            verse.en,
            color = Mid, fontSize = 15.sp, lineHeight = 26.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(22.dp))
        Text(
            "${SURA_NAMES.getOrNull(verse.sura - 1) ?: "Sura ${verse.sura}"}  ·  ${verse.sura}:${verse.aya}",
            color = Gold, fontSize = 11.sp, letterSpacing = 2.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Action("Another verse") { verse = Quran.random(ctx) }
        }
        Spacer(Modifier.height(34.dp))

        // ---------- prayer times
        Rule()
        Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            if (times.isEmpty()) Text("Prayer times unavailable", color = Faint, fontSize = 13.sp)
            times.forEach { t ->
                val hi = t.name == next?.name
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(t.name, color = if (hi) Gold else Faint, fontSize = 10.sp, letterSpacing = 1.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Prayers.fmt(t.at).replace(" AM", "").replace(" PM", ""),
                        color = if (hi) Gold else Bright,
                        fontSize = 15.sp,
                        fontWeight = if (hi) FontWeight.SemiBold else FontWeight.Light,
                    )
                }
            }
        }
        Rule()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Calculated offline from $locNote", color = Faint, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Action("Use GPS") {
                locPerm.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
            }
        }
        Rule()

        // ---------- lock screen
        Spacer(Modifier.height(26.dp))
        Eyebrow("lock screen")
        Spacer(Modifier.height(12.dp))
        Text(
            "The verse and today's times are drawn onto your lock wallpaper. Your current one is backed up first.",
            color = Mid, fontSize = 13.sp, lineHeight = 21.sp,
        )
        preview?.let {
            Spacer(Modifier.height(16.dp))
            Image(bitmap = it, contentDescription = "Lock screen preview", modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Action("Apply now", accent = true) { wallStatus = WallpaperTest.apply(ctx, verse) }
            Spacer(Modifier.size(24.dp))
            Action("Preview") { preview = runCatching { WallpaperTest.render(ctx, verse).asImageBitmap() }.getOrNull() }
            Spacer(Modifier.size(24.dp))
            Action("Restore") { wallStatus = WallpaperTest.restore(ctx) }
        }
        Mono(wallStatus)
        Rule(top = 10)
        Toggle(
            "Update every hour",
            if (Hourly.canExact(ctx)) null else "needs the exact alarm permission",
            running,
        ) { on ->
            running = on
            with(Hourly) { ctx.running = on }
            if (on) Hourly.schedule(ctx) else Hourly.cancel(ctx)
        }
        Rule()
        Toggle("Redraw the wallpaper", null, wallOn) { wallOn = it; with(Hourly) { ctx.wallpaperOn = it } }
        Rule()
        Toggle("Send a notification", null, notifOn) { notifOn = it; with(Hourly) { ctx.notifOn = it } }
        Rule()

        // ---------- folded settings
        Spacer(Modifier.height(30.dp))
        Eyebrow("settings")
        Spacer(Modifier.height(6.dp))
        Rule()

        Fold(
            "Prayer times",
            if (Prayers.fixedCount(ctx) == 0) Prayers.methodName(ctx) else "${Prayers.fixedCount(ctx)} set by you",
        ) {
            Row(Modifier.fillMaxWidth().clickable {
                Prayers.setMethodIndex(ctx, (Prayers.methodIndex(ctx) + 1) % METHODS.size); tick++
            }.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Calculation", color = Bright, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text(Prayers.methodName(ctx), color = Gold, fontSize = 13.sp)
            }
            Rule()
            Toggle("Hanafi Asr", "later Asr, usual in the subcontinent", Prayers.hanafi(ctx)) {
                Prayers.setHanafi(ctx, it); tick++
            }
            Rule()
            Text(
                "Tap a time to set it yourself, for example your masjid's jamaat time. " +
                    "The rest stay calculated, so you can mix the two.",
                color = Faint, fontSize = 12.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(vertical = 10.dp),
            )
            times.forEachIndexed { i, t ->
                Rule()
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t.name, color = Bright, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    if (!t.fixed && Prayers.offset(ctx, i) != 0) {
                        val o = Prayers.offset(ctx, i)
                        Text(if (o > 0) "+$o " else "$o ", color = Faint, fontSize = 12.sp)
                    }
                    Text(
                        Prayers.fmt(t.at),
                        color = if (t.fixed) Gold else Bright,
                        fontSize = 15.sp,
                        modifier = Modifier.clickable {
                            val cal = java.util.Calendar.getInstance().apply { timeInMillis = t.at }
                            android.app.TimePickerDialog(
                                ctx,
                                { _, hh, mm -> Prayers.setFixed(ctx, i, hh * 60 + mm); tick++ },
                                cal.get(java.util.Calendar.HOUR_OF_DAY),
                                cal.get(java.util.Calendar.MINUTE),
                                false,
                            ).show()
                        }.padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                    if (t.fixed) {
                        Action("auto") { Prayers.clearFixed(ctx, i); tick++ }
                    } else {
                        Text("−", color = Mid, fontSize = 17.sp, modifier = Modifier
                            .clickable { Prayers.setOffset(ctx, i, Prayers.offset(ctx, i) - 1); tick++ }
                            .padding(horizontal = 9.dp, vertical = 4.dp))
                        Text("+", color = Mid, fontSize = 17.sp, modifier = Modifier
                            .clickable { Prayers.setOffset(ctx, i, Prayers.offset(ctx, i) + 1); tick++ }
                            .padding(horizontal = 9.dp, vertical = 4.dp))
                    }
                }
            }
            Rule()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (Prayers.hasFix(ctx)) "Location: %.3f, %.3f".format(Prayers.lat(ctx), Prayers.lon(ctx))
                    else "Location: default (Ahmedabad)",
                    color = Faint, fontSize = 12.sp, modifier = Modifier.weight(1f),
                )
                Action("Use GPS") {
                    locPerm.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                }
            }
        }

        Fold("Translation", if (activeTrans == Translations.USMANI) "Usmani" else "Saheeh") {
            Toggle(
                "Mufti Taqi Usmani",
                if (usmaniReady) "stored on this phone" else "one-time download",
                activeTrans == Translations.USMANI,
                enabled = usmaniReady,
            ) {
                val id = if (it) Translations.USMANI else Translations.SAHIH
                Translations.setActive(ctx, id); activeTrans = id; verse = Quran.hourly(ctx)
            }
            if (!usmaniReady) Text(
                "Copyrighted, so it is not bundled in the app. Downloaded once, it then works offline.",
                color = Faint, fontSize = 12.sp, lineHeight = 18.sp,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Action(if (usmaniReady) "Re-download" else "Download", accent = true, enabled = !downloading) {
                    downloading = true; transStatus = "downloading…"
                    scope.launch {
                        transStatus = withContext(Dispatchers.IO) { Translations.downloadUsmani(ctx) }
                        usmaniReady = Translations.isDownloaded(ctx)
                        if (usmaniReady) {
                            Translations.setActive(ctx, Translations.USMANI); activeTrans = Translations.USMANI
                            verse = Quran.hourly(ctx)
                        }
                        downloading = false
                    }
                }
                if (downloading) { Spacer(Modifier.size(14.dp)); CircularProgressIndicator(Modifier.size(14.dp), color = Gold, strokeWidth = 1.5.dp) }
                if (usmaniReady && !downloading) {
                    Spacer(Modifier.size(24.dp))
                    Action("Delete") {
                        transStatus = Translations.delete(ctx); usmaniReady = false
                        Translations.setActive(ctx, Translations.SAHIH); activeTrans = Translations.SAHIH
                        verse = Quran.hourly(ctx)
                    }
                }
            }
            Mono(transStatus)
            Text("Bundled: Saheeh International · Arabic: Tanzil, Uthmani", color = Faint, fontSize = 11.sp)
        }

        Fold("Keeping it alive", if (Hourly.canExact(ctx)) "exact alarms on" else "needs attention") {
            Text(
                "ColorOS stops background apps. Allow these, and lock the app card in Recents.",
                color = Mid, fontSize = 13.sp, lineHeight = 20.sp,
            )
            Row {
                Action("Exact alarms", accent = !Hourly.canExact(ctx)) {
                    if (Build.VERSION.SDK_INT >= 31)
                        ctx.safeStart(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
                }
                Spacer(Modifier.size(22.dp))
                Action("Notifications") { if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
            Row {
                Action("Battery") {
                    ctx.safeStart(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")),
                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                    )
                }
                Spacer(Modifier.size(22.dp))
                Action("Auto-launch") {
                    ctx.safeStart(
                        Intent().setComponent(ComponentName("com.oplus.battery", "com.oplus.startupapp.view.StartupAppListActivity")),
                        Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity")),
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")),
                    )
                }
            }
            Mono(permStatus)
        }

        Fold("Home screen widgets", "$widgets placed") {
            Text(
                "Three to choose from: verse with times, the verse on its own, or prayer times only. " +
                    "All are resizable — drag the handles after placing one.",
                color = Mid, fontSize = 13.sp, lineHeight = 20.sp,
            )
            val pin = { cls: Class<*>, label: String ->
                val awm = AppWidgetManager.getInstance(ctx)
                permStatus = if (awm.isRequestPinAppWidgetSupported) {
                    awm.requestPinAppWidget(ComponentName(ctx, cls), null, null); "$label requested"
                } else "this launcher cannot pin widgets"
            }
            Action("Add verse + times", accent = true) { pin(PrayerWidgetReceiver::class.java, "verse + times") }
            Rule()
            Action("Add verse only") { pin(VerseWidgetReceiver::class.java, "verse") }
            Rule()
            Action("Add prayer times only") { pin(TimesWidgetReceiver::class.java, "times") }
            Rule()
            Action("Count again") {
                val awm = AppWidgetManager.getInstance(ctx)
                widgets = listOf(
                    PrayerWidgetReceiver::class.java, VerseWidgetReceiver::class.java, TimesWidgetReceiver::class.java,
                ).sumOf { awm.getAppWidgetIds(ComponentName(ctx, it)).size }
            }
        }

        Fold("Diagnostics", "v${BuildConfig.VERSION_NAME}") {
            Mono("last hourly run: $lastRun")
            Mono(CrashLog.deviceInfo())
            Row {
                Action("Refresh") { lastRun = with(Hourly) { ctx.lastRun } }
                Spacer(Modifier.size(22.dp))
                Action("App info") {
                    ctx.safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                }
            }
        }

        Spacer(Modifier.height(30.dp))
        Text(
            "Quran text: Tanzil Project, Uthmani",
            color = Faint, fontSize = 10.sp, letterSpacing = 1.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(26.dp))
    }
}
