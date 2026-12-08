# Phase 4A implementation and validation notes

## GL error queue audit

Repository-wide `rg glGetError` over tracked source found calls in:

- `AdjustmentShaderProgram.kt`: precision-probe cleanup and post-draw/error check; both now use the shared 32-read bounded drain.
- `SharpenShaderProgram.kt`: post-draw check; now uses the shared bounded drain.
- `LutTextureManager.kt`: stale-queue, upload and parameter checks; existing `drainGlErrors` uses a bounded 32-read helper. No unbounded `glGetError` loop remains in these paths.
- Native source: no `glGetError` occurrence was found under `app/src/main/cpp`.

A persistent queue reports exhaustion rather than success. The precision probe sets its reported capability to unknown and aborts rendering if it has no current EGL context or cleanup sees GL errors. Cleanup restores framebuffer, active texture and prior 2D texture binding; a cleanup error is attached as suppressed when a probe exception already exists. The capability UI reports render-target (RT) attachment support, not end-to-end precision. No rendering precision was changed.

Focused unit tests cover a queue that clears, a permanently non-empty queue, missing/lost context, and a healthy cleanup. Android compile/unit execution still requires CI: this sandbox has no Java runtime.

## Export process exit diagnostics

The worker persists only the coarse export stage, stage/start timestamps, process name/PID, and staging output basename in app-private preferences. Stage values are bounded and sanitized; project/media names and URIs are not included in the user-facing report. Next launch correlates the saved process identity and timestamp against Android `ApplicationExitInfo` where supported, distinguishes Java crash, native crash, ANR, low memory, other and unknown, and does not presume an unrelated/latest exit belongs to the export. API 31+ native trace streams are protobuf; the implementation only checks whether a stream is available, closes it, and explicitly reports that the tombstone was not parsed or attached. Nothing is auto-shared.

On recovery, only a basename-validated file whose canonical parent is the app's `.cinema_cut_pro_staging` directory is removed. User-selected export destinations and project files are not touched. Handled failures continue to use the existing backend failure/cancel cleanup paths.

Phone access: open the app after relaunch; the diagnostics dialog appears when a report is saved. Alternatively open **Settings → Diagnostics → View / copy crash diagnostics → Copy report**. The report remains local until the user chooses to copy it.

## Preview surface lifecycle findings (audit only)

`TimelinePreviewController.switchEngineType` pauses the old engine before replacing the preview engine, loads the active clip into the candidate before publishing it, and schedules old-engine release after a short handoff. `PlayerViewContainer`'s Compose `AndroidView.onRelease` detaches Media3's PlayerView (`view.player = null`); engine-switch removal/recreation is therefore a plausible surface lifecycle contributor, but the code inspection alone does not establish the device failure's cause. Slider updates were not shown to recreate the AndroidView in this trace.

The provided Media3 PR 3470 fixes a distinct `ExternalTextureManager.releaseAllFramesLatch` double-read/null race on GL-thread release. The reported `VideoFrameProcessingTaskExecutor.invoke/FutureTask.get` timeout while applying `setOutputSurfaceInfo` is not the same stack or bug, and this app does not call that Media3 internal method directly. No timeout was increased and no error was suppressed. There is not enough repository evidence to implement a safe lifecycle fix for the F23 timeout without device traces/reproduction.
