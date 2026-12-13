package com.marco90.mlninja

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Tavola di legno con venature, nodi, giunture e bordi scuriti. Si disegna una volta sola. */
fun wood(width: Int, height: Int, unit: Float): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val random = Random(7)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    val tones = intArrayOf(0xFF5A3119.toInt(), 0xFF4C2813.toInt(), 0xFF633820.toInt(), 0xFF522C16.toInt())
    val plank = 118f * unit
    val w = width.toFloat()
    var top = 0f
    var i = 0
    while (top < height) {
        val tone = tones[i % tones.size]
        fill.color = Color.BLACK // lo shader eredita l'opacità del pennello
        fill.shader = LinearGradient(0f, top, 0f, top + plank,
            intArrayOf(blend(tone, Color.WHITE, 0.07f), tone, blend(tone, Color.BLACK, 0.22f)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, top, w, top + plank, fill)
        fill.shader = null

        c.save()
        c.clipRect(0f, top, w, top + plank)
        val knotX = w * (0.15f + random.nextFloat() * 0.7f)
        val knotY = top + plank * (0.3f + random.nextFloat() * 0.4f)
        // venature ondulate, che girano attorno al nodo
        for (g in 0 until 16) {
            val base = top + plank * (g + random.nextFloat()) / 16f
            val phase = random.nextFloat() * 6.283f
            val amp = (1f + random.nextFloat() * 3.5f) * unit
            val path = Path()
            var x = 0f
            while (x <= w + 12f * unit) {
                var y = base + sin(x / (55f * unit) + phase) * amp
                val near = 1f - (kotlin.math.abs(x - knotX) / (60f * unit))
                if (near > 0f) y += (if (base < knotY) -1f else 1f) * near * near * 11f * unit
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 12f * unit
            }
            line.color = if (g % 4 == 0) 0x33FFC98A else 0x4D1E0C04
            line.strokeWidth = (0.7f + random.nextFloat() * 1.8f) * unit
            c.drawPath(path, line)
        }
        if (i % 2 == 0) {
            for (k in 3 downTo 1) {
                fill.color = if (k % 2 == 0) 0x662A1206 else 0x99351808.toInt()
                c.drawOval(knotX - k * 6f * unit, knotY - k * 3f * unit,
                    knotX + k * 6f * unit, knotY + k * 3f * unit, fill)
            }
        }
        // giuntura fra due assi e chiodi
        val joint = w * (0.2f + random.nextFloat() * 0.6f)
        line.color = 0xAA1C0B03.toInt()
        line.strokeWidth = 3f * unit
        c.drawLine(joint, top, joint, top + plank, line)
        for (x in floatArrayOf(joint - 10f * unit, joint + 10f * unit)) {
            for (y in floatArrayOf(top + 16f * unit, top + plank - 16f * unit)) {
                fill.color = 0xFF1C0B03.toInt()
                c.drawCircle(x, y, 3.5f * unit, fill)
                fill.color = 0x66FFD9A8
                c.drawCircle(x - unit, y - unit, 1.2f * unit, fill)
            }
        }
        c.restore()

        line.strokeWidth = 4f * unit
        line.color = 0xFF210E04.toInt()
        c.drawLine(0f, top, w, top, line)
        line.strokeWidth = 1.5f * unit
        line.color = 0x44FFC98A
        c.drawLine(0f, top + 3f * unit, w, top + 3f * unit, line)
        top += plank
        i++
    }
    fill.color = Color.BLACK
    fill.shader = RadialGradient(w / 2f, height / 2f, hypot(w, height.toFloat()) / 2f,
        intArrayOf(0x00000000, 0x00000000, 0x99000000.toInt()),
        floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w, height.toFloat(), fill)
    return bmp
}

/** Schizzo di succo irregolare: macchia centrale frastagliata, raggi e gocce. Centrato in 0,0. */
fun splash(r: Float, random: Random = Random.Default): Path {
    val path = Path()
    val n = 26
    val px = FloatArray(n)
    val py = FloatArray(n)
    for (i in 0 until n) {
        val a = (i + random.nextFloat() * 0.5f) * 6.283f / n
        val d = r * if (i % 2 == 0) 0.6f + random.nextFloat() * 0.55f else 0.35f + random.nextFloat() * 0.25f
        px[i] = cos(a) * d
        py[i] = sin(a) * d
    }
    path.moveTo((px[n - 1] + px[0]) / 2f, (py[n - 1] + py[0]) / 2f)
    for (i in 0 until n) {
        val j = (i + 1) % n
        path.quadTo(px[i], py[i], (px[i] + px[j]) / 2f, (py[i] + py[j]) / 2f)
    }
    path.close()
    // gocce allungate che schizzano verso l'esterno
    repeat(11) {
        val a = random.nextFloat() * 6.283f
        val from = r * (0.95f + random.nextFloat() * 0.8f)
        val size = r * (0.04f + random.nextFloat() * 0.11f)
        val stretch = 1.2f + random.nextFloat() * 1.8f
        val drop = Path()
        drop.addOval(RectF(-size * stretch, -size, size * stretch, size), Path.Direction.CW)
        val m = android.graphics.Matrix()
        m.setRotate(Math.toDegrees(a.toDouble()).toFloat())
        m.postTranslate(cos(a) * from, sin(a) * from)
        path.addPath(drop, m)
    }
    return path
}

