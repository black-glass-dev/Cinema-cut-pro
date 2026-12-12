#!/usr/bin/env python3
"""Extract exact raw GLSL literals from production Kotlin and execute the EGL harness."""
import pathlib, re, subprocess, sys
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
subprocess.run(["g++", "-std=c++17", "-O2", "-Wall", "-Wextra", "-Werror", str(root / "tools/host_glsl/production_shader_test.cpp"), "-o", str(out / "production_shader_test"), "-lEGL", "-lGLESv2"], check=True)
subprocess.run([str(out / "production_shader_test"), str(vertex), str(fragment)], check=True)
