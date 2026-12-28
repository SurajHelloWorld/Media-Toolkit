# Media Toolkit 1.1

This Android app works exclusively with photos and still images. The minimum supported version is Android 10. The app runs offline and saves checked copies under Downloads / Media Toolkit. Select locally available files in Android's document picker. A third-party cloud provider may require its own network connection. The sideload APK uses the release build type signed with the existing development certificate for upgrades. The unsigned release variant can be built with assembleRelease and signed with your own key. Do not distribute through a store without release testing and licensing review.

<img src="verification/home.png" width="240" alt="Photo tools in light mode"> <img src="verification/night.png" width="240" alt="Photo tools in dark mode"> <img src="verification/compare.png" width="240" alt="Target size and comparison slider">

## Batch conversion and small files

Choose **Batch convert**, long-press the first photo in Files and select the others. Choose one output format for all photos. Use **Add photos** to expand the selection. JPEG fills transparent areas with white. Choose PNG to keep transparency.

For a per-photo size limit, choose **Target size** and select several images. Choose JPEG for photos and tap **25 KB** for exactly 25,000 bytes per photo. Use **At most** if smaller files are acceptable. The preview shows the first image. Each export is checked separately.

The JPEG search tries different dimensions and encoder quality levels. It compares decoded samples with the edited source using local luminance similarity and color error. This estimates visual quality at preview size. Small targets can still lose fine detail. PNG uses the largest tested dimensions that fit. Retained EXIF counts toward the limit and can prevent a match.

## GitHub Actions

Pushes to main and pull requests run Android tests and lint, then build debug and unsigned release APKs. To run the workflow manually, select **Actions → Android build → Run workflow**. The run summary includes the APKs, screenshots and test reports.

Use the debug artifact for fresh test installations. GitHub runners generate temporary debug keys, so these APKs cannot update an installed copy signed with another key. For upgrades from the original 0.6 distribution use the matching signed 1.1 release APK. The signing key stays outside the repository. The release artifact from Actions needs signing before installation.

## Build

To build the Android APK, open the project in Android Studio or run Gradle with JDK 21, Android SDK Platform 37.0, Build Tools 36.0.0, Platform Tools, NDK r28c (28.2.13676358) and ANDROID_HOME set. The wrapper pins Gradle 9.4.1. Build dependencies need network access on first setup. This has no effect on installed offline processing.

    ./gradlew assembleDebug testDebugUnitTest lintDebug
    adb install -r app/build/outputs/apk/debug/app-debug.apk

Source includes prebuilt FFmpeg, FFprobe and LibRaw workers. To rebuild the bundled Android native workers from an x86-64 Linux build machine, use bash, gcc, GNU make, pkg-config, curl, tar, xz-utils and the NDK. Start in a new checkout. The two exact source archives are in native/archives. The scripts verify SHA-256 before unpacking. A missing source archive is fetched on the build machine.

    export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
    bash native/build.sh arm64-v8a
    bash native/build.sh x86_64
    ./gradlew assembleDebug

Use a test device with a matching ABI. Rebuilding with another signing key requires uninstalling the existing debug build, which clears private data. No signing keys are included.

## Try it

1. Choose a local JPEG → Target size → 50 KB → Exact → preview. Double-tap or pinch to zoom, pan when enlarged and drag the comparison slider. Export and check 50,000 bytes. At most keeps an eligible smaller original. Choose the 25 KB preset for 25,000 bytes with automatic resizing. JPEG and PNG adapt the width based on measured sizes, including widths below 50%. Other formats use PNG when you select the 25 KB preset. The first file's staged candidate is reused and each remaining file is checked separately. JPEG and PNG support validated non-rendering padding, up to 1 MB for outputs up to 12 MB. Other formats require natural matches.
2. Select a JPEG → Recompress JPEG → export. The app checks byte-identical reconstruction. Choose that JXL → Restore JPEG. Ordinary pixel-encoded JXL files may lack reconstruction data.
3. Pick a supported camera original → Convert & compress. Select white balance and exposure, then use Advanced for highlight blending and demosaicing. A half-size sensor development supplies the preview. Choose PNG 16 or TIFF 16 for a 16-bit output. The original stays untouched.
4. Check Jobs for cancellation, retry from the original, sharing and history. Interrupting a job can leave an unpublished MediaStore row until Android expires it. Review the finished copy before deleting any original.

## Metadata retention

Import reads the source without rewriting it. JPEG and PNG exports retain supported descriptive, camera, capture-date and GPS EXIF tags by default. Rotation and dimensions reflect the exported pixels. For JPEG and PNG target-size jobs, retained tags count toward the final byte total. Use Advanced to remove source EXIF if you do not want location information in the export.

Job results report the number of tags verified and list differences detected for the tags considered. This feature does not transfer embedded thumbnails, maker notes, XMP or ICC profiles. HEIC, JPEG XL pixel encoding, JP2 and the native 16-bit output paths cannot currently copy source EXIF. Reversible JPEG recompression and reconstruction retain the original JPEG bytes.

## Coverage

See [requirements and release status](REQUIREMENTS.md) for the scope. The native codec workers are separate from the Android UI and deployment code to make future ports easier.

## Validation

Run the Android Gradle tests and lint checks above. Test HEIC encoding, RAW development, rotating the device, large text, offline file providers and background exports on physical Android devices. The verification directory includes build reports and synthetic image checks used during Android development.
