# X-Guard MVP Core P0 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the offline-first, privacy-first **X-Guard** Android security application (MVP Core P0: Foundation, `WATCH_LOGIN` Failed-Auth Detection + Break-in Tracking, Room History & Retention, and Security Alarm) with a minimalist monochrome Material 3 UI.

**Architecture:** Single-module `:app` Android application (`com.xguard.app`) following Clean Architecture package separation (`core`, `data`, `domain`, `feature`, `service`, `ui/theme`, `worker`, `navigation`) wired through a lightweight manual `XGuardContainer` on `XGuardApplication`. `XGuardDeviceAdminReceiver` uses `goAsync()` with an 8-second timeout to record `IntrusionEvent` rows in Room (`xguard.db`) write-first before triggering `NotificationManager` alarms, while `Preferences DataStore` (`xguard_settings.preferences_pb`) serves as the single source of truth for settings and session counters and `WorkManager` executes daily retention cleanup.

**Tech Stack:** Kotlin `2.2.21`, AGP `8.13.2`, Gradle `8.13`, KSP `2.2.21-2.0.5`, Jetpack Compose BOM `2025.12.01` + Material 3, Room `2.8.4`, Preferences DataStore `1.2.1`, WorkManager `2.11.1`, Navigation Compose `2.10.0`, Lifecycle `2.10.0`, Coroutines `1.10.2`, JUnit `4.13.2`, Robolectric `4.18.1`, Turbine `1.2.1`.

