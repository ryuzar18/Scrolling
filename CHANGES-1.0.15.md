# Scrolling 1.0.15 — Fase 1: light pages + anggaran memori (vc16)

Tanpa PIN, tanpa filter konten. Package tetap com.ishar.scrolling, minSdk 23.
Perubahan sekecil mungkin di atas 1.0.14.

- Light pages (`BrowserFrame.shouldInterceptRequest` + `LightPagesPolicy`):
  GIF `<img>` diganti 1x1 transparan; segmen video dibedakan lewat header Accept
  (`image/*` = gambar, `*/*` = media). Daftar blokir host tracker/iklan kini
  `sortedSetOf` (hash terurut kecil, tanpa duplikat).
- Light pages + hemat GPU (`TikTokPageAutomation.LIGHT_PAGES_GUARD`,
  document-start): hapus atribut autoplay dari audio dan video non-pertama,
  `loading=lazy` + `decoding=async` pada gambar, matikan backdrop-filter dan
  animasi/transisi CSS, batasi ukuran canvas. Video aktif tetap dimainkan oleh
  automation seperti biasa.
- Prefetch ±1 (`applyPreloadPolicy`): hanya video aktif dan tetangga langsung
  (±1 urutan DOM) yang preload='auto'; sisanya 'none'. Generation counter
  membatalkan re-check tertunda (skip iklan 1800ms, advance retry 500ms) saat
  pengguna sudah scroll lanjut.
- Anggaran memori: `MainActivity.onTrimMemory` (>= RUNNING_LOW) ->
  `BrowserFrame.trimMemory()` = `clearCache(false)` (RAM saja, disk dipertahankan)
  + `freeMemory()`.
- RepeatKeyGate D-pad <400ms (`MainActivity.dispatchKeyEvent`): repeat yang datang
  <400ms setelah DOWN terakhir untuk tombol yang sama dibuang — kecuali saat
  virtual pointer aktif, karena repeat adalah cara pointer bergerak.
- Startup deferral: instalasi audio normalizer ditunda sampai
  `onPageCommitVisible` (layar pertama tampil); `KEEP_ACTIVE_VIDEO_UNMUTED`
  tetap langsung di `onPageFinished`.

Catatan jujur:
- "Cache gambar kecil (RGB_565)": tidak ada image cache app-side — WebView
  men-decode gambar secara internal dan tidak ada API publik untuk memaksa
  RGB_565 — jadi sub-item ini tidak diimplementasikan.
- "Downscale gambar besar": tidak ada transcode di interceptor (butuh fetch
  ganda + CPU); yang dilakukan adalah lazy/async-load + batas ukuran tampil
  canvas. Gambar besar tetap diunduh penuh oleh WebView.
- Mematikan semua animasi/transisi CSS bersifat menyeluruh: progress bar dan
  efek hover TikTok jadi tidak beranimasi (kosmetik), elemen video tidak kena.
- Unit test tidak dijalankan workflow (hanya assembleRelease) — celah lama,
  bukan bagian Fase 1.
