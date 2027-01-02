# AI.md — Notifilm Project Memory & Engineering Guidelines

Dokumen ini adalah panduan permanen untuk setiap sesi AI atau developer yang melanjutkan pengembangan **Notifilm**. Baca dokumen ini sebelum mengubah kode, desain, skema database, atau sumber data.

---

## 1. Tujuan Inti & Filosofi Produk

**Notifilm** membantu pengguna mengingat film, serial, dan anime bersambung yang belum ditonton atau ditunggu lanjutannya — termasuk yang sempat lupa judulnya atau lupa terakhir nonton sampai mana.

### Prinsip Non-Negotiable (Jangan Dilanggar!)
1. **Minim teks, visual-first (*Recognition over Recall*)**: Jangan mengubah aplikasi menjadi katalog sinopsis panjang, skor/review sosial, atau UI penuh angka. Teks status maksimal 1 baris ringkas.
2. **Hanya 3 tab navigasi bawah**: `Beranda`, `Jadwal`, `Koleksi` + Extended FAB `+ Tambah` di `Beranda` & `Koleksi`.
3. **Offline-first & tanpa wajib login**: Semua koleksi dan cache poster harus selalu bisa dibuka tanpa internet. Cadangan data menggunakan Export/Import JSON lokal (Android SAF).
4. **Harus bekerja penuh tanpa `TMDB_API_KEY`**: User belum tentu memiliki TMDB key. Jangan pernah membuat fitur crash, kosong total, atau meminta API key secara paksa jika `TMDB_API_KEY` kosong.
5. **Struktur folder root wajib dijaga**:
   - Semua kode Android, Gradle, dan wrapper berada di dalam `android/`.
   - Jangan meletakkan file build/Gradle di root repo — root hanya berisi `Desain Guideline/`, `android/`, `.github/`, `README.md`, `AI.md`, `.gitignore`, dan `.gitattributes` agar user cukup drag-and-drop folder `android/` saat update.

---

## 2. Design System (`Desain Guideline/` → `ui/theme/`)

Palet **Dark Midnight Indigo** (selalu dark mode, edge-to-edge transparan):
- `Background`: `#0E101D`
- `Surface` (kartu standar, radius `20.dp`): `#1A1D30`
- `SurfaceElevated` (chip non-aktif, tombol sekunder): `#252942`
- `BottomBar`: `#121424` dengan divider `#252A44`
- `HeroStart` → `HeroEnd` (Hero card *Siap ditonton*, radius `24.dp`): `#3D3887` → `#302B6D`
- `Primary` (Periwinkle Lavender — pill button, chip aktif, tab aktif): `#BDB8FF` dengan `OnPrimary = #111322`
- `ReadyGreen` (status *Siap ditonton*): `#6EE7A6`
- `UpcomingAmber` (status *Segera rilis* & countdown): `#F5BA54`
- `AlertCoral`: `#F27D83`
- `TextPrimary`: `#F4F5FA` · `TextSecondary`: `#9BA0B8` · `TextMuted`: `#6E738E`

### Aturan Komponen UI
- `fallbackPosterColor(seed)` di `NotifilmPoster.kt` dan `stableNotificationId(seed)` di `NotifilmNotificationHelper.kt` **harus** memakai bitmask `(seed.hashCode() and 0x7FFFFFFF)` (JANGAN pakai `abs(hashCode())` karena `abs(Int.MIN_VALUE)` tetap negatif!).
- Parameter `modifier: Modifier = Modifier` pada fungsi Composable harus selalu menjadi parameter opsional pertama (untuk mematuhi lint `ModifierParameter`).
- Gunakan Bahasa Indonesia yang hangat & natural persis `Desain Guideline`. Semua nama bulan/hari Indonesia dihasilkan oleh `IndonesianDateFormatter` (tabel eksplisit, jangan bergantung pada `Locale` OEM yang tidak konsisten).

---

## 3. Arsitektur & Peta Modul (`android/app/src/main/java/com/notifilm/app/`)

