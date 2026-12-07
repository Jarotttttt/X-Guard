# SentryX — MVP Core P0 Design Specification

**Tanggal:** 2026-12-07  
**Status:** Draft untuk Review  
**Cakupan:** MVP Core P0 — Phase 1 (Foundation) + Phase 2 (Authentication Monitoring) + Phase 3 (Security History & Retention) + Phase 5 (Security Alarm)  
**Repositori:** `X-Guard` (`d:\X-Guard`)  
**Nama Aplikasi:** `SentryX`  
**Package Name:** `com.sentryx.app` *(Design Call)*  
**Platform & SDK:** Android Native — `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, JDK 21 *(Design Call)*  
**Bahasa UI:** Bahasa Indonesia (`strings.xml`), dengan redaksi netral dan non-menuduh *(Design Call)*

---

## 1. Intent & Why

SentryX adalah aplikasi keamanan perangkat Android berorientasi *local-first* dan *privacy-first* yang berfungsi sebagai lapisan visibilitas transparan di atas mekanisme penguncian bawaan Android. Aplikasi ini tidak menggantikan kunci layar Android, tidak beroperasi secara tersembunyi, dan tidak mengirim data ke server eksternal.

Pada iterasi **MVP Core P0**, fokus utama adalah membangun fondasi yang stabil dan dapat diuji secara menyeluruh:
1. Mendeteksi percobaan autentikasi layar kunci (PIN/pola/sandi) yang gagal menggunakan `DeviceAdminReceiver` (`WATCH_LOGIN`).
2. Mencatat kejadian secara lokal dan andal ke database Room (`sentryx.db`) meski perangkat sedang offline.
3. Menyajikan riwayat kejadian kronologis dengan filter tanggal, detail kejadian, penghapusan manual, dan pembersihan retensi otomatis harian.
4. Memberikan peringatan keamanan lokal melalui `NotificationManager` dengan channel khusus yang menghormati izin dan pengaturan volume sistem Android.

---

## 2. Goals, Non-Goals, and Anti-Goals

### 2.1 Goals (MVP Core P0: FR-01..FR-05, FR-09)
- **Onboarding & Persetujuan Eksplisit:** Pengguna memahami cara kerja aplikasi, keterbatasan deteksi, serta menyetujui penyimpanan data lokal sebelum mengaktifkan Device Administrator, izin notifikasi, dan uji alarm.
- **Sistem Status Perlindungan 3-Keadaan:** `Disabled`, `Armed`, dan `Attention Required` yang dievaluasi ulang setiap kali pengguna kembali ke aplikasi (`ON_RESUME`).
- **Deteksi Autentikasi Gagal (`WATCH_LOGIN`):** Menghitung kegagalan autentikasi per sesi dengan batas minimum (*attempt threshold*) yang dapat dikonfigurasi (default `3`, rentang `1..10`) serta mereset penghitung sesi saat autentikasi berhasil.
- **Penyimpanan Lokal Andal:** Mencatat `IntrusionEvent` dan `EvidenceFile` di Room (`sentryx.db`) di dalam direktori privat aplikasi.
- **Riwayat, Detail & Retensi:** Daftar riwayat dengan filter tanggal (`Semua`, `Hari Ini`, `7 Hari`, `30 Hari`, dan rentang kustom `DateRangePicker`), layar detail kejadian, hapus satu kejadian, hapus seluruh data, dan `RetentionCleanupWorker` harian (`7`, `30`, atau `90` hari; default `30`).
- **Security Alarm:** Notifikasi prioritas tinggi di channel khusus keamanan, opsi aktif/nonaktif, pemilihan nada dering sistem, tautan ke pengaturan channel Android, serta tombol **Uji Alarm** yang tidak mengotori database riwayat.
- **UI Minimalis Monokrom Material 3:** Mendukung Light Mode dan Dark Mode dengan dominasi hitam, putih, dan abu-abu serta warna status terbatas.

### 2.2 Non-Goals (Ditunda ke Iterasi P1 / P2)
- **Phase 4 (FR-06):** Location Tracking (Fused Location Provider, fallback `LocationManager`, pembuka peta).
- **Phase 6 (FR-07):** Email Alert (Email Composer Android, Gmail OAuth, tabel `EmailOutbox`).
- **Phase 7 (FR-08):** Intruder Photo (integrasi CameraX dan uji kelayakan pembatasan latar belakang).
- **Phase 8 / FR-10 (P2):** Ekspor bukti ke `evidence/exports/`.
- Akun pengguna, sinkronisasi cloud, pelacakan jarak jauh, atau penghapusan perangkat jarak jauh (*remote wipe*).

### 2.3 Anti-Goals
- **Tidak menyembunyikan ikon aplikasi** atau menyamarkan diri sebagai utilitas sistem lain.
- **Tidak menggunakan `AccessibilityService`** untuk membaca PIN/ketikan, tidak menggunakan akses root, dan tidak mengakali pembatasan OS atau dialog permission.
- **Tidak meminta izin Kamera atau Lokasi pada rilis P0** (izin hanya diminta saat fitur P1 tersebut dibangun dan diaktifkan).
- **Tidak pernah mengklaim** bahwa setiap kegagalan autentikasi pasti merupakan tindakan penyusup; aplikasi memakai bahasa faktual (*"percobaan autentikasi gagal"*).
- **Tidak melakukan polling** layar kunci maupun menjalankan *foreground service* terus-menerus.

---

## 3. Constraints & Android Platform Realities

1. **Single-Module Kotlin + Compose + Material 3:** Proyek menggunakan satu modul Gradle `:app` dengan pemisahan paket logis sesuai PRD Bab 11 (tanpa proliferasi modul Gradle yang prematur).
2. **Batasan `WATCH_LOGIN`:** Callback `DeviceAdminReceiver.onPasswordFailed` hanya dipicu oleh kegagalan kredensial primer (PIN, pola, atau password), **bukan** kegagalan biometrik (sidik jari/wajah), dan hanya aktif jika layar kunci perangkat aman (`KeyguardManager.isDeviceSecure == true`). Aplikasi harus menjelaskan cakupan ini secara jujur di Onboarding dan Pengaturan.
3. **Batas Eksekusi `BroadcastReceiver` (~10 detik):** `SentryXDeviceAdminReceiver` wajib memanggil `goAsync()`, menjalankan pekerjaan DB + notifikasi di `Dispatchers.IO` dengan `withTimeout(8_000L)`, dan selalu memanggil `pendingResult.finish()` di blok `finally` agar tidak memicu ANR atau terminasi sistem.
4. **Immutability Sound Notification Channel (Android 8+):** Pada Android O+, suara `NotificationChannel` bersifat permanen setelah dibuat untuk suatu ID channel. Oleh karena itu, perubahan nada alarm akan menaikkan `alarm_channel_version`, membuat channel baru `sentryx_security_alarm_v{N}`, dan menghapus channel versi lama.
5. **Izin Notifikasi Runtime (Android 13+ / API 33+):** `POST_NOTIFICATIONS` wajib diperiksa sebelum memposting alarm; jika ditolak saat `alarmEnabled = true`, status perlindungan berubah menjadi `AttentionRequired` tanpa membuat aplikasi crash.
6. **Privasi Penyimpanan:** Seluruh file database (`sentryx.db`), preferensi DataStore (`sentryx_settings.preferences_pb`), dan direktori bukti (`filesDir/evidence/`) berada di ruang privat aplikasi (`app-private`).

---

## 4. Approaches Considered

Tiga alternatif arsitektur dievaluasi sebelum menetapkan desain:

1. **Pendekatan A — Manual `SentryXContainer` + Preferences DataStore + `goAsync()` langsung di Receiver *(Dipilih)***
   - **Cara kerja:** Dependency di-wiring secara manual di satu `SentryXContainer` pada `Application` (memanfaatkan `viewModelFactory` Jetpack dan `SentryXWorkerFactory`). `SecuritySettings` disimpan tunggal di Preferences DataStore, sedangkan `IntrusionEvent` dan `EvidenceFile` di Room. `DeviceAdminReceiver` menggunakan `goAsync()` untuk menulis kejadian dan memicu alarm secara langsung.
   - **Trade-off:** Paling ringan (RAM dan ukuran APK minimal), build tercepat (KSP hanya untuk Room), bebas risiko konflik versi library DI, serta nol penundaan pencatatan kejadian akibat *throttling* WorkManager di berbagai OEM. Memerlukan sedikit boilerplate manual saat menambah fitur P1.
2. **Pendekatan B — Koin Classic DSL (`verify()`) + Typed JSON DataStore + `goAsync()`**
   - **Cara kerja:** Alur receiver/Room identik dengan A, tetapi DI memakai Koin Classic DSL dengan uji grafik `module.verify()` dan DataStore memakai `Serializer<T>` JSON + `ReplaceFileCorruptionHandler`.
   - **Trade-off:** Lebih siap untuk ekspansi banyak service di Phase 4/6/7, namun menambah ketergantungan runtime Koin dan `kotlinx.serialization` sejak MVP awal.
3. **Pendekatan C — Hilt DI + Pipeline Event via WorkManager**
   - **Cara kerja:** Menggunakan Hilt (`@HiltAndroidApp`, `@HiltWorker`) dan mendelegasikan seluruh pemrosesan `onPasswordFailed` ke `OneTimeWorkRequest` (expedited).
   - **Trade-off:** Konvensi standar tim besar, tetapi KSP Hilt memperlambat build dan WorkManager berisiko ditunda (*deferred*) oleh kebijakan penghemat baterai agresif OEM saat perangkat dalam kondisi terkunci.

**Keputusan:** **Pendekatan A dipilih** oleh pemilik proyek karena paling selaras dengan prinsip PRD (*lightweight*, fokus stabilitas fondasi + deteksi + riwayat, tanpa kompleksitas berlebih di awal) dan mudah di-upgrade ke DI container di fase lanjutan bila diperlukan.

---

## 5. System Architecture & Detailed Design

### 5.1 Struktur Paket (`com.sentryx.app`)

Mengikuti struktur paket PRD Bab 11 dengan pembatasan khusus cakupan P0:

```text
com.sentryx.app/
├── core/
│   ├── common/          # Clock, DispatchersProvider, suspendRunCatching, DataError
│   ├── database/        # Room callback / database configuration helpers
│   ├── datastore/       # Preferences DataStore keys & factory
│   ├── security/        # DeviceAdminCapabilityChecker, KeyguardChecker
│   └── notifications/   # NotificationChannelManager, PermissionChecker
├── data/
│   ├── local/
│   │   ├── dao/         # IntrusionEventDao, EvidenceFileDao
│   │   ├── entity/      # IntrusionEventEntity, EvidenceFileEntity
│   │   └── database/    # SentryXDatabase
│   ├── repository/      # IntrusionRepositoryImpl, SettingsRepositoryImpl
│   └── storage/         # EvidenceStorageManager (app-private filesDir/evidence)
├── domain/
│   ├── model/           # IntrusionEvent, EvidenceFile, SecuritySettings, ProtectionState, DateFilter, Status enums
│   ├── repository/      # IntrusionRepository, SettingsRepository
│   └── usecase/         # HandleFailedAuthAttemptUseCase, HandleSucceededAuthUseCase, ResolveProtectionStateUseCase,
│                        # GetHistoryUseCase, DeleteEventUseCase, DeleteAllDataUseCase, RunRetentionCleanupUseCase,
│                        # TestSecurityAlarmUseCase
├── feature/
│   ├── onboarding/      # OnboardingScreen, OnboardingViewModel, OnboardingUiState
│   ├── dashboard/       # DashboardScreen, DashboardViewModel, DashboardUiState
│   ├── history/         # HistoryScreen, HistoryViewModel, HistoryUiState
│   ├── event_detail/    # EventDetailScreen, EventDetailViewModel, EventDetailUiState
│   ├── settings/        # SettingsScreen, SettingsViewModel, SettingsUiState
│   └── permissions/     # Permission & readiness status UI helpers/components
├── service/
│   ├── admin/           # SentryXDeviceAdminReceiver, DeviceAdminController
│   └── alarm/           # SecurityAlarmService
├── worker/
│   └── maintenance/     # RetentionCleanupWorker, RetentionScheduler
├── navigation/          # SentryXNavHost, TopLevelDestination, Routes
├── SentryXContainer.kt  # App-level dependency wiring & ViewModel factories
├── SentryXApplication.kt# Implements Configuration.Provider, owns container & applicationScope
└── MainActivity.kt      # Single-activity Compose host + deep-link handler (EXTRA_EVENT_ID)
```

> *(Design Call)* Package `service/{location,camera,email}` dan `worker/{location,email}` dari PRD sengaja belum dibuat pada P0 agar tidak ada kelas kosong/dead code; masing-masing ditambahkan pada Phase 4, 6, dan 7.

---

### 5.2 Dependency Wiring & Siklus Hidup Scope

- `SentryXApplication` mengimplementasikan `Configuration.Provider` untuk menyediakan `WorkManager` `Configuration` dengan `SentryXWorkerFactory` kustom.
- `SentryXApplication` memiliki satu instance `SentryXContainer` (singleton proses) dan satu `applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)` yang **hanya** digunakan oleh komponen tanpa lifecycle UI terikat (`SentryXDeviceAdminReceiver` melalui `goAsync()`).
- ViewModel di-instantiate melalui helper `viewModelFactory { ... }` dari `androidx.lifecycle:lifecycle-viewmodel-compose` tanpa refleksi atau library DI eksternal.
- Repository tidak pernah menyimpan `CoroutineScope`; seluruh fungsi I/O berbentuk `suspend fun` dengan `withContext(dispatchers.io)`.

---

### 5.3 Desain Database (Room — `sentryx.db`)

Untuk menyelesaikan ketidaksinkronan PRD Bab 5 dan Bab 6.2, `SecuritySettings` **tidak** dibuat sebagai tabel Room melainkan disimpan tunggal di Preferences DataStore.

Room database (`SentryXDatabase`, `version = 1`, `exportSchema = true`) berlokasi di database privat aplikasi dengan nama `sentryx.db` dan memiliki dua entitas:

1. **`IntrusionEventEntity`** (tabel: `intrusion_events`)
   - `id: String` (`@PrimaryKey`, UUID string)
   - `timestamp: Long` (epoch millis, `@Index`)
   - `failedAttempts: Int`
   - `latitude: Double?` *(nullable, null pada P0)*
   - `longitude: Double?` *(nullable, null pada P0)*
   - `locationAccuracy: Float?` *(nullable, null pada P0)*
   - `locationTimestamp: Long?` *(nullable, null pada P0)*
   - `locationSource: String?` *(nullable, null pada P0)*
   - `photoPath: String?` *(nullable, null pada P0)*
   - `photoStatus: String`
   - `alarmStatus: String`
   - `emailStatus: String`

   > *(Design Call)* Kolom nullable lokasi, foto, dan status email disertakan sejak `version = 1` sesuai tabel PRD Bab 6.1 agar penambahan Phase 4/6/7 tidak memerlukan migrasi destruktif pada tabel utama. Tabel `EmailOutbox` (Bab 6.3) ditunda hingga Phase 6 karena belum terpakai di P0.

2. **`EvidenceFileEntity`** (tabel: `evidence_files`)
   - `id: String` (`@PrimaryKey`, UUID string)
   - `eventId: String` (`@ForeignKey` ke `intrusion_events.id` dengan `onDelete = ForeignKey.CASCADE`, `@Index`)
   - `filePath: String`
   - `mimeType: String`
   - `fileSize: Long`
   - `createdAt: Long`

#### Enum Status Domain
- `PhotoStatus`: `NOT_ENABLED`, `UNAVAILABLE`, `CAPTURED`, `FAILED` *(P0 mencatat `NOT_ENABLED`)*
- `AlarmStatus`: `TRIGGERED`, `DISABLED`, `PERMISSION_DENIED`, `FAILED`
- `EmailStatus`: `NOT_CONFIGURED`, `PENDING`, `SENT`, `FAILED` *(P0 mencatat `NOT_CONFIGURED`)*

#### Query DAO Utama (`IntrusionEventDao` & `EvidenceFileDao`)
- `observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEventEntity>>` (urut `timestamp DESC`; jika batas `null` maka tidak dibatasi).
- `observeEventCount(): Flow<Int>` dan `observeLatestEvent(): Flow<IntrusionEventEntity?>`.
- `observeEventById(id: String): Flow<IntrusionEventEntity?>`.
- `insertEvent(event: IntrusionEventEntity)` dan `updateAlarmStatus(id: String, alarmStatus: String)`.
- `deleteEventById(id: String)` dan `deleteAllEvents()`.
- `getExpiredEventIds(cutoffMillis: Long): List<String>` dan `deleteEventsBefore(cutoffMillis: Long): Int`.
- `getEvidenceFilesForEvent(eventId: String): List<EvidenceFileEntity>` dan `getEvidenceFilesForEvents(eventIds: List<String>): List<EvidenceFileEntity>`.

---

### 5.4 Penyimpanan Pengaturan (Preferences DataStore)

File Preferences DataStore: `sentryx_settings.preferences_pb` (singleton dalam `SentryXContainer`, dibuat lewat `PreferenceDataStoreFactory`).

| Key | Tipe | Default | Keterangan |
|---|---|---|---|
| `onboarding_completed` | `Boolean` | `false` | Menandakan user telah menyelesaikan setup awal |
| `protection_enabled` | `Boolean` | `false` | Toggle utama Protection Mode |
| `attempt_threshold` | `Int` | `3` | Batas gagal sebelum event dicatat & alarm berbunyi (`1..10`) |
| `alarm_enabled` | `Boolean` | `true` | Mengaktifkan peringatan alarm saat batas tercapai |
| `alarm_sound_uri` | `String?` | `null` | URI nada dering pilihan; `null` = suara notifikasi default sistem |
| `alarm_channel_version` | `Int` | `1` | Versi channel notifikasi untuk rotasi suara Android 8+ |
| `retention_days` | `Int` | `30` | Masa simpan otomatis: `7`, `30`, atau `90` hari |
| `session_failed_attempts` | `Int` | `0` | Fallback/tracker kegagalan dalam sesi kunci saat ini |
| `last_auth_success_at` | `Long?` | `null` | Timestamp autentikasi berhasil terakhir (epoch millis) |

**Error Trap DataStore:** Aliran `dataStore.data` wajib menggunakan `.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }` agar error non-I/O tidak terselubungi oleh state kosong.

---

### 5.5 Boundary Error Handling & Disiplin Coroutine

- **`DataError` (sealed class):**
  - `DataError.Local(cause: Throwable)` — kegagalan baca/tulis Room, DataStore, atau sistem file lokal.
  - `DataError.PermissionDenied(permission: String)` — izin sistem tidak tersedia.
  - `DataError.UnsupportedDevice(reason: String)` — perangkat tidak mendukung fitur (mis. tanpa `FEATURE_DEVICE_ADMIN`).
- **Batas Layer:**
  1. Data sources (DAO, DataStore, Storage) boleh melempar `SQLiteException` / `IOException` / `SecurityException`.
  2. Repository menangkap exception platform tersebut dan memetakan ke `DataError` (mengembalikan `Result<T>` atau melempar `DataError`).
  3. UseCase menjadi batas `Result<T>` dengan helper `suspendRunCatching` yang selalu melempar ulang `CancellationException`.
  4. ViewModel mengonsumsi `Result<T>`, mengekspos `StateFlow<UiState>` melalui `stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)` dan mengirim event satu-kali (navigasi, snackbar, error toast) lewat `Channel<Effect>(Channel.BUFFERED).receiveAsFlow()`.

---

### 5.6 Alur Deteksi Autentikasi (`SentryXDeviceAdminReceiver`)

#### Konfigurasi Manifest & XML
- Receiver `SentryXDeviceAdminReceiver` didaftarkan di `AndroidManifest.xml` dengan `android:permission="android.permission.BIND_DEVICE_ADMIN"`, `android:exported="true"`, intent filter `android.app.action.DEVICE_ADMIN_ENABLED`, dan meta-data `android.app.device_admin` menuju `res/xml/device_admin_policies.xml`.
- Isi `res/xml/device_admin_policies.xml` dibatasi hanya pada kebijakan yang diperlukan:
  ```xml
  <device-admin xmlns:android="http://schemas.android.com/apk/res/android">
      <uses-policies>
          <watch-login />
      </uses-policies>
  </device-admin>
  ```
- *(Design Call)* Pada Android 14+, tidak perlu menambahkan kebijakan `force-lock` atau `wipe-data` yang tidak diminta PRD agar pengguna melihat permintaan izin seminimal mungkin pada dialog aktivasi Device Admin.

#### Alur `onPasswordFailed(context, intent, userHandle)`
Memanggil `val pendingResult = goAsync()` lalu meluncurkan coroutine di `applicationScope.launch(dispatchers.io)` yang dibungkus `try { withTimeout(8_000L) { handleFailedAuthAttemptUseCase() } } finally { pendingResult.finish() }`:

1. Baca `SecuritySettings` terkini dari `SettingsRepository`.
2. Jika `!settings.protectionEnabled`, **hentikan proses** (tidak mencatat event dan tidak membunyikan alarm sesuai Test Case PRD).
3. Baca jumlah kegagalan dari `DevicePolicyManager.currentFailedPasswordAttempts` dalam `try/catch (SecurityException)`.
   - Hitung `effectiveAttempts = if (dpmCount > 0) dpmCount else settings.sessionFailedAttempts + 1`.
4. Simpan `sessionFailedAttempts = effectiveAttempts` ke DataStore.
5. Jika `effectiveAttempts < settings.attemptThreshold`, **berhenti di sini** (belum mencapai batas konfigurasi pengguna).
6. Jika `effectiveAttempts >= settings.attemptThreshold`:
   - Buat `IntrusionEvent` baru dengan `id = UUID.randomUUID().toString()`, `timestamp = clock.nowMillis()`, `failedAttempts = effectiveAttempts`, `photoStatus = PhotoStatus.NOT_ENABLED`, `emailStatus = EmailStatus.NOT_CONFIGURED`, seluruh kolom lokasi `null`.
   - Tentukan status awal alarm:
     - `!settings.alarmEnabled` → `AlarmStatus.DISABLED`
     - `settings.alarmEnabled && !notificationPermissionGranted` → `AlarmStatus.PERMISSION_DENIED`
     - `settings.alarmEnabled && notificationPermissionGranted` → catat dulu dengan `AlarmStatus.TRIGGERED` setelah alarm dipicu, atau: **simpan event ke Room terlebih dahulu** dengan status tentatif (`DISABLED` / `PERMISSION_DENIED` / `FAILED`), lalu bila diizinkan panggil `SecurityAlarmService.triggerAlarm(...)` dan perbarui kolom `alarmStatus` menjadi `TRIGGERED` (atau tetap `FAILED` jika notifikasi gagal). Pola *write-first* ini menjamin event tidak pernah hilang meski proses alarm mengalami kendala.

> *(Design Call)* Setiap kali `onPasswordFailed` masuk dengan `effectiveAttempts >= attemptThreshold` (mis. kegagalan ke-3, ke-4, ke-5 dalam satu sesi terkunci), sistem mencatat kejadian baru dengan angka `failedAttempts` aktual dan memperbarui notifikasi kejadian tersebut memakai ID notifikasi unik per event (atau per kejadian terbaru) agar setiap upaya lanjutan tetap terdokumentasi secara akurat.

#### Alur `onPasswordSucceeded(context, intent, userHandle)`
Memanggil `goAsync()` dengan `withTimeout(5_000L)`: mereset `sessionFailedAttempts = 0` dan mencatat `lastAuthSuccessAt = clock.nowMillis()`.

#### Alur `onDisabled(context, intent)`
Jika pengguna mencabut Device Admin melalui pengaturan sistem Android, `protectionEnabled` **tetap dipertahankan** pada preferensi sehingga saat aplikasi dibuka kembali, `ResolveProtectionStateUseCase` menampilkan status `AttentionRequired(DEVICE_ADMIN_INACTIVE)` alih-alih diam-diam berubah menjadi `Disabled`.

---

### 5.7 Protection State Machine (`ResolveProtectionStateUseCase`)

Evaluasi status perlindungan menghasilkan salah satu dari tiga state berikut:

| Kondisi | Hasil `ProtectionState` | Keterangan |
|---|---|---|
| `!settings.protectionEnabled` | `ProtectionState.Disabled` | Pengguna menonaktifkan perlindungan |
| `settings.protectionEnabled` dan ada minimal satu issue | `ProtectionState.AttentionRequired(issues: List<ProtectionIssue>)` | Daftar issue berurutan berdasarkan prioritas |
| `settings.protectionEnabled` dan tidak ada issue | `ProtectionState.Armed` | Seluruh prasyarat terpenuhi dan siap memantau |

Daftar `ProtectionIssue` yang diperiksa:
1. `DEVICE_ADMIN_UNSUPPORTED` — `PackageManager.FEATURE_DEVICE_ADMIN` tidak tersedia di perangkat.
2. `DEVICE_ADMIN_INACTIVE` — `DevicePolicyManager.isAdminActive(componentName)` bernilai `false`.
3. `LOCK_SCREEN_NOT_SECURE` — `!KeyguardManager.isDeviceSecure` (perangkat tidak memakai PIN/pola/sandi; `WATCH_LOGIN` tidak dapat bekerja).
4. `NOTIFICATION_PERMISSION_DENIED` — `alarmEnabled == true` dan izin `POST_NOTIFICATIONS` belum diberikan (Android 13+) atau notifikasi aplikasi diblokir di level sistem (`NotificationManagerCompat.areNotificationsEnabled() == false`).

> *(Design Call)* Jika `alarmEnabled == false`, tidak adanya izin notifikasi tidak memaksa status menjadi `AttentionRequired`, karena pengguna memang memilih menonaktifkan alarm; status tetap dapat `Armed` sambil tetap menampilkan catatan status izin notifikasi di layar Pengaturan.

---

### 5.8 Security Alarm (`SecurityAlarmService` & `NotificationChannelManager`)

- **Channel Naming & Versioning:**
  - ID channel: `"sentryx_security_alarm_v${settings.alarmChannelVersion}"`.
  - Importance: `NotificationManager.IMPORTANCE_HIGH`.
  - Audio: `AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()` dengan `sound = settings.alarmSoundUri?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)`. Volume mengikuti kontrol volume notifikasi/DND sistem Android.
  - Vibration: diaktifkan; lockscreen visibility: `NotificationCompat.VISIBILITY_PRIVATE` dengan versi publik `"Peringatan Keamanan SentryX"`.
- **Pengaturan Suara Alarm:**
  - Dari layar Pengaturan, pengguna dapat memilih nada melalui `RingtoneManager.ACTION_RINGTONE_PICKER` (`TYPE_NOTIFICATION` & `TYPE_ALARM`, menampilkan opsi default dan silent). Saat URI baru disimpan, `NotificationChannelManager` menaikkan `alarm_channel_version`, membuat channel versi baru dengan URI baru, dan menghapus channel versi lama.
  - Tersedia pula tombol pintasan langsung ke pengaturan channel sistem Android (`Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS`) agar pengguna bisa mengatur bypass DND atau getaran sistem secara native.
- **Deep-Link Notifikasi:**
  - Ketukan pada notifikasi kejadian membuka `MainActivity` dengan `Intent.EXTRA_EVENT_ID` yang langsung mengarahkan navigasi ke `EventDetail(eventId)`.
- **Uji Alarm (`TestSecurityAlarmUseCase`):**
  - Mengecek ketersediaan channel dan izin notifikasi terlebih dahulu; jika tidak diizinkan, mengembalikan hasil kegagalan terstruktur agar UI mengarahkan pengguna ke dialog/pengaturan izin.
  - Memposting notifikasi uji dengan ID tetap `TEST_ALARM_NOTIFICATION_ID = 9001` berlabel `"Uji Alarm Keamanan SentryX"` tanpa membuat baris apa pun di Room.

---

### 5.9 Riwayat, Detail Kejadian, Penghapusan & Retensi Otomatis

#### Filter Riwayat (`DateFilter`)
- `All` — seluruh kejadian tanpa batas waktu.
- `Today` — sejak `00:00:00.000` hari lokal berjalan (`ZoneId.systemDefault()`).
- `Last7Days` — 7 hari terakhir dari waktu saat ini.
- `Last30Days` — 30 hari terakhir dari waktu saat ini.
- `CustomRange(startMillis: Long, endMillis: Long)` — dipilih lewat Material 3 `DateRangePicker` (inklusif sampai `23:59:59.999` tanggal akhir).

#### Penyimpanan File Bukti & Penghapusan Aman
- Direktori bukti privat: `File(context.filesDir, "evidence")` dengan subdirektori `photos/` dan `exports/` disiapkan oleh `EvidenceStorageManager` sesuai struktur PRD Bab 7.
- Saat **hapus satu kejadian** (`DeleteEventUseCase`):
  1. Ambil daftar `EvidenceFile` terkait dari Room.
  2. Hapus setiap file fisik di disk setelah memvalidasi `canonicalPath` berada di dalam `evidenceDir.canonicalPath` *(Design Call: cegah penghapusan path di luar direktori privat)*.
  3. Hapus baris `IntrusionEvent` di Room (otomatis menghapus metadata `evidence_files` via `ON DELETE CASCADE`).
- Saat **hapus seluruh data** (`DeleteAllDataUseCase`):
  1. Memerlukan dialog konfirmasi eksplisit.
  2. Menghapus seluruh baris `IntrusionEvent` & `EvidenceFile` di Room.
  3. Menghapus seluruh isi direktori `filesDir/evidence/`.
  4. Mereset seluruh Preferences DataStore ke default termasuk `onboarding_completed = false` dan membatalkan notifikasi aktif SentryX. *(Design Call: "Delete All Data" menghasilkan kondisi bersih seperti baru diinstal agar sesuai ekspektasi privasi pengguna.)*

#### Kebijakan Retensi (`RetentionCleanupWorker` & `RetentionScheduler`)
- Pilihan retensi: `7`, `30`, atau `90` hari (default `30`).
- `RetentionScheduler` menjadwalkan `PeriodicWorkRequestBuilder<RetentionCleanupWorker>(24, TimeUnit.HOURS)` secara unik dengan nama `"sentryx_retention_cleanup"` dan `ExistingPeriodicWorkPolicy.KEEP` saat `SentryXApplication.onCreate()`.
- Ketika pengguna memperpendek `retentionDays` di Settings, `RetentionScheduler` langsung men-enqueue `OneTimeWorkRequest` pembersihan sekali jalan agar data lama segera dibersihkan tanpa menunggu 24 jam.
- Logika `RunRetentionCleanupUseCase`: menghitung `cutoffMillis = clock.nowMillis() - retentionDays * 86_400_000L`, mengumpulkan file bukti dari event yang lebih tua dari `cutoffMillis`, menghapus file fisiknya, lalu menghapus baris event di Room. Jika seluruh proses sukses, mengembalikan `Result.success()`.

---

### 5.10 UI/UX & Navigasi

#### Arah Visual (Monokrom Material 3)
- `SentryXTheme` mendukung Light Mode dan Dark Mode:
  - **Light Mode:** Background `#FFFFFF`, Surface Container `#F4F4F5` / `#E4E4E7`, Primary `#111111`, OnPrimary `#FFFFFF`, Outline `#D4D4D8`.
  - **Dark Mode:** Background `#09090B`, Surface Container `#18181B` / `#27272A`, Primary `#FAFAFA`, OnPrimary `#09090B`, Outline `#3F3F46`.
