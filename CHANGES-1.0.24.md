# Scrolling 1.0.24

## Patch Ishar (dari `Scrolling-1.0.24_0_jr7a.patch`)

- **Normalizer mati secara default** (`audioNormalizerEnabled` true → false).
  Masih bisa dinyalakan lagi dari tombol "Normalizer" di overlay remote.
- **Retry setelah renderer mati membangun ulang activity** (`retry()` memanggil
  `hostActivity.recreate()` kalau `rendererGone`, bukan `webView.reload()`).
  WebView yang renderer-nya sudah mati tidak bisa dipakai lagi. Batas crash
  (`RenderGoneWindow`, 3x dalam 60 detik, tersimpan di SharedPreferences)
  tetap jalan seperti biasa: setiap renderer mati tetap dihitung di store
  yang sama, jadi kalau sudah lewat batas tetap muncul layar gagal-muat
  dengan tombol Coba lagi — tidak ada loop recreate tanpa batas.
- **Sidebar: pencari nav-item baru.** Selain jalur struktural (nav landmark)
  dan jalur strict (class TikTok), sekarang juga mencari
  `[data-e2e="nav-foryou"]`, `[data-e2e="nav-explore"]`,
  `[data-e2e="nav-following"]`, naik ke kotak terlebar yang tidak berisi
  feed atau video, menyembunyikannya, dan melebarkan feed.
- **Preload video non-aktif `'none'` → `'metadata'`** (di
  `applyPreloadPolicy` dan di document-start guard). Video aktif tetap
  `'auto'`.

## Skip iklan dihapus total

- Seluruh fitur sponsored skip dihapus: `isSponsored`, `skipIfSponsored`,
  `attemptAdvance` + rantai timer fail-open, penanda do-not-skip
  (`doNotSkip`, `skippedAds`, `advancedVideos`), `hasAdMarker`,
  `AD_WORDS_DEFAULT` / `adWords`, `advanceFeed` +
  `window.__xvideotvAdvanceFeed` (tidak ada pemanggil lain setelah
  penghapusan — diverifikasi dengan grep), dan semua panggilan dari
  item observer, `unmuteCurrentVideo`, dan `onVideoPlayback`.
- `observeVideoContainer` tetap ada tapi sekarang hanya mengurus
  video-added observer (panggilan `rearmItemObserver` di dalamnya dihapus).
- `findItemContainer` tetap ada — masih dipakai minimal feed.
- Fixture JS iklan dihapus bersama fiturnya (15 checks). Sisa fixture:
  **54/54 lolos** (LIVE, layout/sidebar, minimal, playback, normalizer).
- Video sekarang diputar apa adanya, tanpa dijeda atau dilewati aplikasi.

## Tetap ada

- Pointer double-Right, sembunyi sidebar (ketiga jalur), sembunyi LIVE,
  minimal feed, perbaikan batas crash (`RenderGoneWindow`), normalizer
  (mati default, masih bisa dinyalakan).

## Jujur

- Grid pertama buka kemungkinan masih ada (ketuk-otomatis tidak masuk sini).
- Belum dites di TV.
