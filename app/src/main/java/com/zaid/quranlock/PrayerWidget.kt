package com.zaid.quranlock

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider

private val GOLD = Color(0xFFC9A227)
private val INK = Color(0xFF070C11)
private val BRIGHT = Color(0xFFEDF1F3)
private val MID = Color(0xFF9FB0B9)
private val FAINT = Color(0xFF5B6B75)

private fun shell() = GlanceModifier
    .fillMaxSize()
    .background(INK)
    .cornerRadius(20.dp)
    .padding(horizontal = 16.dp, vertical = 14.dp)
    .clickable(actionStartActivity<MainActivity>())

private fun style(c: Color, size: Int, weight: FontWeight = FontWeight.Normal, align: TextAlign = TextAlign.Center) =
    TextStyle(color = ColorProvider(c), fontSize = size.sp, fontWeight = weight, textAlign = align)

@androidx.compose.runtime.Composable
private fun TimesRow(ctx: Context, compact: Boolean) {
    val times = runCatching { Prayers.today(ctx) }.getOrElse { emptyList() }
    val next = runCatching { Prayers.next(ctx) }.getOrNull()
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        times.forEach { t ->
            val hi = t.name == next?.name
            val c = if (hi) GOLD else BRIGHT
            Column(
                modifier = GlanceModifier.defaultWeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(t.name, style = style(if (hi) GOLD else FAINT, if (compact) 9 else 10))
                Text(
                    Prayers.fmt(t.at).replace(" AM", "").replace(" PM", ""),
                    style = style(c, if (compact) 12 else 14, if (hi) FontWeight.Bold else FontWeight.Normal),
                )
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun Reference(verse: Verse) {
    Text(
        "${SURA_NAMES.getOrNull(verse.sura - 1) ?: "Sura ${verse.sura}"}  ${verse.sura}:${verse.aya}",
        style = style(GOLD, 10, FontWeight.Medium),
        modifier = GlanceModifier.fillMaxWidth(),
    )
}

/** Verse plus the five times. Fills whatever height it is given. */
class PrayerWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val verse = runCatching { Quran.hourly(context) }.getOrNull()
        provideContent {
            val h = LocalSize.current.height
            val arLines = when { h >= 260.dp -> 6; h >= 180.dp -> 4; else -> 2 }
            val enLines = when { h >= 260.dp -> 6; h >= 180.dp -> 4; else -> 2 }
            Column(
                modifier = shell(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (verse != null) {
                    Reference(verse)
                    Spacer(GlanceModifier.height(8.dp))
                    Text(
                        verse.ar, maxLines = arLines,
                        style = style(BRIGHT, if (h >= 180.dp) 17 else 15),
                        modifier = GlanceModifier.fillMaxWidth(),
                    )
                    Spacer(GlanceModifier.height(7.dp))
                    Text(
                        verse.en, maxLines = enLines,
                        style = style(MID, 11),
                        modifier = GlanceModifier.fillMaxWidth(),
                    )
                    Spacer(GlanceModifier.height(12.dp))
                }
                TimesRow(context, compact = h < 180.dp)
            }
        }
    }
}

/** The verse on its own, for people who want it large. */
class VerseWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val verse = runCatching { Quran.hourly(context) }.getOrNull()
        provideContent {
            val h = LocalSize.current.height
            Column(
                modifier = shell(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (verse == null) {
                    Text("getayah", style = style(MID, 13))
                } else {
                    Text(
                        verse.ar, maxLines = if (h >= 200.dp) 8 else 3,
                        style = style(BRIGHT, if (h >= 200.dp) 19 else 16),
                        modifier = GlanceModifier.fillMaxWidth(),
                    )
                    Spacer(GlanceModifier.height(10.dp))
                    Text(
                        verse.en, maxLines = if (h >= 200.dp) 8 else 3,
                        style = style(MID, 12),
                        modifier = GlanceModifier.fillMaxWidth(),
                    )
                    Spacer(GlanceModifier.height(10.dp))
                    Reference(verse)
                }
            }
        }
    }
}

/** Prayer times only: next one named at the top, then the row. */
class TimesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val next = runCatching { Prayers.next(context) }.getOrNull()
        provideContent {
            val h = LocalSize.current.height
            Column(
                modifier = shell(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (next != null && h >= 100.dp) {
                    Text("NEXT  ${next.name.uppercase()}", style = style(GOLD, 10, FontWeight.Medium))
                    Text(Prayers.fmt(next.at), style = style(BRIGHT, 26, FontWeight.Bold))
                    Spacer(GlanceModifier.height(12.dp))
                }
                TimesRow(context, compact = h < 120.dp)
            }
        }
    }
}

class PrayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PrayerWidget()
}

class VerseWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = VerseWidget()
}

class TimesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimesWidget()
}