**Spec:** [docs/superpowers/specs/2026-12-07-xguard-mvp-p0-design.md](file:///d:/X-Guard/docs/superpowers/specs/2026-12-07-xguard-mvp-p0-design.md)

---

## Pinned Maven-Verified Version Matrix

| Artifact / Tool | Pinned Version | Notes |
|---|---|---|
| Gradle Wrapper | `8.13` | Generated via `gradle wrapper --gradle-version 8.13` |
| Android Gradle Plugin (`com.android.application`) | `8.13.2` | Compatible with JDK 21 & `compileSdk = 36` |
| Kotlin Android & Compose Compiler Plugin | `2.2.21` | `org.jetbrains.kotlin.plugin.compose` |
| KSP (`com.google.devtools.ksp`) | `2.2.21-2.0.5` | Used exclusively for Room compiler (`androidx.room:room-compiler`) |
| Compose BOM (`androidx.compose:compose-bom`) | `2025.12.01` | Manages `ui`, `material3`, `material-icons-extended`, `ui-test*` |
| `androidx.core:core-ktx` | `1.17.0` | `NotificationManagerCompat`, `ContextCompat` |
| `androidx.activity:activity-compose` | `1.12.2` | `enableEdgeToEdge()`, ActivityResultContracts |
| `androidx.lifecycle:*` (`runtime-ktx`, `runtime-compose`, `viewmodel-compose`) | `2.10.0` | `LifecycleResumeEffect`, `collectAsStateWithLifecycle`, `viewModelFactory` |
| `androidx.navigation:navigation-compose` | `2.10.0` | `NavHost`, `composable` |
| `androidx.room:*` (`room-runtime`, `room-ktx`, `room-compiler`) | `2.8.4` | `exportSchema = true`, schema dir `$projectDir/schemas` |
| `androidx.datastore:datastore-preferences` | `1.2.1` | `PreferenceDataStoreFactory` |
| `androidx.work:work-runtime-ktx` & `work-testing` | `2.11.1` | Custom `XGuardWorkerFactory` & `TestListenableWorkerBuilder` |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` & `-test` | `1.10.2` | `StandardTestDispatcher`, `runTest` |
| `junit:junit` | `4.13.2` | Unit & Robolectric host test runner |
| `org.robolectric:robolectric` | `4.18.1` | `@Config(sdk = [34])`, `isIncludeAndroidResources = true` |
| `androidx.test:core-ktx` / `androidx.test.ext:junit-ktx` | `1.7.0` / `1.3.0` | `ApplicationProvider`, `AndroidJUnit4` |
| `app.cash.turbine:turbine` | `1.2.1` | Deterministic `Flow` / `StateFlow` / `Channel` assertions |
| `androidx.compose.ui:ui-test-manifest` | BOM-managed | Declared on `debugImplementation` (avoids `TestManifestGradleConfiguration` lint warning while merging `ComponentActivity` into debug & host tests) |

---

## Global Constraints

- **Identity & SDK:** App name `X-Guard`, package/namespace `com.xguard.app`, `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`, JDK 21.
- **Storage & Boot Mode:** Standard app-private Credential-Encrypted storage only (`xguard.db`, `xguard_settings.preferences_pb`, `filesDir/evidence/`); **no** `android:directBootAware` (AFU mode).
- **Minimal Permissions (P0):** Only `POST_NOTIFICATIONS` (runtime on API 33+) and Device Admin `<watch-login />` in `res/xml/device_admin_policies.xml`. **Zero** `CAMERA`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `INTERNET`, `BIND_ACCESSIBILITY_SERVICE`, `force-lock`, or `wipe-data`.
- **Honest Indonesian Copy:** Neutral, factual wording (`"percobaan autentikasi gagal"`, never accusing an intruder); explicitly disclose AFU post-reboot unlock requirement, Android's 4-digit/4-dot minimum rule, and non-biometric scope across Onboarding, Dashboard, and Settings.
- **Coroutine & Error Boundary:** Repositories are main-safe `suspend fun`s (no stored `CoroutineScope` in repositories) mapping `SQLiteException`/`IOException`/`SecurityException` to `DataError`. UseCases return `Result<T>` via cancellation-safe `suspendRunCatching`. `XGuardDeviceAdminReceiver` uses `goAsync()` + `withTimeout` + `finally { pendingResult.finish() }`.
- **UI & Accessibility:** Monochrome Material 3 Light/Dark themes in `ui/theme/` (no hardcoded `Color(0x...)` outside `ui/theme/`), no Material 2 imports, `8.dp` spacing grid, `>=48.dp` touch targets, `semantics { heading() }` on section headers, `semantics(mergeDescendants = true)` on composite list rows.
- **Shell Note:** Windows PowerShell 5.1 — chain commands with `;` instead of `&&` and invoke `.\gradlew.bat`.

---

## Review Focus

The five highest-risk failure modes implied by the spec, each pinned by an explicit test in its owning task:

1. **`DevicePolicyManager.currentFailedPasswordAttempts` returning `0` or throwing `SecurityException` mid-broadcast** → Falls back cleanly to `sessionFailedAttempts + 1` on `0` or recovers safely on `SecurityException`, while always finishing `PendingResult` (pinned in **Task 5**: `HandleFailedAuthAttemptUseCaseTest` & `XGuardDeviceAdminReceiverTest`).
2. **Notification permission revoked or `NotificationManager` throwing `SecurityException` during an alarm** → Write-first Room insertion preserves the `IntrusionEvent` with `AlarmStatus.PERMISSION_DENIED` or `AlarmStatus.FAILED`, and `ResolveProtectionStateUseCase` transitions to `AttentionRequired(NOTIFICATION_PERMISSION_DENIED)` on `ON_RESUME` (pinned in **Task 4** & **Task 5**).
3. **Path traversal (`../`) or missing file on disk during evidence cleanup** → `EvidenceStorageManager.deleteFileSafely` enforces canonical-path containment inside `filesDir/evidence/` and treats missing files idempotently so Room deletion still completes (pinned in **Task 2** & **Task 6**).
4. **Normal everyday `onPasswordSucceeded` with zero prior failures** → Resets session counters and updates `lastAuthSuccessAt` without erroneously stamping `unlockedAfterTimestamp` onto older historical events from prior sessions (pinned in **Task 2** & **Task 5**).
5. **Local-timezone midnight boundaries & Material 3 `DateRangePicker` UTC-midnight dates** → `DateFilterRangeResolver` converts `Today` and `CustomRange` to local-zone `00:00:00.000..23:59:59.999` and normalizes swapped start/end timestamps (pinned in **Task 6**: `DateFilterRangeResolverTest`).

---

## File Structure Overview

- **Build & Manifest:** `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/device_admin_policies.xml`, `app/src/main/res/values/strings.xml`
- **Core (`com.xguard.app.core.*`):** `common/`, `datastore/`, `notifications/`
- **Data (`com.xguard.app.data.*`):** `local/{entity,dao,database}/`, `storage/`, `repository/`
- **Domain (`com.xguard.app.domain.*`):** `model/`, `repository/`, `usecase/`
- **Services & Workers (`com.xguard.app.service.*`, `worker.*`):** `service/admin/`, `service/alarm/`, `worker/maintenance/`
- **UI & App Shell (`com.xguard.app.*`):** `ui/theme/`, `feature/{permissions,onboarding,dashboard,history,event_detail,settings}/`, `navigation/`, `XGuardContainer.kt`, `XGuardApplication.kt`, `MainActivity.kt`

---

### Task 1: Gradle Project Scaffold, Core Primitives & Domain Models

**Files:**
- Create: `gradle/wrapper/gradle-wrapper.properties`, `gradle/wrapper/gradle-wrapper.jar`, `gradlew`, `gradlew.bat` (generated via `gradle wrapper --gradle-version 8.13`)
- Create: `.gitignore`, `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `app/build.gradle.kts`
- Create: `app/src/main/AndroidManifest.xml`, `app/src/main/res/values/strings.xml`
- Create: `app/src/main/java/com/xguard/app/core/common/Clock.kt`
- Create: `app/src/main/java/com/xguard/app/core/common/DispatchersProvider.kt`
- Create: `app/src/main/java/com/xguard/app/core/common/DataError.kt`
- Create: `app/src/main/java/com/xguard/app/core/common/SuspendRunCatching.kt`
- Create: `app/src/main/java/com/xguard/app/domain/model/EventStatuses.kt`
- Create: `app/src/main/java/com/xguard/app/domain/model/EvidenceFile.kt`
- Create: `app/src/main/java/com/xguard/app/domain/model/IntrusionEvent.kt`
- Create: `app/src/main/java/com/xguard/app/domain/model/SecuritySettings.kt`
- Create: `app/src/main/java/com/xguard/app/domain/model/ProtectionState.kt`
- Create: `app/src/main/java/com/xguard/app/domain/model/DateFilter.kt`
- Test: `app/src/test/java/com/xguard/app/core/common/SuspendRunCatchingTest.kt`
- Test: `app/src/test/java/com/xguard/app/domain/model/SecuritySettingsTest.kt`

**Interfaces:**
- Consumes: None (project root)
- Produces:
  - `interface Clock { fun nowMillis(): Long }` and `object SystemClock : Clock`
  - `interface DispatchersProvider { val io: CoroutineDispatcher; val default: CoroutineDispatcher; val main: CoroutineDispatcher }` and `object DefaultDispatchersProvider : DispatchersProvider`
  - `sealed class DataError(message: String, cause: Throwable? = null) : Exception(message, cause)` with `Local(cause)`, `PermissionDenied(val permission: String)`, `UnsupportedDevice(val reason: String)`
  - `suspend inline fun <R> suspendRunCatching(block: () -> R): Result<R>`
  - `enum class PhotoStatus { NOT_ENABLED, UNAVAILABLE, CAPTURED, FAILED }`
  - `enum class AlarmStatus { TRIGGERED, DISABLED, PERMISSION_DENIED, FAILED }`
  - `enum class EmailStatus { NOT_CONFIGURED, PENDING, SENT, FAILED }`
  - `data class IntrusionEvent(val id: String, val timestamp: Long, val failedAttempts: Int, val unlockedAfterTimestamp: Long? = null, val latitude: Double? = null, val longitude: Double? = null, val locationAccuracy: Float? = null, val locationTimestamp: Long? = null, val locationSource: String? = null, val photoPath: String? = null, val photoStatus: PhotoStatus = PhotoStatus.NOT_ENABLED, val alarmStatus: AlarmStatus, val emailStatus: EmailStatus = EmailStatus.NOT_CONFIGURED)`
  - `data class EvidenceFile(val id: String, val eventId: String, val filePath: String, val mimeType: String, val fileSize: Long, val createdAt: Long)`
  - `data class SecuritySettings(...)` with `companion object { val ALLOWED_RETENTION_DAYS = setOf(7, 30, 90); const val MIN_THRESHOLD = 1; const val MAX_THRESHOLD = 10; fun normalizeThreshold(value: Int): Int; fun normalizeRetentionDays(days: Int): Int }`
  - `enum class ProtectionIssue { DEVICE_ADMIN_UNSUPPORTED, DEVICE_ADMIN_INACTIVE, LOCK_SCREEN_NOT_SECURE, NOTIFICATION_PERMISSION_DENIED }`
  - `sealed interface ProtectionState { data object Disabled : ProtectionState; data object Armed : ProtectionState; data class AttentionRequired(val issues: List<ProtectionIssue>) : ProtectionState }`
  - `sealed interface DateFilter { data object All : DateFilter; data object Today : DateFilter; data object Last7Days : DateFilter; data object Last30Days : DateFilter; data class CustomRange(val startMillis: Long, val endMillis: Long) : DateFilter }`

- [ ] **Step 1: Initialize Gradle wrapper and build configuration files**
  Run `gradle wrapper --gradle-version 8.13`, create `.gitignore` (ignoring `.gradle/`, `build/`, `app/build/`, `.idea/`, `local.properties`, `*.keystore`), `gradle.properties` (`org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8`, `android.useAndroidX=true`, `kotlin.code.style=official`, `android.nonTransitiveRClass=true`), `settings.gradle.kts`, `gradle/libs.versions.toml` (with the exact Pinned Version Matrix), root `build.gradle.kts`, `app/build.gradle.kts` (`namespace = "com.xguard.app"`, `compileSdk = 36`, `minSdk = 26`, `targetSdk = 35`, Java/Kotlin 21, `ksp { arg("room.schemaLocation", "$projectDir/schemas") }`, `testOptions.unitTests.isIncludeAndroidResources = true`, `debugImplementation(libs.androidx.compose.ui.test.manifest)`), minimal `app/src/main/AndroidManifest.xml`, and initial `app/src/main/res/values/strings.xml` with `app_name = X-Guard`.

- [ ] **Step 2: Write the failing unit tests**
  Create `SuspendRunCatchingTest.kt` and `SecuritySettingsTest.kt`:
  ```kotlin
  // SuspendRunCatchingTest.kt
  class SuspendRunCatchingTest {
      @Test fun `rethrows CancellationException without wrapping`() = runTest {
          var rethrown = false
          try {
              suspendRunCatching { throw CancellationException("cancelled") }
          } catch (_: CancellationException) {
              rethrown = true
          }
          assertTrue(rethrown)
      }

      @Test fun `wraps non-cancellation exceptions in Result failure`() = runTest {
          val result = suspendRunCatching<Int> { throw IllegalStateException("boom") }
          assertTrue(result.isFailure)
          assertTrue(result.exceptionOrNull() is IllegalStateException)
      }
  }

  // SecuritySettingsTest.kt
  class SecuritySettingsTest {
      @Test fun `normalizeThreshold clamps values between 1 and 10`() {
          assertEquals(1, SecuritySettings.normalizeThreshold(0))
          assertEquals(1, SecuritySettings.normalizeThreshold(-5))
          assertEquals(5, SecuritySettings.normalizeThreshold(5))
          assertEquals(10, SecuritySettings.normalizeThreshold(42))
      }

      @Test fun `normalizeRetentionDays keeps 7 30 90 and defaults invalid values to 30`() {
          assertEquals(7, SecuritySettings.normalizeRetentionDays(7))
          assertEquals(30, SecuritySettings.normalizeRetentionDays(30))
          assertEquals(90, SecuritySettings.normalizeRetentionDays(90))
          assertEquals(30, SecuritySettings.normalizeRetentionDays(14))
      }
  }
  ```

- [ ] **Step 3: Run tests to verify they fail**
  Run: `.\gradlew.bat :app:testDebugUnitTest`
  Expected: FAIL to compile because `SuspendRunCatching` and `SecuritySettings` do not exist yet.

- [ ] **Step 4: Implement `core/common/*` and `domain/model/*`**
  Implement `Clock.kt`, `DispatchersProvider.kt`, `DataError.kt`, `SuspendRunCatching.kt`, `EventStatuses.kt`, `EvidenceFile.kt`, `IntrusionEvent.kt`, `SecuritySettings.kt`, `ProtectionState.kt`, and `DateFilter.kt` matching the **Interfaces** block above (`SecuritySettings` defaults: `onboardingCompleted = false`, `protectionEnabled = false`, `attemptThreshold = 3`, `alarmEnabled = true`, `alarmSoundUri = null`, `alarmChannelVersion = 1`, `retentionDays = 30`, `sessionFailedAttempts = 0`, `sessionStartedAt = null`, `lastAuthSuccessAt = null`).

- [ ] **Step 5: Run tests to verify they pass**
  Run: `.\gradlew.bat :app:testDebugUnitTest`
  Expected: PASS (4 unit tests pass).

- [ ] **Step 6: Commit**
  ```powershell
  git add .gitignore gradle.properties settings.gradle.kts build.gradle.kts gradle/ gradlew gradlew.bat app/build.gradle.kts app/src/
  git commit -m "chore: scaffold X-Guard Android project, core primitives, and domain models"
  ```

---

### Task 2: Room Database (`xguard.db`), Safe Evidence Storage & Intrusion Repository

**Files:**
- Create: `app/src/main/java/com/xguard/app/data/local/entity/IntrusionEventEntity.kt`
- Create: `app/src/main/java/com/xguard/app/data/local/entity/EvidenceFileEntity.kt`
- Create: `app/src/main/java/com/xguard/app/data/local/dao/IntrusionEventDao.kt`
- Create: `app/src/main/java/com/xguard/app/data/local/dao/EvidenceFileDao.kt`
- Create: `app/src/main/java/com/xguard/app/data/local/database/XGuardDatabase.kt`
- Create: `app/src/main/java/com/xguard/app/data/storage/EvidenceStorageManager.kt`
- Create: `app/src/main/java/com/xguard/app/domain/repository/IntrusionRepository.kt`
- Create: `app/src/main/java/com/xguard/app/data/repository/IntrusionRepositoryImpl.kt`
- Test: `app/src/test/java/com/xguard/app/data/local/XGuardDatabaseTest.kt`
- Test: `app/src/test/java/com/xguard/app/data/storage/EvidenceStorageManagerTest.kt`
- Test: `app/src/test/java/com/xguard/app/data/repository/IntrusionRepositoryImplTest.kt`

**Interfaces:**
- Consumes: `DispatchersProvider`, `DataError`, `IntrusionEvent`, `EvidenceFile`, `PhotoStatus`, `AlarmStatus`, `EmailStatus`
- Produces:
  - `@Database(entities = [IntrusionEventEntity::class, EvidenceFileEntity::class], version = 1, exportSchema = true) abstract class XGuardDatabase : RoomDatabase()` (DB file name constant `DATABASE_NAME = "xguard.db"`).
  - `EvidenceStorageManager(filesDir: File)` with:
    - `val evidenceDir: File` (`File(filesDir, "evidence")`)
    - `fun ensureDirectories()` (creates `evidence/photos` and `evidence/exports`)
    - `fun deleteFileSafely(filePath: String): Boolean` (canonical path check inside `evidenceDir`; missing file returns `true`; outside path throws `SecurityException` or returns `false` — specify: throws `IllegalArgumentException` / `SecurityException`? Specify cleanly: returns `false` on path traversal outside `evidenceDir`, returns `true` if deleted or file does not exist)
    - `fun clearAllEvidence(): Boolean` (recursively deletes contents of `evidenceDir` and re-creates empty structure)
  - `interface IntrusionRepository`:
    - `fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEvent>>`
    - `fun observeEventCount(): Flow<Int>`
    - `fun observeLatestEvent(): Flow<IntrusionEvent?>`
    - `fun observeEventById(id: String): Flow<IntrusionEvent?>`
    - `suspend fun insertEvent(event: IntrusionEvent): Result<Unit>`
    - `suspend fun updateAlarmStatus(id: String, alarmStatus: AlarmStatus): Result<Unit>`
    - `suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long): Result<Unit>`
    - `suspend fun getEvidenceFilesForEvent(eventId: String): Result<List<EvidenceFile>>`
    - `suspend fun deleteEvent(id: String): Result<Unit>`
    - `suspend fun deleteExpiredEvents(cutoffMillis: Long): Result<Int>`
    - `suspend fun deleteAllEvents(): Result<Unit>`

- [ ] **Step 1: Write the failing tests**
  Create `XGuardDatabaseTest.kt` (Robolectric `@RunWith(AndroidJUnit4::class)`, `@Config(sdk = [34])`, in-memory Room DB with `allowMainThreadQueries()`), `EvidenceStorageManagerTest.kt` (with `@Rule @JvmField val tempFolder = TemporaryFolder()`), and `IntrusionRepositoryImplTest.kt`:
  - `XGuardDatabaseTest`:
    - `insert and observeEventsBetween returns descending order and respects bounds`
    - `deleting intrusion event cascades to evidence_files rows`
    - `markSessionEventsUnlocked updates only events at or after sinceTimestamp with null unlockedAfterTimestamp` (pins Review Focus #4 at DAO level)
  - `EvidenceStorageManagerTest`:
    - `deleteFileSafely deletes file inside evidenceDir and ignores missing file` (pins Review Focus #3)
    - `deleteFileSafely rejects path traversal outside evidenceDir` (writes `outside.txt` in `filesDir`, passes `"../outside.txt"` or `outsideFile.absolutePath`, asserts `false` and `outsideFile.exists() == true`)
  - `IntrusionRepositoryImplTest`:
    - `insertEvent maps SQLiteException to Result failure with DataError Local`
    - `deleteEvent removes valid physical evidence files before deleting event row`

- [ ] **Step 2: Run tests to verify they fail**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.data.*"`
  Expected: FAIL to compile because Room entities, DAOs, database, storage manager, and repository do not exist.

- [ ] **Step 3: Implement Room entities, DAOs, `XGuardDatabase`, `EvidenceStorageManager`, and `IntrusionRepositoryImpl`**
  - `IntrusionEventDao` queries use `:startMillis IS NULL OR timestamp >= :startMillis` and `:endMillis IS NULL OR timestamp <= :endMillis`, `ORDER BY timestamp DESC`.
  - `IntrusionEventDao.markSessionEventsUnlocked`: `UPDATE intrusion_events SET unlockedAfterTimestamp = :unlockedAt WHERE timestamp >= :sinceTimestamp AND unlockedAfterTimestamp IS NULL`.
  - `IntrusionRepositoryImpl` switches to `dispatchers.io`, maps `SQLiteException`/`IOException` to `DataError.Local`, and uses `EvidenceStorageManager` during `deleteEvent`, `deleteExpiredEvents`, and `deleteAllEvents`.

- [ ] **Step 4: Run tests to verify they pass**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.data.*"`
  Expected: PASS; verify `app/schemas/com.xguard.app.data.local.database.XGuardDatabase/1.json` is generated by KSP.

- [ ] **Step 5: Commit**
  ```powershell
  git add app/src/main/java/com/xguard/app/data/ app/src/main/java/com/xguard/app/domain/repository/IntrusionRepository.kt app/src/test/java/com/xguard/app/data/ app/schemas/
  git commit -m "feat: add Room database, safe evidence storage, and intrusion repository"
  ```

---

### Task 3: Preferences DataStore (`xguard_settings.preferences_pb`) & Settings Repository

**Files:**
- Create: `app/src/main/java/com/xguard/app/core/datastore/PreferencesKeys.kt`
- Create: `app/src/main/java/com/xguard/app/core/datastore/SettingsDataStoreFactory.kt`
- Create: `app/src/main/java/com/xguard/app/domain/repository/SettingsRepository.kt`
- Create: `app/src/main/java/com/xguard/app/data/repository/SettingsRepositoryImpl.kt`
- Test: `app/src/test/java/com/xguard/app/data/repository/SettingsRepositoryImplTest.kt`

**Interfaces:**
- Consumes: `DispatchersProvider`, `DataError`, `SecuritySettings`
- Produces:
  - `SettingsDataStoreFactory.create(context: Context, scope: CoroutineScope): DataStore<Preferences>` using file `"xguard_settings.preferences_pb"`
  - `interface SettingsRepository`:
    - `val settings: Flow<SecuritySettings>`
    - `suspend fun getCurrentSettings(): Result<SecuritySettings>`
    - `suspend fun setOnboardingCompleted(completed: Boolean): Result<Unit>`
    - `suspend fun setProtectionEnabled(enabled: Boolean): Result<Unit>`
    - `suspend fun setAttemptThreshold(threshold: Int): Result<Unit>`
    - `suspend fun setAlarmEnabled(enabled: Boolean): Result<Unit>`
    - `suspend fun updateAlarmSound(soundUri: String?): Result<Int>` *(increments `alarm_channel_version` and returns new version)*
    - `suspend fun setRetentionDays(days: Int): Result<Unit>`
    - `suspend fun recordSessionFailedAttempt(attemptCount: Int, timestamp: Long): Result<Unit>` *(sets `session_failed_attempts = attemptCount` and writes `session_started_at = timestamp` only if currently null)*
    - `suspend fun clearFailedSession(succeededAt: Long): Result<Unit>` *(sets `session_failed_attempts = 0`, removes `session_started_at`, sets `last_auth_success_at = succeededAt`)*
    - `suspend fun resetAll(): Result<Unit>` *(calls `prefs.clear()`)*

- [ ] **Step 1: Write the failing test `SettingsRepositoryImplTest.kt`**
  Write tests covering:
  - `emits default SecuritySettings when DataStore is empty`
  - `setAttemptThreshold clamps input and setRetentionDays normalizes to 7 30 90`
  - `updateAlarmSound updates URI and increments alarmChannelVersion`
  - `recordSessionFailedAttempt keeps original sessionStartedAt across multiple failures and clearFailedSession clears both`
  - `resetAll clears preferences back to defaults`
  - `recovers from IOException with default settings but rethrows non-IOException` (using a fake `DataStore<Preferences>` throwing `IOException` vs `IllegalStateException`)

- [ ] **Step 2: Run test to verify it fails**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.data.repository.SettingsRepositoryImplTest"`
  Expected: FAIL to compile.

- [ ] **Step 3: Implement `PreferencesKeys`, `SettingsDataStoreFactory`, `SettingsRepository`, and `SettingsRepositoryImpl`**
  Ensure `.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }` is applied on `dataStore.data`, and wrap DataStore `edit { ... }` calls inside `withContext(dispatchers.io)` mapping `IOException` to `DataError.Local`.

- [ ] **Step 4: Run test to verify it passes**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.data.repository.SettingsRepositoryImplTest"`
  Expected: PASS.

- [ ] **Step 5: Commit**
  ```powershell
  git add app/src/main/java/com/xguard/app/core/datastore/ app/src/main/java/com/xguard/app/domain/repository/SettingsRepository.kt app/src/main/java/com/xguard/app/data/repository/SettingsRepositoryImpl.kt app/src/test/java/com/xguard/app/data/repository/SettingsRepositoryImplTest.kt
  git commit -m "feat: add Preferences DataStore and SettingsRepository"
  ```

---

### Task 4: Device Readiness, Notification Channel/Alarm Service & Protection State Use Cases

**Files:**
- Create: `app/src/main/java/com/xguard/app/service/admin/DeviceAdminController.kt`
- Create: `app/src/main/java/com/xguard/app/service/admin/AndroidDeviceAdminController.kt`
- Create: `app/src/main/java/com/xguard/app/core/notifications/NotificationPermissionChecker.kt`
- Create: `app/src/main/java/com/xguard/app/core/notifications/NotificationChannelManager.kt`
- Create: `app/src/main/java/com/xguard/app/service/alarm/SecurityAlarmService.kt`
- Create: `app/src/main/java/com/xguard/app/service/alarm/AndroidSecurityAlarmService.kt`
- Create: `app/src/main/java/com/xguard/app/domain/usecase/ResolveProtectionStateUseCase.kt`
- Create: `app/src/main/java/com/xguard/app/domain/usecase/TestSecurityAlarmUseCase.kt`
- Test: `app/src/test/java/com/xguard/app/core/notifications/NotificationChannelManagerTest.kt`
- Test: `app/src/test/java/com/xguard/app/domain/usecase/ResolveProtectionStateUseCaseTest.kt`
- Test: `app/src/test/java/com/xguard/app/domain/usecase/TestSecurityAlarmUseCaseTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository`, `SecuritySettings`, `ProtectionState`, `ProtectionIssue`, `DataError`, `Clock`
- Produces:
  - `interface DeviceAdminController { fun isDeviceAdminSupported(): Boolean; fun isDeviceAdminActive(): Boolean; fun isLockScreenSecure(): Boolean; fun getCurrentFailedPasswordAttempts(): Int; fun createActivateAdminIntent(explanation: CharSequence): Intent; fun removeActiveAdmin(): Boolean }`
  - `interface NotificationPermissionChecker { fun canPostNotifications(): Boolean }`
  - `class NotificationChannelManager(context: Context)` with `fun channelIdFor(version: Int): String` (`"xguard_security_alarm_v$version"`), `fun ensureChannel(version: Int, soundUri: String?): String`, `fun deletePreviousChannels(currentVersion: Int)`
  - `interface SecurityAlarmService { fun triggerSecurityAlarm(eventId: String, failedAttempts: Int, settings: SecuritySettings): Result<Unit>; fun triggerTestAlarm(settings: SecuritySettings): Result<Unit>; fun cancelAllAlarms() }` (constants: `EXTRA_EVENT_ID = "extra_event_id"`, `TEST_ALARM_NOTIFICATION_ID = 9001`)
  - `class ResolveProtectionStateUseCase(adminController: DeviceAdminController, notificationPermissionChecker: NotificationPermissionChecker)` with `operator fun invoke(settings: SecuritySettings): ProtectionState`
  - `class TestSecurityAlarmUseCase(settingsRepository: SettingsRepository, notificationPermissionChecker: NotificationPermissionChecker, securityAlarmService: SecurityAlarmService)` with `suspend operator fun invoke(): Result<Unit>`

- [ ] **Step 1: Write the failing tests**
  - `ResolveProtectionStateUseCaseTest`: tests `Disabled` when `protectionEnabled = false`; `Armed` when all checks pass; `Armed` when `alarmEnabled = false` and notification permission is denied; `AttentionRequired` ordering (`DEVICE_ADMIN_UNSUPPORTED`, `DEVICE_ADMIN_INACTIVE`, `LOCK_SCREEN_NOT_SECURE`, `NOTIFICATION_PERMISSION_DENIED`) when `alarmEnabled = true` (pins Review Focus #2 readiness state).
  - `NotificationChannelManagerTest` (Robolectric `@Config(sdk = [34])`): verifies `ensureChannel(1, null)` creates `xguard_security_alarm_v1` with `IMPORTANCE_HIGH`, and calling `ensureChannel(2, "content://settings/system/notification_sound")` + `deletePreviousChannels(2)` creates `xguard_security_alarm_v2` and removes `v1`.
  - `TestSecurityAlarmUseCaseTest`: returns `Result.failure(DataError.PermissionDenied)` when `canPostNotifications()` is `false`; returns `Result.success(Unit)` and invokes `triggerTestAlarm` when allowed without touching any `IntrusionRepository`.

- [ ] **Step 2: Run tests to verify they fail**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.domain.usecase.*Protection*" --tests "com.xguard.app.domain.usecase.TestSecurityAlarmUseCaseTest" --tests "com.xguard.app.core.notifications.*"`
  Expected: FAIL to compile.

- [ ] **Step 3: Implement `DeviceAdminController`, `NotificationPermissionChecker`, `NotificationChannelManager`, `SecurityAlarmService`, and both UseCases**
  - `AndroidDeviceAdminController` catches `SecurityException` in `getCurrentFailedPasswordAttempts()` and returns `0` so callers trigger the safe fallback. `removeActiveAdmin()` calls `dpm.removeActiveAdmin(adminComponent)` only if `isAdminActive` is true and returns `true`/`false`.
  - `AndroidSecurityAlarmService` creates the versioned channel via `NotificationChannelManager`, attaches `PendingIntent` targeting `MainActivity` with `EXTRA_EVENT_ID`, sets `VISIBILITY_PRIVATE` + public notification `"Peringatan Keamanan X-Guard"`, and catches `SecurityException` returning `Result.failure(DataError.PermissionDenied(...))`.

- [ ] **Step 4: Run tests to verify they pass**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.domain.usecase.*Protection*" --tests "com.xguard.app.domain.usecase.TestSecurityAlarmUseCaseTest" --tests "com.xguard.app.core.notifications.*"`
  Expected: PASS.

- [ ] **Step 5: Commit**
  ```powershell
  git add app/src/main/java/com/xguard/app/core/notifications/ app/src/main/java/com/xguard/app/service/ app/src/main/java/com/xguard/app/domain/usecase/ResolveProtectionStateUseCase.kt app/src/main/java/com/xguard/app/domain/usecase/TestSecurityAlarmUseCase.kt app/src/test/
  git commit -m "feat: add DeviceAdmin controller, versioned notification alarm service, and readiness check"
  ```

---

### Task 5: Lockscreen Authentication Monitoring (`WATCH_LOGIN`) & Break-in Detection

**Files:**
- Create: `app/src/main/java/com/xguard/app/domain/usecase/HandleFailedAuthAttemptUseCase.kt`
- Create: `app/src/main/java/com/xguard/app/domain/usecase/HandleSucceededAuthUseCase.kt`
- Create: `app/src/main/java/com/xguard/app/service/admin/XGuardDeviceAdminReceiver.kt`
- Create: `app/src/main/res/xml/device_admin_policies.xml`
- Modify: `app/src/main/AndroidManifest.xml` (register `XGuardDeviceAdminReceiver`)
- Test: `app/src/test/java/com/xguard/app/domain/usecase/HandleFailedAuthAttemptUseCaseTest.kt`
- Test: `app/src/test/java/com/xguard/app/domain/usecase/HandleSucceededAuthUseCaseTest.kt`
- Test: `app/src/test/java/com/xguard/app/service/admin/XGuardDeviceAdminReceiverTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository`, `IntrusionRepository`, `DeviceAdminController`, `NotificationPermissionChecker`, `SecurityAlarmService`, `Clock`, `DispatchersProvider`
- Produces:
  - `class HandleFailedAuthAttemptUseCase(...)` with `suspend operator fun invoke(): Result<IntrusionEvent?>`
  - `class HandleSucceededAuthUseCase(...)` with `suspend operator fun invoke(): Result<Unit>`
  - `class XGuardDeviceAdminReceiver : DeviceAdminReceiver()` delegating `onPasswordFailed` and `onPasswordSucceeded` via `goAsync()` + `withTimeout(8_000L)` / `withTimeout(5_000L)` + `finally { pendingResult.finish() }`

- [ ] **Step 1: Write the failing tests**
  - `HandleFailedAuthAttemptUseCaseTest` covering:
    1. `ignores attempt completely when protectionEnabled is false`
    2. `records session count and sessionStartedAt without inserting event when below threshold`
    3. `inserts event write-first and triggers alarm updating AlarmStatus to TRIGGERED when threshold reached`
    4. `falls back to sessionFailedAttempts + 1 when DevicePolicyManager returns 0 or throws SecurityException` (pins Review Focus #1)
    5. `still persists event with AlarmStatus DISABLED when alarmEnabled is false`
    6. `still persists event with AlarmStatus PERMISSION_DENIED when notification permission is missing` (pins Review Focus #2)
    7. `still persists event with AlarmStatus FAILED when SecurityAlarmService fails` (pins Review Focus #2)
  - `HandleSucceededAuthUseCaseTest` covering:
    1. `marks session events unlocked and clears session when sessionFailedAttempts > 0`
    2. `does not call markSessionEventsUnlocked on everyday unlock when sessionFailedAttempts == 0` (pins Review Focus #4)
  - `XGuardDeviceAdminReceiverTest` (Robolectric `@Config(sdk = [34])`): invokes `onPasswordFailed` and `onPasswordSucceeded` against a test `XGuardContainerProvider` / Application stub and verifies `goAsync()` completes cleanly.

- [ ] **Step 2: Run tests to verify they fail**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.domain.usecase.Handle*Auth*" --tests "com.xguard.app.service.admin.*"`
  Expected: FAIL to compile.

- [ ] **Step 3: Implement `HandleFailedAuthAttemptUseCase`, `HandleSucceededAuthUseCase`, `XGuardDeviceAdminReceiver`, `device_admin_policies.xml`, and Manifest registration**
  - `res/xml/device_admin_policies.xml` contains strictly `<watch-login />`.
  - `AndroidManifest.xml` registers `<receiver android:name=".service.admin.XGuardDeviceAdminReceiver" android:permission="android.permission.BIND_DEVICE_ADMIN" android:exported="true">` with `android.app.action.DEVICE_ADMIN_ENABLED` and `<meta-data android:name="android.app.device_admin" android:resource="@xml/device_admin_policies" />` (explicitly NO `android:directBootAware`).
  - `XGuardDeviceAdminReceiver` retrieves dependencies through a clean interface `XGuardContainerProvider` implemented by `XGuardApplication` (and test doubles in Robolectric), keeping receiver code 100% testable before Task 7 wires the full UI app.

- [ ] **Step 4: Run tests to verify they pass**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.domain.usecase.Handle*Auth*" --tests "com.xguard.app.service.admin.*"`
  Expected: PASS.

- [ ] **Step 5: Commit**
  ```powershell
  git add app/src/main/res/xml/device_admin_policies.xml app/src/main/AndroidManifest.xml app/src/main/java/com/xguard/app/domain/usecase/Handle*Auth*.kt app/src/main/java/com/xguard/app/service/admin/XGuardDeviceAdminReceiver.kt app/src/test/
  git commit -m "feat: add WATCH_LOGIN authentication receiver and break-in detection use cases"
  ```

---

### Task 6: History Date Filtering, Deletion, Full Reset & WorkManager Retention

**Files:**
- Create: `app/src/main/java/com/xguard/app/domain/usecase/DateFilterRangeResolver.kt`
- Create: `app/src/main/java/com/xguard/app/domain/usecase/GetHistoryUseCase.kt`
- Create: `app/src/main/java/com/xguard/app/domain/usecase/DeleteEventUseCase.kt`
- Create: `app/src/main/java/com/xguard/app/domain/usecase/DeleteAllDataUseCase.kt`
- Create: `app/src/main/java/com/xguard/app/domain/usecase/RunRetentionCleanupUseCase.kt`
- Create: `app/src/main/java/com/xguard/app/worker/maintenance/RetentionCleanupWorker.kt`
- Create: `app/src/main/java/com/xguard/app/worker/maintenance/RetentionScheduler.kt`
- Create: `app/src/main/java/com/xguard/app/worker/maintenance/XGuardWorkerFactory.kt`
- Test: `app/src/test/java/com/xguard/app/domain/usecase/DateFilterRangeResolverTest.kt`
- Test: `app/src/test/java/com/xguard/app/domain/usecase/DeleteAndRetentionUseCasesTest.kt`
- Test: `app/src/test/java/com/xguard/app/worker/maintenance/RetentionCleanupWorkerTest.kt`

**Interfaces:**
- Consumes: `IntrusionRepository`, `SettingsRepository`, `DeviceAdminController`, `SecurityAlarmService`, `Clock`
- Produces:
  - `data class TimeRange(val startMillis: Long?, val endMillis: Long?)`
  - `class DateFilterRangeResolver(clock: Clock, zoneId: ZoneId = ZoneId.systemDefault())` with `fun resolve(filter: DateFilter): TimeRange`
  - `class GetHistoryUseCase(intrusionRepository: IntrusionRepository, rangeResolver: DateFilterRangeResolver)` with `operator fun invoke(filter: DateFilter): Flow<List<IntrusionEvent>>`
  - `class DeleteEventUseCase(intrusionRepository: IntrusionRepository)` with `suspend operator fun invoke(eventId: String): Result<Unit>`
  - `class DeleteAllDataUseCase(intrusionRepository: IntrusionRepository, settingsRepository: SettingsRepository, securityAlarmService: SecurityAlarmService, deviceAdminController: DeviceAdminController)` with `suspend operator fun invoke(): Result<Unit>` *(deletes Room + files -> resets DataStore -> cancels notifications -> calls `deviceAdminController.removeActiveAdmin()`)*
  - `class RunRetentionCleanupUseCase(settingsRepository: SettingsRepository, intrusionRepository: IntrusionRepository, clock: Clock)` with `suspend operator fun invoke(): Result<Int>`
  - `class RetentionCleanupWorker(...) : CoroutineWorker(...)`
  - `class RetentionScheduler(workManager: WorkManager)` with `fun schedulePeriodicCleanup()` (unique `"xguard_retention_cleanup"`, 24h, `ExistingPeriodicWorkPolicy.KEEP`) and `fun triggerImmediateCleanup()`
  - `class XGuardWorkerFactory(runRetentionCleanupUseCase: RunRetentionCleanupUseCase) : WorkerFactory()`

- [ ] **Step 1: Write the failing tests**
  - `DateFilterRangeResolverTest` (using fixed `Clock` + explicit `ZoneId.of("Asia/Jakarta")`): verifies `All` returns `(null, null)`, `Today` spans local `00:00:00.000..23:59:59.999`, `Last7Days` & `Last30Days` compute exact windows, and `CustomRange` normalizes UTC-midnight / swapped endpoints into local start-of-day through end-of-day (pins Review Focus #5).
  - `DeleteAndRetentionUseCasesTest`: verifies `DeleteEventUseCase` delegates to `intrusionRepository.deleteEvent(id)`, `DeleteAllDataUseCase` clears events, resets settings, cancels alarms, AND calls `removeActiveAdmin()`, and `RunRetentionCleanupUseCase` deletes events `< now - retentionDays * 86_400_000L` while keeping `>= cutoffMillis`.
  - `RetentionCleanupWorkerTest` (Robolectric + `TestListenableWorkerBuilder` with `XGuardWorkerFactory`): returns `Result.success()` on success and `Result.retry()` when `RunRetentionCleanupUseCase` returns `Result.failure`.

- [ ] **Step 2: Run tests to verify they fail**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.domain.usecase.*" --tests "com.xguard.app.worker.*"`
  Expected: FAIL to compile.

- [ ] **Step 3: Implement use cases and `worker/maintenance/*`**
  In `DateFilterRangeResolver`, convert `CustomRange` millis using `Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()` (or local date when matching picker) — specifically: Material 3 `DateRangePicker` returns UTC midnight millis for selected calendar dates, so extract `Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()` and convert `startDate.atStartOfDay(zoneId)` to `endDate.plusDays(1).atStartOfDay(zoneId).minusNanos(1)` in `zoneId`!

- [ ] **Step 4: Run tests to verify they pass**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.domain.usecase.*" --tests "com.xguard.app.worker.*"`
  Expected: PASS.

- [ ] **Step 5: Commit**
  ```powershell
  git add app/src/main/java/com/xguard/app/domain/usecase/ app/src/main/java/com/xguard/app/worker/ app/src/test/java/com/xguard/app/domain/usecase/ app/src/test/java/com/xguard/app/worker/
  git commit -m "feat: add date range filtering, full reset with admin revocation, and retention worker"
  ```

---

### Task 7: Monochrome Material 3 Theme, App Container, Onboarding & Dashboard Screens

**Files:**
- Create: `app/src/main/java/com/xguard/app/ui/theme/Color.kt`
- Create: `app/src/main/java/com/xguard/app/ui/theme/Type.kt`
- Create: `app/src/main/java/com/xguard/app/ui/theme/Shape.kt`
- Create: `app/src/main/java/com/xguard/app/ui/theme/Theme.kt`
- Create: `app/src/main/java/com/xguard/app/ui/theme/XGuardIcons.kt`
- Create: `app/src/main/java/com/xguard/app/XGuardContainer.kt`
- Create: `app/src/main/java/com/xguard/app/XGuardApplication.kt`
- Modify: `app/src/main/AndroidManifest.xml` (set `android:name=".XGuardApplication"`)
- Create: `app/src/main/java/com/xguard/app/feature/permissions/ReadinessChecklistCard.kt`
- Create: `app/src/main/java/com/xguard/app/feature/onboarding/OnboardingUiState.kt`
- Create: `app/src/main/java/com/xguard/app/feature/onboarding/OnboardingViewModel.kt`
- Create: `app/src/main/java/com/xguard/app/feature/onboarding/OnboardingScreen.kt`
- Create: `app/src/main/java/com/xguard/app/feature/dashboard/DashboardUiState.kt`
- Create: `app/src/main/java/com/xguard/app/feature/dashboard/DashboardViewModel.kt`
- Create: `app/src/main/java/com/xguard/app/feature/dashboard/DashboardScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`
- Test: `app/src/test/java/com/xguard/app/testing/MainDispatcherRule.kt`
- Test: `app/src/test/java/com/xguard/app/feature/onboarding/OnboardingViewModelTest.kt`
- Test: `app/src/test/java/com/xguard/app/feature/dashboard/DashboardViewModelTest.kt`
- Test: `app/src/test/java/com/xguard/app/feature/dashboard/DashboardScreenTest.kt`

**Interfaces:**
- Consumes: Repositories, UseCases, `DeviceAdminController`, `NotificationPermissionChecker`, `NotificationChannelManager`, `RetentionScheduler`
- Produces:
  - `XGuardTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit)` + `LocalXGuardStatusColors` (`armed`, `attentionRequired`, `disabled`, `breakIn`)
  - `XGuardContainer(context: Context, applicationScope: CoroutineScope)` with `viewModelFactory` providers for all 5 feature ViewModels
  - `XGuardApplication : Application(), Configuration.Provider, XGuardContainerProvider`
  - `OnboardingScreen(state: OnboardingUiState, onConsentChanged: (Boolean) -> Unit, onNextStep: () -> Unit, onPreviousStep: () -> Unit, onRequestDeviceAdmin: () -> Unit, onRequestNotificationPermission: () -> Unit, onTestAlarm: () -> Unit, onRefreshReadiness: () -> Unit, onCompleteOnboarding: (Boolean) -> Unit)`
  - `DashboardScreen(state: DashboardUiState, onToggleProtection: (Boolean) -> Unit, onFixIssue: (ProtectionIssue) -> Unit, onLatestEventClick: (String) -> Unit, onRefreshReadiness: () -> Unit)`

- [ ] **Step 1: Write the failing tests**
  - Create `MainDispatcherRule(val dispatcher: TestDispatcher = StandardTestDispatcher())` and ensure all ViewModel tests pass `mainRule.dispatcher` into `runTest(mainRule.dispatcher)` (avoiding the two-schedulers trap).
  - `OnboardingViewModelTest`: consent required before advancing step 1, `completeOnboarding(enableProtection = true)` writes `protectionEnabled = true` and `onboardingCompleted = true` then emits `NavigateToDashboard`.
  - `DashboardViewModelTest`: combines settings + event count + latest event + readiness into `DashboardUiState`; `refreshReadiness()` reflects revoked Device Admin as `ProtectionState.AttentionRequired`.
  - `DashboardScreenTest` (Robolectric `@RunWith(AndroidJUnit4::class)` + `createComposeRule()`): renders `Armed`, `Disabled`, `AttentionRequired` states, shows Break-in note when `latestEvent.unlockedAfterTimestamp != null`, invokes `onToggleProtection` and `onLatestEventClick` via semantics-first assertions (`onNodeWithText`, `performClick`).

- [ ] **Step 2: Run tests to verify they fail**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.feature.onboarding.*" --tests "com.xguard.app.feature.dashboard.*"`
  Expected: FAIL to compile.

- [ ] **Step 3: Implement Theme, `XGuardContainer`, `XGuardApplication`, `ReadinessChecklistCard`, Onboarding, and Dashboard**
  - `ui/theme/Color.kt` holds all hex palettes (Light `#FFFFFF`, `#F4F4F5`, `#111111`; Dark `#09090B`, `#18181B`, `#FAFAFA`; status colors). Screens consume only `MaterialTheme.colorScheme` and `LocalXGuardStatusColors.current`.
  - `OnboardingScreen` & `DashboardScreen` call `LifecycleResumeEffect(Unit) { onRefreshReadiness(); onPauseOrDispose {} }` and include concise Indonesian disclosures for AFU post-reboot unlock, 4-digit/4-dot rule, and non-biometric scope.
  - Ensure all section headers carry `Modifier.semantics { heading() }`, composite cards use `semantics(mergeDescendants = true)`, and interactive controls meet `48.dp` min touch target.

- [ ] **Step 4: Run tests to verify they pass**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.feature.onboarding.*" --tests "com.xguard.app.feature.dashboard.*"`
  Expected: PASS.

- [ ] **Step 5: Commit**
  ```powershell
  git add app/src/main/java/com/xguard/app/ui/ app/src/main/java/com/xguard/app/XGuardContainer.kt app/src/main/java/com/xguard/app/XGuardApplication.kt app/src/main/java/com/xguard/app/feature/permissions/ app/src/main/java/com/xguard/app/feature/onboarding/ app/src/main/java/com/xguard/app/feature/dashboard/ app/src/main/AndroidManifest.xml app/src/main/res/values/strings.xml app/src/test/
  git commit -m "feat: add monochrome M3 theme, app container, onboarding, and dashboard"
  ```

---

### Task 8: History, Event Detail & Settings Screens

**Files:**
- Create: `app/src/main/java/com/xguard/app/feature/history/{HistoryUiState.kt, HistoryViewModel.kt, HistoryScreen.kt}`
- Create: `app/src/main/java/com/xguard/app/feature/event_detail/{EventDetailUiState.kt, EventDetailViewModel.kt, EventDetailScreen.kt}`
- Create: `app/src/main/java/com/xguard/app/feature/settings/{SettingsUiState.kt, SettingsViewModel.kt, SettingsScreen.kt}`
- Modify: `app/src/main/java/com/xguard/app/XGuardContainer.kt` (wire ViewModel factories for History, EventDetail, Settings)
- Modify: `app/src/main/res/values/strings.xml`
- Test: `app/src/test/java/com/xguard/app/feature/history/{HistoryViewModelTest.kt, HistoryScreenTest.kt}`
- Test: `app/src/test/java/com/xguard/app/feature/event_detail/{EventDetailViewModelTest.kt, EventDetailScreenTest.kt}`
- Test: `app/src/test/java/com/xguard/app/feature/settings/{SettingsViewModelTest.kt, SettingsScreenTest.kt}`

**Interfaces:**
- Consumes: `GetHistoryUseCase`, `IntrusionRepository`, `DeleteEventUseCase`, `DeleteAllDataUseCase`, `SettingsRepository`, `TestSecurityAlarmUseCase`, `NotificationChannelManager`, `RetentionScheduler`, `DeviceAdminController`, `NotificationPermissionChecker`
- Produces:
  - `HistoryScreen(state: HistoryUiState, onSelectFilter: (DateFilter) -> Unit, onEventClick: (String) -> Unit)`
  - `EventDetailScreen(state: EventDetailUiState, onBack: () -> Unit, onDeleteConfirmed: () -> Unit)`
  - `SettingsScreen(state: SettingsUiState, onProtectionToggled: (Boolean) -> Unit, onThresholdChanged: (Int) -> Unit, onActivateDeviceAdmin: () -> Unit, onDeactivateDeviceAdmin: () -> Unit, onRetentionDaysSelected: (Int) -> Unit, onAlarmToggled: (Boolean) -> Unit, onSelectAlarmSound: () -> Unit, onTestAlarm: () -> Unit, onOpenChannelSettings: () -> Unit, onRequestNotificationPermission: () -> Unit, onDeleteAllConfirmed: () -> Unit, onRefreshReadiness: () -> Unit)`

- [ ] **Step 1: Write the failing tests**
  - `HistoryViewModelTest` & `HistoryScreenTest`: filter chip selection updates events; custom range picker callback updates filter; empty state shown cleanly; row displays Break-in indicator when `unlockedAfterTimestamp != null`.
  - `EventDetailViewModelTest` & `EventDetailScreenTest`: displays factual timestamp, failed attempt count, alarm status, Break-in unlock time (if present), P0 status placeholders for photo/location/email, and confirmation dialog invokes `onDeleteConfirmed`.
  - `SettingsViewModelTest` & `SettingsScreenTest`: lowering `retentionDays` from `90` to `7` calls `retentionScheduler.triggerImmediateCleanup()`; changing sound calls `settingsRepository.updateAlarmSound` + rotates `NotificationChannelManager`; clicking **"Nonaktifkan Device Admin (Siapkan Uninstall)"** invokes `onDeactivateDeviceAdmin`; confirming **"Hapus Semua Data"** invokes `DeleteAllDataUseCase` and emits `NavigateToOnboarding`.

- [ ] **Step 2: Run tests to verify they fail**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.feature.history.*" --tests "com.xguard.app.feature.event_detail.*" --tests "com.xguard.app.feature.settings.*"`
  Expected: FAIL to compile.

- [ ] **Step 3: Implement History, EventDetail, and Settings UIs & ViewModels**
  - `SettingsScreen` provides:
    - **Protection:** Switch Protection, Attempt Threshold stepper (`1..10`), Device Admin status + `"Nonaktifkan Device Admin (Siapkan Uninstall)"` button (with brief confirmation dialog explaining uninstall readiness), Lockscreen status, AFU & 4-digit/4-dot reminders.
    - **Evidence:** Segmented/radio selector for `7`, `30`, `90` days + P1 coming-soon rows for Camera & Location.
    - **Alerts:** Alarm switch, `RingtoneManager.ACTION_RINGTONE_PICKER` launcher, **Uji Alarm** button, `Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS` button, `POST_NOTIFICATIONS` status/request.
    - **Privacy:** Local-first summary, storage location note, and **Hapus Semua Data** destructive button with confirmation dialog explicitly warning that Device Admin will also be deactivated.

- [ ] **Step 4: Run tests to verify they pass**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.feature.history.*" --tests "com.xguard.app.feature.event_detail.*" --tests "com.xguard.app.feature.settings.*"`
  Expected: PASS.

- [ ] **Step 5: Commit**
  ```powershell
  git add app/src/main/java/com/xguard/app/feature/ app/src/main/java/com/xguard/app/XGuardContainer.kt app/src/main/res/values/strings.xml app/src/test/
  git commit -m "feat: add History, EventDetail, and Settings screens with retention and admin controls"
  ```

---

### Task 9: Navigation Graph, Notification Deep-Link `MainActivity` & Release-Readiness Verification

**Files:**
- Create: `app/src/main/java/com/xguard/app/navigation/XGuardRoutes.kt`
- Create: `app/src/main/java/com/xguard/app/navigation/TopLevelDestination.kt`
- Create: `app/src/main/java/com/xguard/app/navigation/XGuardNavHost.kt`
- Create: `app/src/main/java/com/xguard/app/MainActivity.kt`
- Modify: `app/src/main/AndroidManifest.xml` (declare `POST_NOTIFICATIONS` permission and `MainActivity` launcher with `android:launchMode="singleTop"`)
- Test: `app/src/test/java/com/xguard/app/navigation/XGuardNavigationTest.kt`

**Interfaces:**
- Consumes: `XGuardContainer`, all 5 feature screens & ViewModels, `SecurityAlarmService.EXTRA_EVENT_ID`
- Produces:
  - `object XGuardRoutes { const val ONBOARDING = "onboarding"; const val DASHBOARD = "dashboard"; const val HISTORY = "history"; const val SETTINGS = "settings"; const val EVENT_DETAIL_PATTERN = "event_detail/{eventId}"; fun eventDetail(eventId: String) = "event_detail/$eventId" }`
  - `enum class TopLevelDestination(val route: String, val labelResId: Int)` (`DASHBOARD`, `HISTORY`, `SETTINGS`)
  - `class MainActivity : ComponentActivity()` hosting `XGuardTheme` + `XGuardNavHost` + `EXTRA_EVENT_ID` deep-linking via `onCreate` and `onNewIntent`

- [ ] **Step 1: Write the failing navigation & deep-link tests**
  Write `XGuardNavigationTest.kt` (Robolectric `@RunWith(AndroidJUnit4::class)`):
  - `starts at Onboarding when onboardingCompleted is false`
  - `starts at Dashboard with bottom navigation bar when onboardingCompleted is true`
  - `tapping History and Settings bottom tabs navigates cleanly and hides bottom bar on EventDetail`
  - `launching with EXTRA_EVENT_ID deep-links directly to EventDetail`

- [ ] **Step 2: Run test to verify it fails**
  Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.xguard.app.navigation.*"`
  Expected: FAIL to compile.

- [ ] **Step 3: Implement `navigation/*`, `MainActivity.kt`, and `AndroidManifest.xml` updates**
  - Add `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />` and `<activity android:name=".MainActivity" android:exported="true" android:launchMode="singleTop">` with `MAIN` / `LAUNCHER` intent-filter to `AndroidManifest.xml`.
  - In `MainActivity`, hold `pendingEventId` state updated in `onCreate` and `onNewIntent`, and once `onboardingCompleted` is loaded as `true`, navigate to `XGuardRoutes.eventDetail(eventId)` and clear `pendingEventId` so back returns to `Dashboard`.

- [ ] **Step 4: Run full verification suite & static M3 / Privacy audit**
  Run:
  ```powershell
  .\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
  ```
  Expected: `BUILD SUCCESSFUL`, all unit + Robolectric + Compose UI tests pass, 0 `TestManifestGradleConfiguration` lint warnings, debug APK built cleanly.

  Run static M3 & privacy checks:
  ```powershell
  Select-String -Path (Get-ChildItem -Path app/src/main/java -Recurse -Filter *.kt | Where-Object { $_.FullName -notmatch '\\ui\\theme\\' }).FullName -Pattern 'Color\(0x'
  Select-String -Path (Get-ChildItem -Path app/src/main/java -Recurse -Filter *.kt).FullName -Pattern 'import androidx\.compose\.material\.'
  Select-String -Path app/src/main/AndroidManifest.xml -Pattern 'CAMERA|ACCESS_FINE_LOCATION|ACCESS_COARSE_LOCATION|BIND_ACCESSIBILITY_SERVICE|directBootAware|force-lock|wipe-data'
  ```
  Expected: zero matches for all three checks.

- [ ] **Step 5: Commit**
  ```powershell
  git add app/src/main/java/com/xguard/app/navigation/ app/src/main/java/com/xguard/app/MainActivity.kt app/src/main/AndroidManifest.xml app/src/test/java/com/xguard/app/navigation/
  git commit -m "feat: wire X-Guard navigation graph, notification deep-link, and MainActivity"
  ```
