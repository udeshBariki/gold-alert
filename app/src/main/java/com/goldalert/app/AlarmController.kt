package com.goldalert.app

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Plays a looping alarm sound on AudioAttributes.USAGE_ALARM (bypasses silent/vibrate ringer mode)
 * with strong repeating vibration, and automatically stops after 60 seconds if not dismissed.
 */
class AlarmController(private val context: Context) {

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var autoStopRunnable: Runnable? = null

    fun startAlarm(durationMs: Long = AUTO_STOP_MS, onAutoStopped: (() -> Unit)? = null) {
        synchronized(lock) {
            stopInternal()
            startAudio()
            startVibration()

            val runnable = Runnable {
                stopAlarm()
                onAutoStopped?.invoke()
            }
            autoStopRunnable = runnable
            mainHandler.postDelayed(runnable, durationMs)
        }
    }

    fun stopAlarm() {
        synchronized(lock) {
            stopInternal()
        }
    }

    private fun startAudio() {
        val alarmUri: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return

        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, alarmUri)
                isLooping = true
                prepare()
                start()
            }
            mediaPlayer = player
        } catch (_: Exception) {
            // If primary alarm URI fails on a vendor ROM, try fallback notification sound once.
            try {
                val fallback = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) ?: return
                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(context, fallback)
                    isLooping = true
                    prepare()
                    start()
                }
                mediaPlayer = player
            } catch (_: Exception) {
                mediaPlayer = null
            }
        }
    }

    private fun startVibration() {
        val vib = resolveVibrator() ?: return
        if (!vib.hasVibrator()) return
        vibrator = vib

        val timings = longArrayOf(0L, 650L, 300L, 650L, 450L)
        val amplitudes = intArrayOf(0, 255, 0, 255, 0)
        val effect = VibrationEffect.createWaveform(timings, amplitudes, 0)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vib.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vib.vibrate(effect, attrs)
            }
        } catch (_: Exception) {
            // Ignore vibration failures on devices restricting haptic hardware.
        }
    }

    private fun resolveVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun stopInternal() {
        autoStopRunnable?.let { mainHandler.removeCallbacks(it) }
        autoStopRunnable = null

        mediaPlayer?.let { player ->
            try {
                if (player.isPlaying) player.stop()
            } catch (_: Exception) {
            }
            try {
                player.release()
            } catch (_: Exception) {
            }
        }
        mediaPlayer = null

        vibrator?.let { vib ->
            try {
                vib.cancel()
            } catch (_: Exception) {
            }
        }
        vibrator = null
    }

    companion object {
        const val AUTO_STOP_MS = 60_000L
    }
}
