package com.ishar.scrolling

// TV saja (1.0.19): rasa HP dihapus — aplikasi hanya dipakai di TV.
// Pintu masuk Leanback: hanya tema (di manifest) + orientasi
// landscape (di manifest). Semua perilaku diwarisi dari
// MainActivity; tidak ada Activity kedua yang menduplikasi logika.
class TvActivity : MainActivity()
