# Tiny Markdown Widget

A very small Android widget that renders a local Markdown file.

<img width="300" alt="screenshot" src="./fastlane/metadata/android/en-US/images/phoneScreenshots/1.png">

## Features

- It's tiny (the signed APK size is less than 100 kB).
- Supports CommonMark Markdown, plus strikethrough, task lists and tables.
- Reload button in the widget.
- Configurable: font size, text color, background color and opacity,
  show/hide file name.
- Widgets can be resized down to 2×1 cells (longer content is simply clipped).

The reload and settings buttons live in the widget header. They are hidden when
"Show file name" is disabled or the widget is only one row tall; in that case,
tap the widget to open the settings.

## Not supported

- Edit displayed files
- Toggle checkboxes/tasks (they are displayed as ☐/☑)
- Follow links (links are styled but not clickable)
- Images (alt text is shown instead)
- Scrolling

## How to use

- Install the app: Manually (via `adb`) or from [Google Play](https://play.google.com/store/apps/details?id=com.goodtemperapps.tinymarkdownwidget).
- Long-tap the home-screen background and select "Widgets".
- Search and select "Tiny Markdown Widget".
- Tap "Add to home screen".
- Select the file you want to display.
- Tap "Save and reload".
- Tap "Done".
- Optional: Long-tap and select "Resize".

These steps might vary depending on your Android version and device
manufacturer.

## How to uninstall

Tiny Markdown Widget has no app icon in the app drawer. Uninstall it from
Settings → Apps → See all apps → Tiny Markdown Widget → Uninstall.

Depending on your launcher, long-press the widget and choose "Widget info"
or "App info" to get there as well.

## Building

The project uses the Gradle wrapper. `ANDROID_HOME`/`ANDROID_SDK_ROOT` must point
to an installed Android SDK with API 36 (alternatively provide `local.properties`
with `sdk.dir=...`).

```sh
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release-unsigned.apk`.

The AAB file for Google Play, signed with my upload key, can be built with:

```sh
./gradlew clean bundlePlay
```

This build reads certain values from the environment (`PLAY_UPLOAD_*`).

The AAB is written to `app/build/outputs/bundle/play/app-play.aab`.

## Motivation/Other widgets

I was looking for a small open-source widget that can display the content of a
text or Markdown file.

The best widget I could find was
[Tiim/Android-Markdown-Widget](https://github.com/Tiim/Android-Markdown-Widget).
It works, but it doesn't fulfill these requirements:

- Given how little it does, it should be small. _Android-Markdown-Widget_'s APK is
  huge, about 18 MB. That's roughly 200× the size of Tiny Markdown Widget.
- It should be configurable: font size, text color, background color, background
  opacity.
- I want a reload button.

## License

Tiny Markdown Widget is free software, licensed under the GNU General
Public License version 3 or (at your option) any later version. See
[LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
