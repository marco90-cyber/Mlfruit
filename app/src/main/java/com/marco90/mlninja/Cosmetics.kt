package com.marco90.mlninja

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.sin
import kotlin.random.Random

/** Contatori usati per sbloccare lame e sfondi: sommano tutte le partite. */
enum class Stat(val label: String) { POINTS("punti totali"), COMBOS("combo"), FRUIT("frutti tagliati") }

enum class Blade(val title: String, val stat: Stat, val need: Int) {
    STEEL("Acciaio", Stat.POINTS, 0),
    FIRE("Fuoco", Stat.POINTS, 200),
    ICE("Ghiaccio", Stat.COMBOS, 100),
    RAINBOW("Arcobaleno", Stat.FRUIT, 1000)
}

enum class Backdrop(val title: String, val stat: Stat, val need: Int) {
    WOOD("Legno", Stat.POINTS, 0),
    DOJO("Dojo", Stat.POINTS, 300),
    NIGHT("Notte", Stat.POINTS, 500)
}

/** Scia della lama. [pts] contiene x,y alternati, dal punto più vecchio al più recente. */
fun drawBlade(c: Canvas, pts: FloatArray, blade: Blade, unit: Float, time: Long, paint: Paint) {
    val n = pts.size / 2
    if (n < 2) return
    paint.strokeCap = Paint.Cap.ROUND
    // prima tutto l'alone, poi l'anima, così i segmenti non si coprono a vicenda
    for (core in booleanArrayOf(false, true)) {
        for (i in 1 until n) {
            val k = i / n.toFloat()
            paint.color = when (blade) {
                Blade.STEEL -> if (core) Color.WHITE else 0x889FE8FF.toInt()
                Blade.FIRE -> if (core) 0xFFFFE45C.toInt() else 0xCCFF4A14.toInt()
                Blade.ICE -> if (core) 0xFFEAFBFF.toInt() else 0xBB2FA8FF.toInt()
                Blade.RAINBOW -> {
                    val hue = ((time / 3 + i * 28) % 360).toFloat()
                    if (core) Color.HSVToColor(floatArrayOf(hue, 0.25f, 1f))
                    else Color.HSVToColor(200, floatArrayOf(hue, 1f, 1f))
                }
            }
            paint.strokeWidth = (if (core) 9f else 21f) * unit * k
            c.drawLine(pts[i * 2 - 2], pts[i * 2 - 1], pts[i * 2], pts[i * 2 + 1], paint)
        }
    }
    if (blade == Blade.FIRE || blade == Blade.ICE) {
        // braci o cristalli che si staccano dalla lama
        for (i in 1 until n) {
            val dx = sin(i * 12.9f + time / 60f) * 16f * unit
            val dy = sin(i * 7.3f + time / 45f) * 16f * unit
            paint.color = if (blade == Blade.FIRE) 0xFFFFA21F.toInt() else Color.WHITE
            c.drawCircle(pts[i * 2] + dx, pts[i * 2 + 1] + dy, (1.5f + i % 3) * unit, paint)
        }
    }
    paint.alpha = 255
}

fun backdrop(kind: Backdrop, width: Int, height: Int, unit: Float): Bitmap = when (kind) {
    Backdrop.WOOD -> wood(width, height, unit)
    Backdrop.DOJO -> dojo(width, height, unit)
    Backdrop.NIGHT -> night(width, height, unit)
}

private fun dojo(width: Int, height: Int, unit: Float): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val w = width.toFloat()
    val h = height.toFloat()
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(0f, 0f, 0f, h, 0xFF8E2620.toInt(), 0xFF3F0E0C.toInt(), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w, h, p)
    p.shader = null

    // sole chiaro dietro
    p.color = 0x33FFD9A0
    c.drawCircle(w / 2f, h * 0.36f, w * 0.36f, p)

    // pannelli di carta con griglia di legno ai lati
    for (left in floatArrayOf(0f, w - 74f * unit)) {
        p.color = 0x55F3E2BF
        c.drawRect(left, 0f, left + 74f * unit, h * 0.82f, p)
        p.color = 0xCC2A0D08.toInt()
        for (i in 0..3) {
            val x = left + i * 74f * unit / 3f
            c.drawRect(x - 2.5f * unit, 0f, x + 2.5f * unit, h * 0.82f, p)
        }
        var y = 0f
        while (y < h * 0.82f) {
            c.drawRect(left, y, left + 74f * unit, y + 4f * unit, p)
            y += 62f * unit
        }
    }

    // tatami in basso
    val floor = h * 0.82f
    p.color = 0xFF8C7A3E.toInt()
    c.drawRect(0f, floor, w, h, p)
    p.color = 0x44302408
    var y = floor
    while (y < h) {
        c.drawRect(0f, y, w, y + 1.5f * unit, p)
        y += 6f * unit
    }
    p.color = 0xFF1F3A26.toInt()
    c.drawRect(0f, floor, w, floor + 12f * unit, p)
    for (x in floatArrayOf(w * 0.33f, w * 0.67f)) c.drawRect(x, floor, x + 9f * unit, h, p)
    return bmp
}

private fun night(width: Int, height: Int, unit: Float): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val w = width.toFloat()
    val h = height.toFloat()
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(0f, 0f, 0f, h,
        intArrayOf(0xFF070B24.toInt(), 0xFF1B2660.toInt(), 0xFF5B3F7E.toInt()),
        floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w, h, p)
    p.shader = null

    val random = Random(11)
    repeat(140) {
        p.color = Color.argb(90 + random.nextInt(165), 255, 255, 255)
        c.drawCircle(random.nextFloat() * w, random.nextFloat() * h * 0.75f, (0.6f + random.nextFloat() * 1.4f) * unit, p)
    }

    val mx = w * 0.72f
    val my = h * 0.2f
    p.color = Color.BLACK
    p.shader = RadialGradient(mx, my, 110f * unit, 0x66FFF3C4, 0x00FFF3C4, Shader.TileMode.CLAMP)
    c.drawCircle(mx, my, 110f * unit, p)
    p.shader = null
    p.color = 0xFFFFF3C4.toInt()
    c.drawCircle(mx, my, 44f * unit, p)
    p.color = 0x33A58F5A
    c.drawCircle(mx - 14f * unit, my - 8f * unit, 9f * unit, p)
    c.drawCircle(mx + 12f * unit, my + 15f * unit, 13f * unit, p)

    // due file di montagne
    fun hills(base: Float, rise: Float, color: Int, steps: Int) {
        val path = Path()
        path.moveTo(0f, h)
        for (i in 0..steps) path.lineTo(w * i / steps, h * base - if (i % 2 == 1) h * rise * (0.5f + random.nextFloat()) else 0f)
        path.lineTo(w, h)
        path.close()
        p.color = color
        c.drawPath(path, p)
    }
    hills(0.82f, 0.09f, 0xFF232052.toInt(), 6)
    hills(0.9f, 0.06f, 0xFF0D0B26.toInt(), 8)
    return bmp
}
