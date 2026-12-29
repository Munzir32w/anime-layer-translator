# Anime Layer Translator

Aplikasi Android native (Kotlin, Compose, Rust) untuk menerjemahkan teks di layar ke bahasa Indonesia.

## Status

- Selesai ditulis: Phase 1 (fondasi, library Rust, workflow build). Terverifikasi hanya jika run di tab Actions berwarna hijau.
- Belum ada: screen capture, OCR, terjemahan, overlay.

## Ambil APK dari HP

1. Tab **Actions** > **Build APK** > pilih run terbaru (atau **Run workflow**).
2. Unduh artifact **apk**, ekstrak, pasang `app-debug.apk`.

APK debug memakai kunci yang berbeda di setiap run, jadi hapus versi lama sebelum memasang yang baru.

## APK release (opsional)

Isi Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Simpan cadangan keystore dan jangan membuat ulang.
