package com.ochilboy.keyboard.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.ochilboy.keyboard.R
import com.ochilboy.keyboard.model.SoundPreset
import kotlin.random.Random

class SoundEngine(private val context: Context) {

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val kbIds = listOf(
        soundPool.load(context, R.raw.kb_1, 1),
        soundPool.load(context, R.raw.kb_2, 1),
        soundPool.load(context, R.raw.kb_3, 1)
    )

    private val penIds = listOf(
        soundPool.load(context, R.raw.pen_1, 1),
        soundPool.load(context, R.raw.pen_2, 1),
        soundPool.load(context, R.raw.pen_3, 1)
    )

    private val voiceStartId = soundPool.load(context, R.raw.voice_start, 1)
    private val voiceStopId = soundPool.load(context, R.raw.voice_stop, 1)

    fun playKeyFeedback(preset: SoundPreset, volume: Float, haptic: Boolean) {
        if (haptic) vibratePattern(longArrayOf(0, 18))
        if (preset == SoundPreset.NONE || volume <= 0.01f) return

        val soundId = when (preset) {
            SoundPreset.NONE -> return
            SoundPreset.COMPUTER -> kbIds.random()
            SoundPreset.PEN_PAPER -> penIds.random()
        }
        val rate = 0.96f + Random.nextFloat() * 0.08f
        val v = volume.coerceIn(0f, 1f)
        soundPool.play(soundId, v, v, 1, 0, rate)
    }

    fun playVoiceStart() {
        soundPool.play(voiceStartId, 0.9f, 0.9f, 2, 0, 1.0f)
        vibratePattern(longArrayOf(0, 45))
    }

    fun playVoiceStop() {
        soundPool.play(voiceStopId, 0.9f, 0.9f, 2, 0, 1.0f)
        vibratePattern(longArrayOf(0, 30, 50, 30))
    }

    fun vibrateVoiceResult() = vibratePattern(longArrayOf(0, 65))
    fun vibrateClipboardPaste() = vibratePattern(longArrayOf(0, 40))

    private fun vibratePattern(timings: LongArray) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(timings, -1)
            }
        } catch (_: Exception) {
        }
    }

    fun release() {
        soundPool.release()
    }
}
