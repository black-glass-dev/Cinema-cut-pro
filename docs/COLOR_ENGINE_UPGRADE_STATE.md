# Color Engine Upgrade State

**Overall: PARTIAL — `HOST_VERIFIED_OFFLINE_MODE`.** Host C++23 verification passes; Android/JVM/NDK and device-only checks remain pending. Phases 3–5 are only partially implemented; no full upgrade or 10-bit export capability is claimed.

## Checkpoint

- Date: 2026-12-07
- Branch: `arena/9c93f83c-cinema-cut-pro`
- Base/starting commit: `dd626c4b938af4730b3e3dc877b44de875506f94`
- No Android Gradle task has run locally because the sandbox has no JDK/Android SDK.
- `origin/arena/a2d6ebb0-cinema-cut-pro` contains the unpacked project source. CI builds those tracked files directly; it must not restore source from the stale ZIP archive.
- The pre-existing `README.md` modification and unrelated workspace files remain unstaged and untouched.
- The active Media3 shader uses bottom-left-origin texture coordinates paired with its triangle-strip positions; `AdjustmentShaderGeometryTest` pins the coordinate order to prevent vertical-flip regressions.

## Phase checkpoints

- [x] **Phase 0 — Offline preflight recorded.** GCC 12.2 C++23 smoke passed. The previous Gradle attempt stopped before Gradle startup (`JAVA_HOME` unset; no `java`). No JVM/Android tests ran locally.
- [~] **Phase 1 — Direct preview update / paused redraw, static only.** The grading screen publishes live grade updates; `VideoAdjustmentEffect` uses atomic snapshots; paused redraw requests are coalesced and retried after the first frame. The custom replayable-cache renderer was removed because its Media3 `MediaCodecVideoRenderer.Builder` and `PlaybackVideoGraphWrapper.Builder` are library-group restricted; the public `DefaultRenderersFactory` is used instead. Same-position redraw behavior and fallback remain `PENDING_DEVICE_QA`; no measured latency/device claim.
- [x] **Phase 2 — Portable native reference core.** GCC 12.2 compiled and ran transfer functions (sRGB, BT.709, BT.1886, HLG, PQ, S-Log3, V-Log, DaVinci Intermediate), D65/Bradford matrices, open-domain FP32 grading and 3D LUT bake, bounded 1D/3D `.cube` parsing/hash/interpolation, scopes, SHA-256 and std140 layout tests. Tests include ISO BMFF `nclx`, `hvcC`, `av1C`, HDR metadata/Dolby Vision marker fixtures and 512 deterministic random byte inputs. Status for tested units: `VERIFIED_ON_HOST_G++`.
- [~] **Phase 3 — Metadata/probing.** Pure C++ scanner handles bounded top-level/nested BMFF boxes for `nclx`, `hvcC` bit depth/chroma/profile, `av1C` bit depth/chroma, `mdcv`, `clli`, `dvcC`, and `dvvC`; synthetic fixtures and malformed-input tests pass on host. **Not implemented:** Apple Log/Apple Log 2, Sony NRTM, Canon UUID/CNOP, Panasonic/Fuji/DJI/Samsung vendor profile detection; native FFmpeg `AVFormatContext`/FD probe; JNI and `AndroidMediaAnalyzer.kt` wiring; profile evidence/override separation; `DeviceColorCapabilities`. Status: partial `VERIFIED_ON_HOST_G++`, Android integration `STATICALLY_CHECKED_PENDING_ANDROID_BUILD`.
- [~] **Phase 4 — Runtime color path (2026-12-07 checkpoint).** The active preview remains the Media3 `#version 300 es` shader. The critical sampler3D binding path now binds a real 3D LUT or lazily allocated 3D dummy texture directly with GLES after Media3 uniform binding; a one-time probe reports FP32/FP16/SDR8 FBO completeness tier and its probe objects are immediately deleted. Shader source removes several mock input/output transforms and preserves unclamped HDR values until final SDR display output. Native scope histogram is attempted off-main-thread with the existing Kotlin analyzer retained as fallback. These changes are only source/static checked, not Android/GLES compiled or device tested. **Still incomplete:** complete profile-dispatched exact transfer functions, full working-space matrix population, verified LUT domain/tetrahedral path parity, true native grade-to-cube bake (the current JNI entry point only resamples/parses Cube LUT data), scope-output parity, and no evidence of context loss/resource behavior on devices. Status: `STATICALLY_CHECKED_PENDING_ANDROID_BUILD`; GPU behavior `PENDING_DEVICE_QA`.
- [~] **Phase 5 — Export (2026-12-06 checkpoint).** Retained defaulted `ExportSettings.bitDepth = 8` and PTS-to-timeline grade evaluation. Added explicit resolver/tests for AVC 8-bit SDR, HEVC 8-bit SDR, Main10 HLG, Main10 HDR10 PQ, and Main10 SDR; validation fails closed absent Android 12+ hardware Main10/ABGR2101010 support and Android 13+ HDR-editing support. Transformer selects HEVC MIME, profile request (when supported by this Media3 runtime), disables fallback for Main10, and verifies reopened codec/profile and CICP/MediaFormat tags. D-Log M is rejected without assigned LUT. These source changes are not Android-build verified; Media3 profile API, HDR metadata signaling and encoder behavior require CI/device verification. Never claim 10-bit output until reopened bitstream confirms it. `TimelineClip` speed mapping remains unrepresented.
- [x] **Phase 6 — Offline and CI gates.** `bash tools/verify_color_engine.sh` compiles/runs the host suite, runs the same suite under ASan/UBSan, invokes the static validator and `bash -n tools/build_ffmpeg_android.sh`. CI workflow includes the host verifier and conditional APK ELF 16 KiB alignment check; no archive materialization step is used. Gradle/JUnit/NDK/FFmpeg CI has not yet run in this sandbox.

