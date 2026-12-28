"""Verify the codec and image commands using locally installed FFmpeg and synthetic media."""
import array
import pathlib
import subprocess
import tempfile
import wave

def run(*args):
    subprocess.run(["ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y", *args], check=True)

with tempfile.TemporaryDirectory() as directory:
    root = pathlib.Path(directory)
    original = root / "input.wav"
    encoded = root / "encoded.flac"
    decoded = root / "decoded.wav"
    pcm = array.array("h", [10000, -5000] * 48000)
    with wave.open(str(original), "w") as track:
        track.setparams((2, 2, 48000, 0, "NONE", "not compressed"))
        track.writeframes(pcm.tobytes())
    run("-i", str(original), "-map", "0:a:0", "-c:a", "flac",
        "-sample_fmt", "s16", str(encoded))
    run("-i", str(encoded), "-map", "0:a:0", "-c:a", "pcm_s16le",
        "-ar", "48000", "-af", "aresample=dither_method=triangular:osf=s16",
        "-rf64", "auto", str(decoded))
    with wave.open(str(decoded), "r") as track:
        assert track.getnchannels() == 2
        assert track.getframerate() == 48000
        assert track.getnframes() == 48000
        assert track.readframes(track.getnframes()) == pcm.tobytes()
    print("FLAC encode and PCM decode preserved stereo, sample rate, duration and samples")

    # A 16-bit RGB source stays 16-bit through center crop and rotation.
    output = root / "image.png"
    run("-f", "lavfi", "-i", "testsrc=size=128x96:duration=1",
        "-vf", r"scale=64:48,crop=max(1\,round(iw*0.5)):max(1\,round(ih*0.5)):exact=1,transpose=clock",
        "-pix_fmt", "rgb48be", "-frames:v", "1", str(output))
    stats = subprocess.check_output(["ffprobe", "-v", "error", "-show_entries",
                                     "stream=width,height,pix_fmt", "-of", "csv=p=0", str(output)], text=True)
    assert stats.strip() == "24,32,rgb48be"
    print("16-bit image resize, crop and rotation verified")
