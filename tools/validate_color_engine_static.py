#!/usr/bin/env python3
"""Offline structural checks for the color-engine upgrade; not a Kotlin/Android compiler."""
from __future__ import annotations
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
errors: list[str] = []
notes: list[str] = []

def fail(message: str) -> None:
    errors.append(message)

def read(path: Path) -> str:
    try:
        return path.read_text(encoding="utf-8")
    except OSError as exc:
        fail(f"cannot read {path.relative_to(ROOT)}: {exc}")
        return ""

# Native source inventory: all color-engine implementation units referenced by CMake must exist.
cmake = read(ROOT / "app/src/main/cpp/CMakeLists.txt")
for rel in re.findall(r"\b(color_engine/[A-Za-z0-9_./-]+\.(?:cpp|hpp|glsl))\b", cmake):
    if not (ROOT / "app/src/main/cpp" / rel).is_file():
        fail(f"CMake source reference missing: {rel}")
for path in sorted((ROOT / "app/src/main/cpp/color_engine").glob("*.cpp")):
    if path.name not in cmake:
        fail(f"color-engine translation unit not registered in CMake: {path.name}")
for token in re.findall(r"(?<![\w$])([A-Za-z0-9_./-]+\.(?:cpp|cc|c))\b", cmake):
    if "${" in token or token.startswith("/"):
        continue
    if not (ROOT / "app/src/main/cpp" / token).is_file():
        fail(f"CMake referenced source does not exist: {token}")
for rel in ("third_party/motioncam_decoder/lib/Decoder.cpp", "third_party/motioncam_decoder/lib/RawData.cpp", "third_party/motioncam_decoder/lib/RawData_Legacy.cpp"):
    if not (ROOT / "app/src/main/cpp" / rel).is_file():
        fail(f"CMake variable-expanded source does not exist: {rel}")
if "-Wl,-z,max-page-size=16384" not in cmake or "COLOR_ENGINE_ENABLE_16K_PAGE_ALIGNMENT" not in cmake:
    fail("CMake is missing configurable Android 16 KiB linker alignment")
gradle = read(ROOT / "app/build.gradle.kts")
if "androidNdkVersion" not in gradle or "colorEngineCxxStandard" not in gradle or "27.2.12479018" not in gradle:
    fail("Gradle is missing optional NDK/C++23 configuration with the CI NDK default")
for guardrail in ("applicationId = \"com.aistudio.chromapro.xzvqpw\"", "minSdk = 24", "targetSdk = 36", 'abiFilters.add("arm64-v8a")'):
    if guardrail not in gradle:
        fail(f"CI Android guardrail changed or missing: {guardrail}")
manifest = read(ROOT / "app/src/main/AndroidManifest.xml")
for marker in ('android:hardwareAccelerated="true"', 'android:glEsVersion="0x00030000"', 'android:required="false"'):
    if marker not in manifest:
        fail(f"Android manifest feature declaration missing: {marker}")
for rel in ("app/src/main/assets/third_party/motioncam/LICENSE", "app/src/main/assets/third_party/motioncam/THIRD_PARTY_NOTICES.md"):
    if not (ROOT / rel).is_file():
        fail(f"required bundled license asset missing: {rel}")
workflow = read(ROOT / ".github/workflows/android-test-apk.yml")
if "bash tools/verify_color_engine.sh" not in workflow:
    fail("CI workflow does not run the color-engine verifier")
if "python3 tools/check_elf_16k_alignment.py app/build/outputs/apk/debug/app-debug.apk" not in workflow:
    fail("CI workflow does not check APK ELF 16 KiB alignment")

