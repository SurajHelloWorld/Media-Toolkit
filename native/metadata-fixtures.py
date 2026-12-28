"""Linux round-trip checks for audio conversion and packet-copy tag restoration."""
import json
import subprocess
import tempfile
from pathlib import Path

def run(*args):
    subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", *map(str, args)], check=True)

def tags(path):
    output = subprocess.check_output(
        ["ffprobe", "-v", "error", "-show_entries", "format_tags:stream_tags", "-of", "json", str(path)]
    )
    data = json.loads(output)
    result = {}
    for stream in data.get("streams", []):
        result.update({k.lower(): v for k, v in stream.get("tags", {}).items()})
    result.update({k.lower(): v for k, v in data.get("format", {}).get("tags", {}).items()})
    return result

with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    source = root / "source.ogg"
    wav = root / "decoded.wav"
    audio = root / "encoded.flac"
    wanted = {"title": "Silent test track", "artist": "Metadata test", "comment": "Synthetic fixture"}
    cmd = [x for k, v in wanted.items() for x in ("-metadata", f"{k}={v}")]
    run("-f", "lavfi", "-i", "anullsrc=r=48000:cl=stereo", "-t", "1", "-c:a", "libvorbis", *cmd, source)
    assert all(tags(source).get(k) == v for k, v in wanted.items())
    for dest, codec in [(wav, "pcm_s16le"), (audio, "flac")]:
        run("-i", source, "-map", "0:a:0", "-c:a", codec, *cmd, dest)
        result = tags(dest)
        assert all(result.get(k) == v for k, v in wanted.items()), result
    print("Vorbis to WAV and FLAC retains title, artist, and comment")

    stripped = root / "stripped.flac"
    run("-i", source, "-map", "0:a:0", "-map_metadata", "-1", "-map_metadata:s", "-1",
        "-map_chapters", "-1", "-c:a", "flac", stripped)
    assert not (wanted.keys() & tags(stripped).keys())
    print("Audio tag removal clears both container and stream tags")

    staged = root / "staged.mp4"
    tagged = root / "tagged.mp4"
    run("-f", "lavfi", "-i", "testsrc2=s=160x96:r=10:d=1", "-c:v", "libx264", "-threads", "2", staged)
    run("-i", staged, "-map", "0", "-c", "copy", "-movflags", "+use_metadata_tags", *cmd, tagged)
    assert all(tags(tagged).get(k) == v for k, v in wanted.items())
    def pixels(path):
        return subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(path), "-f", "rawvideo", "-"])
    assert pixels(staged) == pixels(tagged)
    print("MP4 metadata remux retains tags with identical decoded video frames")
