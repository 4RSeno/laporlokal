# Script Video Demo & Penjelasan Source Code — Lapor Lokal (4 Anggota)

**Disusun sesuai:** *Panduan Proyek UAS Mobile Programming (Pertemuan 16)*  
**Target Durasi Video:** **11 – 13 menit** *(ketentuan UAS: 3 sampai 15 menit)*  
**Format Unggah:** YouTube (*Unlisted* / Publik) atau Google Drive  
**Aturan Penting:** Setiap anggota wajib tampil/bersuara dan menjelaskan **source code di bagiannya sendiri** secara langsung agar dinilai berkontribusi penuh.

---

## Ringkasan Pembagian 4 Anggota & Pemetaan Ketentuan UAS

| Pembicara | Estimasi Waktu | Fokus Materi & Source Code | Ketentuan UAS yang Dibuktikan |
|-----------|----------------|----------------------------|-------------------------------|
| **Anggota 1** | `00:00 – 03:15` (±3m 15d) | Intro Masalah–Solusi, Arsitektur Data: `LaporRepository`, Room (`AppDatabase`, `ReportDao`, `ReportEntity`), `LaporApiClient`, `SyncNotificationsWorker`, & Testing | Wajib **#1 (Repository)**, **#2 (WorkManager)**, **#3 (Room + API)**, Nilai Tambah **#1 (Offline Cache)** & **#2 (Unit/DAO Test)** |
| **Anggota 2** | `03:15 – 06:15` (±3m) | Navigasi XML (`nav_graph.xml`), `MainActivity`, `MainViewModel` + `LiveData`, `HomeFragment`, `HistoryFragment`, `ReportListAdapter` (`DiffUtil`), Tema & UI State | Wajib **#4 (UI/UX: loading, error, empty)**, **#5 (Kotlin + XML + Nav Component)**, **#6 (ViewModel + LiveData tahan rotasi)**, **#7 (RecyclerView ListAdapter)** |
| **Anggota 3** | `06:15 – 09:15` (±3m) | Peta OpenStreetMap (`MapFragment`, `MapHelpers`), Buat Pengaduan (`CreateReportFragment`), Kamera, GPS HP, EXIF Foto, Geocoder & Batas Frekuensi Lokasi (`DeviceHelpers`) | Nilai Tambah **#3 (Kamera, GPS, EXIF, Geocoder)** + Alur Utama Pelaporan & Peta |
| **Anggota 4** | `09:15 – 12:30` (±3m 15d) | Detail Pengaduan (`ReportDetailFragment`: Hak Akses Arsip vs *Suggest Fix*), Notifikasi (`NotificationFragment`, `NotificationHelper`), `LoginFragment` (Akun Terblokir), `AdminFragment`, Integritas Akademik (`README.md`) & Penutup | Alur Akhir Aplikasi, Keamanan & Moderasi, Notifikasi Sistem, & **Integritas Akademik (`README.md`)** |

---

## Checklist Persiapan Sebelum Mulai Merekam

1. **Android Studio:** Perbesar ukuran font editor (`Settings → Editor → Font → 16–18 pt`) agar baris kode terbaca jelas di video.
2. **Perangkat Demo (HP / Emulator):**
   - Pasang APK terbaru dari `dist/LaporLokal-debug.apk`.
   - Pastikan internet aktif (terhubung ke backend `https://lapoloka.arsan.my.id`).
   - Siapkan **2 akun**:
     - Akun Admin: `admin@lapor.id` / `Lapor2026Admin`
     - Akun Warga: 1 akun warga yang sudah didaftarkan (dan jika mau demo blokir akun, siapkan 1 akun warga uji coba tambahan).
   - Simpan minimal **1 foto di galeri HP** yang diambil dengan GPS kamera aktif (untuk mendemokan tombol **"Dari Foto"** EXIF GPS).
   - Aktifkan fitur **Auto-rotate** pada HP agar Anggota 2 bisa mendemokan rotasi layar dengan mulus.
3. **Alur Rekaman:** Disarankan rekam layar HP/emulator + layar Android Studio (bisa bergantian atau *picture-in-picture* wajah pembicara di sudut).

---

