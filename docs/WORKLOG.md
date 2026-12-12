# Work log

- Audited the AVC/Rec.709 export route from settings/profile selection through Media3 `DefaultEncoderFactory`, MP4 output inspection, and native FFmpeg probing; F23 #274 still has no retained primaries values.
- Added an export color-intent plan and source MediaFormat/depth evidence snapshot consumed by the real Media3 output verifier; these describe intent/observation, not encoder proof, and do not alter serialized project models.
- Added generated AVC Rec.709 reference fixture checks for FFprobe stream tags and app ISO-BMFF `nclx` parsing; extended bounded `stsd` sample-entry traversal so the app probe can inspect actual AVC sample-entry `colr` boxes.
- Added an isolated instrumentation-only EGL RGB10 + queried HEVC Main10 surface encoder / MP4 mux experiment with SPS and SDR metadata checks; optional packed RGB10 EGL-window readback counts distinct red levels and rejects <=256, while decoded numerical comparison remains unimplemented.
- CI compiles the instrumentation spike and runs JVM/native fixture suites without building or publishing an APK; hardware execution remains F23-unverified.

- Rechecked Media3 color flow: no explicit requested-output gamut/transfer conversion is configured in this backend; color intent presently drives profile/verification, so Rec.709 output is not a promise to transform arbitrary source pixels.
- CI generated an AVC High/yuv420p test MP4 and independently checked FFprobe primaries, transfer, matrix and TV range against the app's `colr/nclx` parser; all fixture assertions passed.
- Exact verifier policy remains fail-closed on absent/unspecified exact evidence; Android's generic SDR transfer stays observed raw, not normalized to exact CICP 1.
- Android Gradle/JVM CI on spike commit `a909fbc` hit Maven Central HTTP 429 during dependency resolution before compilation; instrumentation compile result is therefore pending, not a code failure or pass.
- Next checks: retry non-release CI when dependencies resolve, run F23 diagnostic export to capture #274 values, and separately add color-managed pixel/reference coverage before claiming conversion.

- Retry CI reached Kotlin compilation and exposed nullable Android codec `videoCapabilities` access plus an existing unresolved Compose assertion import in the pre-existing device test.
- Fixed the codec query to handle a missing capability object as unsupported and replaced the broken assertion import with a semantics-node assertion.
- No hardware runner was available; the instrumentation path remains unexecuted on emulator/F23 and reports no numerical decoded-ramp evidence.
- The AVC generated fixture job is green on both `4d1d756` and `a909fbc`; FFmpeg/FFprobe/container observations are separate fixture evidence, not F23 export proof.
- Follow-up compile showed the existing Compose test's `fetchSemanticsNodes` was internal in the resolved test API; changed it to the public `assertIsDisplayed` assertion, leaving UI behavior unchanged.
- Android compile/JVM/native/lint/FFmpeg CI passed at `473d277`; the instrumentation test sources compile, but were not executed on hardware.
- Main10 SDR remains disabled; next engineering slice is loopback decode plus numerical patch/gradient comparison, then color-managed Rec.709 conversion references and F23 export diagnostics.

- Added a shared RAW-project classifier based only on successful importer MCRAW v3 container/codec metadata; filename extensions and MOV containers do not count as RAW evidence.
- Wired the classifier into ExportScreen with explicit RAW-only, mixed, and unknown status notices; ProRes/APV remain absent because no actual end-to-end encoder/muxer exists.
- Added regression tests for verified MCRAW, false-positive `.mcraw` naming, mixed projects, and unavailable metadata; existing project settings are not rewritten.
- Hardened beta release notes to prohibit uninstall/data-clear advice and disclose unverified update-signature compatibility; release now includes signer certificate details.
- Validation pending: local JDK is absent and Debian package mirrors are unreachable; use the branch GitHub Actions JDK 17 build/test workflow before publishing.

- Android/JVM/native/lint/FFmpeg validation passed on commit `789167c` in GitHub Actions run `48980982190`; the configured CI JDK 17 path worked.
- Host Main10/AVC/range fixture verification passed in run `48980982228`; these are host-generated fixtures, not device exports.
- Host production GLSL pixel checks passed in run `48980982186`; these are host-only render comparisons.
- No Android emulator or physical device execution was available in these runs; device export behavior remains UNVERIFIED.
- Requesting a unique prerelease APK build from the same tested source; signing compatibility with previously installed beta builds remains unverified.

- Unified paused grade-mode activation with the existing cancellable exact-seek refresh, removing its separate default-seek redraw; GL uniforms continue to use immutable atomic snapshots without per-drag graph reconstruction.
- Made grading-slider fill/thumb follow pointer values directly during dragging; programmatic changes retain spring motion unless Android animator scale is zero.
- Added independent expected-pixel production GLSL vectors for neutral gray/color, combined Lift/Gamma/Gain/Offset, temperature/tint, and 2x exposure; added slider direct-manipulation unit tests.
- Documented the current shader order, encoded Rec.709 working-domain caveat, simple WB/HSL behavior, fallback disclosure and unavailable Resolve/device evidence in `docs/COLOR_PIPELINE_AND_PREVIEW.md`.
- `python3 tools/host_glsl/extract_and_run.py` exited 1 locally because EGL development headers are absent; rerun Android/JVM and host EGL gates in GitHub Actions. No device/emulator is attached.

- Final implementation commit `cfc5b05` passed Android/JVM/native/lint/FFmpeg CI in run `48990689369`; included new slider interaction policy tests and all project unit tests.
- Host production GLSL rendered the new wheel/WB/exposure vectors and all existing vectors successfully on Mesa llvmpipe in run `48990689397`.
- Host media/CICP/Main10 fixture job passed in run `48990689401`; it validates generated fixtures, not phone export/display.
- Android device/emulator instrumentation and slider/seek latency measurements are NOT RUN/NOT MEASURED; this environment has no `adb` or attached device.
- Local host shader command failed before render because EGL headers are absent (`EGL/egl.h`); hosted EGL run supplied the actual pixel results above. No APK/release was built or published.

- Documentation-only final commit `d36da20` retained the implementation unchanged; its Android rerun `48991793862` stopped at dependency resolution with Maven Central HTTP 429 for Kotlin stdlib (not compiler/test execution).
- The same implementation commit `cfc5b05` had already passed the complete Android/JVM/native/lint/FFmpeg gate (`48990689369`).
- Final-commit host production shader job `48991793891` PASSED with all added pixel vectors.
- Final-commit host media fixture job `48991793935` PASSED for AVC CICP, Main/Main10 bit depth and range fixtures.
- Retrying the Android gate on the final docs-only commit; no release trigger is included.
