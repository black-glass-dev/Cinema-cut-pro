#!/usr/bin/env python3
"""Generate AVC/Rec.709 MP4 and compare independent ffprobe, container and app probes."""
import json
import pathlib
import subprocess
import sys
import tempfile

HARNESS = pathlib.Path(sys.argv[1]).resolve()


def run(args):
    return subprocess.run(args, check=True, text=True, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT).stdout


def probe(path, ordinal=0):
    ref = json.loads(run([
        "ffprobe", "-v", "error", "-select_streams", f"v:{ordinal}", "-show_entries",
        "stream=codec_name,profile,pix_fmt,width,height,color_primaries,color_transfer,color_space,color_range",
        "-of", "json", str(path),
    ]))["streams"][0]
    native_raw = run([str(HARNESS), str(path), str(ordinal)])
    native = json.loads(native_raw.strip().splitlines()[-1])
    print(json.dumps({"fixture": path.name, "ffprobe": ref, "appProbe": native}, sort_keys=True))
    return ref, native


with tempfile.TemporaryDirectory(prefix="avc-color-fixture-") as tmp:
    path = pathlib.Path(tmp) / "avc-rec709.mp4"
    cmd = [
        "ffmpeg", "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i",
        "testsrc2=size=96x64:rate=2", "-frames:v", "4", "-an", "-c:v", "libx264",
        "-profile:v", "high", "-pix_fmt", "yuv420p", "-color_primaries", "bt709",
        "-color_trc", "bt709", "-colorspace", "bt709", "-color_range", "tv",
        "-x264-params", "colorprim=bt709:transfer=bt709:colormatrix=bt709:range=limited",
        str(path),
    ]
    print("fixture command:", " ".join(cmd))
    run(cmd)
    ref, native = probe(path)
    assert ref["codec_name"] == "h264" and ref["profile"] == "High", ref
    assert ref["pix_fmt"] == "yuv420p", ref
    assert (ref["color_primaries"], ref["color_transfer"], ref["color_space"], ref["color_range"]) == ("bt709", "bt709", "bt709", "tv"), ref
    assert native["ok"] and native["containerHasNclx"], native
    assert native["videoOrdinal"] == 0 and native["streamIndex"] == 0, native
    assert (native["containerPrimaries"], native["containerTransfer"], native["containerMatrix"], native["containerFullRange"]) == (1, 1, 1, False), native
    assert (native["primaries"], native["transfer"], native["matrix"]) == (1, 1, 1), native
    # A separate tagged HEVC stream exercises the same FFmpeg evidence path for HEVC.
    hevc = pathlib.Path(tmp) / "hevc-rec709.mp4"
    run([
        "ffmpeg", "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i",
        "testsrc2=size=96x64:rate=2", "-frames:v", "4", "-an", "-c:v", "libx265",
        "-pix_fmt", "yuv420p", "-color_primaries", "bt709", "-color_trc", "bt709",
        "-colorspace", "bt709", "-color_range", "tv",
        "-x265-params", "colorprim=bt709:transfer=bt709:colormatrix=bt709:range=limited:log-level=error",
        str(hevc),
    ])
    hevc_ref, hevc_native = probe(hevc)
    assert hevc_ref["codec_name"] == "hevc", hevc_ref
    assert (hevc_ref["color_primaries"], hevc_ref["color_transfer"], hevc_ref["color_space"], hevc_ref["color_range"]) == ("bt709", "bt709", "bt709", "tv"), hevc_ref
    assert hevc_native["ok"] and hevc_native["videoOrdinal"] == 0, hevc_native
    assert (hevc_native["primaries"], hevc_native["transfer"], hevc_native["matrix"], hevc_native["range"]) == (1, 1, 1, 1), hevc_native
    # Multi-video file verifies ordinal selection does not reuse v:0 color tags for v:1.
    mixed = pathlib.Path(tmp) / "mixed-video-tracks.mp4"
    run([
        "ffmpeg", "-hide_banner", "-loglevel", "error",
        "-f", "lavfi", "-i", "testsrc2=size=96x64:rate=2",
        "-f", "lavfi", "-i", "testsrc2=size=96x64:rate=2",
        "-map", "0:v", "-map", "1:v", "-frames:v", "4", "-c:v", "libx264",
        "-pix_fmt", "yuv420p", "-color_primaries:v:0", "bt709", "-color_trc:v:0", "bt709",
        "-colorspace:v:0", "bt709", "-color_range:v:0", "tv",
        "-color_primaries:v:1", "bt2020", "-color_trc:v:1", "smpte2084",
        "-colorspace:v:1", "bt2020nc", "-color_range:v:1", "tv", str(mixed),
    ])
    _, first = probe(mixed, 0)
    _, second = probe(mixed, 1)
    assert first["videoOrdinal"] == 0 and first["streamIndex"] == 0, first
    assert second["videoOrdinal"] == 1 and second["streamIndex"] == 1, second
    assert (first["primaries"], first["transfer"], first["matrix"]) == (1, 1, 1), first
    assert (second["primaries"], second["transfer"], second["matrix"]) == (9, 16, 9), second
    # Fixture checks exercise native/container metadata, not Kotlin plan execution or device pixels.
    print("Tagged AVC/HEVC Rec.709 and mixed-stream track selection checks: PASS")
