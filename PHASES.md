# RoomFit phases

Agreed with Keneni and ChatGPT ("Plan for Measurement App"), 2026-12-15.
One phase at a time. First test phone is Keneni's Galaxy A17, but the app is for many Android phones, not only Samsung A17: ARCore where supported, manual fallback where not, no Samsung-only features, works on different screen sizes. Commit and tag after
every phase. Do not start the next phase until the current phase passes.
$0, offline, no account.

- **Phase 0 — Device check.** Exact A17 variant, ARCore, Depth API, tracking,
  floor/wall detection, hit test. Decide: full AR / AR without Depth / manual.
- **Phase 1 — Foundation.** Project, navigation placeholders, permissions,
  units m/cm/ft with tests, offline preferences, GitHub.
- **Phase 2 — AR measure engine.** Two-point distance, quality warnings,
  checked against a real tape / known size.
- **Phase 3 — Room measure.** Length, width, height, manual correction.
- **Phase 4 — Bed / furniture fit.** Sizes, floor rectangle, move/rotate,
  fits, space left, walkway.
- **Phase 5 — Paint preview.** Wall corners, colour list, live overlay.
- **Phase 6 — Manual fallback.** No-AR mode: manual sizes, 2D plan,
  photo paint preview.
- **Phase 7 — Saved projects.** Local database, photos, reopen offline.
- **Phase 8 — Integration and QA.** Full test on A17 and other Android phones if available, battery/heat, fixes.
- **Phase 9 — Final APK.** Signed installable APK, final acceptance test,
  then Portfolio.

## Status

- Phases 0–9: built, tested by build + unit tests, committed, tagged and pushed phase by phase.
- Final APK v1.0.0 delivered. Real-phone AR accuracy still needs Keneni's A17 check; tap feedback and centre place-point were added after his Phase 0 report.
