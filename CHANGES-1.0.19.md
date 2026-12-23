# Scrolling 1.0.19 — changes (2026-12-22)

From Ishar's 1.0.18 field verdict: feed doesn't open directly,
performance feels the same, some videos don't play. Plus his
directions: remove the grid, remove all of 1.0.17, pointer = Right
twice. Base commit 90db9bda (single root commit, main), Actions run
50955566899 SUCCESS (unit tests + release APK + GitHub Release
v1.0.19). Package com.ishar.scrolling, versionCode 20, same signer
as 1.0.18 (SHA-256 de1979fe…be3d) — update in place.

A review-fix follow-up (same version, no bump) addresses the
independent reviewer's Important findings; see "Review fixes".

## What changed

- **Grid removed entirely.** `initialDestination` is now
  `TIKTOK_FOR_YOU` (https://www.tiktok.com/) — the app opens his
  feed directly on every launch. `TIKTOK_EXPLORE`, `isExploreUrl`,
  `isVideoUrl`, `gridModeEnabled`, `toggleGridMode`, grid click
  interception, and the Mode: Grid/Feed remote button are deleted.
  Feed automation now installs on all TikTok pages.
- **All of 1.0.17 removed.** Phone flavour deleted (TV-only build;
  `assembleTvRelease` only; in-app update always picks
  `ScrollingTv_vX_Y_Z.apk`). `FeedSession` deleted (file + test +
  bridge consultation + `feedAdvancePending`): the feed is back to
  TikTok's own order — no skip-seen, no 3-in-a-row creator cap.
- **Playback failures stop sticking.** A new item (bridge report
  with a different src) auto-clears `nativeVideoError`, so one
  failed video no longer blocks native playback for the rest of
  the session and needs no press; the "Coba lagi" overlay stays
  while the failed item is on screen. Attempt timeout 15 s -> 8 s
  (max black fullscreen per item 45 s -> 24 s).
  `seekAndPlayActiveVideoScript` was verified to already re-find
  the active video (scans all `<video>`, picks largest visible
  area) — no change needed.
- **Pointer shortcut = Right twice.** Two short Right presses
  (second within 2 s of the first) toggle the pointer on/off, in
  both states, via one shared `DoubleRightPointerToggle` class
  (pointer-off: `TvDirectionalKeyGesture`; pointer-on:
  `BrowserFrame.handleRemoteKeyEvent`). Single Right still replays/
  moves instantly; presses <350 ms apart are burst noise and reset
  the tracker; a Left press between taps cancels the double;
  long-press Right still toggles TikTok auto scroll; long-press OK
  still toggles the pointer.

## Review fixes (follow-up commit, same version)

- **I1 — stale armed first tap.** The shared double-Right tracker
  is now reset inside `BrowserFrame.toggleVirtualPointer()`, which
  every toggle path funnels through (long-press OK, overlay
  button, both double-Right paths). A Right tap armed before the
  pointer changed state another way can no longer toggle it on a
  later single Right press. Covered by two unit tests (both
  directions).
- **I3 — pointer-on path covered.** The pointer-on Right decision
  is extracted into `pointerRightActionFor()` (pure apart from the
  toggle's own state) and unit-tested: first Right moves, second
  inside 2 s toggles off, held Right (repeats) never toggles.
- **I2 — known tradeoff, documented not fixed.** Tap Right, then
  hold Right within 2 s: the hold's first UP completes the double
  and toggles the pointer, so the hold never reaches the long-press
  auto-scroll. Fixing it would need delaying every single Right
  replay by up to 2 s, which was rejected. Pinned by a unit test
  that records the behavior.
- **M2 — this changelog.** Added to the repo, as every version
  1.0.4–1.0.18 has one.

## What stays

Fase 1 (1.0.15) light/memory, Fase 2 (1.0.16) native Media3
player, Fase 4 (1.0.18) remote config + safe mode + in-app update
(TV-only). LIVE/minimal/auto-scroll scripts untouched. No PIN,
no filter.

## Tests (CI, all green)

Workflow runs all 6 unit test classes on `testTvDebugUnitTest`:
NavigationPolicyTest, BrowserRemotePolicyTest (6 double-Right
tests from the base commit + 5 new: 2 pointer-on decision, 2
stale-arm, 1 tap-then-hold pinning), NativeVideoFallbackTest
(timeout 8 s), SelectorConfigTest, CrashWindowTest, AppUpdateTest
(TV-only). androidTest (MainActivityTest feed-start) updated but
not run in CI.

## Audit (pre-delivery, code only — no device run)

- Contrast (dark-only scheme, TV always night): onSurface/surface
  15.81:1, hint text 8.90:1, button text 10.63:1, page text
  17.78:1, accent 12.12:1 — all pass, no fixes.
- Plain Views: 1 (native-player scrim, explicit MATCH_PARENT, not
  a divider); 0 dividers. Overlay Rows: 14 dp gaps, 28 dp edge
  padding; MainActivity overlays are stacked Columns, no adjacent
  button bars. No fixes. Buttons unchanged in size.
- Navigation/composition: no AnimatedContent/AnimatedVisibility,
  no lazy lists, no shared-element keys in the app. Destination
  removal traced: single destination, no transitions, one
  FocusRequester in one layout. No crash hazards found.
- The review-fix follow-up touches only the pointer-toggle
  decision and its reset (no new Views, no layout, no navigation
  change): the audit above still holds for the changed lines.
- Independent reviewer pass: SHIP WITH FIXES — all three
  Important findings addressed in the follow-up commit.
- Untested on device: everything (no TV field test yet). The
  1.0.19 fixes must be field-tested on his TCL TV: feed opens
  directly, no grid anywhere, double-Right pointer both ways,
  failed videos fall back and the next video still goes native.

## Delivery

- APK: `ScrollingTv_v1_0_19.apk` (TV-only), published as GitHub
  Release v1.0.19 — verify SHA-256 against the `.sha256` asset
  published with the release before installing.
- Release: https://github.com/ryuzar18/Scrolling/releases/tag/v1.0.19
  (TV APK + .sha256 only).
