# Riset Sumber TikTok TV dan Pola yang Relevan untuk Scrolling

## Kesimpulan langsung

**Sumber kode resmi aplikasi TikTok TV untuk Android TV/Google TV tidak ditemukan dalam pemeriksaan kanal resmi sampai 13 November 2026.** TikTok memang pernah mengumumkan aplikasi TikTok TV resmi untuk Google TV dan perangkat Android TV OS, tetapi pengumuman tersebut menjelaskan produk dan distribusinya melalui Google Play, bukan membuka source code.[1] [2] Pemeriksaan organisasi GitHub TikTok dan pencarian repositorinya dengan kata `TV` serta `Android TV` juga tidak menghasilkan repositori khusus yang cocok.[3] [4] [5]

Repositori yang ditemukan adalah proyek pihak ketiga untuk TikTok/Douyin TV atau wrapper layanan web. Tidak ada bukti publik bahwa repo-repo tersebut dimiliki, diterbitkan, atau diotorisasi TikTok. Karena itu, temuan ini berguna untuk membaca **pola pengalaman TV yang tampak dari publik**, bukan untuk mengklaim akses ke kode proprietary TikTok atau menyalin implementasinya.

Riset ini **tidak mengubah, membangun, atau mengedit proyek Scrolling**. Isinya hanya bahan diskusi rencana.

## Bukti resmi

- TikTok mengumumkan aplikasi TikTok TV untuk Google TV dan perangkat Android TV OS. Pengguna diarahkan memasang aplikasi melalui Google Play, lalu login atau memilih “watch now”.[1]
- Pengumuman lain menyebut feed **For You**, **Following**, video populer lintas kategori, dan halaman **Discover** untuk menemukan konten, kreator, serta kategori.[2] Pengumuman TikTok untuk Indonesia juga menyebut For You, Following, kategori populer, dan login untuk personalisasi.[6]
- Repositori resmi TikTok yang ditemukan, `tiktok-opensdk-android`, adalah SDK untuk aplikasi pihak ketiga—khususnya Login Kit dan Share Kit—dengan demo autentikasi dan berbagi. Itu bukan source code aplikasi TikTok TV.[7] [8]
- Listing Google Play resmi mengidentifikasi aplikasi TikTok oleh TIKTOK PTE. LTD. dan menjelaskan pengalaman TikTok umum; halaman tersebut tidak menyediakan source code atau tautan repo TikTok TV.[9]
- Dokumentasi Google menjelaskan bahwa aplikasi TV dapat dipasang melalui Google TV/Google Play dan bahwa pola navigasi TV umumnya memakai D-pad, Select, Home, dan Back.[10] [11] Ini adalah bukti platform, bukan bukti bahwa setiap detail tersebut dipakai persis oleh TikTok TV.
- Ada bukti bahwa layanan TikTok TV native dihentikan pada 15 Juni 2025; Sony kemudian menyarankan mirror/cast dari perangkat seluler.[12] Dukungan TikTok yang lebih baru menjelaskan casting dari ponsel ke TV Chromecast built-in, bukan navigasi native dengan remote.[13]

**Batas kesimpulan resmi:** tidak ditemukannya repo di kanal resmi yang diperiksa bukan bukti matematis bahwa source code tidak pernah dirilis di kanal lain, dengan nama lain, secara private, atau hanya sebagian. Kesimpulan yang dapat dipertanggungjawabkan adalah: **tidak ada bukti publik yang ditemukan bahwa TikTok pernah merilis source code resmi aplikasi Android TV/Google TV melalui kanal resmi yang diperiksa.**

## Audit repositori publik

### 1. `yotmykj/Fixtok-7`

- **Isi:** README menyebut FixTok sebagai klien TikTok tidak resmi untuk Android TV/Google TV: wrapper WebView layar penuh, navigasi D-pad, pointer virtual, login, persistensi sesi, dan pemutaran video.[14] [15] Namun tree publik saat diperiksa tidak menyediakan source utama yang sepadan dengan klaim README: `app/src/main/java` hanya berisi `.gitkeep`, sedangkan manifest dan konfigurasi Android tetap tersedia.[16] [17]
- **Ownership/status resmi:** owner GitHub yang dapat dibuktikan adalah akun `yotmykj`, dengan nama profil Manas; tidak ada perusahaan atau afiliasi yang tercantum. Repo bukan fork dan secara eksplisit menyebut dirinya **unofficial**.[18] [19] Tidak ada bukti hubungan dengan TikTok.
- **Lisensi:** tidak ada lisensi yang terdeteksi: metadata API bernilai `license: null`, file `LICENSE` tidak tersedia, dan README tidak memberi grant lisensi.[20] Jangan menyalin atau mendistribusikan kode/asetnya tanpa izin terpisah.
- **Penilaian:** proyek pihak ketiga/wrapper; berguna sebagai indikasi desain WebView dan input TV, tetapi tidak sebagai source resmi dan tidak sebagai basis kode yang aman untuk dipakai ulang.

