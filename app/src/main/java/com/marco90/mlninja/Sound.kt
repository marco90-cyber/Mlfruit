package com.marco90.mlninja

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

enum class Sfx { SWOOSH, CUT, CRITICAL, COMBO, BOMB, BOOM, ICE, CRAZY, GOLD, LIFE, MISS, TICK, GO, OVER, RECORD, TAP }

/** Sintetizzatore del gioco: tutti i suoni nascono da qui, nessun file audio nell'APK. */
object Synth {
    const val RATE = 22050
    private const val TAU = 2.0 * PI

    private fun buffer(seconds: Float) = FloatArray((seconds * RATE).toInt())

    /** Nota che scivola da [f0] a [f1] e si spegne. */
    private fun FloatArray.slide(at: Float, f0: Float, f1: Float, dur: Float, vol: Float) {
        val from = (at * RATE).toInt()
        val n = (dur * RATE).toInt()
        var phase = 0.0
        for (i in 0 until n) {
            val t = i / n.toFloat()
            phase += TAU * (f0 * (f1 / f0).toDouble().pow(t.toDouble())) / RATE
            if (from + i < size) this[from + i] += (sin(phase) * vol * (1f - t) * min(i / 60f, 1f)).toFloat()
        }
    }

    /** Fruscio: rumore filtrato da [c0] a [c1] Hz. [attack] è la parte di durata in cui sale. */
    private fun FloatArray.hiss(at: Float, dur: Float, vol: Float, c0: Float, c1: Float, attack: Float, low: Float = 0f) {
        val random = Random(5)
        val from = (at * RATE).toInt()
        val n = (dur * RATE).toInt()
        var a = 0f
        var b = 0f
        var floor = 0f
        for (i in 0 until n) {
            val t = i / n.toFloat()
            val k = 1f - exp(-TAU * (c0 + (c1 - c0) * t) / RATE).toFloat()
            a += k * (random.nextFloat() * 2f - 1f - a)
            b += k * (a - b)
            floor += (1f - exp(-TAU * low / RATE).toFloat()) * (b - floor)
            val env = if (t < attack) t / attack else ((1f - t) / (1f - attack)).let { it * it }
            if (from + i < size) this[from + i] += (b - floor) * vol * env
        }
    }

    private fun FloatArray.bell(at: Float, f: Float, dur: Float, vol: Float) {
        val from = (at * RATE).toInt()
        val n = (dur * RATE).toInt()
        for (i in 0 until n) {
            if (from + i >= size) return
            val s = i / RATE.toDouble()
            val fade = min(i / 40f, 1f) * min((n - i) / 200f, 1f)
            val v = sin(TAU * f * s) * exp(-4.0 * s / dur) +
                0.35 * sin(TAU * f * 2.76 * s) * exp(-9.0 * s / dur) +
                0.15 * sin(TAU * f * 5.4 * s) * exp(-16.0 * s / dur)
            this[from + i] += (v * vol * fade).toFloat()
        }
    }

    /** Corda pizzicata (Karplus-Strong), tipo koto. Con [wrap] la coda rientra dall'inizio. */
    private fun FloatArray.pluck(at: Float, f: Float, dur: Float, vol: Float, wrap: Boolean = false) {
        val random = Random((f * 10).toInt())
        val n = (dur * RATE).toInt()
        val period = max((RATE / f).toInt(), 2)
        val string = FloatArray(period) { random.nextFloat() * 2f - 1f }
        for (pass in 0..1) for (i in 1 until period) string[i] = (string[i] + string[i - 1]) / 2f
        val middle = string.average().toFloat()   // senza, la corda parte con uno scatto
        for (i in 0 until period) string[i] -= middle
        val from = (at * RATE).toInt()
        for (i in 0 until n) {
            val p = i % period
            val v = string[p]
            string[p] = (v + string[(p + 1) % period]) * 0.4985f
            val to = if (wrap) (from + i) % size else from + i
            if (to >= size) return
            this[to] += v * vol * min((n - i) / 600f, 1f)
        }
    }