## BAGIAN 1 — ANGGOTA 1 (`00:00 – 03:15`)
**Topik:** Pembukaan, Masalah & Solusi, Repository Pattern, Room Offline Cache, REST API, WorkManager & Unit Test

### A. Pembukaan & Latar Belakang (`00:00 – 00:50`)
> *[LAYAR: Judul aplikasi / Slide pembuka atau tampilan awal aplikasi Lapor Lokal]*

**Naskah Ucapan:**
> "Halo, selamat pagi/siang/sore Bapak/Ibu dosen dan teman-teman. Kami dari Kelompok **[Nama Kelompok]**, yang beranggotakan saya **[Nama Anggota 1]**, bersama **[Nama Anggota 2]**, **[Nama Anggota 3]**, dan **[Nama Anggota 4]**.  
> Pada proyek UAS Pemrograman Mobile ini, kami memilih subtema **Smart City dan Layanan Publik**, dan membangun aplikasi Android bernama **Lapor Lokal** — aplikasi pengaduan kerusakan infrastruktur publik.
>
> Ada tiga hal utama yang menjadi dasar aplikasi ini:  
> Pertama, **siapa penggunanya?** Warga sekitar dan pengelola/admin lingkungan.  
> Kedua, **masalah apa yang dialami hari ini?** Laporan jalan berlubang, lampu jalan mati, atau drainase tersumbat biasanya hanya disampaikan lewat grup chat sehingga tenggelam, tidak punya titik koordinat pasti, sering duplikat di tempat yang sama, dan warga tidak tahu apakah sudah selesai diperbaiki atau belum.  
> Ketiga, **apa yang berubah dengan Lapor Lokal?** Warga bisa melapor langsung dengan foto kamera, GPS otomatis, validasi dukungan warga lain, peta sebaran masalah, hingga bukti penyelesaian yang terarsip rapi."

---

### B. Penjelasan Source Code: Repository, Room, API & WorkManager (`00:50 – 02:30`)
> *[LAYAR: Pindah ke Android Studio. Buka file berikut secara berurutan]*

1. **Buka `LaporLokalApp.kt` (baris 9–25):**
   > "Saya akan menjelaskan lapisan data dan arsitektur aplikasi. Pertama di `LaporLokalApp.kt` — class `Application` ini menginisialisasi satu instance `AppDatabase` (Room), `LaporApiClient` (REST API), dan menggabungkan keduanya ke dalam `LaporRepository`. Di `onCreate()` baris 24, aplikasi langsung menjadwalkan **WorkManager** periodik lewat `SyncNotificationsWorker.schedulePeriodic(this)`."

2. **Buka `ReportEntity.kt` (baris 13–60), `ReportDao.kt` (baris 10–35), dan `AppDatabase.kt` (baris 8–30):**
   > "Untuk memenuhi **ketentuan wajib nomor 3** sekaligus **nilai tambah offline cache**, kami menggunakan **Room** dengan tabel `cached_reports` di `ReportEntity.kt`. Pada `ReportDao.kt`, method `observeAllReports()` mengembalikan `LiveData<List<ReportEntity>>`, sehingga setiap perubahan data di database lokal langsung memicu pembaruan UI secara otomatis. Kami juga menyediakan `@Transaction suspend fun replaceAll()` untuk menyinkronkan data dari server secara atomik."

3. **Buka `LaporApiClient.kt` (baris 36–134):**
   > "Untuk komunikasi server, `LaporApiClient.kt` menggunakan **OkHttp** yang terhubung ke backend REST API Go kami di `https://lapoloka.arsan.my.id`. Di sini ada `requestJson()` untuk seluruh endpoint auth, laporan, vote, komentar, notifikasi, dan admin, serta `uploadPhoto()` yang mengompresi foto dan mengunggahnya lewat multipart form."

