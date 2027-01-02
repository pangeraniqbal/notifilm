# Notifilm

**Notifilm** adalah aplikasi Android native (Kotlin + Jetpack Compose) untuk mengingat film, serial, dan anime bersambung yang belum ditonton atau sedang kamu tunggu lanjutannya — dirancang tenang, minim teks, visual-first, akurat lintas banyak sumber, dan bekerja penuh secara offline-first.

---

## Masalah yang Diselesaikan

Penonton film dan anime bersambung sering mengalami:
- Lupa **mana saja yang lanjutannya sudah rilis** dan mana yang masih menunggu jadwal.
- Lupa **terakhir nonton sampai season atau film kanon yang mana**.
- Lupa **judul tontonan lama** yang dulu pernah ditunggu lanjutannya, padahal akan langsung ingat begitu melihat posternya.
- Lelah harus mengecek Google / MAL / TMDB satu per satu secara manual.

Notifilm menjawab semuanya dalam 2 detik saat membuka aplikasi: **mana yang siap dilanjutkan sekarang, dan mana yang sebentar lagi rilis.**

---

## Fitur Utama

1. **Bantu Ingat Visual (*"Pernah nonton yang mana?"*)**
   - Pilih tontonan cukup dengan mengetuk posternya lintas kategori (`Anime`, `Film`, `Serial`, tahun, dan genre) tanpa harus mengingat judul.
2. **Progres Cepat (*"Terakhir nonton sampai mana?"*)**
   - Mendukung opsi **`Belum mulai (Ingin ditonton)`**, daftar Season + Film Kanon kronologis, serta mode **`Saya lupa`** yang menampilkan poster, tahun rilis, dan 1 kalimat pemicu memori (atau *Simpan dulu, tentukan nanti*).
3. **Beranda Fokus Aksi**
   - **Hero Card *Siap ditonton*** dengan tombol 1-tap `✓ Sudah saya tonton` + **Undo Snackbar** jika salah pencet.
   - Daftar ***Segera rilis*** terurut kronologis dengan countdown Bahasa Indonesia (`Hari ini`, `Besok`, `8 hari`, `±3 bln`).
   - **Pull-to-Refresh** untuk sinkronisasi realtime instan.
4. **Detail & Urutan Tonton Kronologis**
   - Menggabungkan Season & Film Kanon dalam satu timeline berurutan (`✓` Sudah ditonton, `▷` Belum ditonton / Sedang tayang, `📅` Tanggal rilis + countdown, `🔔` Lanjutan diumumkan).
   - 1-tap toggle status, kontrol episode `− / +`, tekan-tahan (*long-press*) untuk **"Tandai selesai sampai sini"** atau **"Lewati bagian ini"** (misal OVA/spin-off), Pull-to-Refresh, toggle `Ingatkan saat rilis`, dan transparansi sumber data.
5. **Jadwal Rilis per Bulan**
   - Mengelompokkan rilis koleksimu per bulan (`Januari 2027`, `April 2027`, …) + bagian *Belum ada tanggal*, mendukung Pull-to-Refresh dan tab opsional *Populer mendatang*.
6. **Pencarian Pintar (*Smart Search*) & Mode *"Lupa judulnya?"***
   - **Prediksi instan (0 ms)** dari huruf pertama, dukungan singkatan populer (`jjk`, `aot`, `kny`, `tlou`, `mcu`, dll), **toleransi typo** (Damerau-Levenshtein + chip *"Maksudmu: …?"*), riwayat pencarian cepat, dan hasil **streaming progresif** lintas 7–8 sumber tanpa menunggu API yang lambat.
   - Jika lupa judul, pilih jenis cerita + perkiraan tahun → tampil grid poster visual.
7. **Koleksiku & Cadangan Offline**
   - Filter `Semua`, `Siap`, `Menunggu`, `Tamat`, pencarian lokal, urutan, serta **Ekspor / Impor Cadangan (`.json`)** tanpa perlu akun/login.
8. **Notifikasi Realtime & Aksi `Ingatkan besok`**
   - Sinkronisasi latar belakang hemat baterai (`WorkManager`), pengingat **H-1** & **Hari-H**, deteksi pengumuman sekuel baru, poster asli di notifikasi, tombol **`Lihat`** (deep-link langsung ke Detail), dan **`Ingatkan besok`** (snooze 24 jam offline-safe).

---

## Sumber Data Multi-Source (Berjalan Penuh Tanpa API Key)

Notifilm menggabungkan dan memverifikasi silang data dari **8 sumber terpercaya**:

