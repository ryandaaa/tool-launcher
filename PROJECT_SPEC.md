# PROJECT_SPEC.md — 3-Pane Minimalist Android Launcher

## 1. Ringkasan Produk
Launcher Android harian (*daily driver*) dengan desain tipografi lega dan ergonomis satu tangan ala Niagara Launcher, tetapi bebas ketergantungan *edge-swipe*. Seluruh alur kerja terbagi menjadi tiga halaman horizontal yang jelas fungsinya.

### Peta Navigasi 3-Pane
```text
+-----------------------+    +-----------------------+    +-----------------------+
|   PANE 0 (KIRI)       |    |   PANE 1 (HOME)       |    |   PANE 2 (KANAN)      |
|   Notification Hub    |<-->|   Minimalist Home     |<-->|   Quick Terminal      |
|                       |    |                       |    |                       |
| [Inbox] | [Disenyapkan]|   |  08:35                |    | > g wikipedia_        |
|                       |    |  Selasa, 1 Des        |    |                       |
| • Filter / Mute Rules |    |                       |    | [Cari Google:         |
| • Baca & Balas Cepat  |    | [♪ Media Pill Aktif]  |    |  "wikipedia"]         |
| • Isolasi Notif Bandel|    |                       |    |                       |
|                       |    |  • WhatsApp           |    | --- Saran Aplikasi ---|
|                       |    |    └ "Budi: jadi..."  |    | • Wikipedia           |
|                       |    |  • Spotify            |    | • Chrome              |
|                       |    |  • Browser            |    |                       |
|                       |    |  • Kamera             |    | [Chips: g|yt|wiki| = ]|
+-----------------------+    +-----------^-----------+    +-----------------------+
                                         |
                                 [Swipe Up di mana saja]
                                         |
                             +-----------v-----------+
                             |   ALL APPS OVERLAY    |
                             |  • Cari cepat (atas)  |
                             |  • List A-Z ringan    |
                             |  • Indeks huruf kanan |
                             +-----------------------+
```

---

## 2. Profil Target Perangkat
- **Perangkat Utama:** Poco C71
- **OS:** Android 15 (API 35) — Akses Notifikasi (`NotificationListenerService`) **tersedia & terverifikasi**.
- **Hardware:** Unisoc T7250, GPU Mali-G57 MP1 (1-core), RAM 4 GB, layar 6,88 inci.
- **Implikasi Desain:**
  - Tata letak Pane 1 wajib berjangkar di separuh bawah layar agar nyaman dioperasikan satu tangan di layar 6,88 inci.
  - Efek kaca menggunakan **Pre-Blurred Static Wallpaper Cache (Faux-Glass)** agar tetap mulus 60 FPS di Mali-G57 MP1.
  - Konsumsi memori ditargetkan di bawah **70 MB** melalui downscaling ikon aplikasi di `IconCache`.

---

## 3. Spesifikasi Detail Per Modul

### Modul A — Minimalist Home & All Apps (Pane 1)
- **Header:** Jam besar dengan tipografi bersih + tanggal ringkas di sepertiga atas layar. Ketuk jam membuka aplikasi Alarm/Clock sistem; ketuk tanggal membuka Calendar.
- **Media Control Pill:** Muncul secara kondisional hanya ketika ada sesi media aktif (Spotify, YouTube Music, pemutar podcast, dll.). Menampilkan judul lagu, artis, tombol Play/Pause, dan Next di dalam kartu Faux-Glass tipis.
- **Daftar VIP (Maks. 7–8 Aplikasi):**
  - Berada di separuh bawah layar (*thumb zone*), tanpa scroll vertikal.
  - Menampilkan ikon ter-cache (`36dp`–`40dp`) + nama aplikasi.
  - Jika aplikasi VIP memiliki notifikasi aktif (dan tidak dibisukan oleh filter), tampilkan maksimal **1 baris pratinjau tipis** (`maxLines = 1`, `TextOverflow.Ellipsis`) tepat di bawah nama aplikasi.
  - Tekan lama pada item VIP menampilkan menu cepat: *Hapus dari VIP*, *Pindah urutan*, atau *App Info*.