# Every VideoAdjustmentParams constructor property must be explicitly supplied by the layer merge.
model_path = ROOT / "app/src/main/java/com/example/model/adjustments/VideoAdjustmentParams.kt"
stack_path = ROOT / "app/src/main/java/com/example/model/adjustments/AdjustmentStack.kt"
model = read(model_path)
stack = read(stack_path)
class_match = re.search(r"data\s+class\s+VideoAdjustmentParams\s*\((.*?)\)\s*\{", model, re.S)
merge_match = re.search(r"fun\s+mergeWithAdjustmentLayer\(.*?\):\s*VideoAdjustmentParams\s*\{(.*?)\n\s*private fun blendScalar", stack, re.S)
if not class_match:
    fail("could not parse VideoAdjustmentParams constructor")
elif not merge_match:
    fail("could not parse mergeWithAdjustmentLayer")
else:
    props = set(re.findall(r"\bval\s+(\w+)\s*:", class_match.group(1)))
    assigned = set(re.findall(r"^\s*(\w+)\s*=", merge_match.group(1), re.M))
    missing, extra = sorted(props - assigned), sorted(assigned - props)
    if missing:
        fail("mergeWithAdjustmentLayer drops fields: " + ", ".join(missing))
    if extra:
        fail("mergeWithAdjustmentLayer has unknown fields: " + ", ".join(extra))
    if not missing and not extra:
        notes.append(f"mergeWithAdjustmentLayer covers all {len(props)} VideoAdjustmentParams fields")

# Shader structural checks: GLSL ES 3.00, precision, known tokens, std140 slots and open-domain output.
shader_path = ROOT / "app/src/main/cpp/color_engine/glsl/grade.frag"
shader = read(shader_path)
for token, pattern in {
    "GLSL ES 3.00 version": r"^\s*#version\s+300\s+es\b",
    "fragment float precision": r"precision\s+highp\s+float\s*;",
    "std140 UBO": r"layout\s*\(\s*std140\s*\)\s*uniform\s+GradeUniformBlock",
    "sampler2D source": r"uniform\s+sampler2D\s+uSourceTexture",
    "clamped sample coordinates": r"texture\s*\(\s*uSourceTexture\s*,\s*clamp\s*\(",
}.items():
    if not re.search(pattern, shader, re.M):
        fail(f"shader missing {token}")
if "outColor = vec4(mix(source.rgb, graded" not in shader:
    fail("shader must not clamp graded RGB to [0,1] before output")
if re.search(r"\b(?:texture2D|gl_FragColor|attribute|varying)\b", shader):
    fail("GLSL ES 1.00 token found in GLSL ES 3.00 shader")
if shader.count("{") != shader.count("}"):
    fail("unbalanced braces in GLSL shader")
color_types = read(ROOT / "app/src/main/cpp/color_engine/color_types.hpp")
for abi_assert in (
    "offsetof(GradeUniformBlock, exposure_saturation) == 0",
    "offsetof(GradeUniformBlock, offset_opacity) == 16",
    "offsetof(GradeUniformBlock, modes) == 32",
    "sizeof(GradeUniformBlock) == 48",
):
    if abi_assert not in color_types:
        fail(f"std140 C++ ABI assertion missing: {abi_assert}")
for member in ("uExposureSaturation", "uOffsetOpacity", "uModes"):
    if member not in shader:
        fail(f"GLSL std140 block is missing C++ layout member {member}")

# Kotlin source package/class duplicate scan and local-import resolution. This is lexical only.
kt_root = ROOT / "app/src/main/java"
# Media3's @UnstableApi is itself an opt-in marker; placing it on an app declaration
# propagates the opt-in requirement to callers. Contain it with AndroidX's non-propagating
# @androidx.annotation.OptIn(UnstableApi::class) at the direct Media3 call sites instead.
propagating_unstable = re.compile(
    r"(?m)^\s*@(?:androidx\.media3\.common\.util\.)?UnstableApi\b"
)
media3_optin_import = re.compile(
    r"(?m)^\s*import\s+androidx\.media3\.common\.util\.UnstableApi(?:\s+as\s+(\w+))?\s*$"
)
for path in kt_root.rglob("*.kt"):
    text = read(path)
    for match in propagating_unstable.finditer(text):
        line = text.count("\n", 0, match.start()) + 1
        fail(f"propagating Media3 @UnstableApi declaration: {path.relative_to(ROOT)}:{line}")
    if media3_optin_import.search(text) and re.search(r"(?m)^\s*@UnstableApi\b", text):
        fail(f"bare imported @UnstableApi can propagate lint opt-in: {path.relative_to(ROOT)}")