- **Warna Status Terbatas** disediakan melalui `CompositionLocal` (`LocalSentryXStatusColors`), hanya dipakai untuk badge/ikon status:
  - `Armed` (hijau muted terakses AA)
  - `AttentionRequired` (amber/kuning tua terakses AA)
  - `Disabled` (abu-abu netral)
- **Aksesibilitas & Tata Letak:** Grid `8.dp`, target sentuh minimal `48.dp`, seluruh section header memakai `semantics { heading() }`, item daftar memakai `semantics(mergeDescendants = true)`, dan seluruh gambar/ikon bermakna memiliki `contentDescription`.

#### Peta Layar & Alur Navigasi
Start destination ditentukan secara reaktif dari `onboarding_completed`:
- Jika `false` → `OnboardingRoute`
- Jika `true` (atau masuk lewat deep-link notifikasi) → `DashboardRoute` (atau `DashboardRoute` + push `EventDetailRoute(eventId)`).

1. **`OnboardingScreen` (4 langkah dengan progress indicator, tanpa Bottom Bar):**
   - *Langkah 1 — Penjelasan & Persetujuan Privasi:* Menjelaskan cara kerja SentryX (local-first, tanpa cloud/pelacakan tersembunyi, cakupan `WATCH_LOGIN` hanya PIN/pola/sandi). Checkbox persetujuan eksplisit wajib dicentang untuk lanjut.
   - *Langkah 2 — Device Administrator:* Memeriksa dukungan perangkat & kunci layar aman; tombol buka dialog sistem `DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN` dan tampilan status aktif secara langsung saat kembali.
   - *Langkah 3 — Notifikasi & Alarm:* Pada Android 13+, tombol minta izin `POST_NOTIFICATIONS`; tombol **Uji Alarm** untuk memverifikasi bunyi/notifikasi; bisa dilewati dengan peringatan bahwa alarm mungkin tidak tersedia.
   - *Langkah 4 — Kesiapan & Aktivasi:* Ringkasan status kesiapan perangkat dan tombol **Aktifkan Perlindungan & Masuk Dashboard** (atau **Masuk Tanpa Mengaktifkan**).