    fun effect(sfx: Sfx): FloatArray = when (sfx) {
        Sfx.SWOOSH -> buffer(0.24f).apply { hiss(0f, 0.24f, 1.6f, 900f, 3800f, 0.55f, 500f) }
        Sfx.CUT -> buffer(0.2f).apply {
            hiss(0f, 0.05f, 1.6f, 7000f, 4000f, 0.05f, 900f)   // la lama
            hiss(0.015f, 0.17f, 2.0f, 2600f, 500f, 0.08f)      // la polpa
            slide(0.01f, 340f, 90f, 0.12f, 0.45f)
        }
        Sfx.CRITICAL -> buffer(0.7f).apply {
            hiss(0f, 0.08f, 1.8f, 8000f, 4000f, 0.05f, 900f)
            slide(0f, 260f, 60f, 0.25f, 0.6f)
            bell(0.02f, 1760f, 0.6f, 0.3f)
            bell(0.07f, 2637f, 0.6f, 0.2f)
        }
        Sfx.COMBO -> buffer(0.6f).apply {
            bell(0f, 784f, 0.4f, 0.35f); bell(0.07f, 1047f, 0.4f, 0.35f); bell(0.14f, 1319f, 0.45f, 0.35f)
        }
        Sfx.BOMB -> buffer(1.4f).apply {
            hiss(0f, 1.4f, 3.2f, 2600f, 90f, 0.01f)
            slide(0f, 110f, 32f, 0.9f, 0.9f)
        }
        Sfx.BOOM -> buffer(1.3f).apply {
            hiss(0f, 0.9f, 2.4f, 3800f, 200f, 0.01f)
            slide(0f, 140f, 45f, 0.6f, 0.7f)
            listOf(1047f, 1319f, 1568f, 2093f).forEachIndexed { i, f -> bell(0.12f + i * 0.08f, f, 0.8f, 0.22f) }
        }
        Sfx.ICE -> buffer(1.1f).apply {
            listOf(3136f, 2637f, 2093f, 1568f, 2349f).forEachIndexed { i, f -> bell(i * 0.06f, f, 0.8f, 0.2f) }
            hiss(0f, 0.6f, 0.5f, 7000f, 5000f, 0.2f, 3000f)
        }
        Sfx.CRAZY -> buffer(0.9f).apply {
            listOf(523f, 659f, 784f, 1047f, 1319f, 1568f).forEachIndexed { i, f -> pluck(i * 0.07f, f, 0.5f, 0.6f) }
            slide(0f, 200f, 900f, 0.45f, 0.18f)
        }
        Sfx.GOLD -> buffer(0.9f).apply {
            listOf(1047f, 1319f, 1568f, 2093f).forEachIndexed { i, f -> bell(i * 0.055f, f, 0.7f, 0.26f) }
        }
        Sfx.LIFE -> buffer(0.7f).apply { bell(0f, 880f, 0.5f, 0.4f); bell(0.12f, 1319f, 0.55f, 0.4f) }
        Sfx.MISS -> buffer(0.35f).apply { slide(0f, 260f, 95f, 0.33f, 0.7f) }
        Sfx.TICK -> buffer(0.12f).apply { bell(0f, 1320f, 0.12f, 0.5f) }
        Sfx.GO -> buffer(1.4f).apply {
            bell(0f, 220f, 1.4f, 0.35f); bell(0f, 331f, 1.2f, 0.22f); bell(0f, 587f, 0.9f, 0.14f)
        }
        Sfx.OVER -> buffer(1.6f).apply {
            listOf(587f, 523f, 440f, 294f).forEachIndexed { i, f -> pluck(i * 0.17f, f, 1.0f, 0.8f) }
        }
        Sfx.RECORD -> buffer(1.7f).apply {
            listOf(523f, 659f, 784f, 1047f, 784f, 1047f, 1319f)
                .forEachIndexed { i, f -> bell(i * 0.12f, f, 0.8f, 0.3f); pluck(i * 0.12f, f / 2f, 0.7f, 0.35f) }
        }
        Sfx.TAP -> buffer(0.07f).apply { slide(0f, 760f, 480f, 0.07f, 0.6f) }
    }

