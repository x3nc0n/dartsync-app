package io.github.x3nc0n.dartsync.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.speech.tts.TextToSpeech
import io.github.x3nc0n.dartsync.data.Settings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val RATE = 22_050

private enum class Wave { SINE, TRIANGLE, SAW, SQUARE }

/** Times and durations are in seconds. The pitch glides from [freq] to [to]. */
private data class Note(
    val freq: Double,
    val start: Double,
    val length: Double,
    val wave: Wave = Wave.TRIANGLE,
    val gain: Double = 0.5,
    val to: Double = freq,
    val vibrato: Double = 0.0,
)

/** All effects are synthesised, so the app ships no audio files. */
enum class Effect {
    BULL,
    DOUBLE_BULL,
    MISS,
    BUST,
    ALL_MISS,
    ALL_TRIPLE,
    VICTORY,
    MARK,
}

private fun notes(effect: Effect): List<Note> = when (effect) {
    Effect.BULL -> listOf(Note(880.0, 0.0, 0.4, Wave.SINE), Note(1320.0, 0.02, 0.4, Wave.SINE, 0.3))
    Effect.DOUBLE_BULL -> listOf(660.0, 880.0, 1320.0, 1760.0)
        .mapIndexed { i, f -> Note(f, i * 0.08, 0.35, Wave.SINE, 0.4) }
    Effect.MISS -> listOf(Note(200.0, 0.0, 0.25, Wave.SQUARE, 0.2, to = 90.0))
    Effect.BUST -> listOf(
        Note(150.0, 0.0, 0.22, Wave.SAW, 0.35),
        Note(110.0, 0.26, 0.45, Wave.SAW, 0.35, to = 80.0),
    )
    Effect.ALL_MISS -> listOf(
        Note(311.0, 0.0, 0.3, Wave.SAW, 0.3),
        Note(294.0, 0.32, 0.3, Wave.SAW, 0.3),
        Note(277.0, 0.64, 0.3, Wave.SAW, 0.3),
        Note(262.0, 0.96, 0.8, Wave.SAW, 0.3, to = 247.0, vibrato = 6.0),
    )
    Effect.ALL_TRIPLE -> listOf(523.0, 659.0, 784.0, 1047.0, 784.0, 1047.0, 1319.0)
        .mapIndexed { i, f -> Note(f, i * 0.09, 0.2, Wave.SQUARE, 0.2) }
    Effect.VICTORY -> listOf(523.0, 523.0, 523.0, 698.0, 880.0)
        .mapIndexed { i, f -> Note(f, i * 0.14, if (i == 4) 0.9 else 0.13, Wave.SQUARE, 0.2) } +
        listOf(Note(440.0, 0.56, 0.9), Note(523.0, 0.56, 0.9))
    Effect.MARK -> listOf(Note(1900.0, 0.0, 0.14, Wave.SINE, 0.35, to = 2300.0, vibrato = 30.0))
}

private fun render(notes: List<Note>): ShortArray {
    val out = FloatArray((notes.maxOf { it.start + it.length } * RATE).toInt() + 1)
    for (n in notes) {
        val first = (n.start * RATE).toInt()
        val count = (n.length * RATE).toInt()
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / RATE
            val freq = n.freq + (n.to - n.freq) * i / count + n.vibrato * sin(2 * PI * 6 * t)
            phase += freq / RATE
            val p = phase - floor(phase)
            val sample = when (n.wave) {
                Wave.SINE -> sin(2 * PI * p)
                Wave.TRIANGLE -> 1 - 4 * abs(p - 0.5)
                Wave.SAW -> 2 * p - 1
                Wave.SQUARE -> if (p < 0.5) 1.0 else -1.0
            }
            // Short attack and an exponential tail avoid clicks.
            val envelope = min(1.0, t / 0.004) * exp(-3.0 * t / n.length) * min(1.0, (n.length - t) / 0.01)
            out[first + i] += (sample * envelope * n.gain).toFloat()
        }
    }
    return ShortArray(out.size) { (out[it].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort() }
}

class Sounds(private val context: Context, var settings: Settings) {
    private val handler = Handler(HandlerThread("sounds").apply { start() }.looper)
    private val cache = mutableMapOf<String, ShortArray>()
    private var tts: TextToSpeech? = null
    private var pending: String? = null
    private var ttsReady = false

    fun play(effect: Effect, times: Int = 1) {
        if (!settings.sound) return
        repeat(times) { start(effect.name, it * 180L) { render(notes(effect)) } }
    }

    /** Short click for ordinary hits, pitched and repeated by multiplier. */
    fun blip(mult: Int) {
        if (!settings.sound) return
        val count = max(mult, 1)
        start("blip$count", 0) {
            render(List(count) { Note(520.0 + it * 220, it * 0.07, 0.09, gain = 0.4) })
        }
    }

    private fun start(key: String, delay: Long, make: () -> ShortArray) {
        val volume = settings.volume.toFloat()
        handler.postDelayed({
            val data = cache.getOrPut(key, make)
            // Audio is optional: a busy or missing output must never stop a game.
            runCatching {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(data.size * 2)
                    .build()
                track.write(data, 0, data.size)
                track.setVolume(volume)
                track.play()
                handler.postDelayed({ track.release() }, data.size * 1000L / RATE + 200)
            }
        }, delay)
    }

    fun say(text: String) {
        if (!settings.voice) return
        val engine = tts
        if (engine == null) {
            pending = text
            tts = TextToSpeech(context) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                pending?.let(::speak)
                pending = null
            }
        } else if (ttsReady) {
            speak(text)
        } else {
            pending = text
        }
    }

    private fun speak(text: String) {
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, settings.volume.toFloat())
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "caller")
    }
}
