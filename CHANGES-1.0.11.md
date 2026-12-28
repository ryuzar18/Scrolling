# Scrolling 1.0.11

- Package / applicationId / namespace renamed to `com.ishar.scrolling`
  (sources moved to `app/src/*/java/com/ishar/scrolling`). It installs as a
  separate app; login/cookies from `com.cue.scrolling` are not carried over.
- Ads: state is tied to the media source, not the `<video>` element (recycled
  elements no longer stay muted/paused); advance retries up to 3 times;
  ad label must be the whole text and is ignored inside comments/descriptions.
- Minimal feed: comment panels, dialogs, login and captcha UI are never hidden;
  the top bar is left visible when it holds the Log in button.
- Performance: current-video hooks throttled to 500 ms (with trailing run);
  LIVE sweep every 5 s and skipped while the page is hidden.
- Not verified: no Gradle build or on-TV test was possible; JS syntax-checked
  with Node only. Check logcat tag `ScrollingHealth` after install.