### 2. `DjVreditel/tiktok-webos`

- **Isi:** aplikasi WebOS TV tidak resmi yang membuka `https://tv.tiktok.com/webos`, lalu menambahkan kontrol remote dan hotkey. Kode yang terlihat memetakan hotkey, like, serta rewind/forward sekitar lima detik melalui player web.[21] [22] README juga menyebut layanan TikTok TV dihentikan pada 15 Juni 2025.[23]
- **Ownership/status resmi:** owner publik adalah `DjVreditel`, profilnya menampilkan Vladislav Molochko dan `@coretech`; repo bukan fork. README dan metadata menyebut **Unofficial**, serta menyatakan sebagian basisnya berasal dari YouTube AdFree.[24] [25] Tidak ada bukti afiliasi TikTok atau LG.
- **Lisensi:** ada `LICENSE` GPLv3 yang nyata; metadata dan `package.json` menyatakan GPL-3.0/ GPL-3.0-only.[26] [27] Kode yang didistribusikan ulang harus mematuhi GPLv3, termasuk mempertahankan notices dan menyediakan source yang diwajibkan. GPL tidak memberi hak atas merek TikTok, layanan `tv.tiktok.com`, ikon, konten, atau dependency pihak ketiga.
- **Penilaian:** wrapper/launcher WebOS dengan injeksi perilaku pada UI web, bukan aplikasi resmi TikTok.

### 3. `ygtec-org/douyin-tv`

- **Isi:** aplikasi Android TV Kotlin yang menanamkan Douyin dalam WebView. Source yang terlihat memuat WebView, URL Douyin, autoplay, CSS TV, mesin fokus remote, captcha, fullscreen, pemulihan proses, serta penyimpanan/pemulihan cookie login.[28] [29]
- **Ownership/status resmi:** owner adalah organisasi GitHub `ygtec-org`, tidak terverifikasi dan tanpa anggota publik yang terlihat. Repo bukan fork, menunjuk ke `www.douyin.com`, dan tidak menyatakan afiliasi ByteDance/TikTok/Douyin.[30] [31] Klasifikasi aman: wrapper pihak ketiga, bukan sumber resmi.
- **Lisensi:** file `LICENSE` dan metadata memberi MIT, dengan copyright 2025 ygtec-org.[32] Namun README juga menyatakan tidak untuk penggunaan komersial, yang tampak bertentangan dengan izin MIT untuk penggunaan/penjualan. Untuk penggunaan komersial, minta klarifikasi pemegang hak. MIT juga tidak melisensikan merek, situs, cookie, video, atau konten Douyin.
- **Penilaian:** implementasi nyata yang dapat dipelajari sebagai shell WebView TV, tetapi bukan bukti implementasi resmi TikTok/Douyin.

### 4. `Alone2235/DTV`

- **Isi:** klien Douyin untuk Android TV/box lama dengan D-pad, pemutar video, APK TV, aplikasi remote ponsel, penemuan UDP, kontrol WebSocket, pairing/whitelist, dan akses endpoint web Douyin. Source juga menunjukkan penggunaan cookie, User-Agent, parameter X-Bogus, beberapa player, serta fallback TLS yang longgar.[33] [34] [35]
- **Ownership/status resmi:** repo dikaitkan dengan akun pribadi `Alone2235`, bukan fork GitHub. README menyebut proyek belajar/riset dan melarang penggunaan komersial, tetapi tidak ada bukti afiliasi ByteDance/TikTok/Douyin.[36] [37]
- **Lisensi:** README/badge mengklaim MIT, tetapi metadata API bernilai `license: null` dan file `LICENSE` yang ditautkan tidak tersedia.[38] Karena teks lisensi tidak dapat dibaca, perlakukan kode sebagai hak cipta default; jangan menganggapnya MIT. Dependensi, binary, keystore, endpoint, dan konten juga harus diaudit terpisah.
- **Penilaian:** proyek pihak ketiga dengan reverse engineering/imitasi perilaku web, bukan source resmi dan bukan bahan yang aman untuk disalin tanpa izin.