## Changed deliverable groups

- `app/src/main/cpp/color_engine/`: pure C++23 reference units, GLSL source and standalone host tests.
- `app/src/main/cpp/CMakeLists.txt`: color-engine target, optional host tests, configurable C++23 mode, Android 16 KiB linker alignment; existing FFmpeg build script/licensing untouched.
- `app/src/main/java/com/example/model/adjustments/AdjustmentStack.kt`: all 75 `VideoAdjustmentParams` fields explicitly merged; discrete parameters have a documented 0.5 opacity selection rule.
- `app/src/main/java/com/example/model/adjustments/engine/VideoAdjustmentEffect.kt`, `AdjustmentShaderProgram.kt`, `LutTextureManager.kt`, `app/src/main/java/com/example/timeline/engine/preview/TimelinePreviewController.kt`, `Media3PreviewPlayer.kt`, `ProfessionalColorGradingScreen.kt`: atomic live preview snapshots/redraw and per-frame grade provider support.
- `app/src/main/java/com/example/model/colorgrade/lut/LutData.kt`, `LutRepository.kt`: cached SHA-256 identity and concurrent maps; LUT data arrays are still mutable, so immutable payload ownership is not fully guaranteed.
- `app/src/main/java/com/example/timeline/export/backend/Media3TransformerBackend.kt`, `Media3ClipAdjustmentEffect.kt`, `Media3ClipAdjustmentSupport.kt`, `app/src/main/java/com/example/timeline/export/model/ExportSettings.kt`: dynamic grade provider, 8-bit H.264-only export path, explicit fail-closed bit-depth validation and exported MIME verification.
- `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`: default NDK `27.2.12479018` with optional `-PandroidNdkVersion=...`, C++23 mode property, GLES 3.0 required/3.2 optional and optional Vulkan features. CI identity/API/ABI guardrails are unchanged.
- Tests added/updated under `app/src/test/java/com/example/model/adjustments/`, `app/src/test/java/com/example/timeline/export/backend/`, and `app/src/test/java/com/example/timeline/export/model/`; they are source-only until CI runs.
- `.github/workflows/android-test-apk.yml`: color-engine host verifier and conditional APK 16 KiB ELF check.
- `tools/verify_color_engine.sh`, `tools/validate_color_engine_static.py`, `tools/check_elf_16k_alignment.py`, `tools/build_ffmpeg_android.sh`, `tools/run_native_export_tests.py` are the CI/host support scripts. FFmpeg LGPL script content was not changed.