4. **Buka `LaporRepository.kt` (baris 40–60, 118–144, 211–237, 316–362):**
   > "Untuk memenuhi **ketentuan wajib nomor 1 (Repository Pattern)**, `LaporRepository` adalah **satu-satunya pintu data** bagi `MainViewModel` dan `SyncNotificationsWorker`.  
   > Perhatikan baris 56: `reportsLiveData` membaca langsung dari `reportDao.observeAllReports()` lalu memetakan entity ke model domain `Report`.  
   > Saat `syncReportsFromServer()` dipanggil di baris 211, data terbaru diambil dari API lalu disimpan ke Room via `reportDao.replaceAll(entities)`. Dan pada `restoreSession()` baris 123, jika internet mati, aplikasi tetap bisa masuk menggunakan cache sesi dan data Room offline.  
   > Lalu pada `voteReport()` baris 316, kami menerapkan *optimistic update* ke Room lebih dulu baru sinkron ke API, dengan *rollback* otomatis jika jaringan gagal."

5. **Buka `SyncNotificationsWorker.kt` (baris 22–85):**
   > "Untuk **ketentuan wajib nomor 2 (WorkManager)**, `SyncNotificationsWorker` mewarisi `CoroutineWorker`. Di `doWork()` baris 27, worker ini menyinkronkan daftar laporan terbaru ke Room dan memeriksa notifikasi baru dari server untuk ditampilkan sebagai notifikasi Android — tetap berjalan di background walau aplikasi ditutup. Ia dijadwalkan periodik setiap 15 menit dengan syarat `NetworkType.CONNECTED` di `schedulePeriodic()` baris 57, dan bisa dipicu manual sekali jalan lewat `enqueueNow()` baris 73."

6. **Buka singkat `LaporLokalUnitTest.kt` dan `ReportDaoInstrumentedTest.kt`:**
   > "Sebagai **nilai tambah pengujian**, kami menulis 7 unit test JVM di `LaporLokalUnitTest.kt` (menguji mapping Room, jarak Haversine, DiffUtil, dan hak akses arsip) serta instrumented test Room DAO in-memory di `ReportDaoInstrumentedTest.kt`."

---

### C. Bukti Demo Live Anggota 1 (`02:30 – 03:15`)
> *[LAYAR: Rekaman HP — sudah login di Beranda]*

**Aksi di HP sambil berbicara:**
1. Tekan ikon **Sync (panah melingkar)** di Toolbar atas → tunjukkan Toast *"Sinkronisasi background (WorkManager) berjalan..."* dan tarik status bar HP untuk memperlihatkan notifikasi **"Sinkronisasi Lapor Lokal"**.
2. Aktifkan **Mode Pesawat (Offline)** → tutup penuh aplikasi (*swipe close* dari recent apps) → buka kembali aplikasi → tunjukkan bahwa daftar laporan tetap muncul dari **cache Room** lengkap dengan banner merah error jaringan dan tombol **"Coba Lagi"**. Matikan kembali Mode Pesawat lalu klik **"Coba Lagi"** hingga banner hilang.

**Kalimat Transisi:**
> "Itulah bukti Repository, Room offline cache, REST API, dan WorkManager. Selanjutnya, **[Nama Anggota 2]** akan menjelaskan Navigation Component, ViewModel & LiveData, serta `RecyclerView` `ListAdapter`."

---

## BAGIAN 2 — ANGGOTA 2 (`03:15 – 06:15`)
**Topik:** Navigation Component (XML), `MainActivity`, `MainViewModel` + `LiveData`, UI/UX States, Beranda, Riwayat & `RecyclerView` `ListAdapter`

### A. Penjelasan Source Code: Navigasi, ViewModel & RecyclerView (`03:15 – 05:05`)
> *[LAYAR: Android Studio]*

1. **Buka `res/navigation/nav_graph.xml` (tampilkan mode Design/Split agar grafik 8 layar terlihat jelas):**
   > "Halo, saya **[Nama Anggota 2]**. Untuk memenuhi **ketentuan wajib nomor 5 (Kotlin + Layout XML + minimal 3 layar dengan Navigation Component)**, seluruh antarmuka Lapor Lokal dibangun dengan **XML layout + ViewBinding** dan memiliki **8 layar Fragment** di `nav_graph.xml`, yaitu `loginFragment`, `homeFragment`, `mapFragment`, `historyFragment`, `adminFragment`, `createReportFragment`, `reportDetailFragment`, dan `notificationFragment`, lengkap dengan *global action* dan argumen navigasi."

