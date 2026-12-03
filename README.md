# ChronoMorph Wp

ChronoMorph Wp is an ad-free, dark-first Android live wallpaper studio. The Android project includes a native editor, local media playlist, reorder controls, rotation timers, color controls, captions, and a live wallpaper renderer.

## Glitch effect

The editor's collapsible **GLITCH EFFECT** panel enables animated RGB scan bands and provides an intensity slider with an updating preview. The effect is drawn as a translucent overlay over rendered image/GIF frames; it does not modify, re-encode, or replace the source media. This preserves the original selected file. Video playback currently uses Android's native surface player and does not receive the glitch overlay yet.

The overlay is a display effect, not a way to increase the source file's resolution or fidelity. Effects may intentionally change the appearance while active; turning the effect off returns to unfiltered source rendering.

## Build and run

Open this repository in Android Studio with Android SDK 35 installed, sync Gradle, then run the `app` configuration on Android 6.0 or later. To install as a wallpaper, add media, tap **Set wallpaper**, and confirm Android's wallpaper preview. Android Studio can generate a signed App Bundle from **Build → Generate Signed Bundle / APK** when ready to publish.

No ads SDK, analytics SDK, or network permission is included. Media access uses Android's system document picker and persisted URI grants; the app does not upload selected media.

## Current implementation boundaries

This is an early release foundation. Images and GIFs render on the wallpaper surface and can receive saturation, hue, overlay, caption, and glitch treatments. Videos loop silently using Android's native player; the glitch overlay and some image effects do not yet apply to video. The editor preview shows the first playlist item. Advanced collage layouts, freeform editing, expanded text styles/animations, keyframe timeline, gradient masks, folder scheduling, broader transition library, full video effect pipeline, and automated device tests remain future work. Validate formats, lifecycle, visual quality, and performance on target devices before a Play Store release.

## Project

- `app/src/main/java/com/chronomorph/wp/MainActivity.kt` — editor and media playlist
- `app/src/main/java/com/chronomorph/wp/ChronoWallpaperService.kt` — wallpaper renderer/service
- `app/src/main/java/com/chronomorph/wp/GlitchEffect.kt` — non-destructive glitch overlay and preview
- `app/src/main/res/drawable/ic_chronomorph.xml` — original vector app icon