- **Toolchain**: Gradle `8.11.1`, AGP `8.9.1`, Kotlin `2.1.21`, KSP `2.1.21-2.0.1`, Compose BOM `2025.05.00`, Navigation Compose `2.9.0` (type-safe `@Serializable`), Coil 3 (`coil-compose` + `coil-network-okhttp`), Room `2.7.1`, DataStore `1.1.4`, WorkManager `2.10.0`.
- **SDK**: `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, Java/Kotlin bytecode target `17`.
- **DI**: Manual lightweight `AppContainer` dimiliki oleh `NotifilmApplication`.

### Paket Utama
1. `domain/model/MediaModels.kt` — Model inti (`TrackedFranchise`, `FranchiseEntry`, `MediaCandidate`, `ExternalIds`, `ReleaseDateInfo`, `SyncChange`, `UserPreferences`).
2. `domain/logic/`
   - `IndonesianDateFormatter.kt` — Format tanggal & countdown (`Sab, 9 Jan`, `Januari 2027`, `8 hari`, `±3 bln`).
   - `ReleaseStatusEvaluator.kt` — Klasifikasi bucket `READY` / `WAITING` / `COMPLETED` & unified UTC epoch sort key (`upcomingSortKey`).
   - `SmartQueryEngine.kt` — Instant 0 ms predictions, popular abbreviation/alias dictionary, Damerau-Levenshtein typo tolerance, query correction, dan fuzzy reranking (juga dipakai pencarian lokal `Koleksiku`).
   - `NotificationPlanner.kt` — Pure planner untuk `SyncChange` + pengingat kalender lokal H-1 & Hari-H.
3. `data/local/`
   - `NotifilmDatabase.kt` (Room v1): tabel `tracked_franchises`, `franchise_entries` (`ForeignKey CASCADE` + index `(franchise_id, order_index)`), dan `notification_events` (dedup notifikasi).
   - `TrackedFranchiseDao`: gunakan `@Upsert` untuk `tracked_franchises` di dalam `@Transaction` agar tidak memicu cascade delete tak perlu.
   - `UserPreferencesRepository.kt`: DataStore Preferences (onboarding flag, notification mode, H-1 toggle, sequel announcement toggle, sync interval, optional custom TMDB key, last global sync timestamp).
   - `CollectionBackupCodec.kt`: Export/Import JSON `schemaVersion = 1`.
4. `data/remote/` — 8 Klien Sumber Data + `SourceRateLimiter` + `TimedMemoryCache` + `ResilientHttpClient` (cancellable OkHttp + `fastMode` 4.8s timeout + HTTP disk cache 20 MB + ConnectionPool):
   - `ImdbSuggestClient` (min 60 ms) — ultra-fast CDN autocomplete (<150 ms) dengan URL poster Amazon di-resize ke `._V1_UX360_.jpg`.
   - `AniListClient` (min 450 ms) — primary Anime memakai nested 2-level GraphQL + batch `id_in` (1–2 request total per franchise!).
   - `JikanClient` (min 380 ms) — cross-check Anime MyAnimeList & deteksi sekuel.
   - `KitsuClient` (min 220 ms) — fallback Anime bila AniList & Jikan kosong.
   - `TvMazeClient` (min 160 ms) — primary Serial TV/Web streaming seasons & episodes.
   - `CinemetaClient` (min 120 ms) — keyless IMDb catalog & metadata untuk Film & Serial.
   - `WikidataClient` (min 700 ms) — SPARQL `P179`/`P155`/`P156` graf sekuel Film tanpa TMDB key (dibatasi timeout 2.4s pada interactive preview).
   - `TmdbClient` (min 90 ms) — opsional, mendukung v3 key & v4 Bearer token otomatis, no-op aman saat kosong.
5. `data/aggregator/`
   - `MultiSourceReconciler.kt` — Deduplikasi lintas sumber, konsensus tanggal presisi tertinggi, penjagaan tanggal masa depan, pelestarian progres user saat sync (`preserveUserProgress`), dan deteksi `SyncChange`.
   - `FranchiseGraphBuilder.kt` — Penyusun urutan tonton kronologis dengan `fastPreview = true` (<1.5s) untuk `QuickProgressSheet` dan cross-check penuh saat background sync. Gunakan canonical root ID saat menambah baru dan `preserveFranchiseId` saat `refreshTracked`.
6. `data/repository/NotifilmRepository.kt` — Single source of truth dengan `searchCatalogStream(...)` (`channelFlow` progresif tanpa menunggu API lambat), 4 layer `TimedMemoryCache` (search/discover/preview/upcoming), dan bounded 3x parallel `syncAllFranchises`.
7. `worker/`
   - `NotifilmNotificationHelper.kt` — 3 Notification Channels, ikon status bar monokrom (`ic_notification.xml`), poster `LargeIcon` WAJIB memakai `.allowHardware(false)` (mencegah crash hardware bitmap di RemoteViews), aksi `Lihat` (deep-link `notifilm://franchise/{id}`) & `Ingatkan besok`.
   - `ReleaseSyncWorker.kt`, `SnoozeReminderWorker.kt`, `NotificationActionReceiver.kt`, `BootRescheduleReceiver.kt`, `SyncScheduler.kt`.