2. **`DashboardScreen` (Tab 1):**
   - Header logo perisai minimalis `SentryX` + nama app.
   - Status utama Protection Mode (`Disabled`, `Armed`, `Attention Required`) lengkap dengan penjelasan dan action chip/tombol perbaikan jika ada issue.
   - Tombol utama **Aktifkan / Nonaktifkan Perlindungan**.
   - Ringkasan metrik ringkas: **Total Kejadian** dan **Kejadian Terakhir** (dapat diketuk menuju `EventDetail`).
   - Kartu status izin & kesiapan ringkas (`Device Admin`, `Kunci Layar Aman`, `Notifikasi`).
3. **`HistoryScreen` (Tab 2):**
   - Bar filter tanggal horizontal (`Semua`, `Hari Ini`, `7 Hari`, `30 Hari`, `Pilih Tanggal`).
   - Daftar kejadian (`LazyColumn` dengan `key = { it.id }`): waktu kejadian terformat lokal, jumlah percobaan gagal, indikator status alarm, dan indikator ketersediaan foto/lokasi (pada P0 berstatus *"Belum aktif pada versi ini"* / ikon abu-abu agar konsisten dengan struktur PRD tanpa membingungkan pengguna).
   - Empty state informatif saat tidak ada kejadian atau filter kosong.
