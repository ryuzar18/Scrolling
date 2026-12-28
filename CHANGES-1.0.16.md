# Scrolling 1.0.16 — Fase 2: video native (ExoPlayer), WebView proses terpisah (vc17)

Tanpa PIN, tanpa filter konten. Package tetap com.ishar.scrolling, minSdk 23.
Perubahan sekecil mungkin di atas 1.0.15.

## Fase 0 — verifikasi sumber video

URL video langsung (mp4/HLS) **tidak bisa didapat secara stabil** dari TikTok:
yang ada di halaman hanyalah `currentSrc` elemen `<video>` — URL CDN bertanda
tangan, berumur pendek, kadang `blob:` (MSE), tanpa API resmi, dan struktur
DOM-nya berubah-ubah. Karena itu Scrolling **tetap hybrid**: feed tetap
WebView, dan player native hanya memainkan URL yang dilaporkan halaman saat
itu juga. Tidak ada native penuh, tidak ada scraping endpoint.

## Yang berubah

- Video native (`NativeVideoPlayer.kt`, baru): **satu** ExoPlayer Media3
  1.4.1 dipakai ulang antar item, fullscreen di atas WebView
  (`PlayerView`, tanpa controller). Bridge JS melaporkan URL langsung video
  aktif (`currentSrc` + `<source>`, maks 3, hanya https) + posisi tiap 2
  detik; halaman menjeda videonya sendiri saat native jalan, dan satu
  soundtrack saja yang bunyi. Decoder **hardware-only** (tanpa fallback
  software, tanpa extension), cap aman **H.264 1080p** — cap ini dari
  batas yang dipilih, bukan dari probe TV (tidak ada probe yang dijalankan).
  Posisi disimpan per item (per URL), jadi kembali ke video yang sama
  lanjut dari posisi terakhir.
- Fallback pageOnly (wajib): kalau native gagal, video **tetap jalan di
  player halaman** dari posisi yang dicapai native — tidak pernah video
  mati total. Item yang gagal native dicatat pageOnly selama sesi itu.
- Fallback stream 3x15 detik + retry = recreate player (pola Nuvio
  `STREAM_FALLBACK`): gagal mulai → sumber berikutnya, maks 3 kandidat,
  15 detik per percobaan, posisi dipertahankan; lalu kartu error
  "Video native gagal — Video tetap jalan di halaman" dengan tombol
  Retry (recreate player, satu ronde ulang) dan "Tetap di halaman".
  Setelah ronde retry gagal juga, kartu tidak muncul lagi — halaman
  yang jalan.
- WebView pindah ke proses terpisah (`android:process=":webview"` di
  manifest). `onRenderProcessGone` menyimpan posisi terakhir dulu
  (SharedPreferences), lalu recreate seperti biasa — aplikasi tidak mati,
  dan reload mencari posisi tersimpan. `configChanges` sudah lengkap
  sejak sebelumnya (orientation, screenSize, smallestScreenSize,
  screenLayout, uiMode, …) jadi rotasi/PiP tidak me-recreate Activity;
  tidak ada baris configChanges baru.
- Sniffer `shouldInterceptRequest`: URL `.mp4` langsung dari CDN TikTok
  sendiri dicatat (maks 8, terbaru dulu) — hanya dipakai bila bridge
  tidak punya URL playable (mis. src `blob:`), dan tidak pernah
  mengalahkan bridge.
- Kontrol: panel remote (Menu) tambah tombol "Video native: Hidup/Mati";
  saat native aktif, OK = putar/jeda native, D-pad Bawah = video
  berikutnya, D-pad Atas / Back = kembali ke player halaman. Like
  (tahan-Kiri) dan auto-scroll (tahan-Kanan) tetap jalan saat native aktif.
- ProGuard: `app/proguard-rules.pro` menjaga `@JavascriptInterface`
  bridge dari minify, kalau tidak bridge diam-diam mati di build release.

## Catatan jujur

- Native penuh tidak dicapai — lihat Fase 0 di atas. Kalau TikTok
  menyajikan video lewat `blob:`/MSE, native tidak bisa mengambil
  URL-nya dan item itu jalan di halaman (sniffer hanya menolong bila ada
  `.mp4` langsung yang sempat terlihat).
- Player native berbagi proses `:webview` dengan Activity (desain
  satu-Activity): kalau proses `:webview` itu sendiri mati — bukan
  hanya renderer-nya — player ikut mati, tapi posisi tersimpan dan
  reload melanjutkannya. Memisah player ke Service sendiri adalah
  perubahan lebih besar, bukan bagian ronde ini.
- Restore posisi setelah renderer crash bersifat best-effort: setelah
  reload, item pertama feed belum tentu video yang sama.
- Unit test tidak dijalankan workflow (hanya assembleRelease) — celah lama,
  bukan bagian Fase 2. Test baru `NativeVideoFallbackTest` menguji mesin
  fallback murni (kandidat, ronde retry, timeout 15 detik).
- Belum dites di TV Ishar: apakah ExoPlayer memutar URL CDN TikTok
  (User-Agent TV + Referer tiktok.com dikirim), apakah bridge lolos
  R8 di build release, dan apakah proses `:webview` tidak merusak
  login/cookie. Itu yang harus dicek di lapangan.
