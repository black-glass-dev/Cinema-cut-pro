#!/usr/bin/env python3
"""Generate lossless tagged limited/full-range AVC ramps and check FFmpeg code-value preservation.

This is a host fixture/reference check only. It is NOT MediaCodec, AndroidX Media3, GL texture,
preview/export, transfer-function, or encoded application-output evidence.
"""
import hashlib
import json
import shutil
import subprocess
import tempfile
from pathlib import Path

WIDTH, HEIGHT = 256, 16

def run(args, *, data=None):
    result = subprocess.run(args, input=data, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if result.returncode:
        raise RuntimeError(f"command failed ({result.returncode}): {' '.join(args)}\\n{result.stderr.decode(errors='replace')}")
    return result

def main():
    ffmpeg = shutil.which("ffmpeg")
    ffprobe = shutil.which("ffprobe")
    if not ffmpeg or not ffprobe:
        raise SystemExit("ffmpeg and ffprobe are required")
    chroma = bytes([128]) * (WIDTH * HEIGHT // 4)
    with tempfile.TemporaryDirectory(prefix="cinema-range-vectors-") as tmp:
        for range_name, flag, x264_range in (("limited", "tv", "tv"), ("full", "pc", "pc")):
            # Encode legal-range ramp codes for TV-range and the complete code ramp for PC-range.
            ramp = [16 + round(i * 219 / 255) for i in range(256)] if range_name == "limited" else list(range(256))
            y_values = bytes(ramp) * HEIGHT
            raw = y_values + chroma + chroma
            mp4 = Path(tmp) / f"ramp-{range_name}.mp4"
            run([ffmpeg, "-hide_banner", "-loglevel", "error", "-f", "rawvideo",
                 "-pixel_format", "yuv420p", "-video_size", f"{WIDTH}x{HEIGHT}",
                 "-framerate", "1", "-i", "pipe:0", "-frames:v", "1", "-an",
                 "-vf", f"scale=in_range={'full' if range_name == 'full' else 'limited'}:out_range={'full' if range_name == 'full' else 'limited'}",
                 "-c:v", "libx264", "-preset", "ultrafast", "-qp", "0", "-pix_fmt", "yuv420p",
                 "-color_range", flag, "-x264-params", f"range={x264_range}:colorprim=bt709:transfer=bt709:colormatrix=bt709",
                 str(mp4)], data=raw)
            decoded = run([ffmpeg, "-hide_banner", "-loglevel", "error", "-i", str(mp4),
                           "-frames:v", "1", "-vf", f"scale=in_range={'full' if range_name == 'full' else 'limited'}:out_range={'full' if range_name == 'full' else 'limited'}",
                           "-f", "rawvideo", "-pix_fmt", "yuv420p", "pipe:1"]).stdout
            y = decoded[:WIDTH * HEIGHT]
            # A lossless encode/decode should preserve source Y′ code values. The signaled range
            # differs; no full<->limited expansion is requested in this reference decode.
            mismatches = [(i, y_values[i], y[i]) for i in range(len(y_values)) if y[i] != y_values[i]]
            if mismatches:
                raise AssertionError(f"{range_name} decoded Y′ differs from source at {len(mismatches)} samples; first 12 (index,expected,actual): {mismatches[:12]}")
            probe = json.loads(run([ffprobe, "-v", "error", "-select_streams", "v:0",
                                   "-show_entries", "stream=color_range,color_primaries,color_transfer,color_space",
                                   "-of", "json", str(mp4)]).stdout)["streams"][0]
            expected_range = "tv" if range_name == "limited" else "pc"
            assert probe.get("color_range") == expected_range, (range_name, probe)
            print(json.dumps({"fixture": range_name, "width": WIDTH, "height": HEIGHT,
                              "sampleCodes": {str(i): y[i] for i in (0,16,64,128,235,255)},
                              "tags": probe, "sha256": hashlib.sha256(mp4.read_bytes()).hexdigest(),
                              "scope": "FFmpeg host roundtrip only; not Android decoded pixels"}, sort_keys=True))

if __name__ == "__main__":
    main()
