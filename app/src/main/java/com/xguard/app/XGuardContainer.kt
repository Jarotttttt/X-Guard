package com.xguard.app

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.work.WorkManager
import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.DefaultDispatchersProvider
import com.xguard.app.core.common.DispatchersProvider
import com.xguard.app.core.common.SystemClock
import com.xguard.app.core.datastore.SettingsDataStoreFactory
import com.xguard.app.core.notifications.AndroidNotificationPermissionChecker
import com.xguard.app.core.notifications.NotificationChannelManager
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.core.security.AndroidKeystoreTokenCipher
import com.xguard.app.core.security.TokenCipher
import com.xguard.app.data.local.database.XGuardDatabase
import com.xguard.app.data.repository.IntrusionRepositoryImpl
import com.xguard.app.data.repository.SettingsRepositoryImpl
import com.xguard.app.data.storage.EvidenceStorageManager
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.DateFilterRangeResolver
import com.xguard.app.domain.usecase.DeleteAllDataUseCase
import com.xguard.app.domain.usecase.DeleteEventUseCase
import com.xguard.app.domain.usecase.DetectTelegramChatIdUseCase
import com.xguard.app.domain.usecase.GetHistoryUseCase
import com.xguard.app.domain.usecase.HandleFailedAuthAttemptUseCase
import com.xguard.app.domain.usecase.HandleSucceededAuthUseCase
import com.xguard.app.domain.usecase.ResolveProtectionStateUseCase
import com.xguard.app.domain.usecase.RunRetentionCleanupUseCase
import com.xguard.app.domain.usecase.SendTelegramAlertUseCase
import com.xguard.app.domain.usecase.TestSecurityAlarmUseCase
import com.xguard.app.domain.usecase.TestTelegramAlertUseCase
import com.xguard.app.feature.dashboard.DashboardViewModel
import com.xguard.app.feature.event_detail.EventDetailViewModel
import com.xguard.app.feature.history.HistoryViewModel
import com.xguard.app.feature.onboarding.OnboardingViewModel
import com.xguard.app.feature.settings.SettingsViewModel
import com.xguard.app.service.admin.AndroidDeviceAdminController
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.service.alarm.AlarmAudioController
import com.xguard.app.service.alarm.AndroidAlarmAudioController
import com.xguard.app.service.alarm.AndroidSecurityAlarmService
import com.xguard.app.service.alarm.SecurityAlarmService
import com.xguard.app.service.camera.AndroidCameraPermissionChecker
import com.xguard.app.service.camera.AndroidFrontCameraCaptureService
import com.xguard.app.service.camera.CameraPermissionChecker
import com.xguard.app.service.camera.FrontCameraCaptureService
import com.xguard.app.service.location.AndroidLocationCaptureService
import com.xguard.app.service.location.AndroidLocationPermissionChecker
import com.xguard.app.service.location.LocationCaptureService
import com.xguard.app.service.location.LocationPermissionChecker
import com.xguard.app.service.telegram.HttpTelegramBotApiClient
import com.xguard.app.service.telegram.TelegramAlertFormatter
import com.xguard.app.service.telegram.TelegramBotApiClient
import com.xguard.app.worker.maintenance.RetentionScheduler
import com.xguard.app.worker.maintenance.XGuardWorkerFactory
import com.xguard.app.worker.telegram.TelegramAlertScheduler
import java.security.KeyStore
import java.security.KeyStoreException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineScope

