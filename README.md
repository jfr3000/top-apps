# Top Apps

A personal Android home screen widget that shows your most-used apps as an icon grid
(Kotlin, Jetpack Glance widget, Compose settings screen). minSdk 33, target/compile SDK 37.

## Build

Requirements: JDK 17+ and the Android SDK (platform `android-37.0`). Android Studio is not needed;
its bundled JDK works fine if you have it.

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"   # any JDK 17+
export ANDROID_HOME="$HOME/Library/Android/sdk"
# one-time, if the platform is missing:
$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager "platforms;android-37.0"

echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

## Install

USB debugging (Developer options) or Wireless debugging:

```bash
$ANDROID_HOME/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or copy the APK to the phone (Drive, AirDrop-alternative, USB file transfer), open it, and allow
"install unknown apps" for the app you opened it from.

## Set up

1. Open **Top Apps**, tap **Grant usage access**, enable it for Top Apps, go back.
2. Long-press the Nova home screen > Widgets > **Top Apps** and drop it (default 5x2).
   Resize it: the number of columns and rows that fit determines how many icons show.
3. In Nova, turn off the grid's own background/shadow if you want, the widget is transparent.
4. Optional: pin apps, exclude apps, change the window, labels and icon size in the app. Changes apply to the widget immediately.

## How it works

- **Ranking** (`Ranking.kt`): foreground minutes and launch count from `UsageStatsManager.queryEvents`
  over the chosen window. `score = minutes * WEIGHT_MINUTES + launches * WEIGHT_LAUNCHES`; edit
  `RankingConfig` to tweak. Ties go to the most recently used app.
- **Stable order**: the previous order is kept unless an app beats its neighbour by
  `MOVE_MARGIN_RATIO` (25%) plus `MOVE_MARGIN_ABS`, so icons don't shuffle on every refresh.
- **Excluded by default**: this app, every installed launcher, Settings, System UI and anything
  without a launcher activity. Add your own on top in the app. Pinned apps always come first, in the
  order you pinned them, even if excluded or unused.
- **Refresh**: WorkManager every 30 min (`Scheduling.REFRESH_INTERVAL_MIN`), whenever you open the
  settings screen, on "Refresh now", and on unlock *if the app process happens to be alive*.
  Android doesn't allow unlock broadcasts in the manifest, and a foreground service just for that
  would cost battery, so unlock refresh is best effort.
- **Widget rendering**: each cell (icon plus label with a soft shadow) is drawn into one bitmap at
  exactly its on-screen pixel size, which keeps RemoteViews well under size limits. Taps fire an
  explicit-component launcher intent through the launcher-granted PendingIntent, which is allowed
  on Android 14+.

## Known limits

- Android keeps detailed usage events for only about a week, so the 14-day option may effectively cover less.
- Icons use the system adaptive icon mask, not the monochrome themed variant.
- Without usage access the widget shows "Tap to grant usage access".
