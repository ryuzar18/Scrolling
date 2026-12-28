# Scrolling 1.0.13 — performance pass (JS in TikTokPageAutomation.kt)

- Ad check: an item is re-scanned for an ad label at most every 250 ms while
  new (4 s) and every 5 s afterwards (was: on every mutation/playback event);
  scan capped at 800 elements; item observer no longer fires on class changes.
- Layout observer: attribute filter uses plain string checks instead of
  classList copies (it runs for every class/style mutation TikTok makes).
- LIVE sweep: at most one full-document scan per second.
- Minimal feed: a completed prune is not repeated for 1.5 s (partial passes
  still retry immediately); top-bar search runs every 2 s.
- Audio normalizer: poll 500 ms (was 300), skipped while the page is hidden
  or nothing is playing; uses a 300 ms cached current-video lookup.
  Playback handlers keep the fresh lookup.
- Not verified on a TV or with a Gradle build (Node syntax check only).