2. **Buka `MainActivity.kt` (baris 60–176):**
   > "`MainActivity.kt` berperan sebagai host tunggal yang menghubungkan `NavHostFragment`, `MaterialToolbar`, `BottomNavigationView`, dan tombol tambah (`FAB`). Perhatikan tidak ada satu pun panggilan HTTP atau query database di Activity ini. Di `observeViewModel()` baris 90, Activity hanya mengamati `LiveData` dari `MainViewModel`—misalnya untuk memindahkan user dari Login ke Beranda, menampilkan tab Admin khusus untuk peran `UserRole.ADMIN` di baris 99, memperbarui badge notifikasi di Toolbar, serta menyembunyikan chrome saat mode *fullscreen map*."

3. **Buka `MainViewModel.kt` (baris 28–76 dan 152–168):**
   > "Untuk memenuhi **ketentuan wajib nomor 6 (ViewModel dan LiveData)**, `MainViewModel` menyimpan seluruh state aplikasi melalui `LiveData`: daftar `reports` langsung dari `repository.reportsLiveData`, `currentUser`, `isLoading`, `errorMessage`, `notifications`, hingga state filter Beranda (`homeSearchQuery`, `homeShowArchived`, `homeStatusFilter`) di baris 69–72. Karena state disimpan di `ViewModel`, data dan filter tidak akan hilang saat layar HP diputar. Perhatikan juga di `refreshReports()` baris 152: `_isLoading` selalu dibungkus blok `try-finally` agar animasi loading tidak pernah macet walau daftar kosong."

4. **Buka `ReportListAdapter.kt` (baris 24–124, sorot baris 116–122) dan `res/layout/item_report.xml`:**
   > "Untuk memenuhi **ketentuan wajib nomor 7 (RecyclerView dengan ListAdapter)**, kami membuat 5 `ListAdapter` terpisah. Contoh utamanya adalah `ReportListAdapter.kt` yang mewarisi `ListAdapter<Report, ReportViewHolder>(ReportDiffCallback)`. Di baris 116, `ReportDiffCallback` membandingkan `areItemsTheSame` lewat `id` laporan dan `areContentsTheSame` lewat kesamaan objek data class `Report`. Jadi saat jumlah *vote* berubah atau laporan diarsipkan, hanya kartu yang berubah saja yang di-render ulang oleh `DiffUtil`, tanpa memuat ulang seluruh daftar."

5. **Buka `HomeFragment.kt` (baris 41–172) & singkat `HistoryFragment.kt`:**
   > "Di `HomeFragment.kt`, Fragment hanya mengikat tampilan XML (`FragmentHomeBinding`) dan mengamati `LiveData` dari `activityViewModels()`. Di fungsi `renderFilteredList()` baris 131, kami juga memenuhi **ketentuan wajib nomor 4 (UI/UX berorientasi pengguna)**: ada indikator loading `SwipeRefreshLayout`, banner error dengan tombol *Coba Lagi*, dan pesan *empty state* yang kontekstual — misalnya memberi tahu user untuk menyalakan switch **Tampilkan Arsip** jika seluruh laporan sudah diarsipkan. Tema kami memakai `Theme.MaterialComponents.DayNight.NoActionBar` dengan warna adaptif di `values/colors.xml` dan `values-night/colors.xml` sehingga nyaman di Light maupun Dark Mode."

---

### B. Bukti Demo Live Anggota 2 (`05:05 – 06:15`)
> *[LAYAR: Rekaman HP pada tab Beranda & Riwayat]*

**Aksi di HP sambil berbicara:**
1. Ketik kata kunci di kolom pencarian dan klik chip filter status (**Menunggu / Diproses / Selesai**), lalu nyalakan & matikan switch **Tampilkan Arsip**.
2. **Bukti Ketentuan #6 (Rotasi Layar):** Dalam kondisi pencarian/filter terisi, **putar HP ke posisi Landscape lalu kembalikan ke Portrait** → tunjukkan teks pencarian, switch, dan daftar laporan tetap utuh tanpa *reset*.
3. **Bukti Ketentuan #7 (ListAdapter DiffUtil):** Klik tombol **Setuju (jempol atas)** pada salah satu kartu → tunjukkan angkanya langsung bertambah halus tanpa daftar berkedip atau gulir balik ke atas.
4. Pindah ke tab **Riwayat** (`HistoryFragment`) → tunjukkan kartu ringkasan **Total / Aktif / Selesai** milik user serta *empty state* + tombol CTA jika belum punya laporan.

