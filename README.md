# Top Apps

A home screen widget for Android that shows your most-used apps as an icon grid: the
"frequently used" row from the Pixel Launcher, for launchers that do not have one (Nova,
Lawnchair, ...). English and German.

- Ranks apps by foreground time and launch count over the last 1, 7 or 14 days.
- Resize the widget; the columns and rows that fit decide how many icons show.
- Pin apps to fixed slots, exclude apps you do not want, stability of the order, labels on or off, icon size.
- Refreshes every 30 minutes and whenever you open the app.

## Privacy

The widget needs the **usage access** permission to read how often apps were used. Everything
stays on the phone: the app has no internet permission, no analytics and no ads. The ranking is
stored in the app's private storage only.

## Install

Download the latest `.apk` from the GitHub releases page, open it on the phone and
allow installing from that source when asked. For automatic updates, add this repository's URL
to [Obtainium](https://github.com/ImranR98/Obtainium); it installs every new release. Then:

1. Open **Top Apps**, tap **Grant usage access**, enable it for Top Apps, go back.
2. Long-press the home screen > Widgets > **Top Apps** and drop it (default 5x2). Resize it to
   change how many icons fit.
3. Optional: pin apps, exclude apps, change the window, labels and icon size in the app. Changes
   apply to the widget immediately.

Requires Android 13 or newer.

## Build

The app is written in Kotlin. The widget is built with Jetpack Glance, Google's framework for
home screen widgets, and the settings screen with Jetpack Compose, Google's framework for app
screens.

Requirements: JDK 17+ and the Android SDK with platform `android-37.0`. Android Studio is not
needed; its bundled JDK works fine if you have it.

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"   # any JDK 17+
export ANDROID_HOME="$HOME/Library/Android/sdk"
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`. Install it with
`$ANDROID_HOME/platform-tools/adb install -r <apk>`. For a quick test without the system
settings screen, usage access can also be granted with
`adb shell appops set io.github.jfr3000.topapps GET_USAGE_STATS allow`.

## Release

Release builds are minified with R8 and signed with a key that is not in the repo. Put a
`keystore.properties` at the repo root (gitignored):

```
storeFile=/absolute/path/to/release.jks
storePassword=...
keyAlias=topapps
keyPassword=...
```

Then bump `versionCode` and `versionName` in `app/build.gradle.kts`, add a changelog entry in
`CHANGELOG.md` and `fastlane/metadata/android/*/changelogs/<versionCode>.txt`, and run:

```bash
./gradlew assembleRelease
```

The signed APK is `app/build/outputs/apk/release/app-release.apk`. Attach it to a GitHub release
tagged `v<versionName>`. The `fastlane/metadata` folder is the F-Droid and IzzyOnDroid listing.

## How it works

- **Ranking** (`Ranking.kt`): foreground minutes and launch count from `UsageStatsManager.queryEvents`
  over the chosen window. `score = minutes * WEIGHT_MINUTES + launches * WEIGHT_LAUNCHES`; edit
  `RankingConfig` to tweak. Ties go to the most recently used app.
- **Stable order**: the previous order is kept unless an app beats its neighbour by a margin, so
  icons don't shuffle on every refresh. The **Stability** setting picks the margin (`Stability` in
  `Ranking.kt`): low 15% + 2, medium 40% + 6 (default), high 80% + 12 score points.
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
- **Languages**: all UI text lives in `res/values/strings.xml` (English) and `res/values-de/strings.xml`
  (German). Add a `values-<lang>` folder for another language; translations are very welcome as pull
  requests.

## License

MIT, see `LICENSE`.
