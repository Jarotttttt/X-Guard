package com.xguard.app.navigation

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.xguard.app.R
import com.xguard.app.XGuardContainer
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.feature.dashboard.DashboardEffect
import com.xguard.app.feature.dashboard.DashboardScreen
import com.xguard.app.feature.dashboard.DashboardViewModel
import com.xguard.app.feature.event_detail.EventDetailEffect
import com.xguard.app.feature.event_detail.EventDetailScreen
import com.xguard.app.feature.event_detail.EventDetailViewModel
import com.xguard.app.feature.history.HistoryEffect
import com.xguard.app.feature.history.HistoryScreen
import com.xguard.app.feature.history.HistoryViewModel
import com.xguard.app.feature.onboarding.OnboardingEffect
import com.xguard.app.feature.onboarding.OnboardingScreen
import com.xguard.app.feature.onboarding.OnboardingViewModel
import com.xguard.app.feature.settings.SettingsEffect
import com.xguard.app.feature.settings.SettingsScreen
import com.xguard.app.feature.settings.SettingsViewModel
import com.xguard.app.feature.settings.createChannelNotificationSettingsIntent
import com.xguard.app.feature.settings.createRingtonePickerIntent
import com.xguard.app.service.admin.DeviceAdminController
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun XGuardNavHost(
    container: XGuardContainer,
    pendingEventId: String?,
    onPendingEventIdConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onboardingCompleted by remember(container) {
        container.settingsRepository.settings
            .map<SecuritySettings, Boolean?> { it.onboardingCompleted }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)

    val resolvedOnboarding = onboardingCompleted
    if (resolvedOnboarding == null) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {}
        return
    }

    val context = LocalContext.current
    val navController = rememberNavController()
    val startDestination = remember {
        if (resolvedOnboarding) XGuardRoutes.DASHBOARD else XGuardRoutes.ONBOARDING
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val activeTopLevel = TopLevelDestination.fromRoute(currentRoute)
    val snackbarHostState = remember { SnackbarHostState() }

    val dashboardSaveErrorText = stringResource(R.string.dashboard_feedback_save_failed)
    val eventDeleteErrorText = stringResource(R.string.event_detail_feedback_delete_failed)
    val telegramSendErrorText = stringResource(R.string.event_detail_feedback_telegram_failed)
    val mapsLaunchErrorText = stringResource(R.string.event_detail_feedback_maps_failed)
    val adminExplanation = stringResource(R.string.device_admin_activation_explanation)
    val ringtonePickerTitle = stringResource(R.string.settings_alarm_sound_picker_title)

    LaunchedEffect(resolvedOnboarding, currentRoute) {
        if (!resolvedOnboarding && currentRoute != null && currentRoute != XGuardRoutes.ONBOARDING) {
            navigateToRoot(navController, XGuardRoutes.ONBOARDING)
        } else if (resolvedOnboarding && currentRoute == XGuardRoutes.ONBOARDING) {
            navigateToRoot(navController, XGuardRoutes.DASHBOARD)
        }
    }

    LaunchedEffect(resolvedOnboarding, pendingEventId, currentRoute) {
        val eventId = pendingEventId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (resolvedOnboarding && currentRoute != null && currentRoute != XGuardRoutes.ONBOARDING) {
            navController.navigate(XGuardRoutes.eventDetail(eventId)) {
                popUpTo(XGuardRoutes.DASHBOARD) {
                    inclusive = false
                }
                launchSingleTop = true
            }
            onPendingEventIdConsumed()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (activeTopLevel != null) {
                XGuardBottomBar(
                    currentDestination = activeTopLevel,
                    onNavigate = { destination ->
                        if (currentRoute != destination.route) {
                            navController.navigate(destination.route) {
                                popUpTo(XGuardRoutes.DASHBOARD) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            composable(route = XGuardRoutes.ONBOARDING) {
                val viewModel: OnboardingViewModel = viewModel(
                    factory = container.onboardingViewModelFactory,
                )
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val requestDeviceAdmin = rememberDeviceAdminLauncher(
                    deviceAdminController = container.deviceAdminController,
                    explanation = adminExplanation,
                    onResult = viewModel::refreshReadiness,
                )
                val requestNotificationPermission = rememberNotificationPermissionLauncher(
                    onResult = viewModel::refreshReadiness,
                )

                LaunchedEffect(viewModel) {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            OnboardingEffect.NavigateToDashboard ->
                                navigateToRoot(navController, XGuardRoutes.DASHBOARD)
                        }
                    }
                }

                OnboardingScreen(
                    state = state,
                    onConsentChanged = viewModel::onConsentChanged,
                    onNextStep = viewModel::onNextStep,
                    onPreviousStep = viewModel::onPreviousStep,
                    onRequestDeviceAdmin = requestDeviceAdmin,
                    onRequestNotificationPermission = requestNotificationPermission,
                    onTestAlarm = viewModel::onTestAlarm,
                    onRefreshReadiness = viewModel::refreshReadiness,
                    onCompleteOnboarding = viewModel::completeOnboarding,
                    onOpenLockScreenSettings = { openSecuritySettings(context) },
                )
            }

            composable(route = XGuardRoutes.DASHBOARD) {
                val viewModel: DashboardViewModel = viewModel(
                    factory = container.dashboardViewModelFactory,
                )
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val requestDeviceAdmin = rememberDeviceAdminLauncher(
                    deviceAdminController = container.deviceAdminController,
                    explanation = adminExplanation,
                    onResult = viewModel::refreshReadiness,
                )
                val requestNotificationPermission = rememberNotificationPermissionLauncher(
                    onResult = viewModel::refreshReadiness,
                )

                LaunchedEffect(viewModel) {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            DashboardEffect.RequestDeviceAdminActivation -> requestDeviceAdmin()
                            DashboardEffect.OpenLockScreenSettings ->
                                openSecuritySettings(context)
                            DashboardEffect.RequestNotificationPermission ->
                                requestNotificationPermission()
                            is DashboardEffect.NavigateToEventDetail ->
                                navController.navigate(XGuardRoutes.eventDetail(effect.eventId)) {
                                    launchSingleTop = true
                                }
                            DashboardEffect.ShowSaveError ->
                                snackbarHostState.showSnackbar(dashboardSaveErrorText)
                        }
                    }
                }

                DashboardScreen(
                    state = state,
                    onToggleProtection = viewModel::onToggleProtection,
                    onFixIssue = viewModel::onFixIssue,
                    onLatestEventClick = viewModel::onLatestEventClick,
                    onRefreshReadiness = viewModel::refreshReadiness,
                )
            }

            composable(route = XGuardRoutes.HISTORY) {
                val viewModel: HistoryViewModel = viewModel(
                    factory = container.historyViewModelFactory,
                )
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(viewModel) {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            is HistoryEffect.NavigateToEventDetail ->
                                navController.navigate(XGuardRoutes.eventDetail(effect.eventId)) {
                                    launchSingleTop = true
                                }
                        }
                    }
                }

                HistoryScreen(
                    state = state,
                    onSelectFilter = viewModel::onSelectFilter,
                    onEventClick = viewModel::onEventClick,
                    onEnterSelectionMode = viewModel::onEnterSelectionMode,
                    onToggleEventSelection = viewModel::onToggleEventSelection,
                    onSelectAll = viewModel::onSelectAll,
                    onExitSelectionMode = viewModel::onExitSelectionMode,
                    onDeleteSingleEvent = viewModel::onDeleteSingleEvent,
                    onDeleteSelectedEvents = viewModel::onDeleteSelectedEvents,
                )
            }

            composable(
                route = XGuardRoutes.EVENT_DETAIL_PATTERN,
                arguments = listOf(
                    navArgument(XGuardRoutes.EVENT_ID_ARG) {
                        type = NavType.StringType
                    },
                ),
            ) { backStackEntry ->
                val eventId = backStackEntry.arguments?.getString(XGuardRoutes.EVENT_ID_ARG).orEmpty()
                val viewModel: EventDetailViewModel = viewModel(
                    factory = container.eventDetailViewModelFactory(eventId),
                )
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(viewModel) {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            EventDetailEffect.NavigateBack -> popBackOrDashboard(navController)
                            EventDetailEffect.ShowDeleteError ->
                                snackbarHostState.showSnackbar(eventDeleteErrorText)
                            is EventDetailEffect.OpenLocationInMaps -> {
                                val launched = openLocationInMaps(
                                    context = context,
                                    latitude = effect.latitude,
                                    longitude = effect.longitude,
                                )
                                if (!launched) {
                                    snackbarHostState.showSnackbar(mapsLaunchErrorText)
                                }
                            }
                            EventDetailEffect.ShowTelegramError ->
                                snackbarHostState.showSnackbar(telegramSendErrorText)
                        }
                    }
                }

                EventDetailScreen(
                    state = state,
                    onBack = { popBackOrDashboard(navController) },
                    onDeleteConfirmed = viewModel::onDeleteConfirmed,
                    onOpenLocationInMaps = viewModel::onOpenLocationInMaps,
                    onSendTelegramAlert = viewModel::onSendTelegramAlert,
                )
            }

            composable(route = XGuardRoutes.SETTINGS) {
                val viewModel: SettingsViewModel = viewModel(
                    factory = container.settingsViewModelFactory,
                )
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val requestDeviceAdmin = rememberDeviceAdminLauncher(
                    deviceAdminController = container.deviceAdminController,
                    explanation = adminExplanation,
                    onResult = viewModel::refreshReadiness,
                )
                val requestNotificationPermission = rememberNotificationPermissionLauncher(
                    onResult = viewModel::refreshReadiness,
                )
                val requestLocationPermission = rememberLocationPermissionLauncher(
                    onResult = viewModel::refreshReadiness,
                )
                val requestCameraPermission = rememberCameraPermissionLauncher(
                    onResult = viewModel::refreshReadiness,
                )
                val launchRingtonePicker = rememberRingtonePickerLauncher(
                    pickerTitle = ringtonePickerTitle,
                    onSoundSelected = viewModel::onAlarmSoundSelected,
                )

                LaunchedEffect(viewModel) {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            SettingsEffect.RequestDeviceAdminActivation -> requestDeviceAdmin()
                            SettingsEffect.RequestNotificationPermission ->
                                requestNotificationPermission()
                            SettingsEffect.RequestLocationPermission ->
                                requestLocationPermission()
                            SettingsEffect.RequestCameraPermission ->
                                requestCameraPermission()
                            SettingsEffect.OpenChannelSettings -> {
                                val currentState = viewModel.uiState.value
                                val channelId = container.notificationChannelManager.ensureChannel(
                                    version = currentState.alarmChannelVersion,
                                    soundUri = currentState.alarmSoundUri,
                                )
                                openChannelNotificationSettings(context, channelId)
                            }
                            is SettingsEffect.LaunchRingtonePicker ->
                                launchRingtonePicker(effect.currentSoundUri)
                            SettingsEffect.NavigateToOnboarding ->
                                navigateToRoot(navController, XGuardRoutes.ONBOARDING)
                        }
                    }
                }

                SettingsScreen(
                    state = state,
                    onProtectionToggled = viewModel::onProtectionToggled,
                    onThresholdChanged = viewModel::onThresholdChanged,
                    onActivateDeviceAdmin = viewModel::onActivateDeviceAdmin,
                    onDeactivateDeviceAdmin = viewModel::onDeactivateDeviceAdmin,
                    onRetentionDaysSelected = viewModel::onRetentionDaysSelected,
                    onLocationToggled = viewModel::onLocationToggled,
                    onRequestLocationPermission = viewModel::onRequestLocationPermission,
                    onCameraToggled = viewModel::onCameraToggled,
                    onCameraCaptureModeSelected = viewModel::onCameraCaptureModeSelected,
                    onRequestCameraPermission = viewModel::onRequestCameraPermission,
                    onAlarmToggled = viewModel::onAlarmToggled,
                    onSelectAlarmSound = viewModel::onSelectAlarmSound,
                    onAlarmSoundPicked = viewModel::onAlarmSoundSelected,
                    onAlarmDurationSelected = viewModel::onAlarmDurationSelected,
                    onTestAlarm = viewModel::onTestAlarm,
                    onStopAlarm = viewModel::onStopAlarm,
                    onOpenChannelSettings = viewModel::onOpenChannelSettings,
                    onRequestNotificationPermission = viewModel::onRequestNotificationPermission,
                    onTelegramToggled = viewModel::onTelegramToggled,
                    onTelegramConfigSaved = viewModel::onTelegramConfigSaved,
                    onDetectTelegramChatId = viewModel::detectTelegramChatId,
                    onTestTelegram = viewModel::onTestTelegram,
                    onDeleteAllConfirmed = viewModel::onDeleteAllConfirmed,
                    onRefreshReadiness = viewModel::refreshReadiness,
                    onResetTelegramDialogState = viewModel::onTelegramDialogOpenedOrDismissed,
                    onOpenLockScreenSettings = { openSecuritySettings(context) },
                )
            }
        }
    }
}

