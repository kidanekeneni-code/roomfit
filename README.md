# RoomFit

Android app by Keneni Kidane: measure a room with the phone camera, check if a
bed or furniture fits in the corner, and preview wall paint colours live.

- **Measure** — ARCore tap-two-points distance (m / cm / ft), floor distance,
  height difference, quality warning, save + photo.
- **Bed / Furniture Fit** — room + bed sizes, fits / does not fit, best
  direction, space left, widest walkway, tight warning, AR rectangle on the
  floor (move by tapping, rotate, swap), and a 2D manual plan.
- **Paint Colour** — live camera: tap the 4 wall corners, choose a colour,
  translucent overlay keeps wall light and texture. Photo mode for manual use.
- **Saved** — measurements, fit checks, paint previews and photos, stored
  only on the phone.

Offline, no account, $0. Manual mode works when ARCore is not supported.

## Honest limits

A phone camera is not a laser measure. Best about 0.5–5 m in good light on a
textured floor/wall. Dark, plain white, glass, mirrors and fast movement give
poor tracking. Measure twice and keep extra space for a bed.

Paint preview v1 tints the shape you mark. Windows, doors and furniture inside
that shape are also tinted; automatic window/door cut-out is future work.
Screen colour is a preview, not the exact paint colour.

Saved AR layouts store sizes and angle, not a promise that the rectangle
returns to the exact same physical spot after the app restarts. Re-tap the
floor to place it again.

## Device

Built for many Android phones. First test phone: Samsung Galaxy A17. Galaxy A17 5G is on Google's ARCore supported
list with Depth API support; the 4G variant is not confirmed. The app checks
ARCore and Depth API on the real phone and falls back to manual mode.
Depth API is optional — basic measurement does not require it.

## Build

Kotlin, native Android Views, ARCore SDK, OpenGL ES. No paid services.

```bash
gradle :app:testDebugUnitTest :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`
