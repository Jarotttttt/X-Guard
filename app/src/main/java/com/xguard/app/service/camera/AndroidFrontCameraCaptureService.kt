package com.xguard.app.service.camera

import android.content.Context
import androidx.camera.core.CameraInfoUnavailableException
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.xguard.app.core.common.DefaultDispatchersProvider
import com.xguard.app.core.common.DispatchersProvider
import com.xguard.app.data.storage.EvidenceStorageManager
import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal interface CameraXSessionProvider {
    suspend fun openSession(context: Context): CameraXSession
}

internal interface CameraXSession {
    fun bindFrontImageCapture(lifecycleOwner: LifecycleOwner, imageCapture: ImageCapture)
    fun bindBackImageCapture(lifecycleOwner: LifecycleOwner, imageCapture: ImageCapture) =
        bindFrontImageCapture(lifecycleOwner, imageCapture)
    fun takePicture(
        imageCapture: ImageCapture,
        outputFile: File,
        executor: Executor,
        onSaved: () -> Unit,
        onError: (ImageCaptureException) -> Unit,
    )
    fun unbindAll()
}

class AndroidFrontCameraCaptureService internal constructor(
    context: Context,
    private val permissionChecker: CameraPermissionChecker,
    private val storageManager: EvidenceStorageManager,
    private val dispatchers: DispatchersProvider,
    private val cameraExecutor: Executor,
    private val sessionProvider: CameraXSessionProvider,
) : FrontCameraCaptureService {

    constructor(
        context: Context,
        permissionChecker: CameraPermissionChecker = AndroidCameraPermissionChecker(context),
        storageManager: EvidenceStorageManager,
        dispatchers: DispatchersProvider = DefaultDispatchersProvider,
    ) : this(
        context = context,
        permissionChecker = permissionChecker,
        storageManager = storageManager,
        dispatchers = dispatchers,
        cameraExecutor = createDefaultCameraExecutor(),
        sessionProvider = DefaultCameraXSessionProvider(),
    )

    private val appContext: Context = context.applicationContext ?: context

    override suspend fun captureFrontPhoto(eventId: String, timestamp: Long): CameraCaptureResult =
        capturePhoto(eventId = eventId, timestamp = timestamp, isFront = true)

    override suspend fun captureBackPhoto(eventId: String, timestamp: Long): CameraCaptureResult =
        capturePhoto(eventId = eventId, timestamp = timestamp, isFront = false)

    private suspend fun capturePhoto(
        eventId: String,
        timestamp: Long,
        isFront: Boolean,
    ): CameraCaptureResult {
        if (!permissionChecker.hasCameraPermission()) {
            return CameraCaptureResult.PermissionDenied
        }
        val unavailableReason = if (isFront) {
            FRONT_CAMERA_UNAVAILABLE_REASON
        } else {
            BACK_CAMERA_UNAVAILABLE_REASON
        }
        val hasHardware = if (isFront) {
            permissionChecker.hasFrontCamera()
        } else {
            permissionChecker.hasBackCamera()
        }
        if (!hasHardware) {
            return CameraCaptureResult.Unavailable(unavailableReason)
        }

        val outputFile = try {
            withContext(dispatchers.io) {
                storageManager.createPhotoFile(
                    eventId = eventId,
                    timestamp = timestamp,
                    suffix = if (isFront) "" else "back",
                )
            }
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (ioException: IOException) {
            return CameraCaptureResult.Failed(
                ioException.message ?: "Gagal menyiapkan berkas foto",
            )
        } catch (securityException: SecurityException) {
            return CameraCaptureResult.Unavailable(
                securityException.message ?: "Akses penyimpanan foto ditolak",
            )
        }

        var session: CameraXSession? = null
        var lifecycleOwner: HeadlessCameraLifecycleOwner? = null
        var captureSucceeded = false
        return try {
            val timedResult = withTimeoutOrNull(CAPTURE_TIMEOUT_MILLIS) {
                val openedSession = sessionProvider.openSession(appContext)
                session = openedSession

                val imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setJpegQuality(JPEG_QUALITY)
                    .build()

                withContext(dispatchers.main) {
                    val owner = HeadlessCameraLifecycleOwner().also {
                        lifecycleOwner = it
                        it.start()
                    }
                    openedSession.unbindAll()
                    if (isFront) {
                        openedSession.bindFrontImageCapture(owner, imageCapture)
                    } else {
                        openedSession.bindBackImageCapture(owner, imageCapture)
                    }
                }

                takePicture(
                    session = openedSession,
                    imageCapture = imageCapture,
                    outputFile = outputFile,
                )
            }

            if (timedResult == null) {
                CameraCaptureResult.Failed("Waktu pengambilan foto habis")
            } else {
                captureSucceeded = timedResult is CameraCaptureResult.Captured
                timedResult
            }
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (securityException: SecurityException) {
            CameraCaptureResult.Unavailable(
                securityException.message ?: "Izin kamera tidak tersedia",
            )
        } catch (unavailableException: CameraInfoUnavailableException) {
            CameraCaptureResult.Unavailable(
                unavailableException.message ?: unavailableReason,
            )
        } catch (illegalArgumentException: IllegalArgumentException) {
            CameraCaptureResult.Unavailable(
                illegalArgumentException.message ?: unavailableReason,
            )
        } catch (illegalStateException: IllegalStateException) {
            CameraCaptureResult.Failed(
                illegalStateException.message ?: "Kamera tidak dalam status siap",
            )
        } catch (throwable: Throwable) {
            CameraCaptureResult.Failed(
                throwable.message ?: if (isFront) {
                    "Gagal mengambil foto kamera depan"
                } else {
                    "Gagal mengambil foto kamera belakang"
                },
            )
        } finally {
            withContext(NonCancellable) {
                withContext(dispatchers.main) {
                    try {
                        session?.unbindAll()
                    } catch (_: Throwable) {
                        // Best-effort unbind to guarantee camera hardware release.
                    }
                    try {
                        lifecycleOwner?.destroy()
                    } catch (_: Throwable) {
                        // Best-effort lifecycle teardown.
                    }
                }
                if (!captureSucceeded) {
                    withContext(dispatchers.io) {
                        deletePartialFile(outputFile)
                    }
                }
            }
        }
    }

    private suspend fun takePicture(
        session: CameraXSession,
        imageCapture: ImageCapture,
        outputFile: File,
    ): CameraCaptureResult = suspendCancellableCoroutine { continuation ->
        session.takePicture(
            imageCapture = imageCapture,
            outputFile = outputFile,
            executor = cameraExecutor,
            onSaved = {
                if (!continuation.isActive) {
                    deletePartialFile(outputFile)
                    return@takePicture
                }
                if (outputFile.exists() && outputFile.length() > 0L) {
                    continuation.resume(
                        CameraCaptureResult.Captured(
                            filePath = outputFile.absolutePath,
                            fileSize = outputFile.length(),
                        ),
                    )
                } else {
                    deletePartialFile(outputFile)
                    continuation.resume(
                        CameraCaptureResult.Failed("Berkas foto kosong"),
                    )
                }
            },
            onError = { exception ->
                deletePartialFile(outputFile)
                if (!continuation.isActive) {
                    return@takePicture
                }
                continuation.resume(
                    CameraCaptureResult.Failed(
                        exception.message ?: "Gagal mengambil foto (${exception.imageCaptureError})",
                    ),
                )
            },
        )
    }

    private fun deletePartialFile(outputFile: File) {
        try {
            if (!storageManager.deleteFileSafely(outputFile.absolutePath) && outputFile.exists()) {
                outputFile.delete()
            }
        } catch (_: Throwable) {
            // Best-effort partial file cleanup.
        }
    }

    private class HeadlessCameraLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)

        override val lifecycle: Lifecycle
            get() = registry

        fun start() {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun destroy() {
            if (registry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            }
            if (registry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            }
            if (registry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
        }
    }

    private class DefaultCameraXSessionProvider : CameraXSessionProvider {
        override suspend fun openSession(context: Context): CameraXSession {
            val provider = awaitListenableFuture(
                future = ProcessCameraProvider.getInstance(context),
                executor = ContextCompat.getMainExecutor(context),
            )
            return DefaultCameraXSession(provider)
        }
    }

    private class DefaultCameraXSession(
        private val provider: ProcessCameraProvider,
    ) : CameraXSession {
        override fun bindFrontImageCapture(
            lifecycleOwner: LifecycleOwner,
            imageCapture: ImageCapture,
        ) {
            provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_FRONT_CAMERA,
                imageCapture,
            )
        }

        override fun bindBackImageCapture(
            lifecycleOwner: LifecycleOwner,
            imageCapture: ImageCapture,
        ) {
            provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                imageCapture,
            )
        }

        override fun takePicture(
            imageCapture: ImageCapture,
            outputFile: File,
            executor: Executor,
            onSaved: () -> Unit,
            onError: (ImageCaptureException) -> Unit,
        ) {
            val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
            imageCapture.takePicture(
                outputOptions,
                executor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        onSaved()
                    }

                    override fun onError(exception: ImageCaptureException) {
                        onError(exception)
                    }
                },
            )
        }

        override fun unbindAll() {
            provider.unbindAll()
        }
    }

    private companion object {
        const val CAPTURE_TIMEOUT_MILLIS = 4_000L
        const val JPEG_QUALITY = 80
        const val FRONT_CAMERA_UNAVAILABLE_REASON = "Kamera depan tidak tersedia"
        const val BACK_CAMERA_UNAVAILABLE_REASON = "Kamera belakang tidak tersedia"

        fun createDefaultCameraExecutor(): Executor =
            Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "xguard-camera-capture").apply {
                    isDaemon = true
                }
            }

        suspend fun <T> awaitListenableFuture(
            future: ListenableFuture<T>,
            executor: Executor,
        ): T {
            if (future.isDone) {
                return try {
                    future.get()
                } catch (executionException: ExecutionException) {
                    throw executionException.cause ?: executionException
                }
            }
            return suspendCancellableCoroutine { continuation ->
                future.addListener(
                    {
                        if (!continuation.isActive) return@addListener
                        try {
                            continuation.resume(future.get())
                        } catch (executionException: ExecutionException) {
                            continuation.resumeWithException(
                                executionException.cause ?: executionException,
                            )
                        } catch (throwable: Throwable) {
                            continuation.resumeWithException(throwable)
                        }
                    },
                    executor,
                )
            }
        }
    }
}