**Kalimat Transisi:**
> "Semua navigasi, ViewModel, dan ListAdapter berjalan lancar. Berikutnya, **[Nama Anggota 3]** akan memaparkan fitur Peta Interaktif, GPS, Kamera, dan ekstraksi EXIF foto."

---

## BAGIAN 3 — ANGGOTA 3 (`06:15 – 09:15`)
**Topik:** Peta OpenStreetMap, GPS HP (Android 16 Safe), Kamera Dalam Aplikasi, EXIF GPS Foto, Reverse Geocoding & Batas Frekuensi Lokasi

### A. Penjelasan Source Code: Hardware, Peta & Pelaporan (`06:15 – 07:55`)
> *[LAYAR: Android Studio]*

1. **Buka `DeviceHelpers.kt` (sorot 5 fungsi kunci):**
   > "Halo, saya **[Nama Anggota 3]**. Bagian saya menangani **nilai tambah perangkat keras & layanan sistem** — yaitu GPS, Kamera, metadata EXIF foto, kompresi gambar, dan Reverse Geocoding — beserta fitur Peta dan Buat Pengaduan.  
   > Di `DeviceHelpers.kt`:
   > - Baris 48, `calculateDistanceMeters()` memakai rumus **Haversine** untuk menghitung jarak antar koordinat dalam meter (mendukung konsep batas frekuensi lokasi sama).
   > - Baris 72, `createCameraPhotoUri()` membuat URI aman lewat `FileProvider` agar kamera bisa dibuka langsung dari dalam aplikasi.
   > - Baris 118, `extractGpsFromPhoto()` menggunakan `ExifInterface` (`exif.latLong`) untuk membaca koordinat GPS yang tertanam di dalam foto kamera maupun galeri.
   > - Baris 147, `compressImageForUpload()` mengecilkan foto maksimal 1280 piksel dengan kualitas JPEG 82% agar unggah cepat dan hemat kuota.
   > - Baris 262, `fetchCurrentLocation()` meminta lokasi terkini secara paralel dari **GPS dan Network provider** (mana yang lebih cepat) dengan fallback `getLastKnownLocation()`, lalu baris 347 `reverseGeocodeAddress()` mengubah koordinat menjadi nama jalan otomatis lewat `Geocoder`."

2. **Buka `MapHelpers.kt` (baris 35–135):**
   > "Di `MapHelpers.kt`, kami merapikan konfigurasi OpenStreetMap (`osmdroid`), menggambar pin berwarna berdasarkan status (*Oranye = Menunggu, Biru = Diproses, Hijau = Selesai*), menggambar titik biru posisi HP pengguna, serta `enableTouchInScrollView()` agar peta mini di dalam formulir bisa digeser tanpa bentrok dengan scroll halaman."

3. **Buka `MapFragment.kt` (baris 221–355 & 438–462):**
   > "Pada `MapFragment.kt`, fungsi `renderMapAndPins()` baris 221 menghitung jumlah laporan per status (*Menunggu, Diproses, Selesai*) ke kartu header yang aman di Dark Mode, menampilkan switch **Arsip**, dan menempatkan pin. Jika pin diketuk (`selectPinReport` baris 290), kartu bawah muncul dengan tombol **Setuju/Tidak Setuju** dan **komentar langsung per lokasi**. Jika peta kosong diketuk (`onMapEmptyTapped` baris 383), alamat di-reverse-geocode dan muncul tombol **Lapor di Sini**.  
   > Kami juga menangani perubahan izin lokasi di Android terbaru (hingga Android 16): di `MainActivity` izin lokasi diminta dengan jeda agar tidak bentrok dengan dialog notifikasi OS, dan di `MapFragment` ada banner peringatan + `onResume()` recheck yang langsung memusatkan peta ke lokasi HP begitu izin diberikan."

