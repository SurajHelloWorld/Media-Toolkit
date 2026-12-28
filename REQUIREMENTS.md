# Media Toolkit release scope

The current phase focuses on offline audio codecs, video compression and the existing image toolkit.

| Area | Current scope |
|---|---|
| Audio encode | AAC, FLAC and Ogg Vorbis. Select codec-specific bitrate, quality or bit depth. The source sample rate is retained unless the user requests a different encoder sample rate. |
| Audio decode | Decode the primary audio track to PCM WAV or Wave64. Select the sample format. The source sample rate and channel count are checked on export. WAV uses RF64 automatically for large outputs. |
| Video compression | H.264 and HEVC MP4 on supported devices, with bitrate presets, format verification, decoder diagnostics and hardware/software routing. |
| Images | Conversion, target byte size, crop, rotation, mirror, percentage resize and encoded previews. The JPEG XL, HEIF, RAW, 16-bit and JPEG 2000 paths retain their existing format and device limitations. |
| Shared workflow | Offline batch jobs, source preservation, cancellation, retry, history and verified exports. |

Audio trim, gain, channel remix and tag editing are outside this release. Video trim, resize, rotation, frame-rate edits, frame export, extraction and muting are outside the new-job workflow. Previously saved extraction and mute jobs from Alpha 0.3 retain their original operation.

See [decoder diagnostics](DECODERS.md) for the hardware checks and [the build guide](README.md) for validation. Physical device codec and provider qualification remains pending.
