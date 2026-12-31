package com.marco90.mlninja

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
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

private val shapes = HashMap<Pair<Kind, Float>, FloatArray>()

/** La sagoma del frutto come poligono (x,y alternati). */
private fun polygon(kind: Kind, r: Float): FloatArray = shapes.getOrPut(kind to r) {
    val measure = PathMeasure(outline(kind, r), true)
    val step = measure.length / 180f
    val point = FloatArray(2)
    FloatArray(360).also {
        for (i in 0 until 180) {
            measure.getPosTan(i * step, point, null)
            it[i * 2] = point[0]
            it[i * 2 + 1] = point[1]
        }
    }
}

/**
 * Il tratto della retta y = [at] (o x = [at] se [vertical]) che sta dentro al poligono,
 * scegliendo quello più vicino allo zero: le forme curve possono darne due.
 */
private fun span(points: FloatArray, at: Float, vertical: Boolean): Pair<Float, Float>? {
    val n = points.size / 2
    val hits = ArrayList<Float>()
    for (i in 0 until n) {
        val j = (i + 1) % n
        val a = points[i * 2 + if (vertical) 0 else 1]
        val b = points[j * 2 + if (vertical) 0 else 1]
        if ((a > at) == (b > at)) continue
        val u = points[i * 2 + if (vertical) 1 else 0]
        val v = points[j * 2 + if (vertical) 1 else 0]
        hits.add(u + (v - u) * (at - a) / (b - a))
    }
    hits.sort()
    return (0 until hits.size / 2).map { hits[it * 2] to hits[it * 2 + 1] }
        .minByOrNull { (from, to) -> if (from <= 0f && to >= 0f) 0f else min(abs(from), abs(to)) }
}

/** Dove sta la faccia interna del taglio: si calcola una volta sola, quando il frutto si apre. */
class Section(val mid: Float, val half: Float, val tall: Float)

fun section(kind: Kind, r: Float, cut: Float, off: Float = 0f): Section? {
    // la sagoma vista con il taglio disteso in orizzontale
    val source = polygon(kind, r)
    val turn = Math.toRadians(-cut.toDouble())
    val cs = cos(turn).toFloat()
    val sn = sin(turn).toFloat()
    val points = FloatArray(source.size)
    for (i in 0 until source.size / 2) {
        points[i * 2] = source[i * 2] * cs - source[i * 2 + 1] * sn
        points[i * 2 + 1] = source[i * 2] * sn + source[i * 2 + 1] * cs
    }
    val (from, to) = span(points, off, false) ?: return null
    val mid = (from + to) / 2f
    val half = (to - from) / 2f * 1.02f
    // la faccia non deve essere più alta del frutto in quel punto
    val thick = span(points, mid, true)?.let { (a, b) -> min(abs(a - off), abs(b - off)) } ?: r
    return Section(mid, half, min(half * 0.34f, maxOf(thick * 0.8f, r * 0.12f)))
}

private val face = RectF()

/** Disegna una metà tagliata, centrata in 0,0: buccia ritagliata e faccia interna sul taglio. */
fun drawHalf(c: Canvas, kind: Kind, body: Bitmap, inside: Bitmap, r: Float, cut: Float, side: Int, paint: Paint,
             off: Float = 0f, section: Section? = section(kind, r, cut, off)) {
    c.save()
    c.rotate(cut)
    if (side > 0) c.clipRect(-r * 1.8f, off, r * 1.8f, r * 1.8f)
    else c.clipRect(-r * 1.8f, -r * 1.8f, r * 1.8f, off)
    c.rotate(-cut)
    c.drawBitmap(body, -body.width / 2f, -body.height / 2f, paint)
    c.restore()

    val s = section ?: return
    c.save()
    c.rotate(cut)
    face.set(s.mid - s.half, off - s.tall, s.mid + s.half, off + s.tall)
    c.drawBitmap(inside, null, face, paint)
    c.restore()
}

/** Cornice di ghiaccio per il bordo dello schermo: brina morbida e felci di cristallo, centro libero. */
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

    /** Punto del bordo (posizione lungo il giro da 0 a 1) e direzione verso l'interno. */
    fun border(t: Float): Triple<Float, Float, Float> {
        val d = t * 2f * (w + h)
        return when {
            d < w -> Triple(d, 0f, 1.5708f)
            d < w + h -> Triple(w, d - w, 3.1416f)
            d < 2f * w + h -> Triple(w - (d - w - h), h, -1.5708f)
            else -> Triple(0f, h - (d - 2f * w - h), 0f)
        }
    }

    fun blob(x: Float, y: Float, radius: Float, color: Int) {
        fill.color = Color.BLACK
        fill.shader = RadialGradient(x, y, radius, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, radius, fill)
        fill.shader = null
    }

    // nuvole di brina sovrapposte: bordo irregolare e sfumato
    for (i in 0 until 130) {
        val (x, y, _) = border((i + random.nextFloat()) / 130f)
        blob(x, y, (28f + random.nextFloat() * 46f) * unit, if (i % 3 == 0) 0x99FFFFFF.toInt() else 0x8CA8E2FF.toInt())
    }
    // negli angoli il ghiaccio è più spesso
    for (x in floatArrayOf(0f, w)) for (y in floatArrayOf(0f, h)) {
        blob(x, y, 150f * unit, 0xCCD9F3FF.toInt())
    }

    // felci di ghiaccio che crescono verso l'interno
    fun fern(x: Float, y: Float, angle: Float, length: Float, level: Int) {
        val bend = (random.nextFloat() - 0.5f) * 0.5f
        var px = x
        var py = y
        var a = angle
        val steps = 6
        for (s in 1..steps) {
            a += bend / steps
            val nx = px + cos(a) * length / steps
            val ny = py + sin(a) * length / steps
            line.color = Color.argb(230 - s * 22, 255, 255, 255)
            line.strokeWidth = (if (level == 0) 2.2f else 1.2f) * unit * (1f - s / (steps + 2f))
            c.drawLine(px, py, nx, ny, line)
            px = nx
            py = ny
            if (level < 2 && s < steps) {
                val twig = length * 0.38f * (1f - s / (steps + 1f))
                fern(px, py, a + 1.0f, twig, level + 1)
                fern(px, py, a - 1.0f, twig, level + 1)
            }
        }
    }
    for (i in 0 until 34) {
        val (x, y, inward) = border((i + random.nextFloat() * 0.7f) / 34f)
        fern(x, y, inward + (random.nextFloat() - 0.5f) * 1.3f, (30f + random.nextFloat() * 48f) * unit, 0)
    }
    for (x in floatArrayOf(0f, w)) for (y in floatArrayOf(0f, h)) {
        val to = kotlin.math.atan2(if (y == 0f) 1f else -1f, if (x == 0f) 1f else -1f)
        for (k in -1..1) fern(x, y, to + k * 0.45f, (110f - kotlin.math.abs(k) * 30f) * unit, 0)
    }

    // granelli di neve che brillano
    for (i in 0 until 420) {
        val (x, y, inward) = border(random.nextFloat())
        val d = random.nextFloat() * random.nextFloat() * 62f * unit
        fill.color = Color.argb(80 + random.nextInt(170), 255, 255, 255)
        c.drawCircle(x + cos(inward) * d, y + sin(inward) * d, (0.5f + random.nextFloat() * 1.6f) * unit, fill)
    }
    return bmp
}
