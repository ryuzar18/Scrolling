# Scrolling 1.0.18 — Fase 4: remote config selektor, safe mode, update dalam aplikasi (vc19)

Tanpa PIN, tanpa filter konten. Package tetap com.ishar.scrolling, minSdk 23.
Perubahan sekecil mungkin di atas 1.0.17. Artifact phone `Scrolling_v1_0_18.apk`,
artifact TV `ScrollingTv_v1_0_18.apk`. Workflow sekarang juga membuat GitHub
Release `v1.0.18` berisi kedua APK + checksum SHA-256 (dipakai item 3).

## Verifikasi awal (1.0.17, commit 742bfe3d)

- Remote config: tidak ada sama sekali. Semua selektor hardcode di
  `TikTokPageAutomation.kt` (data-e2e, class `--DivSideNav*`,
  `main#main-content-homepage_hot`, rail like/comment, `/video/<id>`).
- Safe mode: tidak ada. Yang ada hanya cap recreate renderer 3x/60 detik
  di `onRenderProcessGone` → layar load-failure. Tidak ada hitung crash app.
- Update dalam aplikasi: tidak ada. Tidak ada cek rilis, unduh, SHA-256,
  FileProvider, maupun `REQUEST_INSTALL_PACKAGES`. Workflow hanya upload
  artifact, tidak membuat Release.

## Item 1 — remote config + selector berversi + hash check

- `config/selectors-v1.json` (baru, di repo): versi 1 + 13 selektor
  (videoDesc, feedMainId, sideNavClass, sideNavPlaceholderClass,
  sideNavContainerClass, baseBodyClass, railAnchors, itemDescOrUsername,
  username, videoLink, videoIdPattern, likeIcons, commentIcons).
  Nilai sama persis dengan hardcode lama (dicek mesin: 13/13 cocok).
- `config/selectors-v1.sha256` (baru): SHA-256 file JSON di atas.
- `SelectorConfig.kt` (baru): model + `DEFAULTS` (fallback = hardcode lama)
  + `parse`/`fromMap` (tolak versi < 1 / selektor kosong) + `shouldAccept`
  (tolak versi lebih lama dari yang dipakai — jangan downgrade) +
  `toJson` (escaper kecil, bisa unit-test) + `SelectorConfigStore`
  (cache `filesDir/selector-config.json`, `refresh()` unduh + verifikasi
  hash + tolak versi lama; gagal = cache, lalu bawaan di JS).
- `Sha256` (di file yang sama): `hex`/`verify` (format hex 64 ketat,
  banding tanpa short-circuit).
- `HttpFetch.kt` (baru): GET kecil HTTPS saja, timeout 10 dtk, redirect
  hanya ke https (maks 5).
- `TikTokPageAutomation.kt`: helper JS `sel(kunci, fallback)` — baca
  `window.__scrollingSelectors` live tiap panggil (config yang
  di-injeksi ulang tetap berlaku untuk controller yang sudah terpasang),
  fallback ke hardcode bila kunci hilang. 13 situs selektor dipindah ke
  `sel()` (deskripsi, layout/feedMain, sideNav, rail, item container,
  username/videoLink/videoId, like/comment di minimal-feed + Like/Comments).
  Tanpa config, perilaku sama persis dengan 1.0.17.
- `BrowserFrame.kt`: cache dibaca saat start, `refresh()` di thread
  background; `evaluateAutomation()` menyuntik
  `window.__scrollingSelectors = {...};` SEBELUM otomasi utama tiap
  `onPageFinished` / `toggleNativeMode`.
- Bila TikTok mengubah DOM: update `config/selectors-v1.json` di repo
  (+ naikkan `version`, regenerasi `.sha256`) — tanpa rilis APK baru.
  Config baru berlaku untuk halaman yang dimuat sesudah unduhan selesai.

## Item 2 — safe mode saat crash berulang

