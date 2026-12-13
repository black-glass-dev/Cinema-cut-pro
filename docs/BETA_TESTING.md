# Physical-phone beta test guide

This is a debug-signed, arm64-v8a testing build, not a store release. Do not update an installed copy unless its signer certificate has been verified to match. Do not uninstall or clear app data to work around installation or preview problems; first create and verify an independent project backup.

## Preview regression checks

1. Open a project with a non-black video clip. Pause on a visible frame and open the color workspace.
2. Drag Exposure and a color wheel back and forth for several seconds. Repeat while playing. Note any black flash, whether the latest grade appears, and whether playback audio and playhead continue normally.
3. Seek to another point, switch to a different clip, and repeat one paused and one playing adjustment. Note whether the preview source or surface appears to reload.
4. Tap **Diag** in the color workspace to copy the preview diagnostics, then paste the text into the bug report. Include phone model, Android version, whether the clip is a proxy or original, and steps to reproduce. No USB or logcat is needed.

A passing 25 ms automated screen sampler cannot exclude flashes shorter than its sampling interval. Physical-phone reports are still needed, especially from older devices.

## Color-math compatibility

The color workspace exposes a **Math vN** selector. Existing v1/v2 projects keep their saved math version until the user explicitly chooses another version. The selector is reversible: choose the prior version to restore its corresponding math behavior; the change is saved as one undoable action. Version 3 uses the newer linear-light CPU bitmap exposure path. Compare before/after on a duplicate or backed-up project before saving over important work.