4. **`EventDetailScreen` (Detail Kejadian, tanpa Bottom Bar):**
   - Ringkasan waktu, jumlah percobaan gagal, status alarm, status foto (`Tidak aktif di versi P0`), status lokasi (`Tidak aktif di versi P0`), dan catatan penjelasan netral.
   - Placeholder informasi fitur P1 yang belum aktif agar pengguna memahami batas cakupan saat ini.
   - Tombol **Hapus Kejadian** dengan dialog konfirmasi.
5. **`SettingsScreen` (Tab 3):**
   - **Protection:** Switch Enable Protection, pengatur Attempt Threshold (`1..10`, slider/stepper), status Device Administrator (ketuk untuk aktifkan/kelola), status Kunci Layar.
   - **Evidence:** Masa retensi otomatis (`7 hari`, `30 hari`, `90 hari`), serta entri status non-aktif untuk Kamera & Lokasi *(coming in P1)*.
   - **Alerts:** Switch Alarm Keamanan, pemilih Nada Alarm, tombol **Uji Alarm**, tautan ke Pengaturan Channel Sistem, status izin `POST_NOTIFICATIONS`.
   - **Privacy:** Ringkasan Kebijakan Privasi lokal-first, ringkasan penggunaan penyimpanan lokal, dan tombol **Hapus Semua Data** (merah/destruktif dengan konfirmasi ganda/tegas).