- **All Apps Overlay (Swipe Up):**
  - Dipicu lewat *vertical drag up* dari area mana pun di Pane 1.
  - Menampilkan search bar tipis di atas, daftar aplikasi A–Z dengan `LazyColumn` ringan, dan indeks huruf cepat di sisi kanan.
  - Tekan lama aplikasi di drawer: *Tambahkan ke VIP*, *App Info*, atau *Uninstall*.

### Modul B — Quick Prefix Terminal (Pane 2)
- **Filosofi Input:** Cepat di keyboard sentuh, **tanpa tanda kutip**.
- **Prompt Input:** Gaya terminal minimalis (`> _`) dengan opsi auto-fokus keyboard saat mendarat di Pane 2 (dapat diubah di Settings). Keyboard langsung ditutup otomatis begitu pengguna menggeser kembali ke Pane 1.
- **Parser Engine (`TerminalParser.kt` — Pure Kotlin + Unit Tests):**
  - **Default Mode (Buka Aplikasi):** Input tanpa prefix yang cocok langsung melakukan *fuzzy search* terhadap seluruh aplikasi terinstal + prioritas frekuensi pemakaian (*launch count*). Menekan tombol **Enter/Done** di keyboard langsung meluncurkan aplikasi peringkat teratas.
  - **Built-in Prefix Commands** (dipicu oleh `<prefix><spasi><argumen>`):
    - `g <query>` → Google Search (`https://www.google.com/search?q={query}`)
    - `yt <query>` → YouTube Search (`https://www.youtube.com/results?search_query={query}`)
    - `wiki <query>` → Wikipedia Search (`https://id.wikipedia.org/w/index.php?search={query}`)
    - `maps <query>` → Google Maps Search (`https://www.google.com/maps/search/?api=1&query={query}`)
    - `= <expression>` → Kalkulator matematika inline (`+`, `-`, `*`, `/`, `%`, kurung). Hasil langsung tampil di kartu atas tanpa keluar launcher; ketuk hasil untuk salin ke clipboard.
    - `! <app_name>` → Membuka halaman *App Info* sistem untuk aplikasi yang cocok.
  - **Custom Commands (Room DB):** Pengguna dapat menambah, mengedit, atau menghapus command sendiri dengan struktur `(prefix, label, urlTemplate)` menggunakan placeholder `{query}`.
- **Shortcut Chip Bar:** Baris chip horizontal tipis tepat di atas keyboard (`g`, `yt`, `wiki`, `maps`, `=`, plus custom commands favorit). Ketuk 1 kali langsung mengisi `<prefix> ` ke input terminal.

### Modul C — Notification Hub & Noise Filter (Pane 0)
- **Dua Tab Utama:**
  1. **Inbox:** Seluruh notifikasi aktif yang lolos filter, dikelompokkan rapi per aplikasi atau kronologis terbaru. Mendukung:
     - Ketuk untuk membuka `PendingIntent` notifikasi.
     - Geser untuk hapus (`cancelNotification(key)`).
     - **Balas Cepat Inline** jika notifikasi menyediakan `RemoteInput` (WhatsApp, Telegram, SMS, dll.).
  2. **Disenyapkan (Muted):** Penampungan seluruh notifikasi yang cocok dengan aturan filter pengguna **serta** notifikasi sistem *ongoing* yang dilarang OS untuk dihapus paksa. Dengan ini tampilan Inbox dan Home tetap 100% bersih tanpa menghilangkan akses darurat ke notifikasi sistem.
- **Notification Filter Rule Engine (`NotificationFilterEngine.kt` — Pure Kotlin + Unit Tests):**
  - Tekan lama notifikasi mana pun → *"Buat Aturan Bisukan"*.
  - Jenis aturan:
    - **Berdasarkan Aplikasi (`packageName`):** Semua notifikasi dari paket tersebut masuk tab `Disenyapkan`.
    - **Berdasarkan Kata Kunci (`keyword`):** Cocok *case-insensitive* pada judul atau isi notifikasi (opsional dibatasi per paket atau global). Contoh: `"Flash Sale"`, `"Promo"`, `"berjalan di latar belakang"`.
    - **Aksi Otomatis:** `MUTE_ONLY` (pindahkan ke tab Disenyapkan di launcher) atau `AUTO_DISMISS` (panggil `cancelNotification` otomatis jika bukan *ongoing*; jika *ongoing*, otomatis jatuh ke `MUTE_ONLY`).

