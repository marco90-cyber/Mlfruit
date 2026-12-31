package com.marco90.mlninja

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class Kind(val skin: Int, val flesh: Int, val juice: Int, val size: Float) {
    ORANGE(0xFFFF9A1F.toInt(), 0xFFFFC65C.toInt(), 0xFFFFB02E.toInt(), 1.0f),
    APPLE(0xFFE8313A.toInt(), 0xFFFFF0C9.toInt(), 0xFFF7E3A0.toInt(), 1.0f),
    MELON(0xFF2E8B3E.toInt(), 0xFFF2444F.toInt(), 0xFFF2444F.toInt(), 1.3f),
    LEMON(0xFFFFDD2E.toInt(), 0xFFFFF3A3.toInt(), 0xFFFFE94D.toInt(), 0.9f),
    KIWI(0xFF8A6235.toInt(), 0xFF9CD64B.toInt(), 0xFF9CD64B.toInt(), 0.85f),
    PLUM(0xFF7B3FA0.toInt(), 0xFFF2A93B.toInt(), 0xFFB565D9.toInt(), 0.85f),
    BANANA(0xFFFFE135.toInt(), 0xFFFFF6CF.toInt(), 0xFFFFEE9A.toInt(), 1.05f),
    MANGO(0xFFFFB21A.toInt(), 0xFFFFA000.toInt(), 0xFFFFB300.toInt(), 1.1f),
    PEACH(0xFFFF9466.toInt(), 0xFFFFC94D.toInt(), 0xFFFFB04D.toInt(), 1.0f),
    LIME(0xFF5DBB2F.toInt(), 0xFFD8F59A.toInt(), 0xFFB9EC5B.toInt(), 0.85f),
    AVOCADO(0xFF3F6B22.toInt(), 0xFFE9F0A0.toInt(), 0xFFC9DC6B.toInt(), 1.05f),
    STRAWBERRY(0xFFE8233B.toInt(), 0xFFFF5C6C.toInt(), 0xFFFF4A5E.toInt(), 0.95f),
    GOLD(0xFFFFC400.toInt(), 0xFFFFF1A8.toInt(), 0xFFFFE066.toInt(), 0.95f),
    ICE(0xFF4FC3F7.toInt(), 0xFFE1F5FE.toInt(), 0xFFB3E5FC.toInt(), 0.95f),
    TIME(0xFFCBDB3A.toInt(), 0xFFFBF7DC.toInt(), 0xFFC5E86B.toInt(), 1.0f),
    CRAZY(0xFFF0318C.toInt(), 0xFFFDF4F8.toInt(), 0xFFFF5FAE.toInt(), 1.05f),
    MEGA(0xFFF2A516.toInt(), 0xFFFFE45C.toInt(), 0xFFFFD93B.toInt(), 2.0f),
    BOMB(0xFF2B2B33.toInt(), 0, 0, 1.0f);

    /** Frutti bonus: se li manchi non perdi vite. */
    val special get() = this == GOLD || this == ICE || this == TIME || this == CRAZY || this == MEGA
}

private const val INK = 0xFF2A1208.toInt()

private fun fillPaint(color: Int = Color.WHITE) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

private fun linePaint(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = width
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
    this.color = color
}

fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
    (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
    (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
    (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
)

private fun alpha(color: Int, a: Int) = (color and 0x00FFFFFF) or (a shl 24)

fun outline(kind: Kind, r: Float): Path {
    val p = Path()
    when (kind) {
        Kind.APPLE -> {
            p.moveTo(0f, -r * 0.62f)
            p.cubicTo(r * 0.4f, -r * 1.05f, r * 1.1f, -r * 0.75f, r, r * 0.05f)
            p.cubicTo(r * 0.95f, r * 0.7f, r * 0.45f, r * 1.15f, 0f, r * 0.9f)
            p.cubicTo(-r * 0.45f, r * 1.15f, -r * 0.95f, r * 0.7f, -r, r * 0.05f)
            p.cubicTo(-r * 1.1f, -r * 0.75f, -r * 0.4f, -r * 1.05f, 0f, -r * 0.62f)
            p.close()
        }
        Kind.BANANA -> {
            p.moveTo(-r * 1.3f, -r * 0.55f)
            p.cubicTo(-r * 0.7f, -r * 0.1f, r * 0.5f, -r * 0.2f, r * 1.15f, -r * 0.85f)
            p.cubicTo(r * 1.5f, r * 0.05f, r * 0.6f, r * 0.75f, -r * 0.2f, r * 0.62f)
            p.cubicTo(-r * 0.85f, r * 0.52f, -r * 1.3f, -r * 0.05f, -r * 1.3f, -r * 0.55f)
            p.close()
        }
        Kind.MANGO -> {
            p.moveTo(-r * 0.2f, -r * 0.92f)
            p.cubicTo(r * 0.75f, -r * 1.05f, r * 1.25f, -r * 0.15f, r * 0.95f, r * 0.5f)
            p.cubicTo(r * 0.65f, r * 1.1f, -r * 0.45f, r * 1.05f, -r * 0.9f, r * 0.5f)
            p.cubicTo(-r * 1.3f, -r * 0.1f, -r * 0.95f, -r * 0.8f, -r * 0.2f, -r * 0.92f)
            p.close()
        }
        Kind.AVOCADO -> {
            p.moveTo(0f, -r * 1.1f)
            p.cubicTo(r * 0.55f, -r * 1.1f, r * 0.5f, -r * 0.35f, r * 0.75f, r * 0.05f)
            p.cubicTo(r * 1.15f, r * 0.75f, r * 0.6f, r * 1.12f, 0f, r * 1.12f)
            p.cubicTo(-r * 0.6f, r * 1.12f, -r * 1.15f, r * 0.75f, -r * 0.75f, r * 0.05f)
            p.cubicTo(-r * 0.5f, -r * 0.35f, -r * 0.55f, -r * 1.1f, 0f, -r * 1.1f)
            p.close()
        }
        Kind.STRAWBERRY -> {
            p.moveTo(0f, -r * 0.72f)
            p.cubicTo(r * 0.5f, -r * 1.0f, r * 1.15f, -r * 0.65f, r * 1.0f, r * 0.05f)
            p.cubicTo(r * 0.85f, r * 0.6f, r * 0.3f, r * 1.15f, 0f, r * 1.18f)
            p.cubicTo(-r * 0.3f, r * 1.15f, -r * 0.85f, r * 0.6f, -r * 1.0f, r * 0.05f)
            p.cubicTo(-r * 1.15f, -r * 0.65f, -r * 0.5f, -r * 1.0f, 0f, -r * 0.72f)
            p.close()
        }
        Kind.LIME -> p.addOval(-r * 1.08f, -r * 0.92f, r * 1.08f, r * 0.92f, Path.Direction.CW)
        Kind.LEMON -> {
            p.moveTo(-r * 1.25f, 0f)
            p.cubicTo(-r * 1.1f, -r * 0.14f, -r * 0.95f, -r * 0.85f, 0f, -r * 0.85f)
            p.cubicTo(r * 0.95f, -r * 0.85f, r * 1.1f, -r * 0.14f, r * 1.25f, 0f)
            p.cubicTo(r * 1.1f, r * 0.14f, r * 0.95f, r * 0.85f, 0f, r * 0.85f)
            p.cubicTo(-r * 0.95f, r * 0.85f, -r * 1.1f, r * 0.14f, -r * 1.25f, 0f)
            p.close()
        }
        Kind.TIME -> {
            p.moveTo(r * 0.12f, -r * 1.12f)
            p.cubicTo(r * 0.46f, -r * 1.1f, r * 0.5f, -r * 0.72f, r * 0.5f, -r * 0.42f)
            p.cubicTo(r * 0.52f, -r * 0.1f, r * 1.04f, r * 0.08f, r * 1.02f, r * 0.55f)
            p.cubicTo(r * 1.0f, r * 1.04f, r * 0.52f, r * 1.18f, 0f, r * 1.14f)
            p.cubicTo(-r * 0.56f, r * 1.18f, -r * 1.06f, r * 0.98f, -r * 1.0f, r * 0.48f)
            p.cubicTo(-r * 0.94f, r * 0.02f, -r * 0.46f, -r * 0.08f, -r * 0.34f, -r * 0.46f)
            p.cubicTo(-r * 0.24f, -r * 0.82f, -r * 0.24f, -r * 1.12f, r * 0.12f, -r * 1.12f)
            p.close()
        }
        Kind.MEGA -> p.addOval(-r * 0.82f, -r * 0.8f, r * 0.82f, r * 1.12f, Path.Direction.CW)
        Kind.KIWI -> p.addOval(-r * 1.08f, -r * 0.92f, r * 1.08f, r * 0.92f, Path.Direction.CW)
        Kind.PLUM -> p.addOval(-r * 0.95f, -r, r * 0.95f, r, Path.Direction.CW)
        else -> p.addCircle(0f, 0f, r, Path.Direction.CW)
    }
    return p
}

private fun sparkle(c: Canvas, x: Float, y: Float, s: Float) {
    val p = Path()
    p.moveTo(x, y - s)
    p.quadTo(x, y, x + s, y)
    p.quadTo(x, y, x, y + s)
    p.quadTo(x, y, x - s, y)
    p.quadTo(x, y, x, y - s)
    c.drawPath(p, fillPaint())
}

private fun dots(c: Canvas, r: Float, n: Int, size: Float, color: Int, dx: Float = 0f, dy: Float = 0f) {
    val paint = fillPaint(color)
    for (i in 0 until n) {
        val a = i * 2.39996
        val d = r * 1.2f * sqrt(i / n.toFloat())
        c.drawCircle((cos(a) * d).toFloat() + dx, (sin(a) * d).toFloat() + dy, size, paint)
    }
}

private fun leaf(c: Canvas, r: Float, x: Float, y: Float) {
    val p = Path()
    p.moveTo(x, y)
    p.cubicTo(x + r * 0.1f, y - r * 0.5f, x + r * 0.55f, y - r * 0.48f, x + r * 0.82f, y - r * 0.3f)
    p.cubicTo(x + r * 0.6f, y + r * 0.08f, x + r * 0.22f, y + r * 0.16f, x, y)
    val fill = fillPaint().apply {
        shader = LinearGradient(x, y - r * 0.4f, x + r * 0.7f, y,
            0xFF8EDB4A.toInt(), 0xFF2E7D32.toInt(), Shader.TileMode.CLAMP)
    }
    c.drawPath(p, fill)
    c.drawPath(p, linePaint(INK, r * 0.05f))
    val vein = linePaint(0xFF1B5E20.toInt(), r * 0.03f)
    c.drawLine(x + r * 0.08f, y - r * 0.03f, x + r * 0.66f, y - r * 0.27f, vein)
    for (k in 1..3) {
        val vx = x + r * 0.16f * k
        val vy = y - r * 0.064f * k
        c.drawLine(vx, vy, vx + r * 0.1f, vy - r * 0.13f, vein)
        c.drawLine(vx, vy, vx + r * 0.14f, vy + r * 0.04f, vein)
    }
}

private fun stem(c: Canvas, r: Float, top: Float) {
    val p = Path()
    p.moveTo(0f, top + r * 0.06f)
    p.quadTo(-r * 0.02f, top - r * 0.22f, -r * 0.16f, top - r * 0.36f)
    c.drawPath(p, linePaint(INK, r * 0.17f))
    c.drawPath(p, linePaint(0xFF8D5524.toInt(), r * 0.09f))
}

/** Disegna un frutto cartoon (o la bomba) in una bitmap quadrata di lato 3.6r, centrato. */
fun sprite(kind: Kind, r: Float): Bitmap {
    val side = (r * 3.6f).toInt()   // foglie, piccioli e miccia escono dal cerchio
    val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.translate(side / 2f, side / 2f)
    val body = outline(kind, r)

    // volume: luce in alto a sinistra, ombra sul bordo opposto
    val fill = fillPaint().apply {
        shader = RadialGradient(
            -r * 0.35f, -r * 0.4f, r * 1.75f,
            intArrayOf(blend(kind.skin, Color.WHITE, 0.5f), kind.skin, blend(kind.skin, Color.BLACK, 0.55f)),
            floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP
        )
    }
    c.drawPath(body, fill)

    c.save()
    c.clipPath(body)
    val random = Random(kind.ordinal)
    when (kind) {
        Kind.ORANGE, Kind.LEMON, Kind.LIME -> {
            dots(c, r, 260, r * 0.022f, alpha(blend(kind.skin, Color.BLACK, 0.45f), 120))
            dots(c, r, 260, r * 0.014f, alpha(Color.WHITE, 120), -r * 0.025f, -r * 0.025f)
        }
        Kind.APPLE -> {
            val streak = linePaint(alpha(0xFFFFB03A.toInt(), 55), r * 0.025f)
            for (i in 0 until 20) {
                val x = (random.nextFloat() * 2f - 1f) * r
                val y = (random.nextFloat() * 1.6f - 0.8f) * r
                val p = Path()
                p.moveTo(x * 0.85f, y)
                p.quadTo(x * 1.1f, y + r * 0.2f, x * 0.9f, y + r * 0.42f)
                c.drawPath(p, streak)
            }
            dots(c, r, 80, r * 0.016f, alpha(0xFFFFE9B0.toInt(), 170))
        }
        Kind.MELON -> {
            val stripe = linePaint(0xFF14521F.toInt(), r * 0.15f)
            val vein = linePaint(alpha(0xFF9BD97A.toInt(), 130), r * 0.03f)
            for (k in -2..2) {
                val x = k * r * 0.42f
                val p = Path()
                val v = Path()
                for (i in 0..14) {
                    val t = i / 14f * 2f - 1f
                    val bulge = x * (1f + 0.55f * (1f - t * t))
                    val zig = if (i % 2 == 0) r * 0.055f else -r * 0.055f
                    if (i == 0) p.moveTo(bulge + zig, t * r) else p.lineTo(bulge + zig, t * r)
                    if (i == 0) v.moveTo(bulge + r * 0.2f, t * r) else v.lineTo(bulge + r * 0.2f - zig * 0.5f, t * r)
                }
                c.drawPath(p, stripe)
                c.drawPath(v, vein)
            }
        }
        Kind.KIWI -> {
            val dark = linePaint(alpha(0xFF3E2A12.toInt(), 170), r * 0.022f)
            val light = linePaint(alpha(0xFFE0B978.toInt(), 170), r * 0.018f)
            for (i in 0 until 420) {
                val x = (random.nextFloat() * 2.2f - 1.1f) * r
                val y = (random.nextFloat() * 1.9f - 0.95f) * r
                c.drawLine(x, y, x + r * 0.03f, y + r * 0.08f, if (i % 2 == 0) dark else light)
            }
        }
        Kind.PLUM -> {
            val p = Path()
            p.moveTo(r * 0.05f, -r)
            p.quadTo(r * 0.45f, 0f, r * 0.05f, r)
            c.drawPath(p, linePaint(alpha(0xFF3B1052.toInt(), 170), r * 0.07f))
            dots(c, r, 60, r * 0.015f, alpha(0xFFE1BEE7.toInt(), 110))
        }
        Kind.GOLD -> dots(c, r, 140, r * 0.018f, alpha(0xFFFFF8C4.toInt(), 170))
        Kind.ICE -> {
            val facet = linePaint(alpha(Color.WHITE, 150), r * 0.035f)
            for (i in 0 until 6) {
                val a = i * 1.0472f
                val x = cos(a) * r
                val y = sin(a) * r
                c.drawLine(0f, 0f, x, y, facet)
                c.drawLine(x * 0.55f, y * 0.55f, cos(a + 0.5f) * r * 0.85f, sin(a + 0.5f) * r * 0.85f, facet)
                c.drawLine(x * 0.55f, y * 0.55f, cos(a - 0.5f) * r * 0.85f, sin(a - 0.5f) * r * 0.85f, facet)
            }
        }
        Kind.TIME -> {
            // liscia come l'emoji: giallo caldo sulla pancia, verde sul collo
            c.drawCircle(r * 0.4f, r * 0.55f, r * 0.95f, fillPaint().apply {
                shader = RadialGradient(r * 0.4f, r * 0.55f, r * 0.95f,
                    0xCCFFD42A.toInt(), 0x00FFD42A, Shader.TileMode.CLAMP)
            })
            c.drawCircle(-r * 0.1f, -r * 0.95f, r * 0.9f, fillPaint().apply {
                shader = RadialGradient(-r * 0.1f, -r * 0.95f, r * 0.9f,
                    0xAA7FB52A.toInt(), 0x007FB52A, Shader.TileMode.CLAMP)
            })
            dots(c, r, 45, r * 0.012f, alpha(0xFF8A7A1E.toInt(), 110))
        }
        Kind.BANANA -> {
            val ridge = linePaint(alpha(0xFFB8860B.toInt(), 170), r * 0.04f)
            for (k in floatArrayOf(0.02f, 0.3f)) {
                val p = Path()
                p.moveTo(-r * 1.25f, -r * 0.45f)
                p.cubicTo(-r * 0.6f, r * k, r * 0.5f, r * k, r * 1.18f, -r * 0.75f)
                c.drawPath(p, ridge)
            }
            dots(c, r, 30, r * 0.016f, alpha(0xFF7A4A08.toInt(), 130))
        }
        Kind.MANGO -> {
            c.drawCircle(r * 0.45f, -r * 0.45f, r * 1.05f, fillPaint().apply {
                shader = RadialGradient(r * 0.45f, -r * 0.45f, r * 1.05f,
                    0xEEE5232F.toInt(), 0x00E5232F, Shader.TileMode.CLAMP)
            })
            c.drawCircle(-r * 0.75f, r * 0.55f, r * 0.8f, fillPaint().apply {
                shader = RadialGradient(-r * 0.75f, r * 0.55f, r * 0.8f,
                    0xAA8BC34A.toInt(), 0x008BC34A, Shader.TileMode.CLAMP)
            })
            dots(c, r, 70, r * 0.014f, alpha(0xFFFFF0A0.toInt(), 150))
        }
        Kind.PEACH -> {
            c.drawCircle(r * 0.35f, r * 0.2f, r * 1.05f, fillPaint().apply {
                shader = RadialGradient(r * 0.35f, r * 0.2f, r * 1.05f,
                    0xDDE0364C.toInt(), 0x00E0364C, Shader.TileMode.CLAMP)
            })
            val p = Path()
            p.moveTo(0f, -r)
            p.quadTo(-r * 0.45f, -r * 0.1f, -r * 0.05f, r * 0.75f)
            c.drawPath(p, linePaint(alpha(0xFF9E1F30.toInt(), 170), r * 0.06f))
            dots(c, r, 220, r * 0.009f, alpha(Color.WHITE, 110))
        }
        Kind.AVOCADO -> {
            dots(c, r, 190, r * 0.038f, alpha(0xFF1E3A0E.toInt(), 150))
            dots(c, r, 150, r * 0.02f, alpha(0xFF9CC45A.toInt(), 130), -r * 0.03f, -r * 0.03f)
        }
        Kind.STRAWBERRY -> {
            val seed = fillPaint(0xFFFFE08A.toInt())
            val pit = fillPaint(alpha(0xFF7A0A18.toInt(), 160))
            for (row in -2..4) for (col in -4..4) {
                val x = col * r * 0.34f + if (row % 2 == 0) 0f else r * 0.17f
                val y = row * r * 0.27f
                c.drawOval(x - r * 0.06f, y - r * 0.075f, x + r * 0.06f, y + r * 0.075f, pit)
                c.drawOval(x - r * 0.03f, y - r * 0.045f, x + r * 0.03f, y + r * 0.045f, seed)
            }
        }
        Kind.CRAZY -> dots(c, r, 70, r * 0.02f, alpha(0xFFFFC1DD.toInt(), 150))
        Kind.MEGA -> {
            val cross = linePaint(alpha(0xFF8A4B08.toInt(), 210), r * 0.035f)
            var k = -2.4f
            while (k <= 2.4f) {
                c.drawLine(-r, (k - 0.8f) * r, r, (k + 0.8f) * r, cross)
                c.drawLine(-r, (k + 0.8f) * r, r, (k - 0.8f) * r, cross)
                k += 0.36f
            }
            for (i in -4..5) for (j in -3..3) {
                val x = j * r * 0.3f + if (i % 2 == 0) 0f else r * 0.15f
                c.drawCircle(x, i * r * 0.225f, r * 0.035f, fillPaint(0xFF7A3E06.toInt()))
            }
        }
        Kind.BOMB -> c.drawCircle(0f, 0f, r * 0.7f, linePaint(alpha(Color.WHITE, 25), r * 0.08f))
    }
    // luce riflessa sul bordo in basso a destra
    c.drawArc(-r * 0.86f, -r * 0.86f, r * 0.86f, r * 0.86f, 5f, 80f, false,
        linePaint(alpha(blend(kind.skin, Color.WHITE, 0.6f), 120), r * 0.07f))
    c.restore()

    c.drawPath(body, linePaint(INK, r * 0.085f))

    when (kind) {
        Kind.BOMB -> {
            val cap = fillPaint().apply {
                shader = LinearGradient(-r * 0.3f, 0f, r * 0.3f, 0f,
                    0xFFC9C9D6.toInt(), 0xFF4A4A55.toInt(), Shader.TileMode.CLAMP)
            }
            c.drawRoundRect(-r * 0.3f, -r * 1.2f, r * 0.3f, -r * 0.9f, r * 0.06f, r * 0.06f, cap)
            c.drawRoundRect(-r * 0.3f, -r * 1.2f, r * 0.3f, -r * 0.9f, r * 0.06f, r * 0.06f, linePaint(INK, r * 0.06f))
            val fuse = Path()
            fuse.moveTo(0f, -r * 1.2f)
            fuse.quadTo(r * 0.15f, -r * 1.48f, r * 0.52f, -r * 1.3f)
            c.drawPath(fuse, linePaint(0xFFD9B36C.toInt(), r * 0.1f))
            val cross = linePaint(0xFFFF4D4D.toInt(), r * 0.2f)
            c.drawLine(-r * 0.36f, -r * 0.3f, r * 0.36f, r * 0.42f, cross)
            c.drawLine(r * 0.36f, -r * 0.3f, -r * 0.36f, r * 0.42f, cross)
            val spark = linePaint(0xFFFF8A00.toInt(), r * 0.07f)
            for (i in 0 until 8) {
                val a = i * 0.785f
                c.drawLine(r * 0.55f, -r * 1.3f, r * 0.55f + cos(a) * r * 0.2f, -r * 1.3f + sin(a) * r * 0.2f, spark)
            }
            c.drawCircle(r * 0.55f, -r * 1.3f, r * 0.09f, fillPaint(0xFFFFF176.toInt()))
        }
        Kind.APPLE -> { stem(c, r, -r * 0.62f); leaf(c, r, 0f, -r * 0.72f) }
        Kind.TIME -> { stem(c, r, -r * 1.1f); leaf(c, r, r * 0.08f, -r * 1.16f) }
        Kind.BANANA -> {
            val stalk = Path()
            stalk.moveTo(r * 1.13f, -r * 0.82f)
            stalk.lineTo(r * 1.22f, -r * 1.12f)
            c.drawPath(stalk, linePaint(INK, r * 0.22f))
            c.drawPath(stalk, linePaint(0xFF9A7B1F.toInt(), r * 0.12f))
            c.drawCircle(-r * 1.27f, -r * 0.52f, r * 0.09f, fillPaint(0xFF4A3208.toInt()))
        }
        Kind.MANGO -> { stem(c, r, -r * 0.92f); leaf(c, r, -r * 0.2f, -r * 0.98f) }
        Kind.PEACH -> { stem(c, r, -r); leaf(c, r, r * 0.02f, -r * 0.98f) }
        Kind.LIME -> c.drawCircle(r * 1.05f, 0f, r * 0.08f, fillPaint(0xFF3C7A1C.toInt()))
        Kind.AVOCADO -> stem(c, r, -r * 1.08f)
        Kind.STRAWBERRY -> {
            val calyx = Path()
            calyx.moveTo(0f, -r * 1.02f)
            for ((x, y) in listOf(0.2f to -0.78f, 0.75f to -0.86f, 0.38f to -0.6f, 0.5f to -0.28f,
                    0.08f to -0.55f, -0.22f to -0.3f, -0.24f to -0.6f, -0.72f to -0.55f,
                    -0.34f to -0.78f, -0.66f to -1.0f, -0.18f to -0.86f)) calyx.lineTo(x * r, y * r)
            calyx.close()
            c.drawPath(calyx, fillPaint(0xFF3E9E36.toInt()))
            c.drawPath(calyx, linePaint(INK, r * 0.05f))
            stem(c, r, -r * 0.88f)
        }
        Kind.CRAZY -> {
            // squame del frutto del drago: morbide, con la punta verde
            for ((x, y, a) in listOf(Triple(-0.9f, -0.2f, -62f), Triple(0.9f, -0.2f, 62f),
                    Triple(-0.72f, 0.62f, -95f), Triple(0.72f, 0.62f, 95f),
                    Triple(-0.45f, -0.8f, -28f), Triple(0.45f, -0.8f, 28f), Triple(0f, -0.92f, 0f),
                    Triple(-0.32f, 0.3f, -16f), Triple(0.36f, 0.42f, 18f), Triple(0.02f, -0.12f, 4f))) {
                val scale = Path()
                scale.moveTo(-r * 0.21f, r * 0.12f)
                scale.cubicTo(-r * 0.2f, -r * 0.16f, -r * 0.02f, -r * 0.2f, r * 0.06f, -r * 0.5f)
                scale.cubicTo(r * 0.12f, -r * 0.22f, r * 0.24f, -r * 0.12f, r * 0.21f, r * 0.12f)
                scale.close()
                c.save()
                c.translate(x * r, y * r)
                c.rotate(a)
                c.drawPath(scale, fillPaint().apply {
                    shader = LinearGradient(0f, r * 0.12f, 0f, -r * 0.42f,
                        intArrayOf(0xFFF0318C.toInt(), 0xFFFF8CC0.toInt(), 0xFFB8E86B.toInt(), 0xFF5DAF2E.toInt()),
                        floatArrayOf(0f, 0.4f, 0.62f, 1f), Shader.TileMode.CLAMP)
                })
                c.drawPath(scale, linePaint(INK, r * 0.045f))
                c.restore()
            }
        }
        Kind.MEGA -> {
            // ciuffo dell'ananas
            for ((a, len) in listOf(-48f to 0.55f, 48f to 0.55f, -26f to 0.66f, 26f to 0.66f, 0f to 0.72f)) {
                val blade = Path()
                blade.moveTo(-r * 0.14f, 0f)
                blade.quadTo(-r * 0.12f, -r * len * 0.6f, 0f, -r * len)
                blade.quadTo(r * 0.12f, -r * len * 0.6f, r * 0.14f, 0f)
                blade.close()
                c.save()
                c.translate(0f, -r * 0.74f)
                c.rotate(a)
                c.drawPath(blade, fillPaint(if (a == 0f) 0xFF4CAF3C.toInt() else 0xFF2E7D32.toInt()))
                c.drawPath(blade, linePaint(INK, r * 0.045f))
                c.restore()
            }
        }
        Kind.PLUM -> { stem(c, r, -r); leaf(c, r, -r * 0.04f, -r * 1.02f) }
        Kind.MELON -> {
            val curl = Path()
            curl.moveTo(0f, -r * 0.98f)
            curl.cubicTo(r * 0.05f, -r * 1.3f, r * 0.45f, -r * 1.25f, r * 0.3f, -r * 1.1f)
            c.drawPath(curl, linePaint(INK, r * 0.12f))
            c.drawPath(curl, linePaint(0xFF6FAF3A.toInt(), r * 0.06f))
        }
        Kind.ORANGE, Kind.GOLD, Kind.ICE -> {
            val star = fillPaint(0xFF4E7D2A.toInt())
            for (i in 0 until 6) {
                c.save()
                c.rotate(i * 60f, 0f, -r * 0.86f)
                c.drawOval(-r * 0.045f, -r * 1.04f, r * 0.045f, -r * 0.86f, star)
                c.restore()
            }
            if (kind == Kind.ORANGE) leaf(c, r, r * 0.04f, -r * 0.92f)
        }
        Kind.LEMON -> leaf(c, r, 0f, -r * 0.83f)
        Kind.KIWI -> c.drawCircle(-r * 0.98f, 0f, r * 0.09f, fillPaint(0xFF4A3218.toInt()))
    }

    // riflessi lucidi (il kiwi è peloso, quindi opaco)
    if (kind == Kind.BANANA) {
        val shine = Path()
        shine.moveTo(-r * 0.8f, r * 0.16f)
        shine.quadTo(-r * 0.1f, r * 0.42f, r * 0.6f, r * 0.12f)
        c.drawPath(shine, linePaint(0x99FFFFFF.toInt(), r * 0.09f))
    } else if (kind != Kind.KIWI) {
        c.save()
        c.clipPath(body)   // sui frutti stretti il riflesso non deve uscire dalla buccia
        c.rotate(-38f, -r * 0.42f, -r * 0.42f)
        c.drawOval(-r * 0.7f, -r * 0.55f, -r * 0.14f, -r * 0.3f, fillPaint(0xAAFFFFFF.toInt()))
        c.restore()
        if (kind != Kind.AVOCADO && kind != Kind.TIME) c.drawCircle(-r * 0.67f, -r * 0.12f, r * 0.055f, fillPaint(0xAAFFFFFF.toInt()))
    }
    if (kind.special && kind != Kind.TIME) {
        sparkle(c, r * 0.5f, -r * 0.35f, r * 0.28f)
        sparkle(c, -r * 0.3f, r * 0.55f, r * 0.2f)
    }
    return bmp
}

/** L'interno del frutto, visto di fronte, in una bitmap quadrata di lato 2r. */
fun face(kind: Kind, r: Float): Bitmap {
    val side = (r * 2).toInt()
    val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.translate(side / 2f, side / 2f)
    c.drawCircle(0f, 0f, r * 0.99f, fillPaint(blend(kind.skin, Color.BLACK, 0.15f)))
    val pith = when (kind) {
        Kind.MELON -> 0xFFE8F5C8.toInt()
        Kind.ORANGE, Kind.LEMON -> 0xFFFFF6DC.toInt()
        Kind.LIME -> 0xFFF2FBD8.toInt()
        else -> kind.flesh
    }
    val inner = when (kind) {
        Kind.MELON -> 0.8f
        Kind.ORANGE, Kind.LEMON, Kind.LIME -> 0.84f
        else -> 0.9f
    }
    c.drawCircle(0f, 0f, r * (if (kind == Kind.MELON) 0.9f else 0.92f), fillPaint(pith))
    val flesh = fillPaint().apply {
        shader = RadialGradient(0f, 0f, r * inner,
            intArrayOf(blend(kind.flesh, Color.WHITE, 0.25f), kind.flesh, blend(kind.flesh, Color.BLACK, 0.12f)),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
    }
    c.drawCircle(0f, 0f, r * inner, flesh)

    fun ring(n: Int, d: Float, w: Float, h: Float, color: Int) {
        for (i in 0 until n) {
            c.save()
            c.rotate(i * 360f / n)
            c.drawOval(-r * w, -r * (d + h), r * w, -r * (d - h), fillPaint(color))
            c.restore()
        }
    }

    when (kind) {
        Kind.ORANGE, Kind.LEMON, Kind.LIME -> {
            ring(30, 0.56f, 0.022f, 0.16f, alpha(Color.WHITE, 110))
            val wall = linePaint(pith, r * 0.065f)
            for (i in 0 until 9) {
                val a = i * 0.698f
                c.drawLine(0f, 0f, cos(a) * r * inner, sin(a) * r * inner, wall)
            }
            c.drawCircle(0f, 0f, r * 0.13f, fillPaint(pith))
        }
        Kind.MELON -> {
            ring(11, 0.5f, 0.045f, 0.085f, 0xFF2A1208.toInt())
            ring(11, 0.53f, 0.012f, 0.022f, alpha(Color.WHITE, 150))
        }
        Kind.KIWI -> {
            ring(36, 0.45f, 0.016f, 0.3f, alpha(Color.WHITE, 90))
            c.drawCircle(0f, 0f, r * 0.24f, fillPaint(0xFFF2F7D0.toInt()))
            ring(22, 0.36f, 0.032f, 0.065f, 0xFF1A1208.toInt())
        }
        Kind.APPLE -> {
            ring(5, 0.18f, 0.11f, 0.22f, 0xFFEBD08C.toInt())
            ring(5, 0.22f, 0.055f, 0.11f, 0xFF5D3418.toInt())
        }
        Kind.PLUM -> {
            ring(24, 0.55f, 0.015f, 0.2f, alpha(Color.WHITE, 80))
            c.drawOval(-r * 0.28f, -r * 0.38f, r * 0.28f, r * 0.38f, fillPaint(0xFF8D4A1C.toInt()))
            c.drawOval(-r * 0.16f, -r * 0.27f, r * 0.08f, r * 0.12f, fillPaint(0xFFB96F30.toInt()))
        }
        Kind.GOLD -> {
            ring(8, 0.4f, 0.05f, 0.3f, alpha(Color.WHITE, 190))
            sparkle(c, 0f, 0f, r * 0.4f)
        }
        Kind.ICE -> ring(6, 0.35f, 0.05f, 0.38f, alpha(Color.WHITE, 220))
        Kind.TIME -> {
            // polpa chiara, torsolo e due semi
            c.drawCircle(0f, 0f, r * 0.34f, fillPaint(0xFFF1E6B4.toInt()))
            ring(10, 0.5f, 0.012f, 0.18f, alpha(0xFFD9CF92.toInt(), 130))
            for (x in floatArrayOf(-0.12f, 0.12f)) {
                c.drawOval(r * (x - 0.07f), -r * 0.17f, r * (x + 0.07f), r * 0.17f, fillPaint(0xFF5D3418.toInt()))
            }
        }
        Kind.CRAZY -> {
            ring(17, 0.62f, 0.028f, 0.045f, 0xFF241019.toInt())
            ring(11, 0.38f, 0.028f, 0.045f, 0xFF241019.toInt())
            ring(5, 0.14f, 0.028f, 0.045f, 0xFF241019.toInt())
        }
        Kind.MEGA -> {
            ring(36, 0.9f, 0.05f, 0.05f, 0xFF7A3E06.toInt())      // buccia a scaglie
            c.drawCircle(0f, 0f, r * 0.82f, linePaint(0xFFFFF0A0.toInt(), r * 0.05f))
            ring(28, 0.52f, 0.024f, 0.26f, alpha(0xFFFFFDE0.toInt(), 170))
            ring(8, 0.52f, 0.05f, 0.09f, alpha(0xFFE59A00.toInt(), 110))
            c.drawCircle(0f, 0f, r * 0.24f, fillPaint(0xFFFFF3B0.toInt()))
            c.drawCircle(0f, 0f, r * 0.24f, linePaint(0xFFD9A520.toInt(), r * 0.035f))
            ring(8, 0.13f, 0.022f, 0.035f, 0xFFD9A520.toInt())
        }
        Kind.BANANA -> {
            c.drawCircle(0f, 0f, r * 0.34f, fillPaint(0xFFFBE9A6.toInt()))
            ring(3, 0.17f, 0.05f, 0.11f, 0xFFB08A3A.toInt())
            ring(9, 0.26f, 0.025f, 0.025f, 0xFF6B4A18.toInt())
        }
        Kind.MANGO -> {
            ring(26, 0.6f, 0.015f, 0.2f, alpha(Color.WHITE, 90))
            c.drawOval(-r * 0.24f, -r * 0.58f, r * 0.24f, r * 0.58f, fillPaint(0xFFFFE9B0.toInt()))
            c.drawOval(-r * 0.12f, -r * 0.4f, r * 0.12f, r * 0.4f, fillPaint(0xFFE9C878.toInt()))
        }
        Kind.PEACH -> {
            ring(18, 0.42f, 0.045f, 0.16f, alpha(0xFFD9304A.toInt(), 170))
            c.drawOval(-r * 0.27f, -r * 0.36f, r * 0.27f, r * 0.36f, fillPaint(0xFF8A3B1E.toInt()))
            val groove = linePaint(0xFF5C2410.toInt(), r * 0.04f)
            for (x in floatArrayOf(-0.1f, 0.06f)) c.drawLine(r * x, -r * 0.22f, r * (x + 0.05f), r * 0.22f, groove)
        }
        Kind.AVOCADO -> {
            c.drawCircle(0f, 0f, r * 0.82f, linePaint(alpha(0xFF8BB83A.toInt(), 190), r * 0.14f))
            c.drawCircle(0f, 0f, r * 0.42f, fillPaint().apply {
                shader = RadialGradient(-r * 0.14f, -r * 0.16f, r * 0.6f,
                    0xFFC9854A.toInt(), 0xFF5C3014.toInt(), Shader.TileMode.CLAMP)
            })
        }
        Kind.STRAWBERRY -> {
            ring(20, 0.56f, 0.02f, 0.2f, alpha(0xFFFFD9DC.toInt(), 170))
            c.drawOval(-r * 0.2f, -r * 0.36f, r * 0.2f, r * 0.36f, fillPaint(0xFFFFE4E4.toInt()))
        }
        Kind.BOMB -> {}
    }
    return bmp
}

/** Macchia di luce (o d'ombra) sfumata, da mettere dietro ai frutti. */
fun glow(color: Int, r: Float): Bitmap {
    val side = (r * 2).toInt().coerceAtLeast(2)
    val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    Canvas(bmp).drawCircle(side / 2f, side / 2f, side / 2f, fillPaint(Color.BLACK).apply {
        shader = RadialGradient(side / 2f, side / 2f, side / 2f,
            intArrayOf(color, color, color and 0x00FFFFFF), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
    })
    return bmp
}
