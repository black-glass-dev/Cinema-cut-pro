# Export engine foundation audit and phased design

**Audit baseline:** branch `arena/9c93f83c-cinema-cut-pro`, commit `b11818794cef891fa558f030d56e497971d61411`; Media3 1.11.1; FFmpeg build pinned to `1041abdc962f4cc4f394aa8de9dc5236c0c3b9e7`; device evidence supplied for Samsung SM-E236B / Android 14 / arm64. This document is additive: it does not rename serialized enums or migrate existing projects.

## Evidence that constrains the design

- F23 #271: requested SDR HEVC Main10 profile 2 / Android level 32768, but the MP4's Main10 profile and both independent depth views reported 8/8. The output verifier correctly rejected the file.
- F23 #274: AVC 8-bit reached output verification and failed its CICP primaries check. The then-current error omitted expected and observed values, so the actual offending value is not recoverable from the supplied evidence. The verifier must not be weakened to make this pass.
- The SDR Main10 path is currently blocked before rendering. This is a safety guard, not a working 10-bit SDR encoder.
- Media3 1.11.1 `DefaultVideoFrameProcessor` documents SDR intermediate textures as `GL_RGBA` / `GL_UNSIGNED_BYTE`, and HDR textures as `GL_RGBA16F` / `GL_HALF_FLOAT`. `DefaultEncoderFactory` sets `COLOR_FormatSurface` for SDR and applies requested profile/level separately. A Main10 profile does not up-convert or make the preceding SDR effect graph high precision.
- Android's authoritative `MediaFormat` reference defines `COLOR_TRANSFER_SDR_VIDEO` as the SMPTE 170M transfer curve used by BT.601/BT.709/BT.2020, not an exact declaration of CICP transfer code 1. Thus treating that enum as independent exact evidence for BT.709 CICP was a proven mapping bug in the candidate classifier. Android `COLOR_STANDARD_BT709` / `BT2020` map to CICP primaries 1 / 9; HLG and ST2084 map to 18 / 16. Reference: https://developer.android.com/reference/android/media/MediaFormat#COLOR_TRANSFER_SDR_VIDEO
- Media3 1.11.1's `Transformer.Builder.setVideoFrameProcessorFactory` requires `DefaultVideoFrameProcessor.Factory` for compositions with multiple video sequences. That factory is final and its documented SDR storage policy does not expose a high-precision SDR texture option. Replacing it with an arbitrary custom VFP factory would break the current multi-sequence compositor path.

## Current code map

### Import and source inspection

- `AndroidMediaAnalyzer.kt` uses `MediaExtractor` / `MediaFormat` for codec, dimensions, timing/rate, Android color tags, audio tracks, and decoder capability. It calls `NativeColorEngine.nativeProbeFd` for FFmpeg-backed pixel format/component depth, color metadata, and log metadata.
- `VideoStreamInfo` stores profile/level, dimensions, frame rate, bit depth, chroma, color standard/transfer/range, HDR/log flags and log evidence. It currently lacks a comprehensive timebase/evidence object for every field; several unknowns are nullable.
- Native `ffmpeg_color_prober.cpp` retains raw sample depth, resolved pixel format, descriptor depths and HEVC SPS depths/conflicts. `hevc_sps_probe.cpp` parses bounded `hvcC` SPS bit-depth syntax. Fixture CI compares generated Main 8-bit and Main10 10-bit media against `ffprobe` and `trace_headers`; C++ tests cover synthetic Main10-profile/8-bit SPS, missing/malformed SPS, and conflicting SPS.
- Log detection comes from metadata markers/CICP evidence, not the file name. It is not a universal camera-log classifier; user assignment and unknown provenance must remain distinct from detected profiles. Legacy `VideoAdjustmentParams.inputLogType="None"` is serialized and must remain unchanged.

### Project, grades, timeline, audio

- `ProjectSettings` stores canvas resolution/rate, project and working color spaces, bit-depth preference and audio defaults. Project canvas, original source dimensions and `ExportSettings` output dimensions are separate values.
- `TimelineProject`, tracks/clips, clip adjustment stacks, node/layer grades and `GradeEvaluationEngine` are the render inputs. The Media3 backend builds synchronized sequences and applies Media3 effects/compositor settings. It rejects many unsupported edit types (for example non-normal blends, color-match modes, some transforms/keyframes) rather than silently dropping them.
- Audio output is AAC in MP4. Existing validation limits this path to compatible embedded audio on the main video sequence, consistent sample rate/channel layout and supported mono/stereo settings; it rejects separate audio mixing/normalization cases.
- `VideoExportPipeline.kt` and native `export_core` are frame-plan/transform/color helpers, not a complete playable native encoder/muxer backend.

### Existing export, mux and verification