- `SafeMode.kt` (baru): `CrashWindow` (Kotlin murni, hitung crash dalam
  60 detik) + `SafeModeStore` (SharedPreferences `scrolling_safe_mode`:
  flag mode aman + riwayat crash app; catat pakai `commit()` sinkron).
- `ScrollingApp.kt` (baru, `android:name` di manifest): start berikut
  masuk safe mode bila app crash >= 3x dalam 60 detik; uncaught handler
  mencatat lalu meneruskan ke handler bawaan (app tetap crash seperti
  biasa).
- `BrowserFrame.kt`: `onRenderProcessGone` — cap 3x/60 detik yang sudah
  ada sekarang masuk `enterSafeMode()` (bukan layar load-failure):
  simpan posisi, matikan player native, simpan flag, recreate SATU kali
  ke mode aman. Instance mode aman tidak pernah recreate lagi (renderer
  mati lagi = diam, overlay sudah tampil). Di mode aman: guard
  document-start tidak didaftarkan, `onPageFinished` tidak memasang
  otomasi/normalizer, `engageNativeVideo` + `toggleNativeMode` mati,
  `nativeModeEnabled = false` sejak awal.
- `MainActivity.kt`: `SafeModeOverlay` (pola visual sama dengan overlay
  lain — judul 24sp, isi 18sp, padding 32dp): "Mode aman aktif" +
  tombol "Coba lagi" (reload, tetap mode aman) + "Kembali ke mode
  normal" (`exitSafeMode()`: bersihkan flag + riwayat crash, recreate).
  Overlay load-failure / native-error disembunyikan selama mode aman.
  Posisi video terakhir disimpan (restore baru jalan saat kembali ke
  mode normal).

## Item 3 — update dalam aplikasi via GitHub Releases + SHA-256

- `AppUpdate.kt` (baru): `AppVersion.isNewer` (per segmen angka),
  `parseRelease` (tag + asset dari `releases/latest`),
  `selectApk` (phone `Scrolling_v*` / TV `ScrollingTv_v*`),
  `selectChecksumAsset` (`<apk>.sha256`), `parseChecksumFile`
  (format sha256sum / hex polos), `downloadAndVerify` (streaming +
  SHA-256 sambil unduh, APK tidak masuk memori utuh, file dihapus bila
  hash tidak cocok), `installIntent` (FileProvider).
- `MainActivity.kt`: cek sekali saat start (bukan di mode aman), di
  thread background, gagal = diam. Bila ada versi baru: overlay
  "Versi baru … tersedia" → "Unduh" → unduh + verifikasi → "Pasang
  sekarang" (prompt sistem) / "Nanti". Tidak ada auto-install, tidak
  ada sumber selain repo GitHub sendiri. Flavor TV dipilih lewat
  `isTvFlavor` (override di `TvActivity`, tanpa BuildConfig).
- `app/src/main/AndroidManifest.xml`: `android:name=".ScrollingApp"`,
  `REQUEST_INSTALL_PACKAGES`, FileProvider
  (`${applicationId}.fileprovider`, hanya `cache/updates/` —
  `res/xml/file_paths.xml` baru).
- `.github/workflows/build.yml`: `permissions: contents: write` +
  step "Publish GitHub Release" — `gh release create v1.0.18` berisi
  kedua APK + `.sha256`-nya (bila tag sudah ada: upload `--clobber`).
  Rilis inilah yang dibaca update checker.

## Versi + workflow

- `app/build.gradle.kts`: vc 18→19, 1.0.17→1.0.18. minSdk tetap 23,
  package tetap com.ishar.scrolling.
- Workflow: test `FeedSessionTest` + `SelectorConfigTest` +
  `CrashWindowTest` + `AppUpdateTest`; artifact `Scrolling_v1_0_18` +
  `ScrollingTv_v1_0_18`; rilis `v1.0.18`.

## Test baru (unit, jalan di Actions)