4. **Buka `CreateReportFragment.kt` (baris 219–256 & 337–399):**
   > "Pada `CreateReportFragment.kt`, ketika user mengambil foto via Kamera atau Galeri di `onPhotoSelected()` baris 219, aplikasi otomatis memanggil `applyExifGpsFromPhoto()` untuk memindahkan pin peta ke lokasi tempat foto diambil. User juga punya tombol **Lokasi HP**, **Dari Foto**, dan **Peta Penuh**.  
   > Saat tombol kirim ditekan (`handleSubmitReport()` baris 337), jika server mengembalikan kode `429 RATE_LIMITED` (baris 375) karena sudah ada laporan aktif pada radius dekat di tempat yang sama, aplikasi menampilkan dialog **Batas Frekuensi Lokasi Sama** beserta tombol untuk langsung membuka laporan yang sudah ada."

---

### B. Bukti Demo Live Anggota 3 (`07:55 – 09:15`)
> *[LAYAR: Rekaman HP pada tab Peta & halaman Buat Pengaduan]*

**Aksi di HP sambil berbicara:**
1. Buka tab **Peta** → tunjukkan peta otomatis berpusat di titik biru lokasi HP, angka penghitung **Menunggu / Diproses / Selesai** di kartu atas, dan toggle switch **Arsip**.
2. Tekan tombol **Fullscreen** di kanan peta → tunjukkan peta melebar penuh tanpa Toolbar & BottomNav, lalu kembalikan lagi.
3. Ketuk salah satu pin laporan → tunjukkan kartu bawah: klik **Like**, buka panel **komentar inline** per lokasi, lalu tutup.
4. Ketuk titik kosong di peta → klik **"Lapor di Sini"** (atau tekan FAB `+`).
5. Di halaman **Buat Pengaduan**: tunjukkan ambil foto dari **Kamera** atau pilih foto dari **Galeri** → klik tombol **"Dari Foto"** (jika foto ber-EXIF, koordinat & alamat otomatis terisi) → buka sebentar **Peta Penuh** → isi judul/deskripsi → klik **Kirim Pengaduan** (jika ingin, coba kirim sekali lagi di titik yang sama untuk mendemokan dialog **Batas Frekuensi Lokasi Sama**!).

**Kalimat Transisi:**
> "Laporan sudah terkirim ke server. Terakhir, **[Nama Anggota 4]** akan menjelaskan halaman Detail Pengaduan, aturan hak akses Arsip, Notifikasi, Login & Panel Admin, serta menutup presentasi."

---

## BAGIAN 4 — ANGGOTA 4 (`09:15 – 12:30`)
**Topik:** Detail Pengaduan (Hak Akses Arsip vs *Suggest Fix*), Notifikasi, Login & Peringatan Akun Diblokir, Panel Admin & Integritas Akademik

### A. Penjelasan Source Code: Detail, Hak Akses, Notifikasi, Login & Admin (`09:15 – 10:55`)
> *[LAYAR: Android Studio]*

1. **Buka `ReportDetailFragment.kt` (baris 170–235 & 351–423):**
   > "Halo, saya **[Nama Anggota 4]**. Di `ReportDetailFragment.kt`, kami menerapkan aturan hak akses ketat di fungsi `bindReport()` baris 351: variabel `isOwnerOrAdmin` memeriksa apakah pengguna yang login adalah **pembuat laporan (`currentUser.id == report.authorId`) atau Admin**.  
   > - Jika **ya** (baris 408), kartu **Penyelesaian & Arsip** muncul — pembuat atau Admin dapat mengunggah foto bukti penyelesaian melalui `viewModel.completeReport()` yang otomatis mengubah status menjadi **Selesai** dan memindahkannya ke **Arsip**, serta mengatur tombol *Arsipkan / Keluarkan dari Arsip*.  
   > - Jika **bukan** pembuat laporan (baris 414), kartu arsip disembunyikan dan diganti kartu **Laporkan Sudah Diperbaiki** (`viewModel.suggestFix()`), sehingga warga lain tetap bisa mengirim foto bukti perbaikan yang akan memicu notifikasi ke pembuat laporan dan Admin.  
   > Di bawahnya terdapat form komentar + bukti foto dan daftar komentar (`CommentListAdapter`), di mana tombol hapus komentar hanya muncul untuk Admin."

