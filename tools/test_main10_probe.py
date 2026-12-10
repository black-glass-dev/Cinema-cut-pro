#!/usr/bin/env python3
"""Generate tiny HEVC fixtures, compare app probe to ffprobe, and exercise malformed input."""
import json
import pathlib
import subprocess
import sys
import tempfile
import re

HARNESS = pathlib.Path(sys.argv[1]).resolve()

def run(args, *, capture=True, check=True):
    try:
        result = subprocess.run(args, check=check, text=True,
                                stdout=subprocess.PIPE if capture else None,
                                stderr=subprocess.STDOUT if capture else None)
    except subprocess.CalledProcessError as exc:
        raise RuntimeError(f"command failed ({exc.returncode}): {args!r}\\n{exc.stdout or ''}") from exc
    return result.stdout if capture else ""

def ffprobe(path):
    raw = run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
               "stream=codec_name,profile,pix_fmt,width,height,color_primaries,color_transfer,color_space",
               "-of", "json", str(path)])
    print(f"ffprobe {path.name}: {raw.strip()}")
    streams = json.loads(raw)["streams"]
    assert len(streams) == 1, streams
    return streams[0]

def app_probe(path, must_succeed=True):
    raw = run([str(HARNESS), str(path)])
    print(f"native probe {path.name}: {raw.strip()}")
    json_lines = [line for line in raw.splitlines() if line.strip().startswith("{")]
    assert json_lines, f"native probe returned no JSON result: {raw}"
    out = json.loads(json_lines[-1])
    assert out["ok"] is must_succeed, out
    return out

with tempfile.TemporaryDirectory(prefix="main10-probe-") as td:
    root = pathlib.Path(td)
    encoders = run(["ffmpeg", "-hide_banner", "-encoders"])
    if "libx265" not in encoders:
        raise SystemExit("BLOCKED: runner ffmpeg lacks libx265; no fixture results claimed")
    for label, pixel, profile, depth in [("main8", "yuv420p", "Main", 8),
                                          ("main10", "yuv420p10le", "Main 10", 10)]:
        path = root / f"{label}.mp4"
        cmd = ["ffmpeg", "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i",
               "testsrc2=size=64x48:rate=2", "-frames:v", "2", "-an", "-c:v", "libx265",
               "-profile:v", "main" if depth == 8 else "main10", "-pix_fmt", pixel,
               "-x265-params", "log-level=error:pools=1:frame-threads=1", "-tag:v", "hvc1", str(path)]
        print("fixture command:", " ".join(cmd))
        run(cmd, capture=False)
        ref = ffprobe(path)
        assert ref.get("codec_name") == "hevc", ref
        assert ref.get("profile") == profile, ref
        assert ref.get("pix_fmt") == pixel, ref
        # ffprobe pix_fmt gives chroma arrangement and component depth (yuv420p10le => 10-bit 4:2:0).
        got = app_probe(path)
        expected = 1 if depth == 8 else 2
        assert (got["profileIdc"], got["lumaBitDepth"], got["chromaBitDepth"], got["chromaFormatIdc"]) == (expected, depth, depth, 1), got
        assert got["spsFound"] and not got["spsMalformed"] and not got["spsConflict"], got
        assert (got["spsLumaDepth"], got["spsChromaDepth"], got["depthConflict"]) == (depth, depth, False), got
        # Independent FFmpeg trace_headers reference parses the coded SPS syntax, not AVPixelFormat.
        trace = run(["ffmpeg", "-hide_banner", "-loglevel", "trace", "-i", str(path), "-map", "0:v:0", "-c:v", "copy", "-bsf:v", "trace_headers", "-f", "null", "-"])
        luma = re.findall(r"bit_depth_luma_minus8\s+\S+\s+=\s+(\d+)", trace)
        chroma = re.findall(r"bit_depth_chroma_minus8\s+\S+\s+=\s+(\d+)", trace)
        assert luma and chroma and int(luma[-1]) + 8 == depth and int(chroma[-1]) + 8 == depth, trace
        print(f"trace_headers SPS reference: luma={int(luma[-1])+8} chroma={int(chroma[-1])+8}")
        assert (got["width"], got["height"]) == (64, 48), got
        assert (got["width"], got["height"]) == (ref["width"], ref["height"]), (got, ref)
        comparison = {"fixture": label, "ffprobe": ref, "nativeProbe": got}
        serialized = json.dumps(comparison, sort_keys=True, separators=(",", ":"))
        print("probe comparison:", serialized)
        print("::notice title=HEVC fixture probe comparison::" + serialized.replace("%", "%25"))
        run(["ffmpeg", "-v", "error", "-i", str(path), "-f", "null", "-"])
        if label == "main10":
            # FFmpeg default MP4 muxing writes moov after media data; require ffprobe and app probe to read it.
            container = path.read_bytes()  # fixture is tiny and generated locally, not user media
            assert container.rfind(b"moov") > container.rfind(b"mdat"), "expected moov after mdat"
            print("verified moov-at-end fixture:", path.name)
        trunc = root / f"{label}-truncated.mp4"
        trunc.write_bytes(path.read_bytes()[:max(16, path.stat().st_size // 2)])
        print("truncated ffprobe (expected failure):")
        run(["ffprobe", "-v", "error", str(trunc)], check=False)
        # libavformat can recover some truncated files; success is acceptable only as UNKNOWN,
        # never as a valid Main10/Main output assertion.
        app_probe(trunc, must_succeed=False)
    invalid = root / "invalid.mp4"
    invalid.write_bytes(b"not-an-mp4")
    app_probe(invalid, must_succeed=False)
    print("fixture/reference/probe checks: PASS")
