# Isolated SDR Main10 EGL/MediaCodec spike

This experiment is instrumentation-only under `app/src/androidTest/java/com/example/exportspike/`. It is not invoked by the normal export backend and must not be used to enable the SDR Main10 UI option.

## What it attempts

- Queries regular codecs for HEVC Main10 profile support, surface color format and the requested 320x240@24 size/rate before configuration.
- Requests a surface-input HEVC Main10 encoder with BT.709 primaries, Android's generic SDR transfer enum, and limited range. It does not signal HLG/PQ or attach HDR mastering metadata.
- Queries EGL for a window config with at least 10-bit RGB channels, reports chosen EGL RGB/A sizes and EGL version, renders deterministic red/green/blue patches plus a horizontal red ramp, and attempts packed RGB10 window-buffer readback. If GLES supports it, the readback counts distinct red levels and rejects <=256 (an 8-bit bottleneck); unsupported readback is recorded as unavailable. It then timestamps 48 frames, drains/muxes MP4, and removes the cache file during cleanup.
- Logs encoder output `MediaFormat`, native FFmpeg output metadata, sample count and exact SPS depth. It fails rather than claiming success if output SPS is not 10/10 or if reported output color metadata is not SDR BT.709 limited-range.
- A missing compatible encoder/configuration is an assumption skip with an explicit reason. That means unsupported/unverified, not a successful export.

## Build and device execution

CI compiles instrumentation code with `:app:compileDebugAndroidTestKotlin`; CI does not run the test on a device. On a connected arm64 test device, use:

```sh
./gradlew :app:connectedDebugAndroidTest --tests com.example.exportspike.SdrMain10EglCodecSpikeTest
```

Capture `SdrMain10Spike` logcat output and retain the test result. A real F23 run remains required for device-specific evidence.

## Important limitation

The EGL numeric readback observes the encoder input window buffer when the GLES implementation supports packed RGB10 reads; this can catch an 8-bit EGL surface, but does not inspect compressed/decoded pixels. The chosen EGL config must report RGB >=10; muxed SPS and CICP are independently inspected. This still does **not** prove the app's grading intermediate retains precision, and no decoded-ramp numerical comparison or project/effect parity test exists. Until those checks pass, Main10 profile + 10-bit SPS are insufficient to claim a genuine high-precision grade/export path.
