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
    RAINBOW("Arcobaleno", Stat.FRUIT, 1000),
    BOLT("Fulmine", Stat.COMBOS, 250),
    PETAL("Petali", Stat.FRUIT, 2500),
    SHADOW("Ombra", Stat.POINTS, 3000),
    GOLD("Oro", Stat.POINTS, 8000)
}

enum class Backdrop(val title: String, val stat: Stat, val need: Int) {
    WOOD("Legno", Stat.POINTS, 0),
    DOJO("Dojo", Stat.POINTS, 300),
    NIGHT("Notte", Stat.POINTS, 500),
    BAMBOO("Bambù", Stat.POINTS, 1200),
    SAKURA("Ciliegi", Stat.COMBOS, 150),
    SUNSET("Tramonto", Stat.FRUIT, 1500)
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
                Blade.BOLT -> if (core) 0xFFFFFDE0.toInt() else 0xAA7C5CFF.toInt()
                Blade.PETAL -> if (core) 0xFFFFF3F8.toInt() else 0xBBFF7FB4.toInt()
                Blade.SHADOW -> if (core) 0xFF160A26.toInt() else 0xCCA03CFF.toInt()
                Blade.GOLD -> if (core) 0xFFFFF9D2.toInt() else 0xDDFFB300.toInt()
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
    if (blade == Blade.BOLT) {
        // saette che ballano attorno alla lama
        for (k in 0..1) {
            paint.strokeWidth = (2.4f - k * 0.8f) * unit
            paint.color = if (k == 0) 0xFFFFF36B.toInt() else Color.WHITE
            var px = pts[0]
            var py = pts[1]
            for (i in 1 until n) {
                val x = pts[i * 2] + sin(i * 17.3f + time / 23f + k * 2f) * 15f * unit
                val y = pts[i * 2 + 1] + sin(i * 9.7f + time / 19f + k * 4f) * 15f * unit
                c.drawLine(px, py, x, y, paint)
                px = x
                py = y
            }
        }
    }
    if (blade == Blade.PETAL || blade == Blade.GOLD || blade == Blade.SHADOW) {
        for (i in 1 until n) {
            val x = pts[i * 2] + sin(i * 12.9f + time / 90f) * 18f * unit
            val y = pts[i * 2 + 1] + sin(i * 7.3f + time / 70f) * 18f * unit
            val r = (2f + i % 3 * 1.2f) * unit
            c.save()
            c.translate(x, y)
            c.rotate(i * 47f + time / 4f)
            when (blade) {
                Blade.PETAL -> {
                    paint.color = if (i % 2 == 0) 0xFFFFB7D3.toInt() else 0xFFFFE3EE.toInt()
                    c.drawOval(-r * 1.7f, -r, r * 1.7f, r, paint)
                }
                Blade.GOLD -> {
                    paint.color = if (i % 2 == 0) 0xFFFFE27A.toInt() else Color.WHITE
                    c.drawRect(-r * 1.6f, -r * 0.35f, r * 1.6f, r * 0.35f, paint)
                    c.drawRect(-r * 0.35f, -r * 1.6f, r * 0.35f, r * 1.6f, paint)
                }
                else -> {
                    paint.color = 0x99461078.toInt()
                    c.drawCircle(0f, 0f, r * 1.7f, paint)
                }
            }
            c.restore()
        }
    }
    paint.alpha = 255
}