@Composable
private fun rememberDeviceAdminLauncher(
    deviceAdminController: DeviceAdminController,
    explanation: String,
    onResult: () -> Unit,
): () -> Unit {
    val latestOnResult by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        latestOnResult()
    }
    return {
        val intent = deviceAdminController.createActivateAdminIntent(explanation)
        runCatching { launcher.launch(intent) }
    }
}

@Composable
private fun rememberNotificationPermissionLauncher(
    onResult: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val activity = context.findActivity()
    val latestOnResult by rememberUpdatedState(onResult)
    var hasRequestedOnce by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        latestOnResult()
        if (!isGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val shouldShowRationale = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            if (!shouldShowRationale) {
                openAppNotificationSettings(context)
            }
        }
    }
    return {
        val needsRuntimePrompt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        if (needsRuntimePrompt) {
            val shouldShowRationaleBefore = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            if (hasRequestedOnce && !shouldShowRationaleBefore) {
                openAppNotificationSettings(context)
            } else {
                runCatching { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    .onSuccess { hasRequestedOnce = true }
            }
        } else {
            openAppNotificationSettings(context)
        }
    }
}

@Composable
private fun rememberLocationPermissionLauncher(
    onResult: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val activity = context.findActivity()
    val latestOnResult by rememberUpdatedState(onResult)
    var hasRequestedOnce by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grantResults ->
        latestOnResult()
        val grantedAny = grantResults.values.any { it } || hasAnyLocationPermission(context)
        if (!grantedAny && !shouldShowLocationRationale(activity)) {
            openAppDetailsSettings(context)
        }
    }
    val backgroundLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        latestOnResult()
        if (!isGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val shouldShowRationale = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.ACCESS_BACKGROUND_LOCATION,
                )
            if (!shouldShowRationale) {
                openAppDetailsSettings(context)
            }
        }
    }
    return {
        if (!hasAnyLocationPermission(context)) {
            val shouldShowRationaleBefore = shouldShowLocationRationale(activity)
            if (hasRequestedOnce && !shouldShowRationaleBefore) {
                openAppDetailsSettings(context)
            } else {
                runCatching {
                    launcher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                }.onSuccess { hasRequestedOnce = true }
            }
        } else if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }.onFailure {
                openAppDetailsSettings(context)
            }
        } else {
            openAppDetailsSettings(context)
        }
    }
}