## Verification actually performed

- `bash tools/verify_color_engine.sh` → PASS on 2026-12-06: G++ 12 host build, numerical/fixture tests, ASan+UBSan, source validator, all 75 merge fields, JNI lexical checks, and FFmpeg script syntax.
- `python3 tools/run_native_export_tests.py` → PASS on 2026-12-06: native export, MotionCam preview renderer, and all three MotionCam decoder host tests.
- GitHub Actions run `47655028391` on `b0910e9` failed before project compilation because the Kotlin Compose Gradle plugin artifact could not be resolved from plugin repositories (`BUILD FAILED in 26s`). This is a dependency-resolution failure, not evidence of an app-source failure; the next push triggers a fresh workflow.
- Static validator confirms all 75 merge fields, 6 registered JNI signatures already present in the base source, required CMake source references, std140 C++ offsets, GLSL ES 3.00 structure, Gradle/manifest guardrails, and CI steps. It is lexical/static validation—not `kotlinc`, Android lint, GLSL compilation, or device evidence.
- Source materialization is not part of the CI workflow; the workflow uses the tracked unpacked source tree.
- `:app:compileDebugKotlin`, `:app:externalNativeBuildDebug`, `:app:testDebugUnitTest`, `:app:assembleDebug`, lint, APK inspection and device QA: **NOT RUN locally**.
- A CI run has happened; run `47655028391` failed during external Kotlin Compose plugin resolution before Gradle could compile the project. The subsequent workflow is required to establish Android/JVM status.

## Status labels

- `VERIFIED_ON_HOST_G++`: native source actually compiled and its test executable passed.
- `STATICALLY_CHECKED_PENDING_ANDROID_BUILD`: source/config static checks only; Android/Kotlin/Media3/GLES build not proven.
- `PENDING_DEVICE_QA`: physical Android GPU, HDR display, codec, timing and output verification remain.
- Unimplemented functionality remains explicitly **NOT IMPLEMENTED**; reference code is not production capability.

## Exact Android/CI verification markers

VERIFY_ON_ANDROID_BUILD: `./gradlew --no-daemon --stacktrace :app:compileDebugKotlin :app:externalNativeBuildDebug :app:testDebugUnitTest`
VERIFY_ON_ANDROID_BUILD: `./gradlew :app:assembleDebug --no-daemon`
VERIFY_ON_ANDROID_BUILD: `./gradlew :app:lintDebug --no-daemon`
VERIFY_ON_ANDROID_BUILD: `python3 tools/check_elf_16k_alignment.py app/build/outputs/apk/debug/app-debug.apk` on every assembled APK; require all PT_LOAD segments to align at 16 KiB or greater.
VERIFY_ON_ANDROID_BUILD: Compile/link the active Media3 preview shader and test paused redraw, log-transfer guard behavior, LUT upload and `GradeEvaluationEngine` animated PTS evaluation on the pinned Media3 1.11.1 runtime.
VERIFY_ON_ANDROID_BUILD: Verify FFmpeg n8.1.3 stream probing/JNI and `AndroidMediaAnalyzer.kt` fallback with instrumented media fixtures; verify vendor log-profile evidence and user override behavior.
VERIFY_ON_ANDROID_BUILD: Verify HEVC 8-bit output MIME/profile/sample reopen and exercise explicit 10-bit rejection; 10-bit Main10 HLG/PQ export remains unimplemented.
VERIFY_ON_ANDROID_BUILD: Verify the new `ExportSettings.bitDepth` default with legacy JSON and run full-field adjustment/keyframe timeline mapping JUnit tests.
VERIFY_ON_ANDROID_BUILD: Confirm APK badging identity/API/arm64 ABI and required MotionCam/FFmpeg license assets remain present on an approved APK-build run.
PENDING_DEVICE_QA: Exercise camera-log detections, HDR/10-bit capability reports, paused/live grade performance, scopes/LUT rendering, codec output and 16 KiB alignment on physical Android devices.
