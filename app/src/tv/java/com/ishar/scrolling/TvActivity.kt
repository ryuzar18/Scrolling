package com.ishar.scrolling

// Flavor TV (1.0.17): pintu masuk Leanback — hanya tema (di manifest)
// + orientasi landscape (di manifest). Semua perilaku diwarisi dari
// MainActivity; tidak ada Activity kedua yang menduplikasi logika.
class TvActivity : MainActivity() {
    // Flavor TV (1.0.18): update dalam aplikasi memilih APK TV.
    override val isTvFlavor: Boolean = true
}