classes: dict[str, Path] = {}
packages: dict[Path, str] = {}
for path in kt_root.rglob("*.kt"):
    text = read(path)
    pkg_m = re.search(r"^\s*package\s+([\w.]+)", text, re.M)
    pkg = pkg_m.group(1) if pkg_m else ""
    packages[path] = pkg
    for kind, name in re.findall(r"\b(class|object|interface|enum\s+class|annotation\s+class)\s+(\w+)", text):
        fq = f"{pkg}.{name}"
        if fq in classes and classes[fq] != path:
            fail(f"duplicate Kotlin declaration {fq}: {classes[fq].relative_to(ROOT)} and {path.relative_to(ROOT)}")
        classes[fq] = path
    # Stripped-source delimiter check catches common syntax damage but does not replace kotlinc.
    scrub = re.sub(r"/\*.*?\*/|//[^\n]*|\"\"\".*?\"\"\"|\"(?:\\.|[^\"\\])*\"|'(?:\\.|[^'\\])*'", " ", text, flags=re.S)
    for left, right in (("(", ")"), ("{", "}"), ("[", "]")):
        depth = 0
        for ch in scrub:
            if ch == left: depth += 1
            elif ch == right:
                depth -= 1
                if depth < 0: break
        if depth != 0:
            fail(f"unbalanced Kotlin {left}{right} delimiters: {path.relative_to(ROOT)}")

fq_paths = {f"{pkg}.{path.stem}": path for path, pkg in packages.items()}
for path in packages:
    text = read(path)
    for imported in re.findall(r"^\s*import\s+(com\.example(?:\.[\w]+)+)(?:\s+as\s+\w+)?\s*$", text, re.M):
        if imported.endswith(".*"):
            imported = imported[:-2]
        source_package = ROOT / "app/src/main/java" / Path(*imported.split(".")[:-1])
        generated_symbol = imported in {"com.example.BuildConfig", "com.example.R"}
        if not generated_symbol and imported not in classes and not source_package.is_dir():
            # A missing local package may still be supplied by a dependency; only flag it when
            # neither a local declaration nor any local package exists, and report as a static
            # unresolved candidate rather than a compiler diagnosis.
            notes.append(f"external/generated import not source-resolved: {imported}")

# Compare explicit RegisterNatives names and primitive/array descriptors against Kotlin externals.
cpp_root = ROOT / "app/src/main/cpp"
registered: dict[str, str] = {}
for path in cpp_root.rglob("*.cpp"):
    if "third_party" in path.parts: continue
    text = read(path)
    if "JNINativeMethod" in text or "RegisterNatives" in text:
        for match in re.finditer(r'const_cast<char\*>\(\s*"(native\w+)"\s*\)\s*,\s*const_cast<char\*>\(\s*"([^"]+)"\s*\)', text):
            registered[match.group(1)] = match.group(2)

external: dict[str, tuple[list[str], str]] = {}
primitive = {"Int": "I", "Long": "J", "Float": "F", "Double": "D", "Boolean": "Z", "Short": "S", "Byte": "B", "Char": "C", "Unit": "V",
             "IntArray": "[I", "LongArray": "[J", "FloatArray": "[F", "DoubleArray": "[D", "BooleanArray": "[Z", "ByteArray": "[B", "ShortArray": "[S", "CharArray": "[C"}