| Sumber | Fokus Data | Butuh API Key? | Peran di Notifilm |
|---|---|---|---|
| **IMDb Suggest CDN** | Film, Serial, Drakor, Anime Populer | Tidak (Gratis) | Autocomplete ultra-cepat (<150 ms), toleran typo & prefix tidak lengkap. |
| **AniList GraphQL** | Anime (TV, Movie, OVA, ONA) | Tidak (Gratis) | Primer anime: jadwal tayang realtime (`nextAiringEpisode`), nested 2-level graf prequel/sequel/movie, & discovery poster. |
| **Jikan v4 (MyAnimeList)** | Anime & Relasi Franchise | Tidak (Gratis) | Verifikasi silang status/tanggal rilis & mendeteksi pengumuman sekuel terbaru. |
| **Kitsu Edge API** | Anime & Cross-ID Mapping | Tidak (Gratis) | Fallback dan pemetaan lintas ID (MAL/AniDB). |
| **TVMaze API** | Serial TV & Web Series | Tidak (Gratis) | Primer serial: daftar season, episode, status tayang, dan jadwal episode berikutnya. |
| **Cinemeta (IMDb)** | Film & Serial | Tidak (Gratis) | Pencarian, discovery visual, poster, dan metadata berbasis IMDb ID tanpa key. |
| **Wikidata SPARQL** | Graf Sekuel Film (`P179`/`P155`/`P156`) | Tidak (Gratis) | Merangkai saga/sekuel film secara otomatis meskipun TMDB API Key belum diatur. |
| **TMDB API** | Film, Saga (`belongs_to_collection`), Serial | **Opsional** | Memperkaya koleksi film, tanggal rilis region Indonesia (`ID`), dan poster resolusi tinggi jika key diisi. |

> Tanpa TMDB API Key, seluruh fitur untuk Anime, Serial, dan Film **tetap bekerja 100% langsung setelah install APK**. TMDB API Key gratis dapat ditambahkan kapan saja melalui **Pengaturan** di dalam aplikasi atau melalui GitHub Secrets saat build.

---

## Struktur Repositori

```text
notifilm/
├── .github/
│   └── workflows/
│       ├── build-apk.yml     # Build Debug & Release APK + Upload Artifact + Auto GitHub Release
│       └── ci-check.yml      # Unit Test & Android Lint pada Pull Request
├── Desain Guideline/         # 8 referensi desain visual asli
├── android/                  # Seluruh proyek Android standalone (siap drag-and-drop)
├── README.md                 # Dokumentasi proyek
└── AI.md                     # Memori arsitektur & konvensi teknis untuk pengembangan lanjutan
```

---

## Cara Build & Unduh `.apk` Lewat GitHub Actions

1. Push repositori ini ke GitHub (branch `main` atau `master`).
2. Buka tab **Actions** → pilih workflow **Build Android APK**.
   - Workflow berjalan otomatis setiap ada perubahan di folder `android/`, atau bisa dijalankan manual kapan saja lewat tombol **Run workflow**.
3. Setelah selesai, buka run tersebut dan unduh **`Notifilm-v....apk`** di bagian **Artifacts** — langsung siap di-install & **bisa langsung ditimpa (in-place update)** di setiap versi baru tanpa perlu uninstall berkat signing keystore tetap (`android/app/notifilm-signing.jks`) dan `versionCode` otomatis naik.
4. Untuk merilis versi resmi di halaman **Releases** GitHub, buat tag versi:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
   GitHub Actions akan otomatis membuat **GitHub Release** lengkap dengan file **`Notifilm-v1.0.0.apk`**.

### GitHub Secrets Opsional (Tidak Wajib)

Build tetap berhasil dan menghasilkan APK siap install meskipun belum ada Secrets yang diisi. Jika suatu saat ingin menambahkan:

| Secret Name | Kegunaan |
|---|---|
| `TMDB_API_KEY` | TMDB v3 API Key atau v4 Read Access Token gratis untuk memperkaya metadata Film & Serial. |
| `KEYSTORE_BASE64` | File keystore release (`.jks`/`.keystore`) yang di-encode Base64 untuk signing permanen. |
| `KEYSTORE_PASSWORD` | Password keystore release. |
| `KEY_ALIAS` | Alias key di dalam keystore. |
| `KEY_PASSWORD` | Password key alias. |

---

## Build & Uji Lokal

Persyaratan: **JDK 17+** dan **Android SDK Platform 35**.

```bash
cd android

# Jalankan seluruh unit test
./gradlew testDebugUnitTest

# Build Debug APK
./gradlew assembleDebug

# Build Release APK (minified & resource-shrunk)
./gradlew assembleRelease

# Jalankan Android Lint
./gradlew lintDebug
```

Hasil APK berada di:
- `android/app/build/outputs/apk/debug/app-debug.apk`
- `android/app/build/outputs/apk/release/app-release.apk`
