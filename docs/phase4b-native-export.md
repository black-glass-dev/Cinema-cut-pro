# Phase 4B — native export crash evidence and next steps

## Evidence available

The user-provided #234 Galaxy F23 / Android 14 report correlates an export start at 2026-12-08 10:42:22.120 UTC, last coarse stage `backend selection`, an OS `native crash` reason at 10:42:24 UTC, and process `com.aistudio.chromapro.xzvqpw`. This confirms Android classified that process exit as a native crash during the export window. It does **not** identify a signal, abort message, crashing thread, module, PC, or root cause. The report explicitly said the native tombstone stream existed at the time #234 inspected the exit, but #234 did not parse or save it. The agent cannot inspect the phone's present OS history remotely; Android may have aged out the trace.

## Backend-selection path inspected

`BatchExportManager.runExportInternal` enters the foreground service's `Dispatchers.IO` worker and selects the backend before runtime validation, `prepare`, or `render`. `ExportBackendFactory.createAllBackends` constructs only `Media3TransformerBackend`; the selector calls its capability query and project validation. That backend constructor creates ordinary Kotlin/Java fields and a main-thread Handler; it does not explicitly load an app JNI library. The selected capability path queries ActivityManager/DisplayManager, EGL/GLES extension information, and Android `MediaCodecList` / codec capability APIs. Codec/MediaExtractor and framework code may cross Android native/vendor boundaries; `runCatching` can handle Java exceptions but cannot catch process-signal termination.

The capability probe previously called `GLES20.glGetString` without checking for a current EGL context. The export selector runs on an IO worker and normally has no current GL context. The new guard avoids the GLES call when no context is current; the capability decision then uses the cached render-target result or reports unavailable rather than invoking GLES without a context. Device color capability results are cached once per backend instance, avoiding duplicate `MediaCodecList` enumeration for both HDR and 10-bit capability fields. This is a confirmed invalid-context call path and a targeted fix; it is **not proven to have caused the #234 native crash**.

No app-owned `System.loadLibrary` / JNI call is reachable from `createAllBackends`, `getCapabilities`, or selector validation in the inspected current code. `NativeColorEngine` loads later during post-export MP4 verification; `NativeExportCore` belongs to a separate pipeline and is not selected by this factory. The system/vendor codec service remains one possible native boundary, not an identified culprit.

## Tombstone retrieval behavior in this patch

On Android 12 / API 31+, **Find trace** searches the retained `ApplicationExitInfo` records and matches native-crash records to the saved export diagnostic by process name and the rendered one-second exit-time interval; new reports also include and require PID. It does not overwrite diagnostic history or read trace bytes during lookup. If a matching record remains, the user can review a metadata-only summary and, after an explicit sensitive-data warning, choose a Save As destination for the raw trace. Copy is byte-for-byte, never UTF-8, capped at 16 MiB, and includes a SHA-256. The app labels the protobuf unparsed and cannot claim malformed/valid without a schema parser. It does not automatically upload or share anything. If Android no longer provides that exact trace, the UI says so and asks for one controlled reproduction only after the old record has been checked.

For a reproducible future report, durable sub-stages now bracket factory construction, selector capability checks, display/EGL/codec inventory, codec profile scanning, project validation, and selected encoder-support checks. These locate the last completed operation only; they cannot establish the crashing thread.

## Symbols

The release workflow now captures unstripped arm64 JNI `.so` files from the same debug-native build, requires `.debug_info` and ELF build IDs, and verifies each archive's build ID against the corresponding library embedded in the APK. It attaches the symbol archive and checksum to the test release and retains a CI artifact. This enables symbolication of app-owned JNI modules if present in the trace; it does not supply Samsung/vendor framework symbols or prove one of those modules crashed.
