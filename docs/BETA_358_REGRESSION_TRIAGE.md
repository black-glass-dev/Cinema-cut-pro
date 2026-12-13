# Beta #358 regression triage (82a7d43)

## Evidence and limits

- User report: Samsung F23 (SM-E236B, Android 14); color UI and preview are substantially less usable; proxy creation fails.
- User-captured preview counters: `engine=MEDIA3_FALLBACK`, `gradeUpdates=273`, `redundantGradesSuppressed=0`, `seeks=162`, `prepares=1`, `firstFrames=68`, `effectInstalls=1`, `playerViews=88`, `playerViewReleases=87`, `errorPresent=true`.
- User-captured proxy failure: 3840x1632, 25 fps, 10-bit, transfer=3; target 1280x544 AVC; `OMX.qcom.video.encoder.avc` `native_setup error 0xfffffff4 (NO_MEMORY)`; configuration requested profile 8, 5 Mbps, surface input, priority 1, operating-rate `2147483647`. Advertised support does not establish runtime allocation. The error alone does not establish ordinary RAM exhaustion.
- The final-HEAD Android, GLSL, and Main10 workflows passed for #358; those are not user-device acceptance. The #358 preview instrumentation workflow was in progress at last query and has **not** established the F23 gesture/flash outcome.
- The exact comparison candidate #244 is release commit `936d0dec00608219aa43bcf57e261c4d4aca4a4d`. Comparing that source with #358 shows intervening changes to preview lifecycle/metrics, resource coordination, proxy backend diagnostics, and color workspace components; the beta labels alone do not isolate cause. The current safe checkout is exact remote HEAD `82a7d43`; the dirty original checkout was not touched.

## Official workflow/UI principles translated (not claims about proprietary internals)

The Resolve 18 Colorist Guide describes a viewer that shows the playhead frame, controls for bypass/comparison, and adjustable panels that can be hidden to make room for the viewer. It treats color controls as direct image adjustments and explains local grade versions. The Resolve 17 guide distinguishes proxy files from timeline proxy resolution and render cache; proxy metadata/timecode/frame rate should correspond to originals, and proxies are easier-to-edit working media, not an assertion that they are mathematically/colorimetrically identical to camera originals. This informs a phone UI with a persistent viewer, compact direct controls, explicit compare/bypass, and explicit proxy/original status; it does not imply implementation equivalence.

## Android/Media3 constraints

The project pins Media3 1.11.1. Its version-tagged `ExoPlayer.setVideoEffects` source documents passing `VideoFrameProcessor.REDRAW`; the 1.11.1 `MediaCodecVideoRenderer` routes that marker to `videoSink.redraw()` only when the sink is initialized. Issue #2363 clarifies that this path is for changed parameters in an already-installed graph, not changing the effect list. An attempted change to use REDRAW for paused parameter updates was reverted before validation. Code inspection of Media3 1.11.1 found a critical prerequisite: its `DefaultVideoFrameProcessor` throws `UnsupportedOperationException` unless `enableReplayableCache` is true, and caches use additional resources. The app's standard ExoPlayer default renderers do not expose that setting through `setVideoEffects`. Therefore REDRAW is not viable without a supported processor-factory configuration and resource validation; the app retains its prior exact same-position seek refresh. Paused-frame freshness remains a device-test requirement, not a claimed fix. Do not treat queued instrumentation as evidence of success. ExoPlayer's `setForegroundMode` docs caution that held decoders can block other media components, so it is not enabled as a generic proxy fix. Android `MediaCodec.CodecException` exposes `isTransient`, `isRecoverable`, `getErrorCode`, and diagnostics; a transient exception can be retried after a delay, while a reclaimed codec is terminal and must be released.

## Initial code-path observations; not yet device-verified causes

- `ProxyGenerationWorker` caps this input's proxy dimension at 1280 and selects Media3 Transformer AVC. `Media3TranscoderBackend` sets `DefaultEncoderFactory.Builder.setEnableFallback(false)` (changed locally to `true` as a limited mitigation). Media3's documentation describes this as format fallback when the requested format is unsupported; it can change MIME type, resolution, or bitrate. It does **not** promise recovery from a codec that advertises support and then fails at native setup. No enabled FFmpeg transcoder implementation exists (`OptionalFfmpegTranscoderBackend.isAvailable == false`), and there is no established software encoder fallback in the app. A size reduction alone is not evidence it will cure this codec's setup failure.
- Proxy generation obtains `MediaResourceCoordinator.acquireProxy()`, which suspends registered preview participants and waits for engine release completion before starting Transformer; lease cleanup resumes preview. Need verify exact F23 behavior and diagnostics around all participants before claiming no overlap.
- Color screen currently forces Media3 preview for live grading when the preferred engine is not Media3. It also switches to original-source preference in color mode. This means entering color mode can change engine and source; slider changes should not themselves prepare/change source. Diagnose from per-event timestamps rather than aggregate counters.
- `Media3PreviewPlayer` requests a throttled exact seek for paused-grade refresh because the paused effect graph does not reliably redraw after effect-list installation. Removing those seeks without a verified redraw path would leave stale grades. Stable-view churn has not yet been causally attributed from aggregate attachment/release totals.
- The color panel uses a portrait-like scrollable tab/control composition while the independent editor viewport remains at the current `viewportWeight` (default 0.4). This is a plausible viewport/visible-control pressure point, not proven to explain all touch failures.

## Source links

- [DaVinci Resolve 18 Colorist Guide](https://documents.blackmagicdesign.com/UserManuals/DaVinci-Resolve-18-Colorist-Guide.pdf?_v=1670313610000)
- [DaVinci Resolve 17 New Features Guide](https://documents.blackmagicdesign.com/SupportNotes/DaVinci_Resolve_17_New_Features_Guide.pdf?_v=1614240010000)
- [Media3 ExoPlayer reference](https://developer.android.com/reference/kotlin/androidx/media3/exoplayer/ExoPlayer)
- [Media3 1.11.1 ExoPlayer source (`setVideoEffects(REDRAW)`)](https://github.com/androidx/media/blob/1.11.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/ExoPlayer.java)
- [Media3 1.11.1 renderer implementation of REDRAW](https://github.com/androidx/media/blob/1.11.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/video/MediaCodecVideoRenderer.java)
- [Media3 issue #2363: paused effect redraw](https://github.com/androidx/media/issues/2363)
- [MediaCodec.CodecException reference](https://developer.android.com/reference/android/media/MediaCodec.CodecException)

## Acceptance boundary

Build/CI success, an emulator run, advertised codec capabilities, or an APK publication does not establish Samsung F23 acceptance. Report separately what is source-verified, emulator-tested, and physically verified. Do not claim proxy equivalence to originals, black-flash resolution, or universal codec availability without corresponding evidence.