for path in kt_root.rglob("*.kt"):
    text = read(path)
    for method in re.finditer(r"\bexternal\s+fun\s+(native\w+)\s*\(", text):
        name = method.group(1); pos = method.end(); depth = 1; end = pos
        while end < len(text) and depth:
            if text[end] == "(": depth += 1
            elif text[end] == ")": depth -= 1
            end += 1
        if depth: continue
        params_text = text[pos:end-1]
        params = []
        for raw in re.split(r",(?![^<]*>)", params_text):
            if not raw.strip(): continue
            type_part = raw.split(":", 1)[1].strip() if ":" in raw else ""
            type_part = re.sub(r"\s*=.*$", "", type_part).strip().rstrip("?")
            params.append(primitive.get(type_part, "?"))
        tail = text[end:]
        ret_match = re.match(r"\s*:\s*([\w?.<>]+)", tail)
        ret = primitive.get(ret_match.group(1).rstrip("?") if ret_match else "Unit", "?")
        external[name] = (params, ret)

missing_jni = sorted(set(registered) - set(external))
if missing_jni:
    fail("JNI registration names without Kotlin external declaration: " + ", ".join(missing_jni))
for name, signature in registered.items():
    if name not in external: continue
    params, ret = external[name]
    expected = "(" + "".join(params) + ")" + ret
    if "?" not in expected and expected != signature:
        fail(f"JNI descriptor mismatch for {name}: C++ {signature}, Kotlin-derived {expected}")
    elif "?" in expected:
        notes.append(f"JNI descriptor not fully mapped for {name}; manual review required")
if registered:
    notes.append(f"JNI registration lexical cross-check: {len(registered)} registered method names")
# The color bridge uses exported JNI names rather than RegisterNatives; keep declarations and
# exported entry points in sync without treating this lexical check as a native link test.
color_jni = cpp_root / "color_engine/color_engine_jni.cpp"
if color_jni.exists():
    jni_text = read(color_jni)
    required_color_methods = {"nativeProbeFile", "nativeProbeFd", "nativeComputeColorMatrix",
                              "nativeParseCubeLut", "nativeBakeCubeLut3d", "nativeAnalyzeScopes"}
    for name in sorted(required_color_methods):
        symbol = "Java_com_example_timeline_media_NativeColorEngine_" + name
        if name not in external:
            fail(f"JNI color method missing Kotlin external declaration: {name}")
        if symbol not in jni_text:
            fail(f"JNI color method missing exported implementation: {name}")
    notes.append(f"Color JNI exported signature cross-check: {len(required_color_methods)} methods")

active_shader = read(ROOT / "app/src/main/java/com/example/model/adjustments/engine/AdjustmentShaderSource.kt")
for forbidden in ("#version 100", "texture2D(", "gl_FragColor"):
    if forbidden in active_shader:
        fail(f"active AdjustmentShaderSource.kt contains forbidden GLES2 token: {forbidden}")

workflow = read(ROOT / ".github/workflows/android-test-apk.yml")
if "run: bash tools/verify_color_engine.sh" not in workflow:
    fail("CI workflow is missing the color-engine host verifier")
if "python3 tools/check_elf_16k_alignment.py app/build/outputs/apk/debug/app-debug.apk" not in workflow:
    fail("CI workflow is missing the conditional APK 16 KiB ELF alignment check")
if "tools/materialize_ci_source.py" in workflow:
    fail("CI workflow must not materialize source from the stale ZIP archive")

# Markers keep Android/device-only assertions honest while local build tools are absent.
state = read(ROOT / "docs/COLOR_ENGINE_UPGRADE_STATE.md")
if "STATICALLY_CHECKED_PENDING_ANDROID_BUILD" not in state or "PENDING_DEVICE_QA" not in state:
    fail("state document must preserve Android-build and device-QA pending labels")

for note in notes:
    print("PASS:", note)
for error in errors:
    print("FAIL:", error, file=sys.stderr)
if errors:
    sys.exit(1)
print("static color-engine checks: PASS (not an Android/Kotlin compiler)")
