# Media Toolkit 1.1

- Select **Batch convert** to convert several photos to one format. Add photos, review the list and remove duplicates before exporting. JPEG renders transparency on white.
- The **25 KB** preset enables automatic resizing and checks for exactly 25,000 bytes per photo. JPEG and PNG can shrink below half the original width.
- JPEG compares decoded candidates for detail and color. Eligible smaller originals can keep their pixels even in exact mode.

# Media Toolkit 1.0

Android 10 and newer, still photos only. The package identity, previous job records, theme preferences, native codecs and export destination are unchanged.

- Redesigned home, photo selector, editor, navigation, settings, export confirmation and history.
- Compare the original and a rendered preview with a movable split, pinch and pan. Double-tap to zoom. Previews use sampled images, so verify critical fine detail on the full output.
- Target size labels requested and measured values separately. JPEG and PNG targets on standard sources up to 12 megapixels refresh after 650 ms. Larger and specialized jobs use manual previews.
- New settings for black backgrounds, interface animations, haptics and removing EXIF by default. Search formats or inspect device-reported HEIC and HEVC encoder capabilities.
- Jobs display elapsed processing time, grouped statuses, file thumbnails where available, measured size differences, open and share actions, and technical details. The job timer starts when an export begins, excluding preview time. The image engines report stages rather than a continuous completion fraction.
- JPEG and PNG preserve supported EXIF by default. Reversible JPEG reconstruction preserves original bytes. Additional format limitations are listed in README.md.

The screenshots and tests use Robolectric with Android API 34. Physical device testing is still needed for hardware HEIC, platform file pickers, touch and haptic behavior, notifications and frame pacing.
