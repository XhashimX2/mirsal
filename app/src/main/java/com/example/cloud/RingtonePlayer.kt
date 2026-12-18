package com.example.cloud

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object RingtonePlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var activeRingtone: Ringtone? = null

    @Volatile
    private var activeMediaPlayer: MediaPlayer? = null

    @Volatile
    private var activeVibrator: Vibrator? = null

    private var autoStopJob: Job? = null

    fun startRinging(
        context: Context,
        ringtoneUriString: String?,
        vibrate: Boolean,
        autoStopMillis: Long = 35_000L
    ) {
        stopRinging()
        val appContext = context.applicationContext
        val uri = parseRingtoneUri(ringtoneUriString)

        startAudio(appContext, uri)
        if (vibrate) {
            startVibration(appContext)
        }

        if (autoStopMillis > 0L) {
            autoStopJob = scope.launch {
                delay(autoStopMillis)
                stopRinging()
            }
        }
    }

    fun playTestAlert(context: Context, ringtoneUriString: String?, vibrate: Boolean) {
        startRinging(
            context = context,
            ringtoneUriString = ringtoneUriString,
            vibrate = vibrate,
            autoStopMillis = 3_500L
        )
    }

    fun stopRinging() {
        autoStopJob?.cancel()
        autoStopJob = null

        runCatching {
            activeRingtone?.let {
                if (it.isPlaying) it.stop()
            }
        }
        activeRingtone = null

        runCatching {
            activeMediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        activeMediaPlayer = null

        runCatching {
            activeVibrator?.cancel()
        }
        activeVibrator = null
    }

    private fun startAudio(context: Context, uri: Uri) {
        // Prefer MediaPlayer for reliable looping across all OEMs, fall back to RingtoneManager
        val startedMediaPlayer = runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
            activeMediaPlayer = mp
            true
        }.getOrDefault(false)

        if (!startedMediaPlayer) {
            runCatching {
                val ringtone = RingtoneManager.getRingtone(context, uri)
                if (ringtone != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        ringtone.isLooping = true
                    }
                    ringtone.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    ringtone.play()
                    activeRingtone = ringtone
                }
            }
        }
    }

    private fun startVibration(context: Context) {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }

            if (vibrator != null && vibrator.hasVibrator()) {
                val pattern = longArrayOf(0L, 550L, 350L, 550L, 1100L)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern, 0)
                }
                activeVibrator = vibrator
            }
        }
    }

    fun parseRingtoneUri(uriString: String?): Uri {
        val parsed = uriString?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
        return parsed
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    fun parseNotificationUri(uriString: String?): Uri {
        val parsed = uriString?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
        return parsed ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    fun resolveSoundTitle(context: Context, uriString: String?, fallback: String): String {
        if (uriString.isNullOrBlank()) return fallback
        return runCatching {
            val uri = Uri.parse(uriString)
            RingtoneManager.getRingtone(context, uri)?.getTitle(context)?.takeIf { it.isNotBlank() }
                ?: fallback
        }.getOrDefault(fallback)
    }
}