Bottom Navigation Bar (`Dashboard`, `Riwayat`, `Pengaturan`) hanya tampil pada tiga layar utama (`Dashboard`, `History`, `Settings`).

---

### 5.11 Strategi Pengujian

Mengikuti prinsip TDD (RED-GREEN-REFACTOR):
1. **Unit Tests (JUnit 4 + `kotlinx-coroutines-test` dengan shared `TestCoroutineScheduler` + Turbine):**
   - `HandleFailedAuthAttemptUseCaseTest`: perlindungan nonaktif diabaikan; di bawah threshold hanya update counter sesi; mencapai/melewati threshold menyimpan event ke Room + memicu alarm; status `DISABLED` / `PERMISSION_DENIED` / `FAILED` terpetakan tepat; fallback counter saat DPM mengembalikan 0.
   - `HandleSucceededAuthUseCaseTest`: mereset `sessionFailedAttempts` ke 0 dan mencatat `lastAuthSuccessAt`.
   - `ResolveProtectionStateUseCaseTest`: seluruh kombinasi `Disabled`, `Armed`, dan `AttentionRequired` termasuk saat `alarmEnabled = false`.
   - `RunRetentionCleanupUseCaseTest`: hanya menghapus event `< cutoffMillis`, menghapus file terkait, menjaga event di batas tepat `cutoffMillis`.
   - `DateFilterTest` & `RepositoryErrorBoundaryTest`: rentang tanggal `Today`/`Last7Days`/`Last30Days`/`CustomRange`, serta pemetaan `SQLiteException`/`IOException` ke `DataError.Local`.
