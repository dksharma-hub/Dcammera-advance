# D.Camera Pro Engine

## Current implementation status

The `feature/pro-camera-engine` branch introduces a Camera2 capability and request-control layer while keeping the existing CameraX preview and capture flow intact.

### Implemented in this branch

- Per-active-camera capability discovery through Camera2 characteristics.
- ISO and exposure-time range discovery.
- Manual sensor capability detection.
- Manual ISO + shutter request application, with strict range validation.
- Return to automatic exposure.
- Manual lens focus-distance request and return to continuous autofocus.
- White-balance preset capability discovery and supported-preset request application.
- 3–5 frame exposure-bracket EV calculation, clamped to the camera's supported shutter-time range.

### Important integration status

These APIs are an engine layer, not yet wired into the existing Pro screen or the photo capture button. Exposure bracketing currently calculates sequential frame settings; a capture coordinator still needs to apply each setting, capture each image, handle failures, and restore the user's previous camera state.

### Not yet implemented

- End-to-end DNG/RAW file writing and metadata validation.
- Live histogram from ImageAnalysis frames.
- Focus peaking and focus magnifier preview overlays.
- End-to-end exposure-bracket capture and bracket file grouping.
- On-device verification across multiple Camera2 hardware levels and manufacturers.
- Automated Android build/test verification for this branch.

## Compatibility and safety

- Never infer support from the phone model. Read the active camera's characteristics.
- Front and rear cameras can expose different capabilities.
- Unsupported controls must be disabled or reported unavailable in the UI.
- Manual sensor mode changes exposure behavior; switching back to auto is exposed explicitly.
- Exposure bracket values are clamped to the reported sensor exposure-time range. A later capture coordinator must also account for actual frame-result metadata and restore automatic controls even after capture errors.
- This feature branch is additive. The default `main` branch remains unchanged.

## Next engineering steps

1. Connect the capability snapshot to the active CameraX camera binding.
2. Add the Pro control panel for ISO, shutter, focus, and white balance.
3. Add a sequential capture coordinator for exposure bracketing.
4. Add RAW/DNG capture using a verified Camera2 capture-result path.
5. Add ImageAnalysis-based histogram and preview overlays.
6. Build and test on physical devices with different Camera2 capabilities.