### Modul D — Adaptive Wallpaper & Faux-Glass Engine
- **Dynamic Palette:** Membaca `WallpaperManager.getWallpaperColors(FLAG_SYSTEM)` dan mendengarkan perubahan warna wallpaper. Menurunkan palet teks kontras tinggi (otomatis adaptif untuk wallpaper terang maupun gelap) dan warna aksen harmonis.
- **Faux-Glass Surface:**
  - Ketika izin baca wallpaper atau fallback warna tersedia, bangun *background surface* ringan yang di-blur satu kali di `Dispatchers.Default` pada resolusi rendah (misal downscale 1/8 layar) lalu disimpan di memori.
  - Jika izin baca bitmap wallpaper tidak diberikan (standar privasi Android 13+), otomatis gunakan **Adaptive Translucent Glass** berbasis `WallpaperColors` (gradien halus dari `primaryColor` + `secondaryColor` dengan alpha `0.55f`–`0.72f`, *top inner highlight*, dan border `1.dp` semi-transparan).
  - Hasil visual tetap konsisten elegan, nol permintaan izin penyimpanan invasif, dan stabil 60 FPS.

---

## 4. Skema Database Lokal (Room)

1. **`vip_apps`**:
   - `packageName: String` (PK)
   - `activityName: String`
   - `sortOrder: Int`
2. **`app_usage`**:
   - `packageName: String` (PK)
   - `launchCount: Int`
   - `lastLaunchedAt: Long`
3. **`custom_commands`**:
   - `id: Long` (PK, AutoGenerate)
   - `prefix: String` (Unique, lowercase, tanpa spasi)
   - `label: String`
   - `urlTemplate: String` (mengandung `{query}`)
   - `isPinnedChip: Boolean`
4. **`notification_filter_rules`**:
   - `id: Long` (PK, AutoGenerate)
   - `packageName: String?` (null = berlaku global)
   - `keyword: String?` (null = seluruh notifikasi dari packageName)
   - `autoDismiss: Boolean`
   - `isEnabled: Boolean`

---

## 5. Roadmap Eksekusi 6 Fase

| Fase | Fokus Utama | Kriteria Lulus (Definition of Done) |
| :--- | :--- | :--- |
| **Fase 0** | Kerangka Launcher, 3-Pane Pager, Tes Live Notifikasi | Bisa disetel sebagai Home default di Poco C71, wallpaper tampil mulus, swipe 3 pane + swipe up berjalan, status `NotificationListenerService` terbaca `Connected`. |
| **Fase 1** | Engine Aplikasi, Home VIP & All Apps Overlay | Daftar aplikasi load < 300ms, ikon ter-cache ringan, VIP tersimpan di Room, swipe up buka drawer A-Z dengan pencarian cepat. |
| **Fase 2** | Quick Prefix Terminal (Pane 2) | `TerminalParser` lulus semua unit test, ketik nama app + Enter langsung buka, prefix `g`/`yt`/`wiki`/`=` berfungsi, user bisa tambah custom command. |
| **Fase 3** | Adaptive Palette, Tipografi & Faux-Glass | Tampilan terasa rapi & estetik, kontras teks aman di wallpaper terang & gelap, transisi 60 FPS tanpa frame drop di Poco C71. |
| **Fase 4** | Notification Hub, Filter Bandel & Media Pill | Inbox + Muted tab berfungsi, filter kata kunci & paket bekerja + lulus unit test, balas cepat via `RemoteInput`, Media Pill & inline VIP tampil di Home. |
| **Fase 5** | Hardening Daily Driver | Profil RAM < 70 MB, install/uninstall app ter-update real-time, Backup/Restore JSON berjalan, Release build R8 siap pakai harian. |
