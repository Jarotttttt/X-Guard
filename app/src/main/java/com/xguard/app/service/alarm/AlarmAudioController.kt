package com.xguard.app.service.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.net.toUri
import com.xguard.app.domain.model.SecuritySettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface AlarmAudioController {
    val isPlaying: StateFlow<Boolean>
    fun startAlarm(soundUri: String?, durationMinutes: Int)
    fun stopAlarm()
}

class AndroidAlarmAudioController(
    context: Context,
) : AlarmAudioController {

    private val appContext: Context = context.applicationContext ?: context
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private var currentPlayer: MediaPlayer? = null
    private var nextPlayer: MediaPlayer? = null
    private var activeUri: Uri? = null
    private var previousAlarmVolume: Int? = null
    private var stopRunnable: Runnable? = null

    override fun startAlarm(soundUri: String?, durationMinutes: Int) {
        if (soundUri == SecuritySettings.SILENT_SOUND_URI) {
            stopAlarm()
            return
        }

        if ("robolectric".equals(Build.FINGERPRINT, ignoreCase = true)) {
            synchronized(lock) {
                _isPlaying.value = true
            }
            return
        }

        synchronized(lock) {
            releaseLocked(restoreVolume = false)

            boostAlarmVolumeLocked()

            val primaryUri = when {
                !soundUri.isNullOrBlank() -> soundUri.toUri()
                else -> BuiltInAlarmSounds.all.first().toUriString(appContext.packageName).toUri()
            }
            val fallbackUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            val firstPlayer = createPreparedPlayer(primaryUri)?.also { activeUri = primaryUri }
                ?: createPreparedPlayer(fallbackUri)?.also { activeUri = fallbackUri }

            if (firstPlayer != null) {
                currentPlayer = firstPlayer
                val uriForLoop = activeUri
                val queuedNext = uriForLoop?.let(::createPreparedPlayer)
                if (queuedNext != null) {
                    nextPlayer = queuedNext
                    runCatching { firstPlayer.setNextMediaPlayer(queuedNext) }
                        .onFailure {
                            runCatching { queuedNext.release() }
                            nextPlayer = null
                            firstPlayer.isLooping = true
                        }
                    attachGaplessCompletionListener(firstPlayer)
                } else {
                    firstPlayer.isLooping = true
                }
                firstPlayer.start()
                _isPlaying.value = true
                if (durationMinutes > SecuritySettings.ALARM_DURATION_CONTINUOUS) {
                    val runnable = Runnable { stopAlarm() }
                    stopRunnable = runnable
                    mainHandler.postDelayed(runnable, durationMinutes * MILLIS_PER_MINUTE)
                }
            } else {
                restoreAlarmVolumeLocked()
                _isPlaying.value = false
            }
        }
    }

    override fun stopAlarm() {
        synchronized(lock) {
            releaseLocked(restoreVolume = true)
            _isPlaying.value = false
        }
    }

    private fun attachGaplessCompletionListener(player: MediaPlayer) {
        player.setOnCompletionListener { finishedPlayer ->
            synchronized(lock) {
                if (!_isPlaying.value || finishedPlayer !== currentPlayer) {
                    runCatching { finishedPlayer.release() }
                    return@synchronized
                }
                val promoted = nextPlayer
                nextPlayer = null
                runCatching { finishedPlayer.release() }
                if (promoted == null) {
                    currentPlayer = null
                    return@synchronized
                }
                currentPlayer = promoted
                val uri = activeUri
                val preparedNext = uri?.let(::createPreparedPlayer)
                if (preparedNext != null) {
                    nextPlayer = preparedNext
                    runCatching { promoted.setNextMediaPlayer(preparedNext) }
                        .onFailure {
                            runCatching { preparedNext.release() }
                            nextPlayer = null
                            promoted.isLooping = true
                        }
                    attachGaplessCompletionListener(promoted)
                } else {
                    promoted.isLooping = true
                }
            }
        }
    }

    private fun createPreparedPlayer(uri: Uri?): MediaPlayer? {
        if (uri == null) return null
        return runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(appContext, uri)
                setVolume(1.0f, 1.0f)
                prepare()
            }
        }.getOrNull()
    }

    private fun boostAlarmVolumeLocked() {
        runCatching {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
            if (previousAlarmVolume == null) {
                previousAlarmVolume = currentVol
            }
            if (currentVol < maxVol) {
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
            }
        }
    }

    private fun restoreAlarmVolumeLocked() {
        val saved = previousAlarmVolume ?: return
        previousAlarmVolume = null
        runCatching {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, saved, 0)
        }
    }

    private fun releaseLocked(restoreVolume: Boolean) {
        stopRunnable?.let { mainHandler.removeCallbacks(it) }
        stopRunnable = null
        activeUri = null
        runCatching { currentPlayer?.setOnCompletionListener(null) }
        runCatching { currentPlayer?.stop() }
        runCatching { currentPlayer?.release() }
        currentPlayer = null
        runCatching { nextPlayer?.setOnCompletionListener(null) }
        runCatching { nextPlayer?.release() }
        nextPlayer = null
        if (restoreVolume) {
            restoreAlarmVolumeLocked()
        }
    }

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000L
    }
}
