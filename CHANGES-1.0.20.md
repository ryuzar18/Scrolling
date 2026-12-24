# Scrolling 1.0.20 — changes (2026-12-23)

From Ishar's 1.0.19 field test: every video after the first stops
playing; sponsored videos play through instead of skipping; the LIVE
notification is still there with only its content blank. Base commit
8af5498 (1.0.19 + review fixes). Package com.ishar.scrolling,
versionCode 21, same signer as 1.0.18/1.0.19 (SHA-256 de1979fe…be3d) —
update in place.

## What changed

- **Native video removed entirely (was 1.0.16).** `NativeVideoPlayer.kt`
  deleted (player + StreamFallback + session store); the bridge,
  the handoff/fallback/retry, the "Video native gagal" overlay, the
  Menu "Video native" toggle, and the Media3 dependencies are all
  gone. The field failure was the handoff itself: every scroll paused
  the page video and handed it to the native player, and the hand-back
  failed silently — so every video after the first stayed paused. All
  videos now play in TikTok's own page player, as before 1.0.16.
  Kept on purpose: the `:webview` process split, remote config, safe
  mode, in-app update, the double-Right pointer, and `advanceFeed` /
  `__xvideotvAdvanceFeed` (the sponsored skip depends on them).
  `REPLAY_NATIVE` also stays: despite the name it is the "replay the
  buffered key to the page" path (OK / short Left/Right taps reaching
  TikTok), which predates native video — removing it would make short
  OK/Right taps do nothing. The native session store went with the
  player too, so after a renderer crash the feed now restarts at the
  top instead of resuming the last video (pre-1.0.16 behavior).
- **Sponsored skip fixed.** Two defects in the 1.0.8 detection: the
  ad-word test demanded the label's whole text be exactly the ad word
  (TikTok renders "Sponsored by …" too), and the desc/comment
  exclusion blinded the scan because the label lives in the video
  info/desc area. Now the label matches starts-with + word boundary
  ("Sponsored by …", "Sponsored", "Iklan", "Ad"), only comments stay
  excluded, and `button` leaves are scanned too. The word list is a
  new remote-config key (`adWords`) so a new label wording can be
  fixed without an APK; a bad remote value falls back to the
  hardcoded list. The boundary is only the word boundary: any
  short (≤40-char) leaf starting with an ad word still matches —
  "Ad-free music", "Ad hoc", "Ad.", "Iklan lucu banget" all skip;
  only words where the ad word runs straight into more letters
  ("Adventure", "adalah", "admin") fail the boundary. Once an item
  is judged sponsored the skip is sticky: it stays muted and paused
  for the rest of the session.
- **LIVE notification shell fixed.** The climb hid the inner card but
  left the outer shell on screen as a blank box. Two causes: the
  stack-boundary guard treated any sibling with an image + text as
  another notification even when it renders nothing (zero rect), and
  nothing collapsed a shell left empty after its card was hidden.
  Now the guard ignores zero-rect siblings, and after hiding a card
  the code collapses empty shells upward (same guards: never past
  `<main>`/body, never an ancestor holding another LIVE badge, never
  a huge ancestor, never past a visible sibling) — a shared stack
  with other toasts stays untouched.

## Tests

- JS fixtures (`~/workspace/scrolling-build/js-tests/`, jsdom):
  54 checks, all pass — the 44 pre-existing ones plus 10 new:
  ad "Sponsored by …" skipped, ad label inside desc skipped,
  ad "Iklan" skipped, "Adventure" caption not skipped, live-only
  stack shell + stack collapsed, feed LIVE badge untouched,
  collapse with a hidden placeholder sibling (shell hidden, stack
  stays, other toast untouched). No live TikTok DOM could
  be read for the sponsored/LIVE labels (the feed is fully
  client-rendered; the logged-out page serves only meta tags), so
  the detection fixes are structural: starts-with matching, desc
  unblocked, empty-shell collapse — each verified against fixtures
  built from the observed failure shape.
- Unit tests: `NativeVideoFallbackTest` deleted with its class;
  the workflow now runs NavigationPolicyTest,
  BrowserRemotePolicyTest, SelectorConfigTest, CrashWindowTest,
  AppUpdateTest. The `REPLAY_NATIVE` expectations in
  BrowserRemotePolicyTest are unchanged (page-replay behavior kept).

## Audit (pre-delivery, code only — no device run)

- Native removal traced by grep: no `NativeVideoPlayer`,
  `ScrollingNativeBridge`, ExoPlayer/Media3, `PAUSE_ACTIVE_VIDEO`,
  `seekAndPlayActiveVideoScript`, `toggleNativeMode`,
  `nativeVideoError`, sniffer, or `pageOnly` reference remains in
  `app/src`, the workflow, or the ProGuard rules. The deleted
  `nativePlayerContainer` was the one plain View the 1.0.19 audit
  listed (the scrim); no plain View remains.
- Overlays: one fullscreen card removed (native error); the rest
  (load failure, external link, Google Play notice, safe mode,
  remote controls, app update) are unchanged and still never stack
  — the native-error condition is gone, not merged.
- Safe-mode text updated ("otomasi halaman dimatikan" — no more
  native player to mention). Safe mode itself still only turns off
  JS automation.
- Independent reviewer pass: required before delivery (playback
  core touched) — see the review verdict in the delivery notes.
- Untested on device: everything (no TV field test yet). Field test
  on his TCL TV: videos play one after another with no stops,
  sponsored videos skip, no LIVE card or blank shell anywhere,
  double-Right pointer both ways still works.

## Delivery

- APK: `ScrollingTv_v1_0_20.apk` (TV-only), published as GitHub
  Release v1.0.20 — verify SHA-256 against the `.sha256` asset
  published with the release before installing.
- Release: https://github.com/ryuzar18/Scrolling/releases/tag/v1.0.20
  (TV APK + .sha256 only).
