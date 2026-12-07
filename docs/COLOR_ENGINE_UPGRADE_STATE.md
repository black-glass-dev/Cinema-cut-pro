# Color Engine Upgrade State

**Overall: Phases 0–5 implementation complete; host verification and Android CI are green.** Remaining validation is manual `PENDING_DEVICE_QA` only. Do not infer universal 10-bit output from the test APK: validate hardware codec/GPU behavior per device.

## Checkpoint

- Date: 2026-12-07
- Branch: `arena/9c93f83c-cinema-cut-pro`
- Base/starting commit: `dd626c4b938af4730b3e3dc877b44de875506f94`
- No Android Gradle task has run locally because the sandbox has no JDK/Android SDK.
- `origin/arena/a2d6ebb0-cinema-cut-pro` contains the unpacked project source. CI builds those tracked files directly; it must not restore source from the stale ZIP archive.
- The pre-existing `README.md` modification and unrelated workspace files remain unstaged and untouched.
- The active Media3 shader uses bottom-left-origin texture coordinates paired with its triangle-strip positions; `AdjustmentShaderGeometryTest` pins the coordinate order to prevent vertical-flip regressions.
- Color Transform / tabbed Color workspace UI was added in `aee72e6` (Transform, Basic, Curves, Wheels, HSL, LUT, Balance, Effects and Scopes).
- 10-bit HEVC/HDR export selectors and Media3 profile/encoder-probe fixes were added in `49c0e2f`; device-specific Main10 capability and real output remain subject to runtime verification.

## Phase checkpoints

- [x] **Phase 0 — Offline preflight recorded.** GCC 12.2 C++23 smoke passed. The previous Gradle attempt stopped before Gradle startup (`JAVA_HOME` unset; no `java`). No JVM/Android tests ran locally.
- [x] **Phase 1 — Direct preview update / paused redraw.** The grading screen publishes live grade updates; `VideoAdjustmentEffect` uses atomic snapshots; paused redraw requests are coalesced and retried after the first frame. The custom replayable-cache renderer was removed because its `MediaCodecVideoRenderer.Builder` and `PlaybackVideoGraphWrapper.Builder` are library-group restricted; the public `DefaultRenderersFactory` is used instead. Runtime redraw latency and device behavior remain `PENDING_DEVICE_QA`.
- [x] **Phase 2 — Portable native reference core.** GCC 12.2 host suite covers standard and camera-log transfer functions (including S-Log2/3, Apple Log, Canon Log/2/3, ARRI LogC3/4, Fuji F-Log/2, Nikon N-Log, DJI D-Log, RED Log3G10, BMD Gen5 and ACEScct), D65/Bradford matrices, open-domain FP32 grading and LUT bake, bounded `.cube` parsing/interpolation, scopes, SHA-256 and std140 layout. Metadata fixtures and deterministic malformed-input tests pass. `VERIFIED_ON_HOST_G++`.
- [x] **Phase 3 — Metadata/probing.** Bounded BMFF and FFmpeg stream probes cover container/codec CICP, bit depth/chroma/profile, HDR metadata and vendor-log evidence, with JNI/Android analyzer fallback wiring and explicit LUT-required metadata. Host fixtures and malformed-input checks pass. Runtime probe coverage on representative phone media remains `PENDING_DEVICE_QA`.
- [x] **Phase 4 — Runtime color path.** The active Media3 shader uses `#version 300 es`, explicit sampler3D binding/dummy texture, row-major working-space matrix uniforms, LUT-domain normalization, profile-dispatched log/HDR transfers, tetrahedral `texelFetch`, and unclamped linear HDR output. FP32/FP16/SDR8 probe telemetry and resource cleanup are implemented. Native matrix, LUT-grade bake and scope-analyzer JNI paths have Kotlin fallbacks; scopes execute on a worker dispatcher. Host/static validation is not Android shader compilation, so GLES allocation, output parity, context-loss handling and visual correctness remain `PENDING_DEVICE_QA`.
- [x] **Phase 5 — Export.** Default `ExportSettings.bitDepth = 8` and per-frame PTS-to-timeline mapping are preserved. Interactive H.264/H.265 and 8-/10-bit color profile selectors are wired into Export UI with an honest device capability summary. Media3 requests explicit HEVC profile/level settings; encoder probing uses the selected AVC/HEVC MIME; the device probe filters to encoders; validation allows declared Log input profiles while retaining the assigned-LUT requirement for D-Log M. Fail-closed 10-bit validation and reopened MP4 codec/bit-depth/profile/CICP checks remain. Main10 hardware behavior, HDR signaling and real export bitstreams remain `PENDING_DEVICE_QA`; never claim a specific device can export 10-bit until its output is verified.
- [x] **Phase 6 — Offline and CI gates.** `bash tools/verify_color_engine.sh` compiles/runs the host suite, runs the same suite under ASan/UBSan, invokes the static validator and `bash -n tools/build_ffmpeg_android.sh`. CI workflow includes the host verifier and conditional APK ELF 16 KiB alignment check; no archive materialization step is used. Gradle/JUnit/NDK/FFmpeg CI has not yet run in this sandbox.

## Changed deliverable groups

