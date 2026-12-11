# External engine integration boundary

This document records a review boundary for future separately developed engines. No external engine is integrated or assumed compatible by this document.

## Current application-owned contract

The export pipeline is owned by `ExportBackend` and `ExportBackendFactory`. Backend selection, validation, preparation, rendering, cancellation, and release are application contracts; a candidate engine must not bypass them. `Media3TransformerBackend` currently owns the supported MP4 path, produces only into app-owned `.cinema_cut_pro_staging`, runs `verifyPlayableMp4` before reporting success, and relies on `BatchExportManager`/`ExportedVideo` to publish only verified output. Any engine adapter must preserve this staging boundary and fail-closed verification.

The export plan is internal to `Media3TransformerBackend` and encodes resolved clip ranges, tracks, audio policy, frame timing, color evidence and output color policy. An engine cannot safely infer those decisions from a `TimelineProject` alone. Before extracting a public contract, review the full plan construction, timing math, source URI/proxy resolution, color evidence conflict handling, and unsupported-feature validation. Do not copy a partial parallel interpretation.

## Candidate adapter boundary

A future adapter should be a thin implementation behind the existing backend factory, with an explicit capability declaration and validation result. It must receive a fully resolved immutable render request containing:

- ordered video/audio samples with source identity, in/out points and timeline placement;
- exact rational frame rate, dimensions, rotation and audio parameters;
- selected effects and their versioned parameters, including explicit input/output color spaces and range;
- provenance and confidence for source color evidence (unknown/conflicting must remain unknown/conflicting);
- a unique app-owned staging destination and cancellation signal;
- a verification contract requiring reopen/probe/decode before completion.

The engine must not independently publish to user-selected destinations, silently substitute a codec/resolution/color transform, or treat metadata tags as proof of pixel conversion. Unsupported formats must be rejected before rendering. Cancellation and all error paths must leave pre-existing user files untouched and clean only adapter-owned staging artifacts.

## Evidence required before adopting any external engine

For each candidate, review actual source/repository links, license and notice obligations, pinned version/commit, supported ABIs and Android API levels, minSdk 24/targetSdk 36 compatibility, arm64 behavior, 16 KiB page compatibility, native toolchain, dependency and symbol collisions, FFmpeg/VLC versions and script constraints, serialized-project compatibility, and reproducible non-release build/test evidence. For media behavior, require sample fixtures covering timestamps, audio, color signaling and decoded pixel patches; codec/profile claims alone are insufficient. ProRes or APV support must not be advertised until source and output verification demonstrate it end to end.

No external engine source, binary, license, or integration is included in this change. This boundary is preparatory only; it does not assert that an engine is compatible or that any new codec is supported.
