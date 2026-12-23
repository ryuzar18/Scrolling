# Scrolling 1.0.14 — build/signing only (no app code changes)

- `signing/Scrolling-debug.keystore` removed from the source. Signing now
  reads the GitHub Actions secrets KEYSTORE_BASE64, KEYSTORE_PASSWORD,
  KEY_ALIAS, KEY_PASSWORD (via env KEYSTORE_PATH). Without them the build
  uses Android's default debug key.
- Added `.github/workflows/build.yml` (builds the debug APK, uploads it as
  the artifact "Scrolling-debug-apk").
- An APK signed with a different key than earlier builds cannot be
  installed over them; uninstall the old app first.
