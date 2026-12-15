# RoomFit plan — ChatGPT planning, 2026-12-15

ChatGPT chat: https://chatgpt.com/c/6b211f2d-467c-83e8-8192-50eda04fc4ec
Design: Keneni reference picture, see DESIGN.md. Name not final (RoomFit working name).
Rules: $0, offline, no account, simple design, create GitHub repo and push phase by phase (Keneni, 2026-12-15).

## Three tools
1. Measure — tap two points in camera, distance in m/cm/ft.
2. Bed / furniture fit — rectangle on floor, move/rotate, fits or does not fit, space left.
3. Paint preview — live camera, choose colour, wall shows colour.

Plus save measurements, rooms, photos. All on phone.

## Honest limits
- Phone camera is not a laser measure. No cm-perfect promise.
- Best at about 0.5–5 m, good light, textured floor/wall. Dark, plain white, glass, fast movement = poor.
- App must show tracking quality, allow repeat and manual correction.
- Paint is hardest. ARCore finds flat walls, but does not know window/door/picture pixels.
  V1: detect wall plane + user taps wall corners to mark wall, colour overlay keeping wall light/texture.
  Perfect window/door cut-out and real paint colour match: later, not v1.
- Galaxy A17 5G is ARCore + Depth listed. A17 4G unconfirmed.
  Phase 0 must test Keneni's real phone first. Depth optional, not required for basic measure.

## Tech
Native Android: Kotlin, Jetpack Compose UI, ARCore, Depth API if available,
OpenGL ES / Filament rendering, Room database, DataStore, CameraX fallback.
Store metres inside, convert to m/cm/ft for display.

## Phases (push + test each phase)
0. Device check: ARCore starts? Floor/wall found? Depth works?
1. App foundation: screens in Keneni design, units, offline storage, permissions.
2. Measure engine: tap points, distance, quality warning. Test vs real tape / known size.
3. Room measure: length, width, height, manual correction.
4. Bed fit: enter bed size, rectangle on floor, move/rotate, fits + space left.
5. Paint preview: wall plane, tap corners, colour list, live overlay.
6. Save: rooms, measurements, layouts, photos, reopen offline.
7. Final test on A17, APK release.

## Fallback if ARCore not supported
Manual mode: type room size, bed fit calculator, 2D layout,
photo paint preview (outline wall on photo), reference object (A4/card) estimate.
App must say clearly it is manual mode, not AR measure.

## V1 excludes
Full 3D room rebuild, auto furniture recognition, AI interior design,
perfect wall/window/door detection, cloud, accounts.
