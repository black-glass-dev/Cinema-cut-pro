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


def probe(path):
    ref = json.loads(run([
        "ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
        "stream=codec_name,profile,pix_fmt,width,height,color_primaries,color_transfer,color_space,color_range",
        "-of", "json", str(path),
    ]))["streams"][0]
    native_raw = run([str(HARNESS), str(path)])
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
    assert (native["containerPrimaries"], native["containerTransfer"], native["containerMatrix"], native["containerFullRange"]) == (1, 1, 1, False), native
    assert (native["primaries"], native["transfer"], native["matrix"]) == (1, 1, 1), native
    # This is generated fixture evidence only; it does not establish device encoder behavior.
    print("AVC Rec.709 independent reference/container/probe checks: PASS")