2. **Buka `NotificationFragment.kt` (baris 37–78) & `NotificationHelper.kt`:**
   > "Di `NotificationFragment.kt`, daftar notifikasi ditampilkan dengan `NotificationListAdapter` (menyorot item belum dibaca dengan titik biru). Saat satu notifikasi diketuk, statusnya ditandai terbaca (`markNotificationRead`) dan aplikasi langsung bernavigasi ke halaman detail laporan terkait. `NotificationHelper.kt` menangani channel dan notifikasi sistem Android."

3. **Buka `LoginFragment.kt` (baris 52–112):**
   > "Di `LoginFragment.kt`, fungsi `submitAuth()` memvalidasi input dan memanggil `viewModel.login()` atau `register()`. Jika akun tersebut telah diblokir oleh Admin (`LoginResult.Banned` di baris 86), aplikasi langsung menampilkan dialog **Akun Anda Terblokir** lengkap dengan alasan pemblokiran dari Admin. Hal yang sama juga dijaga di `MainActivity` jika akun diblokir saat sesi sedang berjalan."

4. **Buka `AdminFragment.kt` (baris 46–163):**
   > "Terakhir di `AdminFragment.kt`, Admin memiliki 2 tab berbasis `TabLayout`: **Kelola User** (`AdminUserListAdapter`) untuk memblokir user dengan alasan (`showBanDialog` baris 144), membuka blokir, atau menghapus user; serta tab **Moderasi Komentar** (`AdminCommentListAdapter`) untuk meninjau laporan terkait dan menghapus komentar tidak pantas."

5. **Buka `README.md` (sorot bagian *Pemetaan Ketentuan Teknis UAS* & *Sumber Eksternal*):**
   > "Sesuai ketentuan **Integritas Akademik** di panduan UAS, di `README.md` kami telah mendokumentasikan cara menjalankan proyek, pemetaan seluruh ketentuan teknis, serta mencantumkan secara transparan seluruh pustaka pihak ketiga (Jetpack, OkHttp, Coil, osmdroid/OpenStreetMap) dan penggunaan alat bantu AI selama pengembangan."

---

### B. Bukti Demo Live Anggota 4 (`10:55 – 12:05`)
> *[LAYAR: Rekaman HP]*

**Aksi di HP sambil berbicara:**
1. Buka **Detail Pengaduan** milik orang lain (pakai akun warga biasa) → klik foto untuk demo **zoom layar penuh**, tambahkan **komentar**, lalu tunjukkan bahwa tidak ada tombol Arsip—yang ada adalah **"Laporkan Sudah Diperbaiki"**, kirim bukti perbaikan.
2. Login dengan akun **Admin** (`admin@lapor.id` / `Lapor2026Admin`) → tunjukkan **badge angka merah pada ikon Lonceng** → buka **Notifikasi** → klik notifikasi *"Laporan Perbaikan"* → langsung terbuka Detail Pengaduan.
3. Di Detail Pengaduan: ubah status atau unggah bukti lalu klik **"Selesaikan & Arsipkan"** → tunjukkan laporan masuk ke Arsip dan bisa dilihat saat switch **Tampilkan Arsip** dinyalakan.
4. Buka tab **Admin**:
   - Tab **Kelola User**: klik **Blokir** pada akun warga uji coba, isi alasan (mis. *"Mengirim laporan palsu"*).
   - Tab **Moderasi Komentar**: klik **Hapus Komentar** pada komentar uji coba.
   - *(Opsional jika waktu cukup)* Logout lalu coba login memakai akun yang baru diblokir → tunjukkan dialog **"Akun Anda Terblokir"** muncul bersama alasannya!

---

### C. Penutup (`12:05 – 12:30`)
**Naskah Ucapan (Anggota 4 / bersama-sama):**
> "Demikian demo lengkap dan penjelasan source code aplikasi **Lapor Lokal** dari kelompok kami. Seluruh 7 ketentuan wajib UAS — mulai dari Repository Pattern, WorkManager, Room & REST API, UI/UX, Kotlin XML Navigation Component, ViewModel & LiveData, hingga RecyclerView ListAdapter — beserta 3 nilai tambah (offline cache, unit & DAO test, serta integrasi kamera, GPS, EXIF, dan notifikasi) telah kami implementasikan dan uji langsung.  
> Terima kasih atas perhatiannya, sampai jumpa pada sesi presentasi dan tanya jawab!"