private fun hasAnyLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

private fun shouldShowLocationRationale(activity: Activity?): Boolean =
    activity != null && (
        ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) || ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
    )

@Composable
private fun rememberCameraPermissionLauncher(
    onResult: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val activity = context.findActivity()
    val latestOnResult by rememberUpdatedState(onResult)
    var hasRequestedOnce by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        latestOnResult()
        val granted = isGranted || hasCameraPermission(context)
        if (!granted && !shouldShowCameraRationale(activity)) {
            openAppDetailsSettings(context)
        }
    }
    return {
        if (!hasCameraPermission(context)) {
            val shouldShowRationaleBefore = shouldShowCameraRationale(activity)
            if (hasRequestedOnce && !shouldShowRationaleBefore) {
                openAppDetailsSettings(context)
            } else {
                runCatching {
                    launcher.launch(Manifest.permission.CAMERA)
                }.onSuccess { hasRequestedOnce = true }
            }
        } else {
            openAppDetailsSettings(context)
        }
    }
}

private fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA,
    ) == PackageManager.PERMISSION_GRANTED

private fun shouldShowCameraRationale(activity: Activity?): Boolean =
    activity != null && ActivityCompat.shouldShowRequestPermissionRationale(
        activity,
        Manifest.permission.CAMERA,
    )

