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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) dumpPreview()
        try {
            setContent { MaterialTheme { Root() } }
        } catch (t: Throwable) {
            // Last resort: never die silently, always show the reason on screen.
            CrashLog.write(this, t, "setContent")
            setContentView(android.widget.ScrollView(this).apply {
                addView(android.widget.TextView(this@MainActivity).apply {
                    setPadding(32, 64, 32, 32)
                    setTextIsSelectable(true)
                    text = "QuranLock failed to start\n\n${CrashLog.read(this@MainActivity)}"
                })
            })
        }
    }
}

@Composable
private fun Root() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var crash by remember { mutableStateOf(CrashLog.read(ctx)) }
    Column(Modifier.safeDrawingPadding()) {
        crash?.let { report ->
            Card(Modifier.fillMaxWidth().padding(12.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Previous crash", style = MaterialTheme.typography.titleMedium)
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(report, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", report))
                        }) { Text("Copy") }
                        OutlinedButton(onClick = { CrashLog.clear(ctx); crash = null }) { Text("Dismiss") }
                    }
                }
            }
        }
        TestScreen()
    }
}

/** Debug only: write the wallpaper bitmap to files/ so it can be pulled with adb and reviewed. */
private fun ComponentActivity.dumpPreview() = kotlin.concurrent.thread {
    runCatching {
        val bmp = WallpaperTest.render(this, Quran.hourly(this))
        java.io.File(filesDir, "preview.png").outputStream().use {
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}

private fun Context.safeStart(vararg intents: Intent): Boolean {
    for (i in intents) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (_: Exception) {}
    }
    return false
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun TestScreen() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val loaded = remember { runCatching { Quran.hourly(ctx) } }
    loaded.exceptionOrNull()?.let { err ->
        CrashLog.write(ctx, err, "loading Quran asset")
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Could not load the Quran data", style = MaterialTheme.typography.titleMedium)
            Text("${err.javaClass.simpleName}: ${err.message}")
            Text(CrashLog.deviceInfo(), style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    var verse by remember { mutableStateOf(loaded.getOrThrow()) }
    var notifStatus by remember { mutableStateOf("-") }
    var wallStatus by remember { mutableStateOf("-") }
    var preview by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var activeTrans by remember { mutableStateOf(Translations.active(ctx)) }
    var usmaniReady by remember { mutableStateOf(Translations.isDownloaded(ctx)) }
    var transStatus by remember { mutableStateOf("-") }
    var downloading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var locStatus by remember { mutableStateOf(if (Prayers.hasFix(ctx)) "GPS fix stored" else "no fix yet (default: Ahmedabad)") }
    var running by remember { mutableStateOf(with(Hourly) { ctx.running }) }
    var notifOn by remember { mutableStateOf(with(Hourly) { ctx.notifOn }) }
    var wallOn by remember { mutableStateOf(with(Hourly) { ctx.wallpaperOn }) }
    var lastRun by remember { mutableStateOf(with(Hourly) { ctx.lastRun }) }
    var widgetCount by remember { mutableStateOf(0) }
    var tick by remember { mutableStateOf(0) }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifStatus = if (it) "notification permission granted" else "notification permission DENIED"
    }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        locStatus = if (Prayers.storeLastKnownLocation(ctx)) "GPS fix stored: ${Prayers.lat(ctx)}, ${Prayers.lon(ctx)}" else "no last-known fix; open Maps once, then retry"
        tick++
    }

    fun refreshWidgets() {
        widgetCount = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, PrayerWidgetReceiver::class.java)).size
    }
    refreshWidgets()

    Column(
        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("QuranLock lock-screen test", style = MaterialTheme.typography.headlineSmall)
        Text("Verse ${verse.ref}: ${verse.en}")

        Text(CrashLog.deviceInfo(), style = MaterialTheme.typography.bodySmall)

        val times = remember(tick) { runCatching { Prayers.today(ctx) }.getOrElse { emptyList() } }
        Section("Prayer times (Adhan, offline)") {
            Text(
                if (times.isEmpty()) "prayer time calculation failed"
                else times.joinToString("   ") { "${it.name} ${Prayers.fmt(it.at)}" }
            )
            Text("Location: $locStatus")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { locPerm.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) }) { Text("Use GPS") }
                OutlinedButton(onClick = { verse = Quran.random(ctx) }) { Text("Random verse") }
            }
        }

        Section("Translation") {
            Text("Current: ${Translations.label(activeTrans)}")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Use Taqi Usmani", Modifier.weight(1f))
                Switch(
                    checked = activeTrans == Translations.USMANI,
                    enabled = usmaniReady,
                    onCheckedChange = {
                        val id = if (it) Translations.USMANI else Translations.SAHIH
                        Translations.setActive(ctx, id); activeTrans = id
                        verse = Quran.hourly(ctx)
                    }
                )
            }
            if (!usmaniReady) {
                Text(
                    "Usmani's translation is copyrighted, so it is not bundled in the app. " +
                        "Download it once to this phone; everything stays offline afterwards.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !downloading,
                    onClick = {
                        downloading = true
                        transStatus = "downloading..."
                        scope.launch {
                            val r = withContext(Dispatchers.IO) { Translations.downloadUsmani(ctx) }
                            transStatus = r
                            usmaniReady = Translations.isDownloaded(ctx)
                            if (usmaniReady) {
                                Translations.setActive(ctx, Translations.USMANI)
                                activeTrans = Translations.USMANI
                                verse = Quran.hourly(ctx)
                            }
                            downloading = false
                        }
                    }
                ) { Text(if (usmaniReady) "Re-download" else "Download Usmani") }
                if (usmaniReady) OutlinedButton(onClick = {
                    transStatus = Translations.delete(ctx)
                    usmaniReady = false
                    Translations.setActive(ctx, Translations.SAHIH); activeTrans = Translations.SAHIH
                    verse = Quran.hourly(ctx)
                }) { Text("Delete") }
            }
            Text("Status: $transStatus")
        }

        Section("Setup (needed for hourly)") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hourly alarm", Modifier.weight(1f))
                Switch(checked = running, onCheckedChange = { on ->
                    running = on
                    with(Hourly) { ctx.running = on }
                    if (on) {
                        val exact = Hourly.schedule(ctx)
                        if (!exact) notifStatus = "exact alarm NOT permitted: grant it below"
                    } else Hourly.cancel(ctx)
                })
            }
            Text("Exact alarms allowed: ${Hourly.canExact(ctx)}")
            Text("Last hourly run: $lastRun")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 31) ctx.safeStart(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
                }) { Text("Exact alarm") }
                OutlinedButton(onClick = { if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Notif perm") }
                OutlinedButton(onClick = { lastRun = with(Hourly) { ctx.lastRun } }) { Text("Refresh") }
            }
        }

        Section("1. Notification on lock screen") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Include in hourly", Modifier.weight(1f))
                Switch(checked = notifOn, onCheckedChange = { notifOn = it; with(Hourly) { ctx.notifOn = it } })
            }
            Button(onClick = { notifStatus = "posted=" + Notifier.post(ctx, verse) }) { Text("Send now, then lock phone") }
            Text("Result: $notifStatus")
        }

        Section("2. Lock wallpaper (FLAG_LOCK)") {
            Text("Replaces your current lock screen wallpaper. A backup is saved first.", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Include in hourly", Modifier.weight(1f))
                Switch(checked = wallOn, onCheckedChange = { wallOn = it; with(Hourly) { ctx.wallpaperOn = it } })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { wallStatus = WallpaperTest.apply(ctx, verse) }) { Text("Apply now") }
                OutlinedButton(onClick = { wallStatus = WallpaperTest.restore(ctx) }) { Text("Restore") }
                OutlinedButton(onClick = {
                    preview = runCatching { WallpaperTest.render(ctx, verse).asImageBitmap() }.getOrNull()
                }) { Text("Preview") }
            }
            Text("Result: $wallStatus")
            preview?.let {
                Text("Preview (same bitmap that is sent to the lock screen):", style = MaterialTheme.typography.bodySmall)
                androidx.compose.foundation.Image(
                    bitmap = it,
                    contentDescription = "lock screen preview",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Section("3. Home/lock screen widget (Glance)") {
            Text("Placed widget instances: $widgetCount")
            Text("Long-press the home screen > Widgets > QuranLock Test. Then check whether the lock screen editor (long-press lock screen) offers any widget area.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val awm = AppWidgetManager.getInstance(ctx)
                    notifStatus = if (awm.isRequestPinAppWidgetSupported)
                        { awm.requestPinAppWidget(ComponentName(ctx, PrayerWidgetReceiver::class.java), null, null); "pin requested" }
                    else "pin not supported by launcher"
                }) { Text("Pin widget") }
                OutlinedButton(onClick = { refreshWidgets() }) { Text("Recount") }
            }
        }

        Section("ColorOS: keep the app alive") {
            Text("1. Battery optimisation: set to Don't optimise / Allow background activity.\n2. Auto-launch: allow.\n3. Recents: lock the app card (pull down or tap the lock icon).", style = MaterialTheme.typography.bodySmall)
            Button(onClick = {
                ctx.safeStart(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")),
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                )
            }) { Text("Battery optimisation") }
            Button(onClick = {
                ctx.safeStart(
                    Intent().setComponent(ComponentName("com.oplus.battery", "com.oplus.startupapp.view.StartupAppListActivity")),
                    Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity")),
                    Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                )
            }) { Text("Auto-launch settings") }
            OutlinedButton(onClick = {
                ctx.safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
            }) { Text("App info") }
        }

        Text("Quran text: Tanzil Project (tanzil.net), Uthmani. Translation: Saheeh International.", style = MaterialTheme.typography.bodySmall)
    }
}