### 5. `ymlyyy/TVDY_douyin`

- **Isi:** aplikasi Android TV yang memuat Douyin dalam WebView dan memetakan remote: ganti video, play/pause, menu roda, like, favorite, follow, komentar, dan fullscreen.[39] [40] Manifest dan konfigurasi build menunjukkan aplikasi TV Android dengan launcher Leanback.[41]
- **Ownership/status resmi:** owner publik adalah akun `ymlyyy` dengan nama yemulin; profil tidak menunjukkan perusahaan atau afiliasi. Repo bukan fork dan tidak menyatakan hubungan resmi dengan Douyin/TikTok.[42] [43]
- **Lisensi:** file `LICENSE` berisi MIT dengan copyright yemulin.[44] Kode yang tercakup dapat digunakan, diubah, didistribusikan, dan dipakai komersial dengan mempertahankan notice dan teks MIT. Lisensi itu tidak mencakup merek, layanan, konten, atau aset Douyin.
- **Penilaian:** wrapper/compatibility shell pihak ketiga yang paling jelas mendokumentasikan aksi sosial melalui remote; tetap bukan aplikasi resmi.

## Pola pengalaman TV yang dapat ditiru secara aman

Pola berikut dapat dipertimbangkan untuk Scrolling sebagai **pola produk umum**, bukan penyalinan kode, aset, merek, atau konten TikTok:

1. **Feed layar besar yang berorientasi menonton.** Pisahkan feed rekomendasi/personal dan feed yang diikuti, mengikuti pola For You/Following yang didokumentasikan TikTok.[2] [6]
2. **Discover sebagai pintu eksplorasi.** Sediakan kategori atau kanal tematik yang jelas untuk menemukan konten, kreator, dan topik; jangan menganggap struktur internal TikTok sebagai spesifikasi yang harus ditiru.[2]
3. **Input remote yang dapat diprediksi.** Gunakan D-pad untuk memindahkan fokus, Select untuk memilih, Back untuk kembali, dan Home sebagai keluar ke sistem—pola umum Android TV.[10] Fokus visual harus selalu terlihat dan urutan tab/fokus harus konsisten.
4. **Aksi menonton tetap ringkas.** Prioritaskan play/pause, maju/mundur, video berikutnya, fullscreen, dan kembali ke feed. Repo WebOS menunjukkan bahwa shortcut seek sekitar lima detik dapat menjadi pola praktis, tetapi itu adalah implementasi pihak ketiga, bukan spesifikasi TikTok.[22]
5. **Autoplay/lanjutan sebagai pilihan produk, bukan asumsi.** Beberapa repo pihak ketiga mengklaim autoplay atau feed berlanjut, tetapi bukti resmi TikTok yang dibuka tidak menetapkan perilaku tersebut. Jika dipakai di Scrolling, perlakukan sebagai keputusan UX yang dapat diatur dan diuji.
6. **Login dan personalisasi dengan batas jelas.** TikTok resmi menyebut login untuk pengalaman lebih personal.[1] [6] Scrolling sebaiknya memakai mekanisme identitas dan sesi miliknya sendiri; jangan mengambil cookie, endpoint privat, atau teknik reverse engineering dari repo.
7. **Aksi sosial hanya bila produk dan hak mendukung.** Like, favorite, follow, komentar, dan pencarian muncul pada README beberapa proyek pihak ketiga,[39] tetapi tidak cukup terbukti sebagai rincian UI TikTok TV resmi. Fitur tersebut perlu dirancang berdasarkan API dan hak Scrolling sendiri.
8. **Fallback cast/mirror.** Karena layanan native TikTok TV dihentikan dan casting ponsel masih didokumentasikan sebagai jalur resmi TikTok,[12] [13] rencana TV dapat mempertimbangkan cast/mirror sebagai fallback terpisah dari aplikasi remote-native.

## Batas kepastian

