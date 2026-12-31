package com.marco90.mlninja

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import android.os.SystemClock
import java.io.File
import java.time.Duration
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Disegna tutta la frutta (intera e interno) in un'immagine, per controllarla senza telefono. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewTest {
    @Test
    fun disegnaFrutta() {
        val r = 80f
        val cell = 260
        val sheet = Bitmap.createBitmap(cell * 6, (cell + 180) * ((Kind.values().size + 5) / 6), Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(0xFF4A2714.toInt())
        Kind.values().forEachIndexed { i, kind ->
            val s = sprite(kind, r)
            val x = (i % 6) * cell + cell / 2f
            val y = (i / 6) * (cell + 180f)
            c.drawBitmap(s, x - s.width / 2f, y + cell / 2f - s.height / 2f + 10, null)
            if (kind != Kind.BOMB) c.drawBitmap(face(kind, r), x - face(kind, r).width / 2f, y + cell, null)
        }
        File("build").mkdirs()
        File("build/frutta.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun disegnaScena() {
        val w = 780
        val h = 1100
        val r = 92f
        val scene = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(scene)
        c.drawBitmap(wood(w, h, 2f), 0f, 0f, null)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        listOf(Kind.MELON, Kind.LEMON, Kind.PLUM).forEachIndexed { i, kind ->
            val juice = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = kind.juice; alpha = 150 }
            c.save()
            c.translate(190f + i * 200f, 170f + (i % 2) * 130f)
            c.drawPath(splash(r, Random(i)), juice)
            c.restore()
        }
        // limone tagliato con tre inclinazioni diverse, con le due metà separate
        floatArrayOf(0f, 45f, 90f).forEachIndexed { i, cut ->
            for (side in intArrayOf(1, -1)) {
                val n = Math.toRadians(cut + 90.0)
                c.save()
                c.translate(150f + i * 240f + (cos(n) * 95 * side).toFloat(), 750f + (sin(n) * 95 * side).toFloat())
                drawHalf(c, Kind.LEMON, sprite(Kind.LEMON, r), face(Kind.LEMON, r), r, cut, side, paint)
                c.restore()
            }
        }
        File("build").mkdirs()
        File("build/scena.png").outputStream().use { scene.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** La partita vera: menu e schermata lame e sfondi, più i tre sfondi con le quattro lame. */
    @Test
    fun disegnaNegozio() {
        val w = 390
        val h = 844
        val sheet = Bitmap.createBitmap(w * 3, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        val view = GameView(RuntimeEnvironment.getApplication())
        view.layout(0, 0, w, h)
        fun shot(i: Int) {
            c.save()
            c.translate(w * i.toFloat(), 0f)
            c.clipRect(0, 0, w, h)
            view.draw(c)
            c.restore()
        }
        fun tap(x: Float, y: Float) {
            view.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0))
        }
        shot(0)
        tap(w - 46f, h / 2f - 330f + 26f)          // ingranaggio
        shot(1)
        view.back()
        shot(1 + 1)
        tap(w / 2f, h / 2f - 330f + 536f + 36f)    // lame e sfondi
        shot(2)
        view.back()
        shot(0)
        tap(w - 46f, h / 2f - 330f + 26f)
        shot(1)
        File("build").mkdirs()
        File("build/negozio.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun disegnaGhiaccio() {
        val w = 390
        val h = 844
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(image)
        c.drawBitmap(wood(w, h, 1f), 0f, 0f, null)
        listOf(Kind.MELON, Kind.ORANGE, Kind.ICE, Kind.APPLE, Kind.LEMON).forEachIndexed { i, kind ->
            val s = sprite(kind, 46f)
            c.drawBitmap(s, 30f + (i % 3) * 100f, 230f + i * 80f, null)
        }
        c.drawBitmap(frost(w, h, 1f), 0f, 0f, null)
        File("build").mkdirs()
        File("build/ghiaccio.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Banana, mango e pera tagliati con varie inclinazioni, le due metà appena separate. */
    @Test
    fun disegnaTagli() {
        val r = 80f
        val cell = 300
        val kinds = listOf(Kind.BANANA, Kind.MANGO, Kind.TIME, Kind.MEGA)
        val angles = floatArrayOf(0f, 35f, 70f, 110f, 150f)
        val image = Bitmap.createBitmap(cell * angles.size, cell * kinds.size, Bitmap.Config.ARGB_8888)
        val c = Canvas(image)
        c.drawColor(0xFF4A2714.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun size(kind: Kind) = if (kind == Kind.MEGA) 110f else r
        kinds.forEachIndexed { row, kind ->
            angles.forEachIndexed { col, cut ->
                for (side in intArrayOf(1, -1)) {
                    val n = Math.toRadians(cut + 90.0)
                    c.save()
                    c.translate(cell * (col + 0.5f) + (cos(n) * 40 * side).toFloat(),
                        cell * (row + 0.5f) + (sin(n) * 40 * side).toFloat())
                    drawHalf(c, kind, sprite(kind, size(kind)), face(kind, size(kind)), size(kind), cut, side, paint)
                    c.restore()
                }
            }
        }
        File("build").mkdirs()
        File("build/tagli.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Colpi di striscio: il taglio è lontano dal centro. */
    @Test
    fun disegnaStriscio() {
        val r = 80f
        val cell = 300
        val kinds = listOf(Kind.BANANA, Kind.MANGO, Kind.TIME, Kind.ORANGE)
        val offs = floatArrayOf(-0.55f, -0.3f, 0.3f, 0.55f)
        val image = Bitmap.createBitmap(cell * offs.size, cell * kinds.size, Bitmap.Config.ARGB_8888)
        val c = Canvas(image)
        c.drawColor(0xFF4A2714.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        kinds.forEachIndexed { row, kind ->
            offs.forEachIndexed { col, o ->
                for (side in intArrayOf(1, -1)) {
                    c.save()
                    c.translate(cell * (col + 0.5f), cell * (row + 0.5f) + 30f * side)
                    drawHalf(c, kind, sprite(kind, r), face(kind, r), r, 20f, side, paint, o * r)
                    c.restore()
                }
            }
        }
        File("build").mkdirs()
        File("build/striscio.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Venti secondi di partita "A tempo" con un dito che taglia a caso: controlla che tutto giri davvero. */
    @Test
    fun giocaPartita() {
        val w = 390
        val h = 844
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(image)
        val view = GameView(RuntimeEnvironment.getApplication())
        view.layout(0, 0, w, h)
        fun touch(action: Int, x: Float, y: Float) {
            val now = SystemClock.uptimeMillis()
            view.onTouchEvent(MotionEvent.obtain(now, now, action, x, y, 0))
        }
        fun frame() {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16))
            view.draw(c)
        }
        frame()
        touch(MotionEvent.ACTION_DOWN, w / 2f, h / 2f - 330f + 380f)
        touch(MotionEvent.ACTION_UP, w / 2f, h / 2f - 330f + 380f)
        val random = Random(4)
        repeat(1250) { i ->
            frame()
            val step = i % 12
            val y = h * (0.3f + 0.4f * ((i / 12) * 0.37f % 1f))
            when (step) {
                0 -> touch(MotionEvent.ACTION_DOWN, 20f, y)
                in 1..9 -> touch(MotionEvent.ACTION_MOVE, 20f + step * 38f, y + random.nextFloat() * 20f)
                10 -> touch(MotionEvent.ACTION_UP, 362f, y)
            }
        }
        File("build").mkdirs()
        File("build/partita.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun suoniPuliti() {
        val all = Sfx.values().map { it.name to Synth.effect(it) } + ("MUSICA" to Synth.music())
        for ((name, samples) in all) {
            check(samples.all { it.isFinite() }) { "$name: campioni non validi" }
            check(samples.any { kotlin.math.abs(it) > 0.05f }) { "$name: muto" }
        }
    }
}
