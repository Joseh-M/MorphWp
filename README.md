# ChronoMorph Wp

ChronoMorph Wp is an ad-free, dark-first Android live wallpaper studio. This repository now contains a native Android project and an initial working foundation: a live preview, persisted media playlist, reorder/remove controls, document-picker imports, rotation timers (starting at 1 second, with seconds/hours/days/weeks), image/GIF/video wallpaper playback, image color controls, a caption overlay, and a crossfade-duration setting.

## Build and run

Open this repository in Android Studio (current stable version with Android SDK 35 installed), allow Gradle sync, then run the `app` configuration on Android 6.0 or later. To install as a wallpaper, add media, tap **Set wallpaper**, and confirm Android's wallpaper preview. Android Studio can generate a signed App Bundle from **Build → Generate Signed Bundle / APK** when you're ready to publish.

No ads SDK, analytics SDK, or network permission is included. Media access uses Android's system document picker and persisted URI grants; the app does not copy selected files to a server.

## Current implementation boundaries

This is a first release foundation, not yet the complete feature set in the product brief. Video files loop as a live wallpaper and are muted by default; the audio preference is reserved but has not yet been surfaced in the editor. GIFs and images render on the wallpaper surface. The editor currently previews the first playlist item; some device document providers do not supply a thumbnail that `ImageView` can display. The wallpaper currently uses crop-to-fill, with saturation, hue, and a tint overlay; the transition slider is persisted, but the live service does not yet crossfade between media.

The requested collage builder and 30 layouts, freeform editing, 30 text styles, ~50 text animations, draggable keyframe timeline, animated text, gradient masks, per-element keyframes, folders/schedules, alternate themes (including Matrix), button-opacity behavior, resizing controls, expanded transition library, audio controls, accessibility review, and automated device tests remain follow-up work. They are intentionally called out rather than represented as finished features. Before Play Store release, validate the media formats and service lifecycle on target devices, add those editor capabilities and tests, provide store listing/privacy materials, and create a signed release bundle.

## Project

- `app/src/main/java/com/chronomorph/wp/MainActivity.kt` — editor and media playlist
- `app/src/main/java/com/chronomorph/wp/ChronoWallpaperService.kt` — wallpaper renderer/service
- `app/src/main/res/drawable/ic_chronomorph.xml` — original vector app icon
