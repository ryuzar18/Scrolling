# Scrolling 1.0.4 — source changes (Phases 0–4 of COMBINED-PLAN.md)

Version bumped to 1.0.4 (versionCode 5). Debug and release builds are signed
with `signing/Scrolling-debug.keystore`, the same key as 1.0.3, so a build
from this source installs as an update and keeps cookies/data.

## Phase 0 — long-press Left/Right shortcut
- `BrowserFrame.canUseDirectionalLongPress()` no longer excludes fullscreen
  video, so the shortcut is captured where videos are watched.
- `TvDirectionalKeyGesture` tracks a same-key burst across short DOWN/UP
  pairs (gap ≤ 350 ms, `eventTimeMillis` from MainActivity): Like (Left) /
  Comments (Right) fire once the burst spans the long-press timeout, and the
  rest of the burst is consumed instead of navigating the page.

## Phase 1 — performance
- Audio normalizer: chains whose video left the DOM are disconnected and
  removed (`pruneChains`), so an endless feed no longer accumulates them.
- Layout MutationObserver: `updateFeedLayout()` is coalesced through a
  microtask, so mutation storms cause one re-check instead of many.
- `visibleArea()` checks the viewport rect before `getComputedStyle`, so
  off-screen preloaded videos skip the expensive style recalculation.

## Phase 2 — behaviour bugs
- Resume only restarts a video that was actually playing when paused
  (`wasPlayingWhenPaused`); a manually paused video stays paused.
- `onRenderProcessGone` recreations capped at 3 per 60 s; beyond that the
  load-failure screen with Retry is shown instead of a restart loop.
- MainActivity clears `pendingOkDownEvent` in the TvOk CONSUME branch.
- Plain `http://` is blocked in `NavigationPolicy.classifyUrl`, matching
  `usesCleartextTraffic=false` in the manifest.
- `CookieManager.flush()` in `pauseBrowser()` so login cookies reach disk.

## Phase 3 — security and release
- Main-frame host allowlist in `classifyUrl`: only `tiktok.com` and its
  subdomains load, plus the existing Google Play notice flow; every other
  https host (including look-alikes) is blocked. Subframe navigations are
  not host-filtered (login/captcha iframes).
- Release build type gets the same signing config (was unsigned).
- `ui-tooling-preview` moved from `implementation` to `debugImplementation`.
- Manifest: `LAUNCHER` category added next to `LEANBACK_LAUNCHER`.

## Phase 4 — cleanups
- Dead code removed (`loadDestination`, `openRemoteControls`,
  `Site.startUrl`); `resetExternalLinkSession()` is now wired into `retry()`.
- Pointer tap: ACTION_UP sent ~50 ms after DOWN instead of 1 ms.
- Pointer overlay invalidates only the dirty rect around the pointer.
- Fullscreen uses `WindowInsetsController` on API 30+, old flags below.
- Explicit WebView hardware layer removed; 4 empty `.manus-*.tmp` files deleted.

## Verification state
- Unit tests: 29/29 pass (23 original + 6 new: 4 shortcut-burst tests,
  plus new allowlist/subframe navigation tests; 2 navigation tests updated
  for the HTTP-block and allowlist behaviour). Compiled and run manually in
  one JVM with the Kotlin compiler + JUnit.
- NOT done: a full Gradle assemble of this source was never completed on
  Noor's machine (dependency downloads are blocked for Java there; the
  build was stopped by the owner during dependency seeding). The changed
  Android/WebView code (BrowserFrame, MainActivity, TikTokPageAutomation)
  is therefore verified by code review and the policy unit tests, not by a
  completed APK build or on a physical TV.
