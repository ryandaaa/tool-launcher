# 3-Pane Minimalist Android Launcher — Agent Blueprint Pack

Paket dokumentasi ini berisi rancangan arsitektur lengkap, aturan teknis untuk AI Coding Agent, dan prompt eksekusi bertahap (Fase 0 sampai Fase 5) untuk membangun Android Launcher minimalis 3 halaman yang dioptimalkan khusus untuk **Poco C71 (Android 15, 4 GB RAM, Mali-G57 MP1)**.

---

## Struktur Isi Paket

| File | Fungsi |
| :--- | :--- |
| `AGENTS.md` | Konstitusi permanen untuk AI Agent (tech stack terkunci, batasan hardware Poco C71, aturan Compose, verification gate). Taruh di **root folder proyek**. |
| `PROJECT_SPEC.md` | Cetak biru spesifikasi lengkap: arsitektur 3-Pane, kontrak gesture, skema database Room, Faux-Glass engine, dan roadmap. |
| `prompts/PHASE_0_SKELETON.md` | Prompt eksekusi Fase 0: Manifest `CATEGORY_HOME`, 3-pane `HorizontalPager`, transparansi wallpaper, dan tes live `NotificationListenerService`. |
| `prompts/PHASE_1_HOME_AND_DRAWER.md` | Prompt eksekusi Fase 1: `AppMonitor`, `IconCache`, Room VIP apps, Pane 1 Home, dan gesture Swipe-Up `AllAppsOverlay`. |
| `prompts/PHASE_2_QUICK_TERMINAL.md` | Prompt eksekusi Fase 2: `TerminalParser` (dengan unit test), Pane 2 Quick Terminal tanpa tanda kutip, kalkulator inline, dan CRUD Custom Command. |
| `prompts/PHASE_3_AESTHETIC_ENGINE.md` | Prompt eksekusi Fase 3: `WallpaperEngine` warna adaptif + Faux-Glass (pre-blurred static cache 60 FPS) dan tipografi lega. |
| `prompts/PHASE_4_NOTIFICATION_HUB_AND_MEDIA.md` | Prompt eksekusi Fase 4: Notification Hub di Pane 0 (`Inbox` & `Disenyapkan`), rule filter notifikasi bandel, quick reply, notifikasi inline VIP, dan Media Pill. |
| `prompts/PHASE_5_DAILY_DRIVER_HARDENING.md` | Prompt eksekusi Fase 5: Profiling RAM < 70 MB, sinkronisasi install/uninstall real-time, Backup/Restore JSON, dan konfigurasi release build R8. |

---

## Cara Pakai dengan AI Coding Agent (Cursor / Claude Code / Windsurf / Gemini)

1. **Buat proyek baru** di Android Studio menggunakan template **Empty Activity (Jetpack Compose)** dengan bahasa **Kotlin** dan `Minimum SDK: API 29 (Android 10)`.
2. **Ekstrak seluruh isi ZIP ini** langsung ke root folder proyek Android Studio kamu (sejajar dengan `settings.gradle.kts` dan folder `app/`).
   - *Khusus Cursor:* kamu juga bisa menyalin isi `AGENTS.md` ke `.cursor/rules/launcher.mdc`.
3. **Jalankan satu fase per sesi.** Mulai dengan mengirim isi `prompts/PHASE_0_SKELETON.md` ke AI Agent.
4. **Uji di Poco C71 sebelum lanjut ke fase berikutnya.** Jangan melompat ke Fase 1 sebelum APK Fase 0 ter-build sukses, terinstal di HP, dan status Notification Access terbaca `Connected`.

---

## Catatan Khusus Sideload di Android 15 (Poco C71)

Karena aplikasi diinstal langsung dari PC/APK (bukan Google Play Store), Android 15 menerapkan fitur **Restricted Settings** yang mengunci tombol Akses Notifikasi. Cara membukanya:

- **Cara 1 (Paling cepat via PC):** Instal APK lewat Android Studio (`Run`) atau perintah `adb install app-debug.apk`. Instalasi via ADB biasanya langsung diizinkan oleh sistem.
- **Cara 2 (Jika instal manual file APK di HP):** Buka **Setelan → Aplikasi → Info Aplikasi (Launcher kamu) → ketuk ikon titik tiga di pojok kanan atas → Izinkan setelan terbatas (Allow restricted settings)**, lalu baru aktifkan **Akses Notifikasi**.