class XGuardContainer(
    context: Context,
    val applicationScope: CoroutineScope,
) {
    private val appContext: Context = context.applicationContext ?: context

    val clock: Clock = SystemClock
    val dispatchers: DispatchersProvider = DefaultDispatchersProvider

    val settingsDataStore: DataStore<Preferences> by lazy {
        SettingsDataStoreFactory.create(
            context = appContext,
            scope = applicationScope,
        )
    }

    val database: XGuardDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            XGuardDatabase::class.java,
            XGuardDatabase.DATABASE_NAME,
        ).build()
    }

    val evidenceStorageManager: EvidenceStorageManager by lazy {
        EvidenceStorageManager(appContext.filesDir)
    }

    val intrusionRepository: IntrusionRepository by lazy {
        IntrusionRepositoryImpl(
            intrusionEventDao = database.intrusionEventDao(),
            evidenceFileDao = database.evidenceFileDao(),
            storageManager = evidenceStorageManager,
            dispatchers = dispatchers,
        )
    }

    val tokenCipher: TokenCipher by lazy {
        createDefaultTokenCipher()
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepositoryImpl(
            dataStore = settingsDataStore,
            dispatchers = dispatchers,
            tokenCipher = tokenCipher,
        )
    }

    val deviceAdminController: DeviceAdminController by lazy {
        AndroidDeviceAdminController(appContext)
    }

    val notificationPermissionChecker: NotificationPermissionChecker by lazy {
        AndroidNotificationPermissionChecker(appContext)
    }

    val notificationChannelManager: NotificationChannelManager by lazy {
        NotificationChannelManager(appContext)
    }

    val alarmAudioController: AlarmAudioController by lazy {
        AndroidAlarmAudioController(appContext)
    }

    val securityAlarmService: SecurityAlarmService by lazy {
        AndroidSecurityAlarmService(
            context = appContext,
            channelManager = notificationChannelManager,
            permissionChecker = notificationPermissionChecker,
            alarmAudioController = alarmAudioController,
        )
    }

    val locationPermissionChecker: LocationPermissionChecker by lazy {
        AndroidLocationPermissionChecker(appContext)
    }

    val locationCaptureService: LocationCaptureService by lazy {
        AndroidLocationCaptureService(
            context = appContext,
            permissionChecker = locationPermissionChecker,
        )
    }

    val cameraPermissionChecker: CameraPermissionChecker by lazy {
        AndroidCameraPermissionChecker(appContext)
    }

    val frontCameraCaptureService: FrontCameraCaptureService by lazy {
        AndroidFrontCameraCaptureService(
            context = appContext,
            permissionChecker = cameraPermissionChecker,
            storageManager = evidenceStorageManager,
            dispatchers = dispatchers,
        )
    }

    val telegramAlertFormatter: TelegramAlertFormatter by lazy {
        TelegramAlertFormatter()
    }

    val telegramBotApiClient: TelegramBotApiClient by lazy {
        HttpTelegramBotApiClient(dispatchers = dispatchers)
    }

    val resolveProtectionStateUseCase: ResolveProtectionStateUseCase by lazy {
        ResolveProtectionStateUseCase(
            adminController = deviceAdminController,
            notificationPermissionChecker = notificationPermissionChecker,
        )
    }

    val testSecurityAlarmUseCase: TestSecurityAlarmUseCase by lazy {
        TestSecurityAlarmUseCase(
            settingsRepository = settingsRepository,
            notificationPermissionChecker = notificationPermissionChecker,
            securityAlarmService = securityAlarmService,
        )
    }

    val sendTelegramAlertUseCase: SendTelegramAlertUseCase by lazy {
        SendTelegramAlertUseCase(
            intrusionRepository = intrusionRepository,
            settingsRepository = settingsRepository,
            apiClient = telegramBotApiClient,
            formatter = telegramAlertFormatter,
        )
    }

    val testTelegramAlertUseCase: TestTelegramAlertUseCase by lazy {
        TestTelegramAlertUseCase(apiClient = telegramBotApiClient)
    }

    val detectTelegramChatIdUseCase: DetectTelegramChatIdUseCase by lazy {
        DetectTelegramChatIdUseCase(apiClient = telegramBotApiClient)
    }

    val telegramAlertScheduler: TelegramAlertScheduler by lazy {
        TelegramAlertScheduler(workManager = WorkManager.getInstance(appContext))
    }

    val handleFailedAuthAttemptUseCase: HandleFailedAuthAttemptUseCase by lazy {
        HandleFailedAuthAttemptUseCase(
            settingsRepository = settingsRepository,
            intrusionRepository = intrusionRepository,
            adminController = deviceAdminController,
            notificationPermissionChecker = notificationPermissionChecker,
            securityAlarmService = securityAlarmService,
            clock = clock,
            locationPermissionChecker = locationPermissionChecker,
            locationCaptureService = locationCaptureService,
            cameraPermissionChecker = cameraPermissionChecker,
            frontCameraCaptureService = frontCameraCaptureService,
            telegramAlertEnqueuer = telegramAlertScheduler,
        )
    }

    val handleSucceededAuthUseCase: HandleSucceededAuthUseCase by lazy {
        HandleSucceededAuthUseCase(
            settingsRepository = settingsRepository,
            intrusionRepository = intrusionRepository,
            clock = clock,
            securityAlarmService = securityAlarmService,
        )
    }

    val dateFilterRangeResolver: DateFilterRangeResolver by lazy {
        DateFilterRangeResolver(clock = clock)
    }

    val getHistoryUseCase: GetHistoryUseCase by lazy {
        GetHistoryUseCase(
            intrusionRepository = intrusionRepository,
            rangeResolver = dateFilterRangeResolver,
        )
    }

    val deleteEventUseCase: DeleteEventUseCase by lazy {
        DeleteEventUseCase(intrusionRepository = intrusionRepository)
    }

    val deleteAllDataUseCase: DeleteAllDataUseCase by lazy {
        DeleteAllDataUseCase(
            intrusionRepository = intrusionRepository,
            settingsRepository = settingsRepository,
            securityAlarmService = securityAlarmService,
            deviceAdminController = deviceAdminController,
        )
    }

    val runRetentionCleanupUseCase: RunRetentionCleanupUseCase by lazy {
        RunRetentionCleanupUseCase(
            settingsRepository = settingsRepository,
            intrusionRepository = intrusionRepository,
            clock = clock,
        )
    }

    val workerFactory: XGuardWorkerFactory by lazy {
        XGuardWorkerFactory(
            runRetentionCleanupUseCase = runRetentionCleanupUseCase,
            sendTelegramAlertUseCase = sendTelegramAlertUseCase,
        )
    }

    val retentionScheduler: RetentionScheduler by lazy {
        RetentionScheduler(workManager = WorkManager.getInstance(appContext))
    }

    val onboardingViewModelFactory: ViewModelProvider.Factory by lazy {
        viewModelFactory {
            initializer {
                OnboardingViewModel(
                    settingsRepository = settingsRepository,
                    deviceAdminController = deviceAdminController,
                    notificationPermissionChecker = notificationPermissionChecker,
                    testSecurityAlarmUseCase = testSecurityAlarmUseCase,
                )
            }
        }
    }

    val dashboardViewModelFactory: ViewModelProvider.Factory by lazy {
        viewModelFactory {
            initializer {
                DashboardViewModel(
                    settingsRepository = settingsRepository,
                    intrusionRepository = intrusionRepository,
                    resolveProtectionStateUseCase = resolveProtectionStateUseCase,
                    deviceAdminController = deviceAdminController,
                    notificationPermissionChecker = notificationPermissionChecker,
                )
            }
        }
    }

    val historyViewModelFactory: ViewModelProvider.Factory by lazy {
        viewModelFactory {
            initializer {
                HistoryViewModel(
                    getHistoryUseCase = getHistoryUseCase,
                    deleteEventUseCase = deleteEventUseCase,
                )
            }
        }
    }

    fun eventDetailViewModelFactory(eventId: String): ViewModelProvider.Factory =
        viewModelFactory {
            initializer {
                EventDetailViewModel(
                    eventId = eventId,
                    intrusionRepository = intrusionRepository,
                    settingsRepository = settingsRepository,
                    deleteEventUseCase = deleteEventUseCase,
                    sendTelegramAlertUseCase = sendTelegramAlertUseCase,
                )
            }
        }

    val settingsViewModelFactory: ViewModelProvider.Factory by lazy {
        viewModelFactory {
            initializer {
                SettingsViewModel(
                    settingsRepository = settingsRepository,
                    deleteAllDataUseCase = deleteAllDataUseCase,
                    testSecurityAlarmUseCase = testSecurityAlarmUseCase,
                    detectTelegramChatIdUseCase = detectTelegramChatIdUseCase,
                    testTelegramAlertUseCase = testTelegramAlertUseCase,
                    notificationChannelManager = notificationChannelManager,
                    retentionScheduler = retentionScheduler,
                    deviceAdminController = deviceAdminController,
                    notificationPermissionChecker = notificationPermissionChecker,
                    locationPermissionChecker = locationPermissionChecker,
                    cameraPermissionChecker = cameraPermissionChecker,
                    securityAlarmService = securityAlarmService,
                    alarmAudioController = alarmAudioController,
                )
            }
        }
    }

    private fun createDefaultTokenCipher(): TokenCipher {
        if ("robolectric".equals(Build.FINGERPRINT, ignoreCase = true)) {
            val keystoreAvailable = try {
                KeyStore.getInstance("AndroidKeyStore")
                true
            } catch (_: KeyStoreException) {
                false
            }
            if (!keystoreAvailable) {
                return AndroidKeystoreTokenCipher(
                    keyProvider = { RobolectricTestKeyHolder.secretKey },
                )
            }
        }
        return AndroidKeystoreTokenCipher()
    }

    private object RobolectricTestKeyHolder {
        val secretKey: SecretKey by lazy {
            KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        }
    }
}