@Composable
private fun rememberRingtonePickerLauncher(
    pickerTitle: String,
    onSoundSelected: (String?) -> Unit,
): (String?) -> Unit {
    val latestOnSoundSelected by rememberUpdatedState(onSoundSelected)
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pickedUri = result.data?.let { data ->
                IntentCompat.getParcelableExtra(
                    data,
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI,
                    Uri::class.java,
                )
            }
            latestOnSoundSelected(pickedUri?.toString() ?: SecuritySettings.SILENT_SOUND_URI)
        }
    }
    return { currentSoundUri ->
        val pickerIntent = createRingtonePickerIntent(
            currentSoundUri = currentSoundUri,
            pickerTitle = pickerTitle,
        )
        runCatching { launcher.launch(pickerIntent) }
    }
}

@Composable
private fun XGuardBottomBar(
    currentDestination: TopLevelDestination,
    onNavigate: (TopLevelDestination) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            TopLevelDestination.entries.forEach { destination ->
                val selected = destination == currentDestination
                NavigationBarItem(
                    selected = selected,
                    onClick = { onNavigate(destination) },
                    icon = {
                        Icon(
                            imageVector = destination.icon,
                            contentDescription = null,
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(destination.labelResId),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

private fun navigateToRoot(
    navController: NavHostController,
    route: String,
) {
    if (navController.currentDestination?.route == route) return
    navController.navigate(route) {
        popUpTo(navController.graph.id) {
            inclusive = true
        }
        launchSingleTop = true
    }
}

private fun popBackOrDashboard(navController: NavHostController) {
    if (!navController.popBackStack()) {
        navigateToRoot(navController, XGuardRoutes.DASHBOARD)
    }
}

private fun openSecuritySettings(context: Context) {
    startActivityWithFallback(
        context = context,
        primaryIntent = Intent(Settings.ACTION_SECURITY_SETTINGS),
        fallbackIntent = { Intent(Settings.ACTION_SETTINGS) },
    )
}

private fun openChannelNotificationSettings(
    context: Context,
    channelId: String,
) {
    startActivityWithFallback(
        context = context,
        primaryIntent = createChannelNotificationSettingsIntent(context, channelId),
        fallbackIntent = { createAppNotificationSettingsIntent(context) },
    )
}

private fun openAppNotificationSettings(context: Context) {
    startActivityWithFallback(
        context = context,
        primaryIntent = createAppNotificationSettingsIntent(context),
        fallbackIntent = { Intent(Settings.ACTION_SETTINGS) },
    )
}

private fun createAppNotificationSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

private fun openAppDetailsSettings(context: Context) {
    startActivityWithFallback(
        context = context,
        primaryIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:${context.packageName}".toUri()
        },
        fallbackIntent = { Intent(Settings.ACTION_SETTINGS) },
    )
}

private fun openLocationInMaps(
    context: Context,
    latitude: Double,
    longitude: Double,
): Boolean {
    val formattedLat = String.format(Locale.US, "%.6f", latitude)
    val formattedLng = String.format(Locale.US, "%.6f", longitude)
    val geoIntent = Intent(
        Intent.ACTION_VIEW,
        "geo:$formattedLat,$formattedLng?q=$formattedLat,$formattedLng(X-Guard)".toUri(),
    )
    val webIntent = Intent(
        Intent.ACTION_VIEW,
        "https://maps.google.com/?q=$formattedLat,$formattedLng".toUri(),
    )
    return tryLaunchResolvableIntent(context, geoIntent) ||
        tryLaunchResolvableIntent(context, webIntent)
}

private fun tryLaunchResolvableIntent(
    context: Context,
    intent: Intent,
): Boolean {
    if (intent.resolveActivity(context.packageManager) == null) {
        return false
    }
    return launchResolvableOrStart(context, intent)
}

private fun launchResolvableOrStart(
    context: Context,
    intent: Intent,
): Boolean {
    if (context !is Activity) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private fun startActivityWithFallback(
    context: Context,
    primaryIntent: Intent,
    fallbackIntent: () -> Intent,
) {
    fun launch(intent: Intent) {
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    try {
        launch(primaryIntent)
    } catch (_: ActivityNotFoundException) {
        runCatching { launch(fallbackIntent()) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
