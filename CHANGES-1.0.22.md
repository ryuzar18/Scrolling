# Scrolling 1.0.22 (versionCode 23) — 2026-12-24

Throwback PENUH ke 1.0.14 + tiga hal yang dipertahankan. Basis
perilaku 1.0.14 (aplikasi lama: buka `tiktok.com/`, tahan-Kiri Like,
tahan-Kanan auto scroll TikTok, feed minimal), dengan tambahan di
bawah ini. Dibangun dari tree 1.0.21 dengan membuang yang bukan
1.0.14 — bukan port ulang ke tree lama.

## Dipertahankan (hanya tiga ini)

1. Double-Right pointer (1.0.19): dua kali tekan Kanan pendek
   (tekan kedua dalam 2 detik) menyalakan/mematikan pointer, dua
   arah; sekali Kanan tetap instan; tahan-Kanan tetap auto scroll;
   tahan-OK tetap toggle pointer. Termasuk reset tracker di
   `toggleVirtualPointer()` (perbaikan reviewer 1.0.19 I1).
2. Skip iklan + perbaikan LIVE (1.0.20): kata iklan dicocokkan
   starts-with + word boundary, label di area deskripsi ikut
   dipindai, daftar kata iklan kini hardcode (`AD_WORDS_DEFAULT`
   di JS — remote config dihapus, lihat bawah); kartu LIVE hilang
   seutuhnya termasuk cangkangnya (collapse + perbaikan sibling
   zero-rect). Batas yang sama berlaku: caption pendek yang
   diawali kata iklan masih bisa ter-skip ("Ad-free music").
3. Perbaikan cap crash renderer (1.0.21 C1): `RenderGoneWindow` +
   SharedPreferences (`scrolling_render_gone`, commit sinkron) —
   recreate dibatasi 3x dalam 60 detik walau activity di-recreate
   maupun proses mati; selebihnya tampil layar gagal-muat dengan
   tombol Coba lagi. Tanpa ini, renderer yang terus mati membuat
   aplikasi restart selamanya (bug yang sama ada di 1.0.14).

## Dibuang (kembali ke 1.0.14 penuh)

- Performa 1.0.15: GIF jadi 1px (`LightPagesPolicy` +
  `LIGHT_PAGES_GUARD` + penggantian di `shouldInterceptRequest`),
  onTrimMemory (`trimMemory()` di BrowserFrame + override di
  MainActivity), RepeatKeyGate 400 ms (di `dispatchKeyEvent`),
  normalizer ditunda (`onPageCommitVisible` + `firstPaintSeen` +
  `pendingNormalizerInstall`). Normalizer kini dipasang langsung
  di `onPageFinished`, seperti 1.0.14. Daftar blokir host kembali
  ke `listOf` (bukan `sortedSetOf`).
- Remote config (1.0.18): `SelectorConfig.kt` (+ `Sha256` +
  `SelectorConfigStore`), `HttpFetch.kt`,
  `config/selectors-v1.json` + `.sha256`, thread refresh saat
  start, dan injeksi `window.__scrollingSelectors`. Semua bacaan
  `sel('kunci', default)` di JS kini selalu mengembalikan default
  hardcode — nilainya sama dengan hardcode 1.0.14. Perubahan
  selektor TikTok kini hanya bisa diperbaiki lewat APK baru.
- Sudah tidak ada sejak 1.0.19/1.0.20/1.0.21, dikonfirmasi tetap
  tidak ada: safe mode, update dalam aplikasi, proses `:webview`
  terpisah, prefetch, video native (Media3), grid/FeedSession,
  rasa HP.

## Catatan jujur

- Buka pertama kemungkinan masih menampilkan grid halaman utama
  TikTok (link dan user agent TV sama seperti 1.0.14/1.0.21).
  Perbaikan ketuk-otomatis video pertama TIDAK termasuk di ronde ini.
- Setelah renderer crash, feed mulai lagi dari atas (tidak ada
  pemulihan posisi — sama seperti sebelum 1.0.16).
- Tradeoff 1.0.19 I2 tetap ada: ketuk Kanan lalu tahan Kanan dalam
  2 detik men-toggle pointer dan membatalkan auto scroll sekali.

Tes unit: NavigationPolicy, BrowserRemotePolicy, RenderGoneWindow.
Penanda sama seperti 1.0.21 (SHA-256 de1979fe…).
