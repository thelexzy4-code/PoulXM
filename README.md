# PoulXTools Mobile (Android)

WebView + layanan overlay native. Layar langsung **landscape** saat dibuka (`landscape` terkunci, tanpa perlu memiringkan HP).

## Jadi APK lewat GitHub
1. Buat repo baru di GitHub, upload **semua isi** zip ini (termasuk folder `.github`).
2. Buka tab **Actions** -> **Build APK** -> **Run workflow** (atau otomatis tiap push ke `main`).
3. Setelah hijau, buka run-nya -> **Artifacts** -> unduh `PoulXTools-APK` -> ekstrak -> install `app-debug.apk`.

## Izin yang akan diminta
Tampil di atas aplikasi lain (monitor/crosshair), notifikasi, dan akses Jangan Ganggu (opsional).

## Struktur
- `app/src/main/assets/index.html` : seluruh UI
- `Bridge.kt` : daftar aplikasi terpasang, launcher, pembersih, stabilkan
- `OverlayService.kt` : monitor melayang & crosshair yang tetap muncul di atas game
- `Stats.kt` : statistik asli HP
