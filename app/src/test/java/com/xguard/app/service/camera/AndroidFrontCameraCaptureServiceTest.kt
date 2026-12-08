package com.xguard.app.service.camera

import android.app.Application
import android.content.Context
import androidx.camera.core.CameraInfoUnavailableException
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.core.common.DispatchersProvider
import com.xguard.app.data.storage.EvidenceStorageManager
import java.io.File
import java.util.concurrent.Executor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AndroidFrontCameraCaptureServiceTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private lateinit var app: Application
    private lateinit var filesDir: File
    private lateinit var storageManager: EvidenceStorageManager

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        filesDir = tempFolder.newFolder("files")
        storageManager = EvidenceStorageManager(filesDir).apply { ensureDirectories() }
    }

    @Test
    fun `returns PermissionDenied immediately without touching storage or CameraX when camera permission is missing`() =
        runTest {
            var providerOpened = false
            val service = createService(
                scheduler = testScheduler,
                permissionChecker = FakeCameraPermissionChecker(hasPermission = false, hasFrontCamera = true),
                sessionProvider = FakeCameraXSessionProvider {
                    providerOpened = true
                    FakeCameraXSession()
                },
            )

            val result = service.captureFrontPhoto(eventId = "evt-denied", timestamp = 1_000L)

            assertEquals(CameraCaptureResult.PermissionDenied, result)
            assertFalse(providerOpened)
            assertTrue(storageManager.photosDir.listFiles().orEmpty().isEmpty())
        }

    @Test
    fun `returns Unavailable immediately when front camera hardware feature is missing`() = runTest {
        var providerOpened = false
        val service = createService(
            scheduler = testScheduler,
            permissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = false),
            sessionProvider = FakeCameraXSessionProvider {
                providerOpened = true
                FakeCameraXSession()
            },
        )

        val result = service.captureFrontPhoto(eventId = "evt-no-hw", timestamp = 1_000L)

        assertEquals(CameraCaptureResult.Unavailable("Kamera depan tidak tersedia"), result)
        assertFalse(providerOpened)
        assertTrue(storageManager.photosDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `captures front photo configures minimize latency and quality 80 and tears down lifecycle and unbinds`() =
        runTest {
            val lifecycleEvents = mutableListOf<Lifecycle.Event>()
            val session = FakeCameraXSession(
                onBind = { owner, imageCapture ->
                    assertEquals(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY, imageCapture.captureMode)
                    assertEquals(80, imageCapture.jpegQuality)
                    assertEquals(Lifecycle.State.RESUMED, owner.lifecycle.currentState)
                    owner.lifecycle.addObserver(
                        LifecycleEventObserver { _, event -> lifecycleEvents.add(event) },
                    )
                },
                onTakePicture = { outputFile, _, onSaved, _ ->
                    outputFile.writeBytes(byteArrayOf(10, 20, 30, 40, 50))
                    onSaved()
                },
            )
            val service = createService(
                scheduler = testScheduler,
                permissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true),
                sessionProvider = FakeCameraXSessionProvider { session },
            )

            val result = service.captureFrontPhoto(eventId = "evt-ok", timestamp = 2_000L)

            assertTrue(result is CameraCaptureResult.Captured)
            val captured = result as CameraCaptureResult.Captured
            val expectedFile = File(storageManager.photosDir, "event_evt-ok_2000.jpg")
            assertEquals(expectedFile.absolutePath, captured.filePath)
            assertEquals(5L, captured.fileSize)
            assertEquals("image/jpeg", captured.mimeType)
            assertTrue(expectedFile.exists())
            assertEquals(1, session.unbindAllAfterBindCalls)
            assertEquals(Lifecycle.State.DESTROYED, session.boundOwner?.lifecycle?.currentState)
            assertTrue(lifecycleEvents.containsAll(listOf(Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY)))
        }

    @Test
    fun `deletes zero byte output file and returns Failed when onImageSaved writes empty file`() = runTest {
        val session = FakeCameraXSession(
            onTakePicture = { outputFile, _, onSaved, _ ->
                outputFile.writeBytes(byteArrayOf())
                onSaved()
            },
        )
        val service = createService(
            scheduler = testScheduler,
            permissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true),
            sessionProvider = FakeCameraXSessionProvider { session },
        )

        val result = service.captureFrontPhoto(eventId = "evt-empty", timestamp = 3_000L)

        assertTrue(result is CameraCaptureResult.Failed)
        val expectedFile = File(storageManager.photosDir, "event_evt-empty_3000.jpg")
        assertFalse(expectedFile.exists())
        assertEquals(1, session.unbindAllAfterBindCalls)
        assertEquals(Lifecycle.State.DESTROYED, session.boundOwner?.lifecycle?.currentState)
    }

    @Test
    fun `deletes partial output file and returns Failed on ImageCapture onError callback`() = runTest {
        val session = FakeCameraXSession(
            onTakePicture = { outputFile, _, _, onError ->
                outputFile.writeBytes(byteArrayOf())
                onError(ImageCaptureException(ImageCapture.ERROR_CAPTURE_FAILED, "Sensor error", null))
            },
        )
        val service = createService(
            scheduler = testScheduler,
            permissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true),
            sessionProvider = FakeCameraXSessionProvider { session },
        )

        val result = service.captureFrontPhoto(eventId = "evt-error", timestamp = 4_000L)

        assertTrue(result is CameraCaptureResult.Failed)
        assertEquals("Sensor error", (result as CameraCaptureResult.Failed).reason)
        assertFalse(File(storageManager.photosDir, "event_evt-error_4000.jpg").exists())
        assertEquals(1, session.unbindAllAfterBindCalls)
        assertEquals(Lifecycle.State.DESTROYED, session.boundOwner?.lifecycle?.currentState)
    }

    @Test
    fun `times out after 4000ms deletes partial file unbinds and destroys lifecycle`() = runTest {
        val session = FakeCameraXSession(
            onTakePicture = { outputFile, _, _, _ ->
                outputFile.writeBytes(byteArrayOf())
                // Intentionally never invoke onSaved or onError
            },
        )
        val service = createService(
            scheduler = testScheduler,
            permissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true),
            sessionProvider = FakeCameraXSessionProvider { session },
        )

        val result = service.captureFrontPhoto(eventId = "evt-timeout", timestamp = 5_000L)

        assertEquals(4_000L, currentTime)
        assertTrue(result is CameraCaptureResult.Failed)
        assertFalse(File(storageManager.photosDir, "event_evt-timeout_5000.jpg").exists())
        assertEquals(1, session.unbindAllAfterBindCalls)
        assertEquals(Lifecycle.State.DESTROYED, session.boundOwner?.lifecycle?.currentState)
    }

    @Test
    fun `maps SecurityException CameraInfoUnavailableException and IllegalStateException without crashing`() =
        runTest {
            val securitySession = FakeCameraXSession(
                onTakePicture = { outputFile, _, _, _ ->
                    outputFile.writeBytes(byteArrayOf())
                    throw SecurityException("Camera revoked")
                },
            )
            val securityService = createService(
                scheduler = testScheduler,
                permissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true),
                sessionProvider = FakeCameraXSessionProvider { securitySession },
            )
            val securityResult = securityService.captureFrontPhoto("evt-sec", 6_000L)
            assertTrue(securityResult is CameraCaptureResult.Unavailable)
            assertFalse(File(storageManager.photosDir, "event_evt-sec_6000.jpg").exists())
            assertEquals(1, securitySession.unbindAllAfterBindCalls)
            assertEquals(Lifecycle.State.DESTROYED, securitySession.boundOwner?.lifecycle?.currentState)

            val infoSession = FakeCameraXSession(
                onBind = { _, _ -> throw CameraInfoUnavailableException("No front lens") },
            )
            val infoService = createService(
                scheduler = testScheduler,
                permissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true),
                sessionProvider = FakeCameraXSessionProvider { infoSession },
            )
            val infoResult = infoService.captureFrontPhoto("evt-info", 6_100L)
            assertTrue(infoResult is CameraCaptureResult.Unavailable)
            assertEquals(1, infoSession.unbindAllAfterBindCalls)
            assertEquals(Lifecycle.State.DESTROYED, infoSession.boundOwner?.lifecycle?.currentState)

            val stateSession = FakeCameraXSession(
                onTakePicture = { outputFile, _, _, _ ->
                    outputFile.writeBytes(byteArrayOf())
                    throw IllegalStateException("Camera closed")
                },
            )
            val stateService = createService(
                scheduler = testScheduler,
                permissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true),
                sessionProvider = FakeCameraXSessionProvider { stateSession },
            )
            val stateResult = stateService.captureFrontPhoto("evt-state", 6_200L)
            assertTrue(stateResult is CameraCaptureResult.Failed)
            assertFalse(File(storageManager.photosDir, "event_evt-state_6200.jpg").exists())
            assertEquals(1, stateSession.unbindAllAfterBindCalls)
            assertEquals(Lifecycle.State.DESTROYED, stateSession.boundOwner?.lifecycle?.currentState)
        }

    @Test
    fun `rethrows CancellationException and still unbinds and cleans up partial file`() = runTest {
        val session = FakeCameraXSession(
            onTakePicture = { outputFile, _, _, _ ->
                outputFile.writeBytes(byteArrayOf())
            },
        )
        val service = createService(
            scheduler = testScheduler,
            permissionChecker = FakeCameraPermissionChecker(hasPermission = true, hasFrontCamera = true),
            sessionProvider = FakeCameraXSessionProvider { session },
        )

        var rethrown = false
        val job = launch {
            try {
                service.captureFrontPhoto("evt-cancel", 7_000L)
            } catch (_: CancellationException) {
                rethrown = true
            }
        }
        advanceTimeBy(500L)
        runCurrent()
        job.cancel()
        advanceUntilIdle()

        assertTrue(rethrown)
        assertFalse(File(storageManager.photosDir, "event_evt-cancel_7000.jpg").exists())
        assertEquals(1, session.unbindAllAfterBindCalls)
        assertEquals(Lifecycle.State.DESTROYED, session.boundOwner?.lifecycle?.currentState)
    }

    private fun createService(
        scheduler: TestCoroutineScheduler,
        permissionChecker: CameraPermissionChecker,
        sessionProvider: CameraXSessionProvider,
    ): AndroidFrontCameraCaptureService {
        val dispatcher = StandardTestDispatcher(scheduler)
        val dispatchers = object : DispatchersProvider {
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
            override val main: CoroutineDispatcher = dispatcher
        }
        return AndroidFrontCameraCaptureService(
            context = app,
            permissionChecker = permissionChecker,
            storageManager = storageManager,
            dispatchers = dispatchers,
            cameraExecutor = Executor { runnable -> runnable.run() },
            sessionProvider = sessionProvider,
        )
    }

    private class FakeCameraPermissionChecker(
        private val hasPermission: Boolean,
        private val hasFrontCamera: Boolean,
    ) : CameraPermissionChecker {
        override fun hasCameraPermission(): Boolean = hasPermission
        override fun hasFrontCamera(): Boolean = hasFrontCamera
    }

    private class FakeCameraXSessionProvider(
        private val factory: suspend () -> CameraXSession,
    ) : CameraXSessionProvider {
        override suspend fun openSession(context: Context): CameraXSession = factory()
    }

    private class FakeCameraXSession(
        private val onBind: ((LifecycleOwner, ImageCapture) -> Unit)? = null,
        private val onTakePicture: ((File, Executor, () -> Unit, (ImageCaptureException) -> Unit) -> Unit)? = null,
    ) : CameraXSession {
        var boundOwner: LifecycleOwner? = null
        var unbindAllCalls = 0
        var unbindAllAfterBindCalls = 0
        private var bindAttempted = false

        override fun bindFrontImageCapture(lifecycleOwner: LifecycleOwner, imageCapture: ImageCapture) {
            bindAttempted = true
            boundOwner = lifecycleOwner
            onBind?.invoke(lifecycleOwner, imageCapture)
        }

        override fun takePicture(
            imageCapture: ImageCapture,
            outputFile: File,
            executor: Executor,
            onSaved: () -> Unit,
            onError: (ImageCaptureException) -> Unit,
        ) {
            onTakePicture?.invoke(outputFile, executor, onSaved, onError)
        }

        override fun unbindAll() {
            unbindAllCalls++
            if (bindAttempted) {
                unbindAllAfterBindCalls++
            }
        }
    }
}
