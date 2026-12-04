# Layer system implementation audit

**Reviewed:** 2026-10-10 against [`LAYER_SYSTEM_SPEC.md`](LAYER_SYSTEM_SPEC.md) and the current Kotlin/Compose source. This is a source review, not a device acceptance report.

## Current implementation status

| Area | Source status | Remaining acceptance evidence / gaps |
|---|---|---|
| Persisted mode selection | Present | App default and per-project override are source-present; Android persistence/UI tests have not run in this environment. |
| KineMaster import choice | Present | The picker shows Main Layer / Layer choices and disables Layer while the Main Layer is empty. Real-device crash report is still unresolved; no stack trace or device reproduction is available. |
| Main Layer insertion | Partial | Main imports are routed to the Main row, appended after its current end, and advance the playhead. The spec's nearest-side insertion behavior and one-second minimum are not implemented/verified; transitions are not supported by the current export path. |
| Node Video import | Present; import-thread safety corrected in source, device crash still unverified | Picker bypasses the dialog and routes selected items through layer insertion in deterministic order. Project/history updates now run on the ViewModel main dispatcher while document access, file copy, and media probing use IO; project switches during import are rejected safely and failures are surfaced. The previous implementation mutated non-thread-safe history/project state from an IO coroutine while the editor remained interactive, a confirmed race condition and plausible crash trigger. It has not been proven to be the handset crash's root cause because no crash log/device reproduction is available. |
| Layer numbering and ordering | CI-tested source | The Main row is not counted as Video 1; new rows use the lowest unused number, empty rows can be reused, and a reused row is moved to the newest/top z-order. Focused Kotlin regressions passed in CI. |
| Layer placement and image duration | Present, source-only | Layer items start at the playhead without advancing it; image duration uses the project default bounded to 0.25–15 seconds. |
| Preview composition | Present, source-only | Main clips are the transport driver when present. With an empty Main row or a Main gap, the lowest active visible row drives playback and other rows are composited above it. Overlay-only projects use visible clip bounds as their preview duration; playback across overlay-only clip boundaries has a regression test. No handset playback test has run. |
| Export duration for overlay-only projects | CI-tested source | Timeline render resolution and the Media3 validator/planner now use the Main duration, or visible video-layer duration when Main is empty. The Robolectric validation regression passed in CI. This does not make the export backend a full NLE renderer; it still rejects unsupported operations/effects as documented in the export feature matrix. |
| Save/load and undo | Existing source support | Serialization and history paths exist, but the newly changed mode/import flows have not been round-trip/device tested. |
| Layer edit controls | Partial | Rename, reorder, pin, move-to-Main, trim/split/delete and transforms have source paths. The full spec's restricted Main move/trim rules, dedicated Bring-to-Front/Send-to-Back controls, and transition workflow are not demonstrated as complete. |

## Changes in this pass

- Fixed video-row numbering so the fixed Main row does not consume `Video 1`; fill a numbering hole rather than duplicating a label.
- Reuse an empty non-Main video row on `layer` import, and move that reused row's content to the newest z-order.
- Use the original imported filename as the clip label while keeping a stable numbered video-row label.
- Treat an empty Main Layer as a usable Node Video project for preview and export duration; use the lowest active visible layer as the transport source and scan subsequent visible rows at clip boundaries.
- Added controller, resolver, playback-boundary, and export-validation regression sources for these paths.
- Follow-up source investigation found media-import work ran wholly on `Dispatchers.IO` while mutating `TimelineViewModel` state and the unsynchronized `TimelineHistoryManager`. Kept document access/copy/media probing on IO, moved project/history changes to the ViewModel main dispatcher, guarded against switching projects mid-import, and surfaced import failures instead of silently swallowing them. Added focused tests for Node Video's empty-Main and successive-layer insertion plans. This is a confirmed race fix, but not a confirmed explanation for the reported device crash.

## Test/build gate

Host C++ Timeline Core v2 tests passed with **170,624 assertions**; native export/decoder host tests passed. GitHub Actions run `47334694058` passed Kotlin/native compilation, the full JVM suite (including the new focused regressions), native host tests, FFmpeg checks, APK assembly, and packaged-license validation for commit `d31aa43`. Test APK #152 is at https://github.com/black-glass-dev/Cinema-cut-pro/releases/tag/android-test-152-1. The local environment still lacks Java/JDK, Android SDK, `adb`, emulator, and device; physical-device acceptance remains necessary before claiming the modes work end-to-end.