- Current actual exporter is `Media3TransformerBackend` using Media3 Transformer 1.11.1, `DefaultEncoderFactory`, selected Android MediaCodec encoder and MP4 muxing. The app offers H.264 8-bit, HEVC 8-bit, and HEVC 10-bit color modes; SDR Main10/Rec.2020 SDR are now rejected/disabled. AV1, ProRes and image-sequence enum values are serialized/model values, not usable capabilities in this backend. MP4 is the only container declared by the actual backend.
- HEVC strict selection matches one encoder's advertised Main10 profile/tier/level to request size/rate/bitrate and restricts the Media3 selector to that encoder. Advertised capability is not configured/output proof. Fallback remains disabled.
- `RecordingEncoderFactory` records selected codec, Media3 `configurationFormat` summary, requested settings and advertised caps. The public Media3 wrapper does not expose a direct read-back of every private `MediaFormat` passed to `MediaCodec.configure`; the muxed output is separately inspected with `MediaExtractor` and native FFmpeg probes.
- The current native JNI JSON emits FFmpeg `AVCodecParameters` color_primaries/color_trc/matrix/range as one codec-parameter observation (`evidenceSource=ffmpeg_codec_parameters_and_pixel_format`). It does **not** separately report ISO-BMFF container `colr/nclx`, codec bitstream VUI, Android `MediaFormat`, and FFmpeg as independent observations. `MediaExtractor`'s Android color fields are a separate API-level observation, but may themselves be derived by the platform from the stream. No current API establishes which source won during platform parsing. The CICP fix labels these accurately and does not invent separate container/bitstream evidence.
- Output validation checks codec/profile, resolution, sample readability, requested audio presence, depth/SPS, and color signaling before publication. Staging cleanup is app-owned; published/user-selected files are not removed on a failed verification.

### Platform/build constraints

- `applicationId=com.aistudio.chromapro.xzvqpw`, minSdk 24, targetSdk 36, ABI `arm64-v8a`; libVLC 3.7.8. Android native libraries use 16 KiB ELF alignment and third-party license assets are verified by CI.
- FFmpeg build script is pinned, LGPL-only, arm64 Android/MediaCodec-enabled and disables programs/network. It includes MediaCodec decoder wrappers, but no app encoder/mux path. It rejects GPL/version3/nonfree configuration. No `libx265` or `libx264` encoder is configured; no OpenAPV encoder is integrated. The source build has ProRes/APV decoder options, not the required end-to-end encoder/mux/verifier.
- F23's advertised HEVC Main10 High Tier Level 5 was a valid candidate for the requested bitrate/size; #271 proves that this advertisement did not mean the surface/effect/codec chain wrote 10-bit samples. Device support must be established empirically per format and path.

## Evidence classification (as of this audit)

- **Source-inspected:** the importer/prober/exporter call paths and build configuration described above; Media3 1.11.1 SDR `GL_RGBA`/`GL_UNSIGNED_BYTE` and HDR `GL_RGBA16F`/`GL_HALF_FLOAT` behavior; custom VFP multi-sequence restriction; Android MediaFormat enum semantics; encoder selection and output verification code.
- **Fixture-tested in repository:** generated native color-probe assets and expected FFmpeg/trace_headers checks for HEVC Main vs Main10 depth, malformed/conflicting SPS and CICP metadata parsing. These host fixtures do not prove Android codec export behavior or #274's output values.
- **Device-observed evidence supplied:** only #271 F23 rejection of 8-bit samples despite Main10 request and #274 AVC 8-bit CICP primaries failure. #274's expected/observed tag values were not retained. Neither is a current-turn reproduction. No current-turn device test.
- **Not established:** any F23 export pass for AVC/HEVC Rec.709, a complete 10-bit SDR route, HDR parity, all-device performance, or a cause for #274.

## Practical route comparison

| Route | Existing timeline/effects/audio integration | Precision and constraints | Cost / testability | Assessment |
|---|---|---|---|---|
| A. Custom Media3 VFP/encoder integration | Best chance of retaining Transformer timing, audio and composition. But Media3 1.11.1 requires `DefaultVideoFrameProcessor.Factory` for multiple video sequences; its SDR texture policy is fixed to 8-bit. A custom non-default factory is restricted to single-sequence composition. | A custom encoder alone cannot change texture precision. A fork/custom VFP would need a proven high-precision SDR texture/output contract while preserving effects and compositor semantics, then surface handoff to encoder. | Incremental prototype possible for a single sequence; multi-sequence parity would require upstream API changes/fork or a redesigned compositor. | Not selected as the first production path; use as an API investigation/prototype only if Media3 exposes a compatible extension without breaking composition.
| B. Separate MediaCodec + high-precision EGL renderer | Can use the existing timeline plan and grade evaluator as reference, but must recreate frame scheduling, trims, multi-track compositing, effects, overlays and audio sync/mux. | Owns EGL config/FBO precision and encoder input. Need prove SDR 10-bit signal path to a supported encoder input (surface with a 10-bit EGL target or P010 buffers); never set HLG/PQ metadata for SDR. API, EGL extensions and codec input modes vary by device. | Largest engineering effort; memory includes decode surfaces, float render targets and encoder buffers. Can build deterministic host tests plus F23 capability/sample tests, but full color/effect parity requires image references. | Chosen candidate for a scoped technical spike after the AVC verifier slice. No production claim until it demonstrates verified SPS 10-bit and parity on a real device.
| C. FFmpeg/native software/hardware backend | FFmpeg can demux/decode and mux, but current native frame planner/CPU routines do not implement complete timeline/effect/audio rendering. Existing build is LGPL-only and does not ship x264/x265 encoders. | Software high-precision YUV/RGB is possible in principle but depends on an encoder actually present; Android MediaCodec integration needs compatible frames and muxing. OpenAPV/ProRes are not currently wired. | CPU/memory/thermal cost is high at 4K; new encoder dependencies trigger license, ABI, 16 KiB and distribution review. MediaCodec behavior remains device-specific. | Not the first path. Revisit only after encoder availability, licenses, resource cost and output interoperability are proved.

