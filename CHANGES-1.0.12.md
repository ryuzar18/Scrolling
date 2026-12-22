# Scrolling 1.0.12

- First-load fix: the document-start preload guard no longer sets
  `preload='none'` on the first video of the page. Previously that video
  stayed at `none` until the main automation (injected in onPageFinished)
  promoted it, so the first video loaded late or stayed blank. Later videos
  are still tagged `none` and the automation still manages the active one.
- Not verified on a TV or with a Gradle build (Node syntax check only).