---

## Bank Persiapan Tanya-Jawab Dosen (Pertemuan 16)

Agar semua anggota siap jika dosen menanyakan bagian kodenya secara acak:

1. **Tanya (ke Anggota 1):** *Kenapa `LaporRepository` membaca dari Room (`reportsLiveData`) dulu, bukan langsung dari API ke UI?*  
   **Jawab:** Supaya Room menjadi *single source of truth*. Saat online, API mengisi Room lalu UI otomatis terbarui lewat `LiveData`; saat offline, data terakhir dari Room tetap tampil tanpa layar kosong.
2. **Tanya (ke Anggota 1):** *Bagaimana membuktikan WorkManager benar-benar berjalan di background?*  
   **Jawab:** Di `LaporLokalApp.onCreate()` kami menjadwalkan `PeriodicWorkRequest` setiap 15 menit (`SyncNotificationsWorker.schedulePeriodic`), dan di Toolbar kami juga menyediakan pemicu `OneTimeWorkRequest` (`enqueueNow`) yang langsung menjalankan `doWork()` di background thread dan memunculkan notifikasi sistem.
3. **Tanya (ke Anggota 2):** *Kenapa data tidak hilang waktu HP diputar?*  
   **Jawab:** Karena daftar laporan, user aktif, kata pencarian, filter status, dan status switch arsip disimpan di `MainViewModel` (`LiveData`), bukan di variabel lokal Fragment/Activity. Saat rotasi, Fragment dibuat ulang tetapi instance `MainViewModel` tetap bertahan.
4. **Tanya (ke Anggota 2):** *Apa bedanya `RecyclerView.Adapter` biasa dengan `ListAdapter`?*  
   **Jawab:** `ListAdapter` sudah memiliki `AsyncListDiffer` dengan `DiffUtil.ItemCallback`. Saat `submitList()` dipanggil, Android menghitung selisih item di background dan hanya meng-update baris yang berubah (misalnya saat tombol Setuju diklik), tanpa memanggil `notifyDataSetChanged()` yang me-render ulang semua item.
5. **Tanya (ke Anggota 3):** *Bagaimana aplikasi mendapatkan lokasi dari foto?*  
   **Jawab:** Di `DeviceHelpers.extractGpsFromPhoto()` kami membuka stream foto (memakai `MediaStore.setRequireOriginal` di Android 10+ bila izin `ACCESS_MEDIA_LOCATION` aktif) lalu membaca tag GPS metadata via `ExifInterface.latLong`.
6. **Tanya (ke Anggota 3):** *Bagaimana cara mencegah spam laporan di lokasi yang sama?*  
   **Jawab:** Server memeriksa jarak koordinat baru terhadap laporan aktif yang sudah ada menggunakan rumus Haversine (`calculateDistanceMeters`). Jika masih dalam radius & masa tunggu (*cooldown*), server mengembalikan `HTTP 429 RATE_LIMITED` dan `CreateReportFragment` menampilkan dialog menuju laporan yang sudah ada.
7. **Tanya (ke Anggota 4):** *Bagaimana mencegah user biasa mengarsipkan laporan milik orang lain?*  
   **Jawab:** Dilindungi di dua lapis: di UI (`ReportDetailFragment.bindReport`), tombol Selesaikan & Arsipkan hanya ditampilkan jika `currentUser.id == report.authorId || currentUser.role == UserRole.ADMIN`; di backend Go, endpoint `/complete` dan `/archive` juga memvalidasi pemilik/Admin dan menolak selain mereka dengan `HTTP 403`.
8. **Tanya (ke Anggota 4):** *Apa yang terjadi kalau user diblokir Admin saat sedang login?*  
   **Jawab:** Token sesi dicabut di server dan setiap request mengembalikan `403 ACCOUNT_BANNED`. `LaporRepository` mendeteksinya, membersihkan sesi lokal, lalu `MainActivity` menampilkan `AlertDialog` alasan pemblokiran dan mengarahkan kembali ke `LoginFragment`.
