#!/usr/bin/env python3
"""Extract exact raw GLSL literals from production Kotlin and execute the EGL harness."""
import pathlib
import re
import subprocess
import sys

root = pathlib.Path(__file__).resolve().parents[2]
source = root / "app/src/main/java/com/example/model/adjustments/engine/AdjustmentShaderSource.kt"
text = source.read_text()

def extract(name):
    match = re.search(r"const val " + name + r"\s*=\s*\"\"\"(.*?)\"\"\"", text, re.S)
    if not match:
        raise SystemExit(f"FAIL: could not extract production {name}")
    return match.group(1)

out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "/tmp/cinema-host-gles")
out.mkdir(parents=True, exist_ok=True)
vertex, fragment = out / "production.vert", out / "production.frag"
vertex.write_text(extract("VERTEX_SHADER"))
fragment.write_text(extract("FRAGMENT_SHADER"))
print(f"Extracted production shader source: {source}")

def run_visible(command):
    completed = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    print(completed.stdout, end="", flush=True)
    summary_path = pathlib.Path(__import__("os").environ.get("GITHUB_STEP_SUMMARY", "/dev/null"))
    if completed.returncode == 0 and summary_path.exists():
        with summary_path.open("a") as summary:
            summary.write("\n```text\n" + completed.stdout + "```\n")
    if completed.returncode:
        details = "\n".join(completed.stdout.splitlines()[-12:])
        safe = details.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
        print(f"::error title=Host production GLSL failure::{safe}", flush=True)
        raise SystemExit(completed.returncode)

run_visible(["g++", "-std=c++17", "-O2", "-Wall", "-Wextra", "-Werror", str(root / "tools/host_glsl/production_shader_test.cpp"), "-o", str(out / "production_shader_test"), "-lEGL", "-lGLESv2"])
run_visible([str(out / "production_shader_test"), str(vertex), str(fragment)])
