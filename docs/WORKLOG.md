# Work log

- Audited the AVC/Rec.709 export route from settings/profile selection through Media3 `DefaultEncoderFactory`, MP4 output inspection, and native FFmpeg probing; F23 #274 still has no retained primaries values.
- Added an export color-intent plan and source MediaFormat/depth evidence snapshot consumed by the real Media3 output verifier; these describe intent/observation, not encoder proof, and do not alter serialized project models.
- Added generated AVC Rec.709 reference fixture checks for FFprobe stream tags and app ISO-BMFF `nclx` parsing; extended bounded `stsd` sample-entry traversal so the app probe can inspect actual AVC sample-entry `colr` boxes.
- Added an isolated instrumentation-only EGL RGB10 + queried HEVC Main10 surface encoder / MP4 mux experiment with SPS and SDR metadata checks; it is not wired to export and decoded numerical comparison remains unimplemented.
- CI compiles the instrumentation spike and runs JVM/native fixture suites without building or publishing an APK; hardware execution remains F23-unverified.