/** Semilarghezza del frutto (in raggi) lungo un taglio inclinato di [degrees]. */
private fun halfChord(kind: Kind, degrees: Float): Float {
    val (a, b) = when (kind) {
        Kind.LEMON -> 1.2f to 0.85f
        Kind.KIWI -> 1.08f to 0.92f
        Kind.PLUM -> 0.95f to 1f
        Kind.MEGA -> 0.82f to 0.96f
        else -> 1f to 1f
    }
    val t = Math.toRadians(degrees.toDouble())
    val x = (cos(t) / a).toFloat()
    val y = (sin(t) / b).toFloat()
    return 1f / sqrt(x * x + y * y)
}

/** Disegna una metà tagliata, centrata in 0,0: buccia ritagliata e faccia interna intera. */
fun drawHalf(c: Canvas, kind: Kind, body: Bitmap, inside: Bitmap, r: Float, cut: Float, side: Int, paint: Paint) {
    c.save()
    c.rotate(cut)
    if (side > 0) c.clipRect(-r * 1.5f, 0f, r * 1.5f, r * 1.5f)
    else c.clipRect(-r * 1.5f, -r * 1.5f, r * 1.5f, 0f)
    c.rotate(-cut)
    c.drawBitmap(body, -body.width / 2f, -body.height / 2f, paint)
    c.restore()

    // la faccia è un ovale intero: dà prospettiva e nasconde il bordo del ritaglio
    c.save()
    c.rotate(cut)
    val w = r * halfChord(kind, cut) * 1.01f
    c.drawBitmap(inside, null, RectF(-w, -r * 0.34f, w, r * 0.34f), paint)
    c.restore()
}

/** Cornice di ghiaccio per il bordo dello schermo: brina, stalattiti e cristalli, centro libero. */
fun frost(width: Int, height: Int, unit: Float): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val w = width.toFloat()
    val h = height.toFloat()
    val random = Random(23)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    // alone azzurro che sfuma verso l'interno, sui quattro lati
    val depth = 74f * unit
    fun glow(x0: Float, y0: Float, x1: Float, y1: Float, box: RectF) {
        fill.color = Color.BLACK
        fill.shader = LinearGradient(x0, y0, x1, y1,
            intArrayOf(0xDDE6F9FF.toInt(), 0x6690D8FF, 0x0090D8FF),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(box, fill)
        fill.shader = null
    }
    glow(0f, 0f, 0f, depth, RectF(0f, 0f, w, depth))
    glow(0f, h, 0f, h - depth, RectF(0f, h - depth, w, h))
    glow(0f, 0f, depth, 0f, RectF(0f, 0f, depth, h))
    glow(w, 0f, w - depth, 0f, RectF(w - depth, 0f, w, h))

    // punte di ghiaccio lungo i bordi, più lunghe verso gli angoli
    fun edge(length: Float, angle: Float, x: Float, y: Float) {
        c.save()
        c.translate(x, y)
        c.rotate(angle)
        var p = 0f
        while (p < length) {
            val base = (9f + random.nextFloat() * 18f) * unit
            val corner = kotlin.math.abs(p / length - 0.5f) * 2f
            val long = (8f + random.nextFloat() * 26f + corner * corner * 26f) * unit
            val spike = Path()
            spike.moveTo(p, 0f)
            spike.lineTo(p + base * (0.3f + random.nextFloat() * 0.4f), long)
            spike.lineTo(p + base, 0f)
            spike.close()
            fill.color = Color.argb(150 + random.nextInt(80), 214, 242, 255)
            c.drawPath(spike, fill)
            line.color = 0xAAFFFFFF.toInt()
            line.strokeWidth = 1.2f * unit
            c.drawPath(spike, line)
            p += base * 0.85f
        }
        c.restore()
    }
    edge(w, 0f, 0f, 0f)
    edge(w, 180f, w, h)
    edge(h, 90f, w, 0f)
    edge(h, -90f, 0f, h)

    // cristalli di brina
    line.strokeWidth = 1.4f * unit
    repeat(90) {
        val along = random.nextFloat()
        val inset = (6f + random.nextFloat() * random.nextFloat() * 60f) * unit
        val (x, y) = when (it % 4) {
            0 -> along * w to inset
            1 -> along * w to h - inset
            2 -> inset to along * h
            else -> w - inset to along * h
        }
        val size = (3f + random.nextFloat() * 8f) * unit
        line.color = Color.argb(120 + random.nextInt(130), 255, 255, 255)
        for (k in 0 until 3) {
            val a = k * 1.0472f
            c.drawLine(x - cos(a) * size, y - sin(a) * size, x + cos(a) * size, y + sin(a) * size, line)
        }
    }
    return bmp
}