8. `ui/` — `NotifilmApp.kt`, `navigation/`, `theme/`, `components/` (termasuk `QuickProgressSheet.kt`), `viewmodel/`, `screens/`.

---

## 4. Aturan Penting Build, R8/ProGuard, & CI

- **R8 / ProGuard (`android/app/proguard-rules.pro`)**:
  - Wajib tetap mempertahankan `@kotlinx.serialization.Serializable` classes & `$$serializer` untuk Navigation Compose 2.9 type-safe routes & JSON codecs.
  - Wajib tetap mempertahankan `com.notifilm.app.worker.**` untuk refleksi constructor `WorkManager` & `BroadcastReceiver`.
- **Adaptive Icon**: Disimpan di `android/app/src/main/res/mipmap/` (bukan `mipmap-anydpi-v26` agar bebas lint `ObsoleteSdkInt` pada `minSdk = 26`, dan bukan `mipmap-anydpi` karena kendala AAPT2).
- **Backup XML Rules**: Jangan menaruh `<exclude domain="cache" .../>` di `backup_rules.xml` atau `data_extraction_rules.xml` (menyebabkan fatal error `FullBackupContent` pada `lintVitalRelease`).
- **GitHub Actions Output (`build-apk.yml`)**: Hanya menghasilkan **1 file Release APK (`Notifilm-v<ver>.apk`)** tanpa `debug.apk` maupun `SHA256SUMS.txt`.
- **Logo & Ikon (`res/drawable/`)**:
  - `ic_launcher_foreground.xml`: Logo geometris huruf **`N`** centered `(54, 54)` dalam `#BDB8FF`/`#E3E0FF` dengan titik aksen notifikasi `#6EE7A6` di puncak kanan (aman di dalam safe-zone lingkaran `66dp`).
  - `ic_notification.xml`: Siluet monokrom huruf **`N`** + titik notifikasi yang serasi untuk status bar Android.
- **Aturan Kebersihan UI Khusus**:
  - Jangan menambahkan tombol Refresh di top bar `HomeScreen` maupun `FranchiseDetailScreen` — seluruh refresh diwakili oleh **Pull-to-Refresh** (`PullToRefreshBox` di `Home`, `Detail`, dan `Schedule`).
  - Jangan menambahkan kartu contoh/uji notifikasi maupun kalimat panjang keterangan opsional TMDB di `SettingsScreen`.
- **Release Signing Konsisten (In-Place Update Anti-Conflict)**:
  - `android/app/notifilm-signing.jks` (PKCS12, valid 30 tahun, dikecualikan dari `.gitignore` lewat `!android/app/notifilm-signing.jks`) digunakan otomatis saat Secrets `KEYSTORE_*` belum diisi, ditambah `VERSION_CODE=$((1000 + github.run_number))` di `build-apk.yml` sehingga setiap update APK bisa langsung ditimpa tanpa error `package conflicts with an existing package`.
- **Line Endings**: `android/gradlew` wajib `LF` (`.gitattributes` + `sed -i 's/\r$//'` di GitHub Actions).

---

## 5. Checklist Wajib Sebelum Mengakhiri Perubahan Kode

Setiap perubahan signifikan di dalam `android/` harus lolos keempat perintah berikut dari folder `android/`:

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew assembleRelease
./gradlew lintDebug
```

Target kualitas:
- Seluruh unit test (`FoundationUnitTest`, `DomainLogicUnitTest`, `MultiSourceReconcilerUnitTest`, `LocalDataAndCodecUnitTest`, `NotificationPlannerUnitTest`, dan test baru) **100% lulus**.
- `assembleRelease` (R8 minify + resource shrinking) **berhasil**.
- **0 error** & **0 code-level warning** pada laporan Android Lint (`lintVitalRelease` & `lintDebug`).

- **hal yang wajib dilakukan setelah mengupdate file, fitur, perubahan UI, optimasi, atau perbaikan bug pada aplikasi Android maupun Windows** selalu lakukan commit dan update semua file di folder dan juga file ke github https://github.com/pangeraniqbal/notifilm dengan nama commit nama aplikasi dan versi aplikasinya contoh "notifilm v1.0.5" lalu tunggu file .apk zip berhasil di buat di tab action. setelah selesai donwload kedua file tersebut yang telah jadi zip file lalu buat folder di dalam Downloads\ dengan nama nama aplikasi + versi aplikasi juga lalu masukan hasil donwload file zip exe dan apk tadi di dalam folder tersebut dan terakhir extract kedua file zip tersebut di dalam folder yang sama