- Bukti resmi cukup untuk memastikan bahwa TikTok TV pernah ada, didistribusikan di platform TV tertentu, dan memiliki konsep feed For You/Following serta Discover.[1] [2] [6]
- Bukti resmi tidak cukup untuk memastikan detail pemetaan tombol, desain fokus, autoplay, loop, komentar, like/follow, pencarian voice/keyboard, atau struktur profil pada aplikasi TV native.
- Softonic dan Uptodown memuat klaim lama tentang remote, scroll, autoplay, like, komentar, dan follow, tetapi keduanya sumber sekunder dan tidak boleh diperlakukan sebagai spesifikasi resmi.[45] [46]
- Status produk harus dibaca secara historis karena ada pemberitahuan penghentian TikTok TV native pada 2025.[12]
- README, badge, atau nama repo tidak membuktikan ownership resmi. Ketiadaan afiliasi pada profil bukan bukti matematis bahwa afiliasi tidak pernah ada; hanya berarti afiliasi itu tidak terbukti dalam sumber publik yang diperiksa.
- Lisensi repo hanya berlaku pada materi yang benar-benar dimiliki/dilisensikan oleh repo. Merek, logo, video, situs, cookie, endpoint, binary, dependency, dan data pengguna memiliki hak dan ketentuan terpisah.

## Implikasi praktis untuk diskusi rencana Scrolling

- Rencanakan Scrolling sebagai pengalaman TV milik sendiri: model feed, navigasi fokus, aksi remote, login, dan cast harus ditentukan dari kebutuhan Scrolling, bukan diasumsikan sebagai salinan TikTok TV.
- Prioritas diskusi yang paling defensible adalah: peta fokus D-pad, kontrak Back/Select, model perpindahan video, batas autoplay, fallback saat login gagal, serta cast/mirror.
- Hindari menjadikan repo pihak ketiga sebagai dependency atau source template sebelum audit lisensi dan izin. Secara khusus, Fixtok-7 tidak memiliki lisensi terdeteksi; DTV tidak memiliki LICENSE yang dapat diverifikasi; douyin-tv memiliki konflik README–MIT; tiktok-webos GPLv3; TVDY_douyin MIT.[20] [26] [32] [38] [44]
- Jangan menyebut atau memasarkan implementasi Scrolling sebagai TikTok resmi, kompatibel resmi, atau berbasis kode TikTok tanpa izin tertulis yang dapat dibuktikan.
- Jangan mengandalkan endpoint, cookie, selector DOM, X-Bogus, scraping, atau reverse engineering repo pihak ketiga sebagai rencana teknis. Bukti publik hanya cukup untuk mengambil ide interaksi tingkat tinggi.
- Tahap berikutnya, bila disetujui dalam rencana Scrolling, sebaiknya berupa spesifikasi UX dan uji prototipe internal—bukan pengambilan kode repo-repo tersebut. Laporan ini sendiri tidak melakukan tahap itu.

## References

