# Preview and grading behavior at the verified beta baseline

This note describes the current Media3 shader path; it is not a claim of DaVinci Resolve parity.

## Preview update path

`VideoViewportSection` observes the project and calls `TimelinePreviewController.onProjectChanged`. For a grade-only change that leaves clip identity, source mapping, frame rate, selected source and decoder stable, `PreviewUpdatePolicy.canUpdatePreviewGradeWithoutSeek` permits an in-place update. The controller evaluates the project grade at the current playhead and calls `Media3PreviewPlayer.updatePreviewGrade`. `VideoAdjustmentEffect` publishes the immutable parameter object with an `AtomicReference`; the Media3 GL shader reads the latest snapshot per rendered frame. Playing edits therefore do not rebuild the decoder or effect graph on each slider event. While paused, changes are coalesced and request a same-position exact seek to redraw the held frame. Seek/source changes still use the project controller's source/time mapping.

The grading screen temporarily chooses Media3 for live GPU grading when another selected preview engine cannot provide it. A Media3 effect failure is surfaced; the viewport can fall back to LibVLC, and the grading UI displays that live GPU grading is off. That fallback is watchable playback, not a graded frame.

## Change in this batch

Entering preview-grade mode while paused previously used a separate plain `seekTo(currentPosition)` redraw path. That seek inherited the player's normal seek policy, unlike the exact, coalesced slider-refresh path. It could target a nearby sync frame and duplicated the paused refresh logic. It now uses the same cancellable exact-refresh mechanism. The slider's spring animation also previously followed every pointer-motion value, so the thumb/fill could trail the finger. Dragging now renders the direct finger fraction; the restrained spring remains for non-gesture updates. Panel and slider motion now observe Android's global animator-duration scale and switch to immediate transitions when system animations are disabled.

This is a code-path correction, not a measured fix on hardware: this environment has no Android device/emulator, so stale-frame/color-jump reports and actual slider-to-visible-frame latency cannot be reproduced here.

## Current shader order and known color semantics

The production fragment shader currently performs:

1. Input transfer decode selected by the stored input-log profile, when one is selected; then input gamut matrix when the color-transform binder provides one.
2. White-balance channel multipliers, exposure/brightness, contrast, highlights/shadows, whites/blacks, fade, then Lift/Gamma/Gain/Offset.
3. Master/RGB/luma curves, hue/saturation curves, clarity/structure/dehaze, saturation/vibrance, HSL bands and qualifier, color-balance wheels, RGB channel mixer/multipliers/offsets, and optional LUT (pre- or post-output according to LUT placement).
4. Skin-tone protection, vignette, grain, output gamut matrix, selected tone mapping/output transfer, optional post-output LUT, sharpening, and final output clamp for SDR.

The implementation contains specific approximations that must be understood. With input profile `None`, `decodeInput` is pass-through; common Rec.709 code values are not automatically EOTF-decoded before the creative controls. Temperature/tint use simple RGB multipliers rather than a chromatic-adaptation model. HSL bands linearly interpolate neighboring bins (not a full hue-qualifier model), and the balance/effects implementations are bespoke. Existing user projects retain these serialized parameters; changing their global numeric meaning would require explicit versioned migration/compatibility handling, so this batch does not silently alter their appearance.

Log profiles must be individually selected and are not interchangeable. `MCpro mslog3` is not mapped by implication to Sony S-Log3. The S-Log3 host vector is only a named S-Log3 vector. Input range evidence and output color signaling remain a separate source/output concern; a shader pixel pass alone does not prove encoded video tags.

The available host EGL vectors use RGBA32F and independently fixed expected pixel values for neutral gray/color, saturation, a combined Lift/Gamma/Gain/Offset case, temperature/tint, exposure, Log-to-gamut transform, LUT and tone mapping. Those tests validate the shader arithmetic on host Mesa, not Android GPU driver precision or end-to-end source decode/display behavior. DaVinci reference renders/version/settings are not present; exact Resolve numerical equivalence is UNVERIFIED.
