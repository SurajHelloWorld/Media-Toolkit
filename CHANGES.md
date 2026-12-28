# 0.2 engineering notes

The original APK used ImageDecoder and Media3. The host FFmpeg build had no Android binary, JPEG 2000, Vorbis encoder or high-resolution PCM suite. Keep Compose, the existing queue, private staging and MediaStore publication. Add a bounded local native worker for missing formats. Use system video codecs for device selection. Do not infer camera support from extensions. Keep metadata loss and precision changes visible. Android 10 remains the minimum.

## Status by format

This matrix describes implemented paths. No physical Android device was available. Successful import is determined by actual decoding or probing. Merely matching an extension never qualifies an export.

| Image | Read and preview | Write | Limits |
|---|---|---|---|
| JPEG | Android ImageDecoder | Android JPEG | Quality search, COM padding, EXIF orientation applied by Android. Metadata stripped on re-encode. |
| PNG | Android including alpha | Android 8-bit, FFmpeg 16-bit from native sources | Private ancillary padding on ordinary PNG. 16-bit path needs a natural match. |
| WebP / AVIF | Still image when supported by Android | No | No animated output. |
| HEIC / HEIF | Device decoder | AndroidX HEIF Writer 1.2.0 where supported | Primary SDR image only. Lossy quality search. No promised alpha, sequence, gain maps, HDR or auxiliary preservation. |
| JPEG XL | jxl-coder 2.6.1 | Lossy quality or lossless bitmap encoding with effort | Separate JPEG recompression and reconstruction. Recompression verifies bytes before saving. Pixel mode does not preserve the original JPEG bitstream. No progressive or animated export. Input cap applies. |
| JPEG 2000 | FFmpeg decodes supported JP2 and raw codestreams | Reversible transform on 8-bit RGB using FFmpeg | No guaranteed JPX extensions, layered tuning or JP2 alpha export. A reversible transform cannot undo prior conversion. |
| TIFF | FFmpeg primary still | RGB/RGBA 16-bit from native sources | No multipage export. |
| DNG, CR2, CR3, NEF, NRW, ARW, SR2, SRF, RAF, RW2, ORF, PEF, SRW, 3FR, FFF | LibRaw probes each file and develops supported sensor data | Rendered copies only | Camera and compression support depend on LibRaw. Camera/auto white balance, exposure, AHD or linear and highlight blending. No proprietary RAW writing or DNG synthesis. |

High-precision native sources are TIFF, JPEG 2000 and supported camera RAW. Native development uses a 16-bit TIFF intermediate, with full-resolution export and half-size preview. Android bitmap paths use SDR. The app warns that auxiliary information, other frames, location, tags, profiles and precision may be lost. No full ICC pipeline, lens profiles, selective metadata editor, per-frame animation editor, noise reduction or reusable RAW preset store. Exact targets outside JPEG and PNG need a natural match. The user can opt into proportional shrinking on common bitmap outputs. Batch targets share one number and are evaluated independently.

| Audio | Read | Write / copy |
|---|---|---|
| WAV, WAVE, RF64 | FFmpeg-supported PCM | U8, S16, S24, S32, F32 or F64 little endian, RF64 auto. Matching PCM can copy. |
| Wave64 | FFmpeg | Same PCM choices |
| Ogg / OGA | Vorbis and Opus in the selected build | libvorbis quality VBR 0–10. First audio stream only. |
| FLAC | FFmpeg | 16 or 24-bit selection |
| AAC, M4A, MP4 | AAC and compatible demuxed tracks | AAC bitrate selection or AAC packet copy |
| MP3, AIFF, MKV, WebM, MOV, AVI | Compatible streams recognized by the Android picker/probe and selected FFmpeg build | Use another enabled output. No MP3, AIFF or Opus encoder. |

Sample rate defaults to source. Select 8,000–384,000 Hz in Advanced where the encoder accepts it. WAV can apply triangular dither to U8/S16 conversions. Channel count is checked, with no custom layout mapper. Basic tag mapping depends on each container. No full BWF editor, noise shaping, artwork retention guarantee, managed Vorbis bitrate, chained stream editor or sample-by-sample comparison inside the app. Inspect outputs before archiving.

| Video | Decode / encode availability | Export |
|---|---|---|
| AVC, HEVC, AV1, VP8, VP9, MPEG-2, MPEG-4 and other reported types | Enumerate each Android implementation independently by direction. Hardware and software depend on the device. | H.264 MP4 via Media3. H.264 mute can use FFmpeg packet copy. Other encoders listed in Settings are device information only. |

Automatic prioritizes hardware, allowing mixed paths. On eligible codec errors it retries once using software. Strict modes filter both selectors. Maximum quality prefers software at the selected rate, without a measured quality ranking. Media3 performs initialization during the actual job. This is not a benchmark or a guarantee for an advertised profile. Thermal admission check before video start, one heavy export at a time, process-local capability cache. No independent per-stage overrides, battery policy, complete HDR verification, throughput estimates, continuous thermal monitoring or desktop hardware adapters yet. No FFmpeg software AVC encoder is bundled. A device without an appropriate software codec can reject a strict software job.

## Decisions and release gates

- Keep one typed job and the existing serial foreground service. The app stages local files under generated names, uses argument arrays without a shell, then verifies before publication. FFmpeg is built with network disabled and only the file protocol. Its workers run as extracted package executables in the app sandbox. This uses additional temporary space and duplicates some FFmpeg code across tools. A direct libav adapter could reduce both. Workers are separate from Media3 hardware codecs.
- FFmpeg 9.1 LGPL profile, Xiph libogg 1.3.6 and libvorbis 1.3.7, LibRaw 0.21.4 under the LGPL option. Separate source archives, notices and rebuild scripts are included. AndroidX Media3 1.11.2 and HEIF Writer 1.2.0 use device media APIs. jxl-coder 2.6.1 supplies libjxl, CMS, threads and Brotli binaries. Exact bundled sublibrary revisions and their security provenance require release review.
- FFmpeg covers JPEG 2000 and resampling, avoiding separate OpenJPEG and soxr builds. Device HEIF reduces package size but limits features. Little CMS, Lensfun and Exiv2 were deferred pending profile data, license and footprint review. LibRaw excludes the optional external JPEG, Jasper, OpenMP and LCMS paths. No blanket promise of camera support.
- Review FFmpeg security updates, third-party notices, patents including HEVC, AVC and AAC, Play foreground-service policy, ABI packaging and replaceability before public release. This alpha does not establish legal clearance. See https://ffmpeg.org/legal.html and https://www.libraw.org/about.
- Physical startup time, idle/peak memory, battery, heat, hardware fallback and comparative speed are unmeasured. Host fixtures include startup, probe and verification overhead under variable build load. Do not interpret them as phone performance.

## Validation environment

Debug assembly, Android lint and Robolectric used the local Gradle 9.4.1 distribution with Android Gradle Plugin 9.2.1, Kotlin 2.3.21, JDK 21, compile/target 37 and minimum 29. Project configuration was also checked with the updated Gradle 9.9.4 distribution pinned by the wrapper. The wrapper ZIP checksum is pinned. The Gradle 10 deprecation summary and a test-manifest merger message about removing network-state permission are separate from Android lint. The main application explicitly removes the permission brought in by Media3.

The Linux comparisons used FFmpeg 7.1.5, libjxl tools 0.11.2 and the same LibRaw 0.21.4 helper source compiled for Linux. The Android version includes FFmpeg 9.1. See verification/host-fixtures.txt for individual measurements, verification/size.txt for package and native sizes, and the test XML for exact unit test names. No physical device or full Android emulator measurements are included.