- `SelectorConfigTest` (6 test): fallback default, override remote,
  tolak versi lama, `fromMap` fail-closed, escape JSON injeksi,
  SHA-256 verify.
- `CrashWindowTest` (3 test): hitung hanya dalam 60 detik, clear,
  snapshot/restore.
- `AppUpdateTest` (3 test): banding versi per segmen, pilih APK
  phone/TV + checksum asset, parse file checksum.
- Total baru: 12 test. `FeedSessionTest` 7/7 tetap jalan.

## Audit pre-delivery Android UI (round ini)

- Kontras dihitung dari hex (WCAG): onSurface #F1F5F9 di bg #070D16 =
  17.78:1; primary #78D8FF di bg = 12.12:1; onPrimary #001F2A di primary
  #78D8FF (teks tombol) = 10.63:1; hint #AFBBCB di surface #111B29 =
  8.90:1; onSurface di surface = 15.81:1. Semua ≥ 4.5:1 (AA).
- Hairline: overlay baru tidak pakai divider/hairline (kartu fullscreen
  penuh, sama seperti overlay lama) — tidak ada yang bisa salah warna.
- Spacing/target: pola sama persis dengan overlay lama (padding 32dp,
  spasi 16/24dp, Button Material3 standar, fokus via FocusRequester ke
  tombol utama). Tidak ada target baru yang lebih kecil.
- Navigasi: SafeModeOverlay tampil paling atas (setelah
  load-failure/native-error yang disembunyikan di mode aman); panel
  remote tetap bisa dibuka di atasnya; Back di mode aman = navigasi
  WebView / keluar app seperti biasa (tidak menutup overlay — mode aman
  adalah state, bukan dialog). Update overlay hanya muncul di luar mode
  aman.
- Independent reviewer pass: TIDAK bisa dijalankan — subagent ini tidak
  bisa spawn subagent. Audit di atas adalah audit Noor sendiri, bukan
  review independen.

## Catatan jujur

- Belum dites di perangkat: apakah config remote terunduh + terverifikasi
  di TV (raw.githubusercontent.com dari WebView TV), apakah safe mode
  tampil benar saat renderer mati 3x, apakah update checker membaca
  rilis + instalasi lewat FileProvider jalan (izin "unknown apps" di TV).
- Config remote berlaku untuk halaman yang dimuat SESUDAH unduhan
  selesai — halaman pertama saat start (sebelum unduhan selesai) masih
  pakai default hardcode; navigasi berikutnya pakai config remote.
- Yang TIDAK dipindah ke config (sengaja, di luar 13 kunci inti):
  kata iklan + `excludedSelector` deteksi iklan, protected/comment
  selector minimal-feed, aria-label Like/Comments ("like/suka",
  "comments/komentar"), label auto-scroll ("gulir otomatis"), dan
  `[data-e2e="anchoring-progress-bar"]` di CSS layout. Bila TikTok
  mengubah bagian itu, tetap butuh rilis APK.
- `parse()` (SelectorConfig) + `parseRelease()` (AppUpdate) memakai
  org.json di perangkat dan tidak diuji unit test (org.json di
  android.jar adalah stub di JVM) — yang diuji adalah aturan di
  sekitarnya (`fromMap`, `shouldAccept`, `selectApk`,
  `parseChecksumFile`, `isNewer`).
- Posisi video terakhir tidak di-restore bila start dalam mode aman
  (store sengaja tidak di-clear supaya restore jalan saat kembali ke
  mode normal).
- Cek update GitHub API tanpa auth: limit 60 req/jam/IP — sekali per
  start, gagal = diam.
- Unit test tidak dijalankan lokal (dilarang) — dijalankan Actions
  sebelum build; bila test gagal, tidak ada APK.
- Clone repo sempat di-flag sistem berisiko menjalankan kode; pekerjaan
  dilanjutkan atas izin Ishar yang sudah direkam (14:16, setelah diberi
  tahu soal flag itu). Tidak ada script repo yang dijalankan lokal.
