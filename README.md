# getayah

Offline Android app (Kotlin, Jetpack Compose) that shows a Quran verse every hour plus the five daily prayer times.
Current state: **lock-screen test build** - tries three methods (notification, lock-screen wallpaper via WallpaperManager FLAG_LOCK, Glance widget) to see which one ColorOS accepts.

- Fully offline: Arabic (Tanzil Uthmani) + Saheeh International English, bundled as gzipped TSV (~0.6 MB).
- Prayer times: Adhan library from GPS coordinates, per-prayer offsets, manual times option.
- Hourly exact alarms, rescheduled on boot.

Quran text: Tanzil Project (https://tanzil.net), text unchanged, used under the Tanzil terms.

Download the APK from the Releases page.

## Translations

The app bundles the Arabic (Tanzil, Uthmani) and the Saheeh International English translation.

Mufti Taqi Usmani's translation is under copyright and is **not** included in this repository or in
the released APK. The app can download it once onto your own device from the quran.com API
(translation id 84), after which it works offline. Copies of that translation circulating on file
sharing sites carry no licence, so they are not used here.
