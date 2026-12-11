# Export source-color evidence (current status)

## Evidence flow

For each video stream, `AndroidMediaAnalyzer` reads the corresponding `MediaExtractor` `MediaFormat` fields and independently invokes `NativeColorEngine.nativeProbeFdTrack(fd, videoOrdinal)` when the native library and URI descriptor are available. The native probe selects the requested video ordinal from FFmpeg's `AVFormatContext` and returns `AVStream` index, ordinal, codec-parameter primaries/transfer/matrix/range, depth, and evidence source. The analyzer verifies the returned ordinal before accepting *any* native fields and stores both Android and native observations on `VideoStreamInfo`; it does not replace one with the other.

The bounded ISO-BMFF `colr/nclx` parser is currently an independent parser/test path, not a second runtime source used by `nativeProbeFdTrack`. FFmpeg's demuxer supplies codec parameters for MP4 tracks. The generated tagged AVC and HEVC fixtures compare ffprobe and native stream values; the AVC fixture also compares nclx values. A generated two-video MP4 uses different Rec.709 and Rec.2020/PQ tags and probes each video ordinal independently. An untagged HEVC fixture retains unspecified FFmpeg codes. These checks test parsing and track-ordinal selection, not Kotlin MediaExtractor behavior on-device, decoded pixel values, or Media3 device export.

## Decision behavior

- Exact limited-range CICP Rec.709 identity requires native primaries=1, transfer=1, matrix=1, native limited range=1, and no contradiction with explicit Android tags. Full-range BT.709 requires a full-to-limited conversion and is blocked until validated. Android `COLOR_TRANSFER_SDR_VIDEO` alone never satisfies that requirement.
- Native library unavailable, descriptor open failure, absent/unspecified fields, malformed probe result, or ordinal mismatch leaves source evidence unknown and blocks export with a reason.
- Contradictory Android/native observations remain a conflict and block export.
- Explicit project Log parameters take precedence over generic SDR track signaling, but the selected Log conversion remains blocked until a validated export pixel conversion exists. Generic vendor-log labels are not mapped to a vendor curve.
- A non-default `inputColorSpace` is described as a user assumption, not detected metadata. Its required conversion is still blocked. The default Rec.709 value in legacy serialized projects is not treated as evidence of user intent.
- HDR remains blocked pending validated HDR-to-SDR or HDR-preserving pixel processing. The existing 8-bit output path only proceeds for sources with sufficient exact source evidence; old imported metadata without native evidence requires reanalysis and otherwise remains blocked.

## Decoder-to-GL range/transfer assumptions and matrix evidence

The Media3 `VideoAdjustmentEffect` receives a texture produced by AndroidX Media3's decoder/frame-processing graph. The app shader samples `texSampler` as RGB; it does not receive the original Y′CbCr code values or an explicit range uniform. Android `MediaFormat`/native CICP values describe stream signaling, not the numeric range and transfer function of the RGB texture after the decoder and Media3 conversion stages. The source tree does not establish whether a given device decoder emits normalized full-range RGB, how limited-range expansion is applied, or whether transfer decoding is performed before the app shader. Therefore the shader currently assumes its sampled RGB still needs the selected curve decode, but that assumption is not verified across MediaCodec/Media3 devices. Full/limited test vectors and on-device decoded pixel measurements are required before any range conversion is enabled.

The current native color-engine primaries matrices are generated from the declared chromaticity definitions in `color_matrices.cpp`; metadata naming a primaries set is not pixel evidence. This audit did not locate an authoritative Sony matrix reference-vector set paired with this app's S-Log3 shader/domain conventions, nor obtain decoded device patch measurements. The Sony document cited below substantiates the S-Log3 curve formula only; it does not establish the app's S-Gamut3.Cine matrix application or decoder behavior.

## Explicit non-claims and follow-up

The S-Log3 CPU curve reference tests validate only the published curve function and anchors from Sony's *Technical Summary for S-Gamut3.Cine/S-Log3 and S-Gamut3/S-Log3* (https://pro.sony/s3/cms-static-content/uploadfile/06/1237494271406.pdf). They do not validate S-Gamut3.Cine, MediaCodec range/transfer behavior, encoded/decoded pixels, or MCpro24fps `mslog3` equivalence. Metadata agreement does not prove decoded pixels or output tagging. The analyzer records native stream ordinal; Media3's selected video-track behavior still needs device-level confirmation for unusual multi-video containers. User-assumption affordances are limited to existing project input-color settings and export diagnostics; a dedicated explicit assumption UI is not implemented. The isolated Main10 EGL spike still has no decoded ramp/patch comparison or paired 8-bit control, and production SDR Main10 remains disabled.
