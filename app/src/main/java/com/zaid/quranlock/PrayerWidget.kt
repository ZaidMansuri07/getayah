package com.zaid.quranlock

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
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

class PrayerWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val verse = Quran.hourly(context)
        val times = Prayers.today(context)
        val next = Prayers.next(context)
        provideContent {
            Column(
                modifier = GlanceModifier.fillMaxSize().background(Color(0xFF0B1F2A)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    verse.ar,
                    maxLines = 3,
                    modifier = GlanceModifier.fillMaxWidth(),
                    style = TextStyle(color = ColorProvider(Color.White), fontSize = 16.sp, textAlign = TextAlign.Center)
                )
                Text(
                    "${verse.ref}  ${verse.en}",
                    maxLines = 2,
                    modifier = GlanceModifier.fillMaxWidth(),
                    style = TextStyle(color = ColorProvider(Color(0xFFB8C7CF)), fontSize = 10.sp, textAlign = TextAlign.Center)
                )
                Spacer(GlanceModifier.height(6.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    times.forEach { t ->
                        val hi = t.name == next.name
                        val col = if (hi) Color(0xFFE0B84C) else Color.White
                        Column(
                            modifier = GlanceModifier.defaultWeight(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(t.name, style = TextStyle(color = ColorProvider(col), fontSize = 9.sp))
                            Text(
                                Prayers.fmt(t.at).replace(" AM", "").replace(" PM", ""),
                                style = TextStyle(color = ColorProvider(col), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }
    }
}

class PrayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PrayerWidget()
}
