# Scrolling 1.0.4 — Combined Plan (agreed working plan, awaiting "Finish")

Scope: all changes in the build copy `~/workspace/scrolling-build/app-src/`.
The pristine source from the backup Zip stays untouched.
One release at the end: version 1.0.4 (versionCode 5), signed with the included
`signing/Scrolling-debug.keystore` so it installs as an update over 1.0.3 and
keeps WebView cookies/login/data.

Explicitly NOT changed:
- Desktop Windows user-agent spoof (audit #12) — intentional, needed for the
  desktop TikTok layout the app is built around.
- Third-party cookies stay enabled — TikTok login needs them.
- Dependency/toolchain upgrades (audit #19: AGP, Kotlin, Gradle, Compose BOM,
  targetSdk 36) — deferred to a separate step; mixing them into this package
  risks breaking the build for no user-visible gain.

## Phase 0 — Shortcut fix (PREPARED and unit-tested, awaiting build)
- Remove the fullscreen exclusion from `BrowserFrame.canUseDirectionalLongPress()`
  so long-press Left/Right is captured where videos are watched.
- `TvDirectionalKeyGesture`: track a same-key burst across short DOWN/UP pairs
  (gap <= 350 ms, `eventTimeMillis` passed from MainActivity); fire Like
  (Left) / Comments (Right) once the burst spans the long-press timeout, then
  consume the rest of the burst so the page no longer navigates while holding.
- Status: code written, 4 new unit tests added, all 27 unit tests pass
  (23 original + 4 new), run manually in one JVM.

## Phase 1 — Performance: long-session cost (audit #9, #10, #11)
- Audio normalizer leak: per-video Web Audio chains are pushed into `chains`
  and never disconnected. Disconnect and remove chains whose video left the
  DOM (periodic sweep tied to the existing observers), so an endless feed no
  longer accumulates audio graphs.
- Layout MutationObserver: it observes the whole DOM subtree with a
  class/style/id attribute filter and wakes constantly on TikTok's busy page.
  Narrow it: drop the `style` attribute from the filter (progress-bar style
  churn is the main noise), and debounce `updateFeedLayout()` through
  requestAnimationFrame so a mutation storm causes at most one re-check per
  frame.
- Active-video selection: `onVideoPlayback` computes `currentVideo()` and
  then scans all videos again in `silenceOthers()`. Compute the active video
  once per event and pass it through; cache `getComputedStyle` results per
  scan instead of per video where safe.

## Phase 2 — Behaviour bugs (audit #3, #4, #5, #6, #7)
- Resume bug: record whether the active video was actually playing when
  `pauseBrowser()` runs; `resumeBrowser()` only auto-plays if it was playing.
  A video the user paused by hand stays paused.
- Renderer crash loop: cap consecutive `onRenderProcessGone` recreations
  (e.g. max 3 within 60 s); beyond that show the existing load-failure overlay
  with Retry instead of recreating forever.
- Stale OK event: clear `pendingOkDownEvent` in MainActivity's
  `TvOkKeyAction.CONSUME` branch, matching the directional branch.
- HTTP policy: make `NavigationPolicy.classifyUrl` agree with the manifest —
  plain `http://` is blocked as a non-web scheme (cleartext is disabled), so
  the user gets the blocked-link overlay instead of a raw cleartext error.
  Update the one unit test that documents the old behaviour.
- Cookie persistence: call `CookieManager.getInstance().flush()` in
  `pauseBrowser()` so login cookies reach disk before the process can be
  killed.

## Phase 3 — Security and release readiness (audit #2, #15, #16, #17)
- Host allowlist: main-frame navigations load in the WebView only for
  `tiktok.com` and its subdomains, plus the existing Google Play notice flow
  (`play.google.com`). Any other http/https host gets the existing
  blocked-external-link overlay instead of loading. Subframe loads unchanged.
  New unit tests for the allowlist (look-alike hosts such as
  `tiktok.com.evil.example` and `tiktok.com@evil.example` must be blocked).
- Release signing: add a release signingConfig using the same included
  keystore, so a release build is installable (still the debug identity —
  this is a sideload app, not a Play release).
- Move `androidx.compose.ui:ui-tooling-preview` from `implementation` to
  `debugImplementation` so preview tooling leaves the production APK.
- Manifest: add the plain `LAUNCHER` category next to `LEANBACK_LAUNCHER`
  so more launchers (and voice launch attempts) can find the app.

## Phase 4 — Small cleanups (audit #8, #13, #14, #18, #20)
- Delete dead code: `loadDestination`, `openRemoteControls`,
  `resetExternalLinkSession`, unused `Site.startUrl`; wire the two session
  resets into `retry()` so the external-link warning and the Google Play
  notice behave per session as their tests describe.
- Pointer tap: send ACTION_UP ~50 ms after ACTION_DOWN (posted), not 1 ms,
  so web controls that reject instant taps accept pointer clicks.
- Pointer overlay: invalidate only the dirty rect around the old and new
  pointer positions instead of the full screen on every repeat.
- Fullscreen UI: replace deprecated `systemUiVisibility` flags with
  `WindowInsetsController` (API 30+ path, fallback to flags below 30 —
  minSdk is 23).
- Remove the explicit `setLayerType(LAYER_TYPE_HARDWARE)` on the WebView
  (manifest hardware acceleration already applies; the extra layer costs GPU
  memory on low-RAM TVs).
- Delete the 4 empty `.manus-*.tmp` files from `res/`.

## Phase 5 — Verification and build
- Unit tests: all existing tests plus the new Phase 0 and Phase 3 tests,
  compiled and run in one JVM (the method already proven for Phase 0).
- Python DOM scenarios (scripts/test_tiktok_layout.py): run if a Chromium
  binary is available; otherwise state plainly that they were not run.
- Lint in-process; report errors honestly, separating pre-existing findings
  from new ones.
- Solve the in-process Gradle invocation for this project (the plain
  --no-daemon attempt still forked a single-use daemon and died on the
  handshake — the known other_tcp machine issue), then assembleDebug.
- Verify the APK before delivery: package, versionCode 5 / 1.0.4, signer
  certificate SHA-256 equals DE:19:79:FE:...:BE:3D (same as 1.0.3), all app
  classes present in dex.
- Deliver: APK + fixed source copy + a short changelog. Instrumented tests
  need a physical TV and cannot be run here; that limit is stated, not hidden.
