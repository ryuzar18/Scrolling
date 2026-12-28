# Bisakah Assistant membuka aplikasi sideload “Scrolling” dengan suara?

**Kesimpulan:** Google dan TCL mendokumentasikan perintah suara untuk membuka aplikasi di Google TV, dengan contoh seperti “Open YouTube”. Namun dokumentasi resmi yang diperiksa tidak menjanjikan bahwa Assistant dapat menemukan dan membuka sembarang aplikasi sideload berdasarkan nama. Untuk `Scrolling`, ucapan “Open Scrolling” yang malah memicu pencarian YouTube menunjukkan bahwa rute suara saat ini tidak mengenali nama itu sebagai perintah peluncuran aplikasi. Tidak ada perubahan manifest yang bisa dipastikan akan memperbaikinya.

## Fakta yang terverifikasi

- Google TV mencantumkan “Open YouTube” sebagai contoh perintah untuk membuka aplikasi. Panduan TCL untuk Google TV juga mengatakan kontrol suara dapat membuka aplikasi, tetapi memberi contoh yang sama dan memperingatkan bahwa perintah bergantung pada model, versi perangkat lunak, lokasi, akun Google, dan aplikasi terpasang. Kedua sumber tidak menyebut aplikasi sideload secara khusus. [1] [2]
- Panduan Android TV mensyaratkan activity TV dengan `MAIN` dan `LEANBACK_LAUNCHER` agar aplikasi dapat muncul di antarmuka TV dan diluncurkan dari layar Home. Manifest proyek yang diperiksa sudah memiliki `MAIN`, `LAUNCHER`, `LEANBACK_LAUNCHER`, dan `android:exported="true"`; label aplikasi menunjuk ke `@string/app_name`, yang bernilai **Scrolling**. Jadi, pada tingkat manifest sumber, deklarasi launcher TV dasarnya sudah ada. [3]
- Fitur **App Actions** bukan jalan pintas untuk kasus sideload ini: dokumentasi Android mengatakan App Actions hanya dapat diakses di ponsel Android dan aplikasi harus diterbitkan di Google Play. App Actions juga merupakan integrasi untuk menjalankan kemampuan tertentu di dalam aplikasi, bukan sakelar manifest umum untuk mendaftarkan nama aplikasi pada Google TV. [4] [5]
- Pengaturan **Searchable apps** pada Android TV mengatur apakah konten dari aplikasi ikut muncul di hasil pencarian. Dokumentasi menjelaskannya sebagai kontrol hasil pencarian konten; itu bukan mekanisme yang didokumentasikan untuk mendaftarkan nama paket sideload agar Assistant meluncurkan aplikasinya. [6]

## Apa yang dapat dicoba tanpa mengubah kode

Pertama, cek apakah ikon **Scrolling** terlihat di bagian aplikasi pada layar Home TV. Jika terlihat, pilih ikonnya untuk membuka aplikasi; itulah jalur peluncuran yang dijamin oleh deklarasi launcher TV. Jika tidak terlihat, periksa APK yang benar-benar terpasang atau manifest hasil build, karena pemeriksaan di sini hanya mencakup manifest sumber proyek.

Sebagai percobaan, Google Assistant di ponsel atau aplikasi Google Home dapat diberi perintah “Open Scrolling on [nama TV]”. TCL mendokumentasikan kendali TV lewat Google Home dan memberi contoh “Open YouTube on the TV”, tetapi belum ada jaminan bahwa pola itu akan bekerja untuk app sideload. [7]

Perubahan label menjadi nama yang lebih khas mungkin layak diuji hanya jika ingin bereksperimen: **Scrolling** adalah kata umum. Namun, itu sekadar dugaan—sumber resmi tidak menyatakan bahwa mengganti label akan membuat Assistant mendaftarkan atau mengenali aplikasi sideload. Perubahan label bukan solusi yang dapat dijanjikan. Menambahkan App Actions juga tidak cocok untuk target ini karena batasan perangkat dan publikasinya di atas.

## Yang belum diketahui

Tidak ditemukan dokumentasi publik Google atau TCL yang memastikan apakah firmware dan konfigurasi wilayah pada TCL C61B memasukkan aplikasi lokal hasil sideload ke pencocokan nama Assistant. Panduan TCL menyatakan fitur dan menu dapat berbeda menurut model serta versi perangkat lunak. Karena itu, hasil aktual bisa bergantung pada perangkat dan software TV; bukti yang tersedia tidak cukup untuk menyimpulkan bahwa semua aplikasi sideload pasti gagal, maupun bahwa suatu perubahan kode akan membuatnya berhasil. [2]

## Sumber

[1]: https://support.google.com/googletv/answer/10070077?hl=en "Do more with Google Assistant on Google TV"
[2]: https://support.tcl.com/en_US/us-googletv-setup-configuration/set-up-and-use-the-google-assistant-on-your-tcl-google-tv "Set up and use the Google Assistant on your TCL Google TV"
[3]: https://developer.android.com/training/tv/get-started/create "Create and run a TV app"
[4]: https://developer.android.com/develop/devices/assistant/overview "Google Assistant for Android: App Actions overview"
[5]: https://developer.android.com/develop/devices/assistant/get-started "Build App Actions"
[6]: https://support.google.com/androidtv/answer/6121377?hl=en "Search on Android TV"
[7]: https://support.tcl.com/en_US/us-googletv-setup-configuration/control-your-tcl-google-tv-with-the-google-home-app "Control your TCL Google TV with the Google Home app"

*Catatan ini hanya riset; kode proyek tidak diubah.*
