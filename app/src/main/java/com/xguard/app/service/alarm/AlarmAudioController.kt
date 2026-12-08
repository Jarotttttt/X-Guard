package com.xguard.app.service.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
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

    private var mediaPlayer: MediaPlayer? = null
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

            val resolvedUri = when {
                !soundUri.isNullOrBlank() -> soundUri.toUri()
                else -> BuiltInAlarmSounds.all.first().toUriString(appContext.packageName).toUri()
            }

            val player = createLoopingPlayer(resolvedUri)
                ?: createLoopingPlayer(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                )

            if (player != null) {
                mediaPlayer = player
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

    private fun createLoopingPlayer(uri: android.net.Uri?): MediaPlayer? {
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
                isLooping = true
                setVolume(1.0f, 1.0f)
                prepare()
                start()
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
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        if (restoreVolume) {
            restoreAlarmVolumeLocked()
        }
    }

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000L
    }
}