- `app/src/main/cpp/color_engine/`: pure C++23 reference units, GLSL source and standalone host tests.
- `app/src/main/cpp/CMakeLists.txt`: color-engine target, optional host tests, configurable C++23 mode, Android 16 KiB linker alignment; existing FFmpeg build script/licensing untouched.
- `app/src/main/java/com/example/model/adjustments/AdjustmentStack.kt`: all 75 `VideoAdjustmentParams` fields explicitly merged; discrete parameters have a documented 0.5 opacity selection rule.
- `app/src/main/java/com/example/ui/colorgrade/ColorTransformPanel.kt`, `ProfessionalColorGradingScreen.kt`: Color Transform entry and tabbed Color workspace UI (`aee72e6`); Log selection retains the export-compatible legacy `inputLogType = "None"`.
- `app/src/main/java/com/example/ui/export/ExportCodecPanel.kt`, `ExportColorPanel.kt`, `ExportScreen.kt`: selectable codec, bit depth and output color profiles with capability-aware status and dynamic summary; `Media3TransformerBackend.kt` and `DeviceColorCapabilities.kt` include HEVC profile/probe, Log-source validation and warning improvements (`49c0e2f`).
- `app/src/main/java/com/example/model/adjustments/engine/VideoAdjustmentEffect.kt`, `AdjustmentShaderProgram.kt`, `LutTextureManager.kt`, `app/src/main/java/com/example/timeline/engine/preview/TimelinePreviewController.kt`, `Media3PreviewPlayer.kt`, `ProfessionalColorGradingScreen.kt`: atomic live preview snapshots/redraw and per-frame grade provider support.
- `app/src/main/java/com/example/model/colorgrade/lut/LutData.kt`, `LutRepository.kt`: immutable defensive-copy LUT payloads, SHA-256 identity and concurrent caches.
- `app/src/main/java/com/example/timeline/export/backend/Media3TransformerBackend.kt`, `Media3ClipAdjustmentEffect.kt`, `Media3ClipAdjustmentSupport.kt`, `app/src/main/java/com/example/timeline/export/model/ExportSettings.kt`: dynamic grade provider, explicit H.264/H.265 SDR/HDR profile resolution, fail-closed bit-depth validation and post-export verification.
- `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`: default NDK `27.2.12479018` with optional `-PandroidNdkVersion=...`, C++23 mode property, GLES 3.0 required/3.2 optional and optional Vulkan features. CI identity/API/ABI guardrails are unchanged.
- Tests added/updated under `app/src/test/java/com/example/model/adjustments/`, `app/src/test/java/com/example/timeline/export/backend/`, and `app/src/test/java/com/example/timeline/export/model/`; they are source-only until CI runs.
- `.github/workflows/android-test-apk.yml`: color-engine host verifier and conditional APK 16 KiB ELF check.
- `tools/verify_color_engine.sh`, `tools/validate_color_engine_static.py`, `tools/check_elf_16k_alignment.py`, `tools/build_ffmpeg_android.sh`, `tools/run_native_export_tests.py` are the CI/host support scripts. FFmpeg LGPL script content was not changed.

## Verification actually performed

- Host verifier and native export tests last passed locally before the dependency bump; they are rerun for the release-trigger commit. The host verifier includes C++23, numerical/fixture tests and ASan/UBSan.
- Static validation checks merge coverage, JNI signatures, std140 layout and workflow guardrails. It is not a substitute for Kotlin compilation, Android lint, GLES shader compilation or device evidence.
- `bash tools/verify_color_engine.sh` → PASS on 2026-12-07 (C++23 host suite, ASan/UBSan, static contracts).
- `python3 tools/run_native_export_tests.py` → PASS on 2026-12-07; `git diff --check` → PASS.
- GitHub Actions run [47804675280](https://github.com/black-glass-dev/Cinema-cut-pro/actions/runs/47804675280) for commit `107784a677c28cc29b78a9392b7bef3bb602f9c5` → PASS, including Kotlin compile, NDK C++23, JVM tests, lint, APK integrity, ELF 16 KiB alignment and bundled license checks. `libvlc-all:3.7.8` resolved successfully.
- Test APK release: tag `android-test-215-1`; [download APK](https://github.com/black-glass-dev/Cinema-cut-pro/releases/download/android-test-215-1/Cinema-Cut-Pro-debug-215-1.apk). This is a debug-signed test pre-release, not a Play Store build.
- APK package identity, SDK levels, ABI and license assets are guarded by CI. Source materialization is not part of the workflow.
- Remaining manual work: `PENDING_DEVICE_QA` only; see the exact phone checks below.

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
VERIFY_ON_ANDROID_BUILD: Verify HEVC 8-bit and Main10 HLG/PQ output MIME/profile/sample reopen and CICP signaling; exercise fail-closed behavior on devices without proven Main10 surface support.
VERIFY_ON_ANDROID_BUILD: Verify the new `ExportSettings.bitDepth` default with legacy JSON and run full-field adjustment/keyframe timeline mapping JUnit tests.
VERIFY_ON_ANDROID_BUILD: Confirm APK badging identity/API/arm64 ABI and required MotionCam/FFmpeg license assets remain present on an approved APK-build run.
PENDING_DEVICE_QA: Exercise camera-log detections, HDR/10-bit capability reports, paused/live grade performance, scopes/LUT rendering, codec output and 16 KiB alignment on physical Android devices.
