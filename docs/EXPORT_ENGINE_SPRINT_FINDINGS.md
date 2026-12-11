# Export engine sprint findings (current evidence)

## Concrete defect addressed in this sprint

`createPlanOrThrow` recorded source color evidence from `sourceVideoOrdinal == 0` (falling back to the first listed stream), while Media3 effect selection used the first `videoStreams` list entry unconditionally. A non-ordinal-sorted stream list could therefore validate one stream's color interpretation and select effects based on another. Export evidence and effect selection now share `primaryVideoStream`, which prefers ordinal zero and falls back only when no ordinal-zero stream is present. A JVM regression test reverses list order and proves that an exact-709 later stream cannot mask unknown primary-stream evidence.

## Known unresolved export issues / evidence limits

- F23 #274: AVC encoding and depth verification completed, then CICP primaries verification failed. The actual expected/observed primaries, transfer, matrix, and range were not captured in the provided record. Root cause remains unknown; do not attribute this failure to a particular CICP value. Current verifier emits requested CICP plus native FFmpeg and Android raw/mapped observations for each signal.
- F23 #271: HEVC Main10 profile was reported, while SPS and descriptor both measured 8/8. Rejection was correct. This does not show that every requested Main10 configuration will behave identically, but the production SDR Main10 path remains disabled pending a validated precision-preserving pipeline.
- Source identity is fail-closed: unknown, generic SDR-only, contradictory, HDR, Log without a supported transform, and unimplemented full-range conversion are not silently promoted to Rec.709 identity. An explicit profile choice is an interpretation, not source evidence.
- The current export color-effect gate rejects conversions whose transform is not validated. No Sony Log-to-ACES-to-Rec.709 path is certified by this sprint. The shader's existing grade-disabled early return and Android decoder-to-GL range behavior still require real GPU/device tests.
- The existing EGL Main10 spike checks advertised/configured surface properties and encoded SPS/signaling, but does not yet decode output patches and compare numerical precision. It is not production support evidence.

## Support state represented by current implementation

| Request | Current status |
| --- | --- |
| 8-bit AVC/HEVC, exact tagged limited-range Rec.709 | Intended identity path; output is independently verified. End-to-end Android render/import/decode instrumentation and F23 confirmation remain outstanding. |
| 8-bit full-range, unknown/generic/conflicting color, Log/HDR, non-709 conversion | Blocked unless a validated conversion path exists; no silent retag or fallback. |
| SDR HEVC Main10 | Experimental spike only; production selection blocked. |
| MP4 AVC/HEVC | Existing backend path, subject to validation and successful verification. |
| ProRes/APV/other future codecs | Not claimed or advertised as supported by this work. |
