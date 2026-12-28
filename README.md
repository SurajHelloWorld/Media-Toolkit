# Media Toolkit 0.5 alpha

Android is the only app target. The minimum supported version is Android 10. The app runs offline and saves checked copies under Downloads / Media Toolkit. Select locally available files in Android's document picker. A third-party cloud provider may require its own network connection. This is a developer-signed test build. Do not distribute through a store without release testing and licensing review.

## Build

To build the Android APK, open the project in Android Studio or run Gradle with JDK 21, Android SDK Platform 37.0, Build Tools 36.0.0, Platform Tools, NDK r28c (28.2.13676358) and ANDROID_HOME set. The wrapper pins Gradle 9.9.4. Build dependencies need network access on first setup. This has no effect on installed offline processing.

    ./gradlew assembleDebug testDebugUnitTest lintDebug
    adb install -r app/build/outputs/apk/debug/app-debug.apk

Source includes prebuilt FFmpeg, FFprobe and LibRaw workers. To rebuild the bundled Android native workers from an x86-64 Linux build machine, use bash, gcc, GNU make, pkg-config, curl, tar, xz-utils and the NDK. Start in a new checkout. The four exact source archives are in native/archives. The scripts verify SHA-256 before unpacking. A missing source archive is fetched on the build machine.

    export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
    bash native/build.sh arm64-v8a
    bash native/build.sh x86_64
    ./gradlew assembleDebug

Use a test device with a matching ABI. Rebuilding with another signing key requires uninstalling the existing debug build, which clears private data. No signing keys are included.

## Try it

1. Choose a local JPEG → Target size → 50 KB → Exact → preview. Zoom by tapping the comparison. Export and check 50,000 bytes. At most keeps an eligible smaller original. Optional resizing tries widths of 90%, 75% and 50% only after full-size failure. The first file's staged candidate is reused and each remaining file is checked separately. JPEG and PNG support validated non-rendering padding, up to 1 MB for outputs up to 12 MB. Other formats require natural matches.
2. Select a JPEG → Lossless JPEG recompression → export. The app checks byte-identical reconstruction. Choose that JXL → Reconstruct JPEG. Ordinary pixel-encoded JXL files may lack reconstruction data.
3. Pick a supported camera original → Convert image. Select white balance and exposure, then use Advanced for highlight blending and demosaicing. A half-size sensor development supplies the preview. Choose PNG 16 or TIFF 16 for a 16-bit output. The original stays untouched.
4. Choose **Encode audio** for AAC, FLAC or Ogg Vorbis or **Decode to PCM** for WAV or Wave64. Confirm the output codec, rate and channels in Jobs. Use **Compress video** for H.264 or HEVC MP4 and play back the result.
5. Settings → Advanced → Hardware capabilities reads Android codec information on demand. Expand a row to inspect platform-reported limits. Set the preferred strategy before choosing files or override it in Advanced. Compare the completed job's codec names with the device listing.
6. Check Jobs for cancellation, retry from the original, sharing and history. Interrupting a job can leave an unpublished MediaStore row until Android expires it. Review the finished copy before deleting any original.

## Device decoder diagnostics

See [Android video decoder compatibility](DECODERS.md) for vendor references and the on-device test procedure. Video export offers device-supported HEVC in Advanced alongside H.264.

## Audio and video

Choose **Encode audio** for AAC, FLAC or Ogg Vorbis. Choose **Decode to PCM** for uncompressed WAV or Wave64 at the original sample rate and channel count. **Compress video** exports H.264 or HEVC in MP4.

## Metadata retention

Import reads the source without rewriting it. JPEG and PNG exports retain supported descriptive, camera, capture-date and GPS EXIF tags by default. Rotation and dimensions reflect the exported pixels. For JPEG and PNG target-size jobs, retained tags count toward the final byte total. Use Advanced to remove source EXIF if you do not want location information in the export.

Audio exports copy descriptive stream and container tags where the output format supports them. MP4 video exports restore readable container tags in a packet-copy pass after encoding. Job results report the number of tags verified and list differences detected for the tags considered. This feature does not transfer album artwork, subtitles, chapters, embedded thumbnails, maker notes, XMP or ICC profiles. HEIC, JPEG XL pixel encoding, JP2 and the native 16-bit output paths cannot currently copy source EXIF. Reversible JPEG recompression and reconstruction retain the original JPEG bytes.

## Coverage

See [requirements and release status](REQUIREMENTS.md) for the scope. The native codec workers are separate from the Android UI and deployment code to make future ports easier.

## Validation

Run the Android Gradle tests and lint checks above. Test playback, hardware codec selection, rotating the device, large text, offline file providers and background exports on physical Android devices. The verification directory includes build reports and synthetic media checks used during Android development.
