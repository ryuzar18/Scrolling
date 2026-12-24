# Scrolling 1.0.21 (versionCode 22) — 2026-12-24

Throwback ke 1.0.14 + yang dipertahankan dari update baru. Basis
perilaku 1.0.14 (aplikasi lama: buka `tiktok.com/`, tahan-Kiri Like,
tahan-Kanan auto scroll TikTok, feed minimal), dengan tambahan di
bawah ini. Dibangun dari tree 1.0.20 dengan membuang yang tidak
dipertahankan — bukan port ulang ke tree lama.

## Dipertahankan dari update baru

1. Double-Right pointer (1.0.19): dua kali tekan Kanan pendek
   (tekan kedua dalam 2 detik) menyalakan/mematikan pointer, dua
   arah; sekali Kanan tetap instan; tahan-Kanan tetap auto scroll;
   tahan-OK tetap toggle pointer. Termasuk reset tracker di
   `toggleVirtualPointer()` (perbaikan reviewer 1.0.19 I1).
2. Skip iklan + perbaikan LIVE (1.0.20): kata iklan dicocokkan
   starts-with + word boundary, label di area deskripsi ikut
   dipindai, kata iklan lewat remote config `adWords`; kartu LIVE
   hilang seutuhnya termasuk cangkangnya (collapse + perbaikan
   sibling zero-rect). Batas yang sama berlaku: caption pendek
   yang diawali kata iklan masih bisa ter-skip ("Ad-free music").
3. Performa 1.0.15 TANPA prefetch: GIF jadi 1px, onTrimMemory,
   RepeatKeyGate 400 ms, normalizer ditunda. Prefetch ±1 +
   generation counter DIHAPUS: hanya video aktif yang boleh fetch
   (`preload='auto'`), sisanya `'none'` — seperti 1.0.14.
4. Remote config (1.0.18): selector + `adWords` dari
   `config/selectors-v1.json` + `.sha256`, terverifikasi hash,
   default hardcode sebagai cadangan.

## Dibuang (kembali ke 1.0.14)

- Safe mode: `SafeMode.kt` + `CrashWindow` + handler crash di
  `ScrollingApp` (kelas Application dihapus seluruhnya) + overlay
  mode aman. Cap recreate renderer diperbaiki (bukan sekadar
  kembali ke 1.0.14 — di 1.0.14 cap yang sama tidak pernah jalan,
  karena hitungan disimpan di memori activity yang hilang saat
  recreate): riwayat crash kini disimpan di SharedPreferences
  (commit sinkron), jadi recreate dibatasi 3x dalam 60 detik
  walau activity di-recreate maupun proses mati; selebihnya
  tampil layar gagal-muat dengan tombol Coba lagi.
- Update dalam aplikasi: `AppUpdate.kt` + cek saat start + overlay
  update + izin `REQUEST_INSTALL_PACKAGES` + FileProvider +
  `file_paths.xml`. Rilis GitHub lewat workflow tetap ada — itu
  jalur pengiriman, bukan update dalam aplikasi.
- Proses `:webview` terpisah: WebView kembali ke proses utama
  (manifest main + tv).
- Sudah tidak ada sejak 1.0.19/1.0.20, dikonfirmasi tetap tidak ada:
  video native (Media3), grid/FeedSession, rasa HP.

## Catatan jujur

- Buka pertama kemungkinan masih menampilkan grid halaman utama
  TikTok (link dan user agent TV sama seperti 1.0.14/1.0.20).
  Perbaikan ketuk-otomatis video pertama TIDAK termasuk di ronde ini.
- Setelah renderer crash, feed mulai lagi dari atas (tidak ada
  pemulihan posisi — sama seperti sebelum 1.0.16).
- Tradeoff 1.0.19 I2 tetap ada: ketuk Kanan lalu tahan Kanan dalam
  2 detik men-toggle pointer dan membatalkan auto scroll sekali.

Tes unit: NavigationPolicy, BrowserRemotePolicy, SelectorConfig, RenderGoneWindow.
Penanda sama seperti 1.0.20 (SHA-256 de1979fe…).