    /** Sottofondo: koto sulla scala pentatonica, basso e tamburo leggero. Si ripete senza stacco. */
    fun music(): FloatArray {
        val beat = 60f / 100f
        val out = buffer(beat * 64)
        val random = Random(21)
        // re, fa, sol, la, do su due ottave
        val scale = listOf(294f, 349f, 392f, 440f, 523f, 587f, 698f, 784f, 880f)
        val roots = listOf(73.4f, 73.4f, 98f, 110f)
        fun phrase(seed: Int): List<Pair<Float, Int>> {
            val r = Random(seed)
            var note = 3 + r.nextInt(3)
            val list = ArrayList<Pair<Float, Int>>()
            var t = 0f
            while (t < 15f) {
                list.add(t to note)
                t += listOf(0.5f, 0.5f, 1f, 1f, 1.5f)[r.nextInt(5)]
                note = (note + listOf(-2, -1, -1, 1, 1, 2)[r.nextInt(6)]).coerceIn(0, scale.size - 1)
            }
            list[list.size - 1] = list.last().first to 0
            return list
        }
        val a = phrase(4)
        val b = phrase(9)
        listOf(a, a, b, a).forEachIndexed { part, notes ->
            for ((t, note) in notes) {
                out.pluck((part * 16 + t) * beat, scale[note], 1.6f, 0.42f + random.nextFloat() * 0.12f, wrap = true)
            }
        }
        for (bar in 0 until 16) {
            val at = bar * 4 * beat
            out.pluck(at, roots[bar % 4], 2.2f, 0.7f, wrap = true)
            out.pluck(at + 2.5f * beat, roots[bar % 4] * 1.5f, 1.4f, 0.4f, wrap = true)
            out.slide(at, 120f, 48f, 0.28f, 0.5f)
            out.slide(at + 2.5f * beat, 105f, 48f, 0.2f, 0.28f)
            if (bar % 4 == 3) out.slide(at + 3.5f * beat, 130f, 55f, 0.2f, 0.32f)
        }
        return out
    }

    /** File WAV mono a 16 bit, portato al volume massimo [peak]. */
    fun wav(samples: FloatArray, peak: Float = 0.9f): ByteArray {
        val top = max(samples.maxOf { kotlin.math.abs(it) }, 0.0001f)
        val data = samples.size * 2
        val out = java.nio.ByteBuffer.allocate(44 + data).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray())
        out.putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
        out.put("data".toByteArray()).putInt(data)
        for (s in samples) out.putShort((s / top * peak * 32767f).toInt().toShort())
        return out.array()
    }
}

/** Riproduce effetti e musica. I suoni si generano una volta sola, in sottofondo, e restano in cache. */
class GameAudio(private val context: Context) {
    var effects = true
    var music = true
        set(on) { field = on; refresh() }

    private val main = Handler(Looper.getMainLooper())
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pool = SoundPool.Builder().setMaxStreams(10).setAudioAttributes(attributes).build()
    @Volatile private var ids: Map<Sfx, Int> = emptyMap()
    private var player: MediaPlayer? = null
    private var visible = false
    private var released = false

    init {
        Thread {
            // se lo spazio è finito il gioco resta muto, ma funziona
            runCatching {
                val loaded = HashMap<Sfx, Int>()
                for (sfx in Sfx.values()) {
                    val file = cached(sfx.name) { Synth.wav(Synth.effect(sfx)) }
                    loaded[sfx] = pool.load(file.path, 1)
                    ids = HashMap(loaded)
                }
                val song = cached("MUSIC") { Synth.wav(Synth.music(), 0.8f) }
                main.post { runCatching { prepare(song) } }
            }
        }.start()
    }

    private fun cached(name: String, make: () -> ByteArray): File {
        val file = File(context.cacheDir, "audio1_$name.wav")
        if (!file.exists()) {
            val part = File(context.cacheDir, "audio1_$name.part")
            part.writeBytes(make())
            part.renameTo(file)
        }
        return file
    }

    private fun prepare(song: File) {
        if (released) return
        player = MediaPlayer().apply {
            setAudioAttributes(attributes)
            setDataSource(song.path)
            isLooping = true
            setVolume(0.28f, 0.28f)
            prepare()
        }
        refresh()
    }

    private fun refresh() {
        val p = player ?: return
        runCatching {
            if (visible && music) {
                // se stai già ascoltando la tua musica, quella del gioco non parte
                val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                if (!p.isPlaying && !manager.isMusicActive) p.start()
            } else if (p.isPlaying) p.pause()
        }
    }

    fun play(sfx: Sfx, volume: Float = 1f, rate: Float = 1f) {
        val id = ids[sfx] ?: return
        if (effects) pool.play(id, volume, volume, 1, 0, rate.coerceIn(0.5f, 2f))
    }

    fun resume() { visible = true; refresh() }

    fun pause() { visible = false; refresh() }

    fun release() {
        released = true
        player?.release()
        player = null
        pool.release()
    }
}
