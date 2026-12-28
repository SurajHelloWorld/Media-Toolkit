# Media Toolkit • Android developer preview

Open the folder containing settings.gradle in Android Studio. Use JDK 21, Android SDK 36, Build Tools 35.0.0 and the included Gradle 8.13 wrapper. Install the SDK packages through Android Studio and set your SDK path there or via ANDROID_HOME.

    ./gradlew assembleDebug testDebugUnitTest lintDebug
    adb install -r app/build/outputs/apk/debug/app-debug.apk

The first build downloads build dependencies. The installed app operates offline on Android 10 (API 29) or later. This is a debug build signed with a development key. A newly built debug APK with a different signing key requires uninstalling the old one first, which clears private settings and history.

## Try it

1. On Tools, choose a local JPEG. Tap Target size, select 50 KB and preview. Check actual bytes and any padding, then export. The first image uses the staged preview. Remaining batch members are encoded separately. If Exact is impossible, select At most or change the target.
2. Select a local FLAC or MP4. Choose an operation and bitrate. Media3 uses installed Android codecs with encoder fallback disabled. Keep the app visible when starting an export. Allow notifications for progress if desired.
3. Open Jobs to cancel, retry or share. Completed files are in Downloads / Media Toolkit. Retry starts from the source. If its provider grant expired, pick it again.

## Implementation

Kotlin, Compose Material 3, edge-to-edge activity, responsive bottom navigation / rail, lifecycle-aware state collection, retained editor ViewModel and a sequential foreground service. The app uses the system document picker, read grants and MediaStore pending writes. App-private preferences keep recent jobs. The app has no network permission. Cloud-backed picker providers can require their own connection.

ImageDecoder and Bitmap perform still-image work. Image output is decoded, checked for width and copied with SHA-256 readback verification. Target size uses decimal units. At most preserves qualifying originals. Exact may insert JPEG COM segments or an ancillary PNG chunk. The app checks decoded pixel equality on padded candidates. Padding is limited to one million bytes and a 12 MB final size. Larger natural matches can pass up to 50 MB. Memory limits depend on the device. Try resizing first for large images. JPEG loses quality and re-encoding removes original metadata. PNG compression does not reduce dimensions automatically.

Media3 Transformer writes AAC in MP4 audio, or H.264 video in MP4. Checks cover tracks, a sample and destination byte integrity, not full playback. File size estimates assume constant average rate. Input support and actual bitrates depend on the device. An interrupted process may leave an unpublished pending row until Android expires it. Avoid deleting source files before checking results.

## Scope and device QA

This preview uses Android codecs. The proposed C++ FFmpeg backend, full waveform and timeline editors, configurable destinations, advanced stream mapping, custom presets, and full accessibility, performance and release qualification remain future work. The command view is illustrative only. The app never launches a shell.

Before public distribution test physical devices, clean install in airplane mode, local and removable storage, rotation, background limits, cancellation, interruptions, low space, large photos, TalkBack, 200% font scaling, SDR/HDR sources, codec compatibility and final playback. Use a production signing key and review dependency notices and codec rights before publishing.

## Google references

- https://developer.android.com/topic/architecture/recommendations
- https://developer.android.com/develop/ui/compose/layouts/adaptive/build-adaptive-navigation
- https://developer.android.com/develop/ui/compose/system/insets
- https://developer.android.com/media/media3/transformer
- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://developer.android.com/training/data-storage/shared/media