2. **Integration Tests (Robolectric + AndroidX Test):**
   - `SentryXDatabaseTest`: insert, query filter tanggal, cascade delete `EvidenceFileEntity`, export schema valid.
   - `SettingsDataStoreTest`: baca/tulis setiap preferensi dan pemulihan `IOException`.
   - `SentryXDeviceAdminReceiverTest`: `onPasswordFailed` dan `onPasswordSucceeded` memproses `goAsync()` tanpa leak.
   - `RetentionCleanupWorkerTest`: `TestListenableWorkerBuilder` memverifikasi worker mengembalikan `Result.success()` dan menghapus event kedaluwarsa.
3. **Compose UI Tests (`androidx.compose.ui.test.junit4.v2.createComposeRule`, semantics-first):**
   - `DashboardScreenTest`: render 3 status perlindungan, aksi toggle tombol, klik kejadian terakhir.
   - `HistoryScreenTest`: switching filter tanggal, empty state, klik item riwayat.
   - `EventDetailScreenTest`: tampilnya detail kejadian dan alur konfirmasi hapus.
   - `SettingsScreenTest`: ubah threshold, ubah retensi, toggle alarm, dialog hapus semua data.

---

## 6. What's Left to the Builder

Bagian berikut sengaja diserahkan kepada implementer pada tahap perencanaan & eksekusi:
- Penentuan versi stabil yang kompatibel di `gradle/libs.versions.toml` (AGP, Kotlin, Compose BOM, Room, DataStore, WorkManager, Navigation Compose, Robolectric, Turbine) yang terverifikasi kompilasinya dengan JDK 21 dan Android SDK 35.
- Geometri `ImageVector` untuk logo perisai minimalis `SentryX` serta detail spacing halus di dalam grid `8.dp`.
- Redaksi final seluruh string UI Bahasa Indonesia di `res/values/strings.xml` dengan tetap menjaga nada faktual, netral, dan transparan sesuai prinsip PRD.