fun backdrop(kind: Backdrop, width: Int, height: Int, unit: Float): Bitmap = when (kind) {
    Backdrop.WOOD -> wood(width, height, unit)
    Backdrop.DOJO -> dojo(width, height, unit)
    Backdrop.NIGHT -> night(width, height, unit)
    Backdrop.BAMBOO -> bamboo(width, height, unit)
    Backdrop.SAKURA -> sakura(width, height, unit)
    Backdrop.SUNSET -> sunset(width, height, unit)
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

/** Bosco di bambù nella nebbia: tre file di canne, le più vicine più scure. */
private fun bamboo(width: Int, height: Int, unit: Float): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val w = width.toFloat()
    val h = height.toFloat()
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(0f, 0f, 0f, h,
        intArrayOf(0xFFA9CF8E.toInt(), 0xFF5E9560.toInt(), 0xFF1E4634.toInt()),
        floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w, h, p)
    p.shader = RadialGradient(w * 0.6f, h * 0.18f, w * 0.75f, 0x99F6FFD2.toInt(), 0x00F6FFD2, Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w, h, p)
    p.shader = null

    val random = Random(5)
    fun leaves(x: Float, y: Float, size: Float, color: Int) {
        p.color = color
        for (k in 0 until 4) {
            val leaf = Path()
            leaf.moveTo(0f, 0f)
            leaf.quadTo(size * 0.45f, -size * 0.16f, size, 0f)
            leaf.quadTo(size * 0.45f, size * 0.12f, 0f, 0f)
            c.save()
            c.translate(x, y)
            c.rotate(20f + k * 38f + random.nextFloat() * 20f)
            c.drawPath(leaf, p)
            c.restore()
        }
    }
    // colore, spessore, numero di canne
    val rows = listOf(Triple(0xFF7DAF74.toInt(), 9f, 9), Triple(0xFF4C8451.toInt(), 15f, 7), Triple(0xFF235239.toInt(), 25f, 4))
    rows.forEachIndexed { row, (color, thick, n) ->
        for (i in 0 until n) {
            // le canne vicine stanno ai lati, il centro resta libero
            val x = if (row == 2) w * floatArrayOf(0.03f, 0.17f, 0.86f, 0.99f)[i]
                else w * (i + 0.2f + random.nextFloat() * 0.6f) / n
            val lean = (random.nextFloat() - 0.5f) * 5f
            val half = thick * unit / 2f
            c.save()
            c.rotate(lean, x, h)
            p.color = Color.BLACK
            p.shader = LinearGradient(x - half, 0f, x + half, 0f,
                intArrayOf(blend(color, Color.WHITE, 0.1f), blend(color, Color.WHITE, 0.3f), color, blend(color, Color.BLACK, 0.35f)),
                floatArrayOf(0f, 0.3f, 0.6f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(x - half, -h * 0.1f, x + half, h, p)
            p.shader = null
            var y = random.nextFloat() * 60f * unit
            while (y < h) {
                p.color = blend(color, Color.BLACK, 0.4f)
                c.drawRoundRect(x - half * 1.18f, y, x + half * 1.18f, y + 3f * unit, 2f * unit, 2f * unit, p)
                p.color = blend(color, Color.WHITE, 0.35f)
                c.drawRect(x - half, y + 3f * unit, x + half, y + 4.5f * unit, p)
                if (random.nextFloat() < 0.4f) leaves(x, y, (22f + row * 13f) * unit, blend(color, 0xFF8FCB55.toInt(), 0.25f))
                y += (64f + row * 22f) * unit
            }
            c.restore()
        }
        // nebbia fra una fila e l'altra
        p.color = Color.BLACK
        p.shader = LinearGradient(0f, h * 0.55f, 0f, h, 0x00D7F0C8, if (row < 2) 0x44D7F0C8 else 0x00D7F0C8, Shader.TileMode.CLAMP)
        c.drawRect(0f, h * 0.55f, w, h, p)
        p.shader = null
    }
    vignette(c, w, h, 0x66001A0C)
    return bmp
}

/** Montagna innevata e rami di ciliegio in fiore. */
private fun sakura(width: Int, height: Int, unit: Float): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val w = width.toFloat()
    val h = height.toFloat()
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(0f, 0f, 0f, h,
        intArrayOf(0xFF6FA8D6.toInt(), 0xFFB9C6E6.toInt(), 0xFFF3BFCF.toInt()),
        floatArrayOf(0f, 0.45f, 0.8f), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w, h, p)

    val top = h * 0.44f
    val foot = h * 0.8f
    val mountain = Path()
    mountain.moveTo(-w * 0.2f, foot)
    mountain.quadTo(w * 0.28f, h * 0.68f, w * 0.42f, top)
    mountain.lineTo(w * 0.58f, top)
    mountain.quadTo(w * 0.72f, h * 0.68f, w * 1.2f, foot)
    mountain.close()
    p.shader = LinearGradient(0f, top, 0f, foot, 0xFF5B6FA8.toInt(), 0xFF9FA8D2.toInt(), Shader.TileMode.CLAMP)
    c.drawPath(mountain, p)
    p.shader = null
    c.save()
    c.clipPath(mountain)
    val snow = Path()
    snow.moveTo(0f, top - 5f * unit)
    snow.lineTo(w, top - 5f * unit)
    snow.lineTo(w, h * 0.52f)
    for (i in 10 downTo 0) snow.lineTo(w * i / 10f, h * if (i % 2 == 0) 0.52f else 0.56f)
    snow.close()
    p.color = 0xFFFDFBFF.toInt()
    c.drawPath(snow, p)
    c.restore()

    val random = Random(8)
    // colline di ciliegi in basso
    for (row in 0..2) for (i in 0..11) {
        p.color = blend(intArrayOf(0xFFE79AB8.toInt(), 0xFFD67BA0.toInt(), 0xFFB85A86.toInt())[row], Color.WHITE, random.nextFloat() * 0.18f)
        c.drawCircle(w * (i + random.nextFloat() * 0.6f) / 11f, h * (0.83f + row * 0.07f), (34f + random.nextFloat() * 16f) * unit, p)
    }

    fun flower(x: Float, y: Float, r: Float) {
        c.save()
        c.translate(x, y)
        c.rotate(random.nextFloat() * 72f)
        p.color = if (random.nextFloat() < 0.4f) 0xFFFFE6EF.toInt() else 0xFFFFB3CE.toInt()
        for (k in 0 until 5) {
            c.drawOval(-r * 0.42f, -r, r * 0.42f, -r * 0.1f, p)
            c.rotate(72f)
        }
        p.color = 0xFFE0487F.toInt()
        c.drawCircle(0f, 0f, r * 0.2f, p)
        c.restore()
    }
    fun branch(x: Float, y: Float, angle: Float, length: Float, thick: Float) {
        val nx = x + kotlin.math.cos(angle) * length
        val ny = y + sin(angle) * length
        p.color = 0xFF4A2A2A.toInt()
        p.strokeWidth = thick
        p.strokeCap = Paint.Cap.ROUND
        c.drawLine(x, y, nx, ny, p)
        if (thick < 2.2f * unit) {
            repeat(4) {
                flower(nx + (random.nextFloat() - 0.5f) * 30f * unit, ny + (random.nextFloat() - 0.5f) * 30f * unit,
                    (7f + random.nextFloat() * 5f) * unit)
            }
            return
        }
        branch(nx, ny, angle - 0.28f - random.nextFloat() * 0.25f, length * 0.8f, thick * 0.66f)
        branch(nx, ny, angle + 0.28f + random.nextFloat() * 0.25f, length * 0.8f, thick * 0.66f)
    }
    branch(-8f * unit, h * 0.03f, 0.35f, 52f * unit, 11f * unit)
    branch(w + 8f * unit, h * 0.2f, 2.95f, 38f * unit, 8f * unit)
    repeat(26) {
        p.color = 0xCCFFD3E2.toInt()
        c.save()
        c.translate(random.nextFloat() * w, random.nextFloat() * h)
        c.rotate(random.nextFloat() * 180f)
        c.drawOval(-4f * unit, -2.2f * unit, 4f * unit, 2.2f * unit, p)
        c.restore()
    }
    vignette(c, w, h, 0x55301028)
    return bmp
}

/** Sole sul mare con il portale rosso in controluce. */
private fun sunset(width: Int, height: Int, unit: Float): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val w = width.toFloat()
    val h = height.toFloat()
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val sea = h * 0.64f
    p.shader = LinearGradient(0f, 0f, 0f, sea,
        intArrayOf(0xFF3A1F5C.toInt(), 0xFFA83A6A.toInt(), 0xFFF2753F.toInt(), 0xFFFFC163.toInt()),
        floatArrayOf(0f, 0.4f, 0.75f, 1f), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w, sea, p)
    val sun = w * 0.25f
    val sy = sea - sun * 0.55f
    p.shader = RadialGradient(w / 2f, sy, sun * 2.4f, 0x99FFE08A.toInt(), 0x00FFE08A, Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w, sea, p)
    p.shader = LinearGradient(0f, sy - sun, 0f, sea, 0xFFFFF3B8.toInt(), 0xFFFF9B4A.toInt(), Shader.TileMode.CLAMP)
    c.drawCircle(w / 2f, sy, sun, p)
    p.shader = null

    val random = Random(3)
    // nuvole lunghe e sottili
    repeat(9) {
        p.color = if (it % 2 == 0) 0x66FFB38A else 0x554E1F52
        val x = random.nextFloat() * w
        val y = h * (0.1f + random.nextFloat() * 0.4f)
        val len = (50f + random.nextFloat() * 90f) * unit
        c.drawRoundRect(x - len, y, x + len, y + 7f * unit, 4f * unit, 4f * unit, p)
        c.drawRoundRect(x - len * 0.5f, y - 6f * unit, x + len * 0.7f, y + 2f * unit, 4f * unit, 4f * unit, p)
    }

    p.color = Color.BLACK
    p.shader = LinearGradient(0f, sea, 0f, h, 0xFFB5476A.toInt(), 0xFF26143F.toInt(), Shader.TileMode.CLAMP)
    c.drawRect(0f, sea, w, h, p)
    p.shader = null
    // riflesso del sole, sempre più largo verso di noi
    var y = sea + 3f * unit
    while (y < h) {
        val t = (y - sea) / (h - sea)
        val half = sun * (0.45f + t * 0.7f) * (0.5f + random.nextFloat() * 0.5f)
        p.color = Color.argb((190 * (1f - t)).toInt() + 20, 255, 196, 110)
        c.drawRoundRect(w / 2f - half, y, w / 2f + half, y + 3f * unit, 2f * unit, 2f * unit, p)
        p.color = 0x33FFC9A0
        val x = random.nextFloat() * w
        c.drawRect(x, y + 5f * unit, x + 34f * unit, y + 6.5f * unit, p)
        y += (8f + t * 9f) * unit
    }

    // portale
    val dark = 0xFF2B0F1E.toInt()
    val gate = 0xFF8E1F2B.toInt()
    val cx = w / 2f
    val foot = sea + 46f * unit
    val roof = sea - 150f * unit
    p.color = gate
    for (s in intArrayOf(-1, 1)) {
        val leg = Path()
        leg.moveTo(cx + s * 78f * unit, roof)
        leg.lineTo(cx + s * 92f * unit, foot)
        leg.lineTo(cx + s * 108f * unit, foot)
        leg.lineTo(cx + s * 91f * unit, roof)
        leg.close()
        c.drawPath(leg, p)
    }
    c.drawRect(cx - 104f * unit, roof + 34f * unit, cx + 104f * unit, roof + 46f * unit, p)
    c.drawRect(cx - 8f * unit, roof, cx + 8f * unit, roof + 36f * unit, p)
    val beam = Path()
    beam.moveTo(cx - 136f * unit, roof - 22f * unit)
    beam.quadTo(cx, roof - 2f * unit, cx + 136f * unit, roof - 22f * unit)
    beam.lineTo(cx + 124f * unit, roof + 6f * unit)
    beam.quadTo(cx, roof + 14f * unit, cx - 124f * unit, roof + 6f * unit)
    beam.close()
    c.drawPath(beam, p)
    p.color = dark
    val cap = Path()
    cap.moveTo(cx - 142f * unit, roof - 32f * unit)
    cap.quadTo(cx, roof - 10f * unit, cx + 142f * unit, roof - 32f * unit)
    cap.lineTo(cx + 136f * unit, roof - 20f * unit)
    cap.quadTo(cx, roof, cx - 136f * unit, roof - 20f * unit)
    cap.close()
    c.drawPath(cap, p)
    vignette(c, w, h, 0x661A0826)
    return bmp
}

private fun vignette(c: Canvas, w: Float, h: Float, color: Int) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = RadialGradient(w / 2f, h / 2f, kotlin.math.hypot(w, h) / 2f,
        intArrayOf(color and 0x00FFFFFF, color and 0x00FFFFFF, color), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w, h, p)
}