## Current-turn implementation update (after baseline commit)

- `Media3TransformerBackend` now creates an additive `ExportColorPlan` from the existing `ExportSettings`, carries source observations (`MediaExtractor` color enums and native-probed depth) in its export plan, records them, and uses the output plan for verification. No serialized DTO/enum changed. These are declared observations and intent; no false source independence is claimed.
- Output verification now checks available exact FFmpeg codec-parameter CICP primaries, transfer, and matrix plus normalized range evidence. Android's generic SDR transfer remains raw diagnostic evidence, not exact BT.709 CICP. Missing/unspecified exact signals fail as unknown, wrong values fail as mismatch, and contradictory exact mappings fail as conflict. This can block devices that omit tags; it does not silently waive missing evidence.
- Source inspection does **not** establish that `ExportSettings.colorOutput` drives an RGB/YUV gamut/transfer conversion in the Media3 composition. That setting selects a profile and verifier expectation; Media3's surface/effect `ColorInfo` propagates through the input/effect path, with no explicit output color transform configured by this backend. Therefore the current route is not certified to convert non-Rec.709 pixels into Rec.709 merely because the output field says Rec.709. It must not be advertised as a general source-to-output conversion until a pixel-reference test validates that transform.
- Fixture CI confirms a generated explicitly tagged AVC Rec.709 MP4 is parsed as expected and its stream tags match FFprobe; it does not resolve whether F23 writes/retains correct tags. The strict missing-signal behavior is fail-closed and may block otherwise decodable media when exact signaling is unavailable.
- The native ISO-BMFF reader now traverses `stsd` visual sample-entry boxes to find real `colr/nclx` values. A CI-generated AVC 8-bit Rec.709 file is compared against `ffprobe` and directly parsed `nclx` for primaries, transfer, matrix, and limited range. This is fixture evidence, not proof of Android MediaCodec output.
- An isolated `androidTest` spike attempts a 320x240 SDR BT.709 HEVC Main10 encode to MP4 using a queried encoder and EGL RGB >=10 config, then checks output SPS depth and FFmpeg CICP. It is not connected to normal export. It logs that decoded numerical ramp comparison is not implemented; RGB10 config + 10-bit SPS do not prove that all intermediate grading math retained precision.
- CI compiles this instrumentation source and runs regular unit/native/fixture tests; no device runner is configured, so the spike was not executed on F23. No APK/release steps ran.

## Initial direction and boundaries

1. First fix the AVC 8-bit CICP verification failure as a diagnostic/classification slice: preserve the verifier, emit expected values and both Android/FFmpeg observations with provenance, distinguish missing/unspecified from wrong/conflicting, and add pure unit tests. Do not synthesize missing tags.
2. Next build a source-inspection/export-plan contract additively, with typed `supported / unsupported / unknown / not implemented` results, per-field provenance, explicit color/range/depth policy and defaulted serialization fields. Do not rename existing `ExportCodec`, `ExportContainer`, `ExportBackendType`, or legacy project fields.
3. Establish an 8-bit Rec.709 output fixture/device matrix for AVC and HEVC, including real sample/timestamp/audio checks; identify and document unsupported cases.
4. Run the separate high-precision EGL/MediaCodec spike (Route B) only after the 8-bit baseline is reproducible. Stop if the F23 lacks a documented and measurable 10-bit input/render route; keep Main10 SDR unavailable rather than downgrading.
5. Assess APV/ProRes only after the actual encoder+muxer+verification+license/16 KiB path exists. These remain planned, not capabilities.

## Rollback and migration boundaries

The immediate CICP slice changes only validation diagnostics/classification and tests; it does not mutate project files, grading state, output metadata, enum values, or encoder settings. Export-plan/source evidence additions must be optional/defaulted and covered by legacy serialized project fixtures, including `inputLogType="None"`. Backend replacement will remain behind a distinct backend type/feature gate until parity and output verification pass; the existing Media3 path and owned-staging cleanup remain rollback fallback for formats they actually verify.

## Known unknowns

- #274's exact AVC CICP primaries values are unavailable in supplied logs. The next failure will record expected and observed values separately.
- 8-bit AVC/HEVC playback, timestamp/frame counts, audio sync, dimensions, and CICP have CI/unit evidence but need F23 export verification. No 10-bit grading precision, HLG/PQ F23 success, preview/export parity, or performance/ANR claims are established.
- A 3840×1634 project canvas and 3840×1632 requested output are different project/output settings. Without the matching project+job snapshot, the exact upstream setting that selected 1632 is unknown; the export verifier must retain exact-dimension matching.