[1]: https://newsroom.tiktok.com/en-gb/tiktok-on-google-tv-and-android-tv-is-here "TikTok on Google TV and Android TV is here!"
[2]: https://newsroom.tiktok.com/en-us/tiktok-tv "TikTok TV is now available in North America"
[3]: https://github.com/tiktok "TikTok · GitHub"
[4]: https://github.com/orgs/tiktok/repositories?q=TV&language=&sort=&direction=desc "TikTok repositories — search: TV"
[5]: https://github.com/orgs/tiktok/repositories?q=Android+TV&language=&sort=&direction=desc "TikTok repositories — search: Android TV"
[6]: https://newsroom.tiktok.com/in-id/tiktok-tv-kini-tersedia-di-indonesia "TikTok TV Kini Tersedia di Indonesia"
[7]: https://github.com/tiktok/tiktok-opensdk-android "tiktok-opensdk-android"
[8]: https://api.github.com/repos/tiktok/tiktok-opensdk-android/contents "Contents of tiktok-opensdk-android"
[9]: https://play.google.com/store/apps/details?id=com.zhiliaoapp.musically&hl=en "TikTok - Videos, Shop & LIVE - Apps on Google Play"
[10]: https://support.google.com/googletv/answer/10050570?hl=en "Install apps on Google TV"
[11]: https://developer.android.com/training/tv/get-started/navigation "TV navigation"
[12]: https://www.sony.com/electronics/support/articles/00353572 "TikTok TV service discontinuance"
[13]: https://support.tiktok.com/en/using-tiktok/exploring-videos/cast-tiktok-to-a-tv "Cast TikTok to a TV"
[14]: https://github.com/yotmykj/Fixtok-7 "yotmykj/Fixtok-7 — GitHub repository"
[15]: https://raw.githubusercontent.com/yotmykj/Fixtok-7/main/README.md "README.md (raw)"
[16]: https://api.github.com/repos/yotmykj/Fixtok-7/contents/app/src/main/java?ref=main "GitHub API — Fixtok Java source contents"
[17]: https://raw.githubusercontent.com/yotmykj/Fixtok-7/main/app/src/main/AndroidManifest.xml "AndroidManifest.xml (raw)"
[18]: https://api.github.com/repos/yotmykj/Fixtok-7 "GitHub API — Fixtok repository metadata"
[19]: https://api.github.com/users/yotmykj "GitHub API — yotmykj profile"
[20]: https://api.github.com/repos/yotmykj/Fixtok-7/license "GitHub API — Fixtok license endpoint"
[21]: https://github.com/DjVreditel/tiktok-webos/blob/main/src/hotkeys.js "tiktok-webos src/hotkeys.js"
[22]: https://github.com/DjVreditel/tiktok-webos/blob/main/src/helpers.js "tiktok-webos src/helpers.js"
[23]: https://github.com/DjVreditel/tiktok-webos#readme "README tiktok-webos"
[24]: https://github.com/DjVreditel/tiktok-webos "DjVreditel/tiktok-webos — GitHub repository"
[25]: https://api.github.com/users/DjVreditel "GitHub API — DjVreditel profile"
[26]: https://github.com/DjVreditel/tiktok-webos/blob/main/LICENSE "tiktok-webos LICENSE"
[27]: https://github.com/DjVreditel/tiktok-webos/blob/main/package.json "tiktok-webos package.json"
[28]: https://github.com/ygtec-org/douyin-tv "ygtec-org/douyin-tv — GitHub repository"
[29]: https://raw.githubusercontent.com/ygtec-org/douyin-tv/main/app/src/main/java/com/douyin/tv/MainActivity.kt "douyin-tv MainActivity.kt"
[30]: https://api.github.com/repos/ygtec-org/douyin-tv "GitHub API — douyin-tv repository metadata"
[31]: https://api.github.com/orgs/ygtec-org "GitHub API — ygtec-org organization"
[32]: https://raw.githubusercontent.com/ygtec-org/douyin-tv/main/LICENSE "douyin-tv LICENSE"
[33]: https://github.com/Alone2235/DTV "Alone2235/DTV — GitHub repository"
[34]: https://raw.githubusercontent.com/Alone2235/DTV/main/app/src/main/java/com/example/douyintv/DouyinApi.kt "DTV DouyinApi.kt"
[35]: https://raw.githubusercontent.com/Alone2235/DTV/main/app/src/main/java/com/example/douyintv/WSServer.kt "DTV WSServer.kt"
[36]: https://api.github.com/repos/Alone2235/DTV "GitHub API — DTV repository metadata"
[37]: https://api.github.com/users/Alone2235 "GitHub API — Alone2235 profile"
[38]: https://api.github.com/repos/Alone2235/DTV/contents/LICENSE?ref=main "GitHub API — DTV LICENSE path"
[39]: https://github.com/ymlyyy/TVDY_douyin "ymlyyy/TVDY_douyin — GitHub repository"
[40]: https://raw.githubusercontent.com/ymlyyy/TVDY_douyin/main/README.md "TVDY_douyin README.md"
[41]: https://raw.githubusercontent.com/ymlyyy/TVDY_douyin/main/app/src/main/AndroidManifest.xml "TVDY_douyin AndroidManifest.xml"
[42]: https://api.github.com/repos/ymlyyy/TVDY_douyin "GitHub API — TVDY_douyin repository metadata"
[43]: https://api.github.com/users/ymlyyy "GitHub API — ymlyyy profile"
[44]: https://raw.githubusercontent.com/ymlyyy/TVDY_douyin/main/LICENSE "TVDY_douyin LICENSE"
[45]: https://tiktok-for-android-tv.en.softonic.com/android "TikTok for Android TV — Softonic (sumber sekunder)"
[46]: https://tiktok-for-android-tv.en.uptodown.com/android "TikTok for Android TV — Uptodown (sumber sekunder)"
