package com.alaacodes.chromasort

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Lightweight procedural sound effects (AudioTrack sine / chime tones) and haptic feedback. */
class SoundFx(context: Context) {
    enum class Sfx { TAP, SELECT, POUR, INVALID, COMPLETE, WIN, UNDO }

    private val appContext = context.applicationContext
    private val cache = HashMap<Sfx, ShortArray>()
    private val tracks = ArrayList<AudioTrack>()

    private val vibrator: Vibrator? by lazy {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
        } catch (t: Throwable) { null }
    }

    private val sampleRate = 22050

    /** notes: list of (frequency Hz, duration ms) played in sequence, with exponential decay. */
    private fun synth(notes: List<Pair<Double, Int>>, decay: Double = 4.0): ShortArray {
        val total = notes.sumOf { it.second } * sampleRate / 1000
        val out = ShortArray(total)
        var pos = 0
        for ((freq, ms) in notes) {
            val n = ms * sampleRate / 1000
            for (i in 0 until n) {
                val t = i.toDouble() / sampleRate
                val env = exp(-decay * i / n) * (if (i < 80) i / 80.0 else 1.0)
                val v = sin(2 * PI * freq * t) * 0.8 + sin(4 * PI * freq * t) * 0.2
                if (pos < out.size) out[pos++] = (v * env * 0.55 * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return out
    }

    private fun samples(s: Sfx): ShortArray = cache.getOrPut(s) {
        when (s) {
            Sfx.TAP -> synth(listOf(880.0 to 45), 6.0)
            Sfx.SELECT -> synth(listOf(660.0 to 60), 5.0)
            Sfx.POUR -> synth(listOf(520.0 to 70, 700.0 to 90), 3.0)
            Sfx.INVALID -> synth(listOf(180.0 to 120), 3.0)
            Sfx.UNDO -> synth(listOf(600.0 to 50, 450.0 to 70), 4.0)
            Sfx.COMPLETE -> synth(listOf(784.0 to 90, 988.0 to 90, 1319.0 to 180), 3.0)
            Sfx.WIN -> synth(listOf(523.0 to 110, 659.0 to 110, 784.0 to 110, 1047.0 to 320), 2.5)
        }
    }

    fun play(s: Sfx, enabled: Boolean) {
        if (!enabled) return
        try {
            val data = samples(s)
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(data.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(data, 0, data.size)
            synchronized(tracks) {
                tracks.removeAll { t ->
                    val done = try { t.playState != AudioTrack.PLAYSTATE_PLAYING } catch (e: Throwable) { true }
                    if (done) try { t.release() } catch (_: Throwable) {}
                    done
                }
                tracks.add(track)
            }
            track.play()
        } catch (_: Throwable) {
        }
    }

    fun haptic(enabled: Boolean, strong: Boolean = false) {
        if (!enabled) return
        try {
            val v = vibrator ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(if (strong) 45 else 18, if (strong) 180 else 90))
            else @Suppress("DEPRECATION") v.vibrate(if (strong) 45 else 18)
        } catch (_: Throwable) {}
    }

    fun release() {
        synchronized(tracks) {
            tracks.forEach { try { it.release() } catch (_: Throwable) {} }
            tracks.clear()
        }
    }
}
