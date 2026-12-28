# Scrolling 1.0.17 — Fase 3: flavor TV, mesin feed sesi, grid explore (vc18)

Tanpa PIN, tanpa filter konten. Package tetap com.ishar.scrolling, minSdk 23.
Perubahan sekecil mungkin di atas 1.0.16. Artifact TV: `ScrollingTv_v1_0_17.apk`.

## Item 1 — flavor TV

- `app/build.gradle.kts`: `flavorDimensions "device"` + flavor `phone`
  dan `tv` (`tv` pakai `abiFilters "armeabi-v7a"`). Repo tidak punya
  native lib sama sekali — filter ini penegakan/antisipasi, bukan
  penghemat ukuran hari ini. vc 17→18, 1.0.16→1.0.17.
- `app/src/tv/AndroidManifest.xml` (baru) + `TvActivity.kt` (baru,
  `src/tv/`): `TvActivity extends MainActivity` — hanya tema Leanback
  + landscape; semua perilaku diwarisi, tidak ada Activity kedua yang
  menduplikasi logika. `TvActivity` proses `:webview`, `configChanges`
  sama seperti `MainActivity`.
- `MainActivity` di flavor tv dimatikan (`android:enabled="false"`,
  penggabungan atribut berdasarkan `android:name`) supaya TV hanya
  punya satu entry Leanback — tanpa permainan intent-filter.
- Workflow: `assemblePhoneRelease assembleTvRelease`; artifact phone
  `Scrolling_v1_0_17`, artifact TV `ScrollingTv_v1_0_17`.

## Item 2 — mesin feed sesi

- `FeedSession.kt` (baru, Kotlin murni, bisa unit-test): `FeedItem(id,
  author, src, lane)`; `seen` LinkedHashMap cap 400 (yang tertua
  terdesak keluar); TTL sesi 2 jam + reset sesi baru; lane
  following/trending/fresh (dicatat, tidak ada filter lane); cap maks
  3 berurutan per kreator; `observe()` → PLAY / SKIP_SEEN /
  SKIP_CREATOR_CAP; `next()` + `prefetch()` (1 ke depan, tanpa
  mengambil).
- Bridge diperluas (`TikTokPageAutomation.reportNativeVideo`): JS
  melapor juga ID item (tautan `/video/<id>`) + author
  (`[data-e2e*="username"]`) dari container item (`findItemContainer`
  yang sudah ada). Jujur: ekstraksi identitas ini DOM-dependent dan
  rapuh; fallback bila hilang = URL src sebagai ID (dedup tetap jalan,
  cap kreator mati).
- `BrowserFrame.handleActiveVideoReport` memberi makan sesi; advance
  D-pad (native) + `onEnded` native menandai `feedAdvancePending` —
  laporan bridge berikutnya dikonsultasikan ke sesi, model yang
  memutuskan (skip = advance lagi, halaman yang mengeksekusi).
  Navigasi manual tidak pernah dipaksa maju. Switch auto-scroll TikTok
  tetap apa adanya (laporan saat auto-scroll hanya dicatat).
- `prefetch()` disediakan model + diuji; belum ada konsumen produksi
  yang memuat dari situ — preload tetangga ±1 di DOM yang sudah ada
  tetap yang memuat (tidak dibangun mekanisme preload kedua).
- Test baru `FeedSessionTest` (7 test: cap seen, TTL, cap kreator,
  tanpa-author, next/prefetch) + 2 test `NavigationPolicy`
  (isVideoUrl/isExploreUrl, destinasi explore). Workflow menjalankan
  `testPhoneDebugUnitTest --tests FeedSessionTest` sebelum build.

## Item 3 — grid (Opsi A)

- Default baru = Grid: aplikasi dibuka di `https://www.tiktok.com/explore`
  (halaman explore TikTok memang grid — terkonfirmasi dari pengukuran
  web desktop; ponsel kabarnya diarahkan ke For You, tapi WebView ini
  memakai UA desktop). Mode auto-scroll vertikal (For You) jadi opsi:
  tombol "Mode: Grid/Feed" di panel remote (Menu).
- Klik item grid dicegat (`handleNavigationRequest` + `isVideoUrl`):
  video dibuka di WebView yang sama, player native fullscreen
  mengambil alih lewat bridge begitu halaman video dimuat; Back kembali
  ke grid. Aturan audit kunci: tidak ada LazyGrid — grid milik halaman
  web, jadi tidak ada key list Kotlin yang bisa duplikat.
- Player native sekarang di container tetap (`nativePlayerContainer`)
  + scrim gelap di belakang `PlayerView`. Blur asli mahal di GPU TV —
  scrim adalah pengganti jujur; karena `PlayerView` opaque fullscreen,
  scrim hanya tampak bila player mengecil (tepi letterbox di luar
  PlayerView).
- Otomasi feed TIDAK dipasang di halaman explore (`onPageFinished`
  + `toggleNativeMode` dilewati bila URL explore) supaya minimal-prune
  dsb. tidak memangkas ubin grid; otomasi dipasang lagi saat video
  dibuka. Guard document-start (preload/light-pages) tetap jalan di
  explore — tidak menyembunyikan konten.

## Catatan jujur

- Belum dites di perangkat: apakah explore tampil sebagai grid di
  WebView TV Ishar (TikTok bisa redirect / membatasi per region atau
  akun), apakah klik grid menghasilkan navigasi dokumen penuh (bila
  TikTok pindah halaman lewat SPA tanpa load dokumen, video tetap
  terbuka di player halaman — native tidak mengambil alih sampai ada
  load penuh), dan apakah ID/author terbaca dari DOM saat ini.
- `TvActivity` + penggabungan manifest flavor belum terbukti di
  perangkat: dua launcher entry di TV hanya bisa dipastikan lewat
  instalasi flavor tv.
- Cap kreator mati bila author tidak terbaca (fallback src sebagai ID).
- `prefetch()` model belum punya konsumen produksi (lihat Item 2).
- Unit test tidak dijalankan lokal (dilarang) — dijalankan Actions
  sebelum build; bila test gagal, tidak ada APK.
