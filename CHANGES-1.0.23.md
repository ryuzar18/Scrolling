# Scrolling 1.0.23 — fail-open skip, don't skip everything, hide the sidebar

Field test 1.0.22 (2026-12-28): video still stops after one video, and the
sidebar must not show at all.

## 1. Fail-open sponsored skip (the stop)

Diagnosis: the only automatic pause in the app is the sponsored skip. A
video misjudged as an ad was paused, then the advance was tried — and when
the advance never moved the feed, the video sat paused forever. That is the
"stops after one video" pattern: the first video plays, every next one is
paused.

Fix: the skip no longer pauses first. It mutes the video, advances, then
VERIFIES the feed moved. The retry chain (max 3 tries, 1.5 s apart) is driven
by its own timer, not by re-judging. If the feed still has not moved after
the 3rd try, the video is resumed (play + unmute) and marked do-not-skip for
the session, so it is never judged or paused again. A false positive now
degrades to "the video plays" — never to "the video sits paused".

## 2. Don't skip everything (tighter ad detection)

The leaf-text scan in `hasAdMarker` now covers only the item's info/desc
area — the rail, menus and other UI are no longer scanned. The caption text
element itself (`data-e2e="video-desc"` / `"browse-video-desc"`) is excluded
from the scan: a caption that starts with an ad word ("Ad-free music",
"Iklan lucu banget") is user text, not a sponsored label. The label is a
separate element next to the caption. The data-e2e sponsored/ad marker check
stays container-wide (strong signal), as do the 40-char cap, starts-with and
word-boundary rules.

## 3. Hide the sidebar

The old hide only matched the home grid while TikTok's generated class names
stayed the same, so the rail kept showing. The rail is now found
structurally — a nav landmark outside `<main>` holding the logo/Home link,
or the element sitting beside `<main>` that holds the logo link — and hidden
in both the grid and the fullscreen player view. The old strict class path
stays as a fallback. The right-side Like/comment rail lives inside `<main>`
and holds no logo link, so it is never touched.

Because hiding the sidebar also hides TikTok's own Home button, Home moves
to a "Beranda" button in the remote overlay (Menu key). It loads the same
destination the sidebar Home goes to (`https://www.tiktok.com/`) and closes
the overlay.

## Kept

- Double-Right pointer (1.0.19), crash-cap fix `RenderGoneWindow` (1.0.21 C1).
- Sponsored skip + LIVE shell fixes (1.0.20), as tightened above.

## Not in this scope

- Auto-tap-first-video: first open likely still shows TikTok's home grid
  (same link + same TV user agent as 1.0.14/1.0.22).

## Tests

- JS fixtures: 53 existing + new 1.0.23 cases — captions starting with an ad
  word ("Ad-free music", "Iklan lucu banget") must NOT skip; a "Sponsored by
  X" / "Iklan" label next to the caption MUST skip; a data-e2e sponsored
  marker MUST skip; an ad whose feed never moves must resume unmuted and
  never re-skip; the sidebar nav hides structurally in grid and player views
  while the Like/comment rail is untouched; the strict class path still works.
- Unit tests: NavigationPolicy, BrowserRemotePolicy, RenderGoneWindow.

## Known limits

- Ads/LIVE fixes are verified against jsdom fixtures, not the live TikTok DOM.
- After a renderer crash the feed restarts at the top (no position restore).
- The 1.0.19 I2 tradeoff remains (tap Right then hold Right within 2 s).
