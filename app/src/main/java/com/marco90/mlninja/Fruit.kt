package com.marco90.mlninja

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader

enum class Kind(val skin: Int, val flesh: Int, val juice: Int, val size: Float) {
    ORANGE(0xFFFF9A1F.toInt(), 0xFFFFC65C.toInt(), 0xFFFFB02E.toInt(), 1.0f),
    APPLE(0xFFE8313A.toInt(), 0xFFFFF0C9.toInt(), 0xFFF7E3A0.toInt(), 1.0f),
    MELON(0xFF2E8B3E.toInt(), 0xFFF2444F.toInt(), 0xFFF2444F.toInt(), 1.3f),
    LEMON(0xFFFFDD2E.toInt(), 0xFFFFF3A3.toInt(), 0xFFFFE94D.toInt(), 0.9f),
    KIWI(0xFF8A6235.toInt(), 0xFF9CD64B.toInt(), 0xFF9CD64B.toInt(), 0.85f),
    PLUM(0xFF7B3FA0.toInt(), 0xFFF2A93B.toInt(), 0xFFB565D9.toInt(), 0.85f),
    GOLD(0xFFFFC400.toInt(), 0xFFFFF1A8.toInt(), 0xFFFFE066.toInt(), 0.95f),
    ICE(0xFF4FC3F7.toInt(), 0xFFE1F5FE.toInt(), 0xFFB3E5FC.toInt(), 0.95f),
    BOMB(0xFF2B2B33.toInt(), 0, 0, 1.0f);

    val special get() = this == GOLD || this == ICE
}

/** Disegna un frutto cartoon (o la bomba) in una bitmap quadrata di lato 3r, centrato. */
fun sprite(kind: Kind, r: Float): Bitmap {
    val side = (r * 3).toInt()
    val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.translate(side / 2f, side / 2f)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = r * 0.09f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xFF2A1208.toInt()
    }

    val body = Path()
    when (kind) {
        Kind.APPLE -> {
            body.moveTo(0f, -r * 0.6f)
            body.cubicTo(r * 0.4f, -r * 1.05f, r * 1.1f, -r * 0.75f, r, r * 0.05f)
            body.cubicTo(r * 0.95f, r * 0.75f, r * 0.45f, r * 1.2f, 0f, r * 0.92f)
            body.cubicTo(-r * 0.45f, r * 1.2f, -r * 0.95f, r * 0.75f, -r, r * 0.05f)
            body.cubicTo(-r * 1.1f, -r * 0.75f, -r * 0.4f, -r * 1.05f, 0f, -r * 0.6f)
            body.close()
        }
        Kind.LEMON -> body.addOval(-r * 1.15f, -r * 0.85f, r * 1.15f, r * 0.85f, Path.Direction.CW)
        else -> body.addCircle(0f, 0f, r, Path.Direction.CW)
    }

    fill.shader = RadialGradient(
        -r * 0.35f, -r * 0.4f, r * 1.7f,
        intArrayOf(blend(kind.skin, Color.WHITE, 0.45f), kind.skin, blend(kind.skin, Color.BLACK, 0.4f)),
        floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
    )
    c.drawPath(body, fill)
    fill.shader = null

    if (kind == Kind.MELON) {
        val stripe = Paint(line).apply { color = 0xFF1C5C28.toInt(); strokeWidth = r * 0.14f }
        for (x in listOf(-0.55f, 0f, 0.55f)) {
            val p = Path()
            p.moveTo(x * r, -r * 0.78f)
            p.quadTo(x * r * 1.7f, 0f, x * r, r * 0.78f)
            c.drawPath(p, stripe)
        }
    }
    if (kind == Kind.ORANGE || kind == Kind.LEMON || kind == Kind.KIWI) {
        fill.color = 0x40000000
        for (i in 0 until 28) {
            val a = i * 2.4
            val d = r * 0.82f * kotlin.math.sqrt(i / 28f)
            c.drawCircle((Math.cos(a) * d).toFloat(), (Math.sin(a) * d).toFloat(), r * 0.025f, fill)
        }
    }
    c.drawPath(body, line)

    if (kind == Kind.BOMB) {
        fill.color = 0xFF6B6B78.toInt()
        c.drawRect(-r * 0.25f, -r * 1.2f, r * 0.25f, -r * 0.9f, fill)
        val fuse = Path()
        fuse.moveTo(0f, -r * 1.18f)
        fuse.quadTo(r * 0.2f, -r * 1.45f, r * 0.55f, -r * 1.3f)
        c.drawPath(fuse, Paint(line).apply { color = 0xFFD9B36C.toInt() })
        val cross = Paint(line).apply { color = 0xFFFF4D4D.toInt(); strokeWidth = r * 0.2f }
        c.drawLine(-r * 0.4f, -r * 0.4f, r * 0.4f, r * 0.4f, cross)
        c.drawLine(r * 0.4f, -r * 0.4f, -r * 0.4f, r * 0.4f, cross)
    } else {
        val leaf = Path()
        val top = if (kind == Kind.APPLE) -r * 0.65f else if (kind == Kind.LEMON) -r * 0.82f else -r * 0.95f
        leaf.moveTo(0f, top)
        leaf.cubicTo(r * 0.15f, top - r * 0.45f, r * 0.55f, top - r * 0.35f, r * 0.65f, top - r * 0.2f)
        leaf.cubicTo(r * 0.45f, top + r * 0.1f, r * 0.2f, top + r * 0.12f, 0f, top)
        fill.color = 0xFF4CAF3C.toInt()
        c.drawPath(leaf, fill)
        c.drawPath(leaf, line)
    }

    fill.color = 0x88FFFFFF.toInt()
    c.save()
    c.rotate(-35f, -r * 0.4f, -r * 0.4f)
    c.drawOval(-r * 0.66f, -r * 0.54f, -r * 0.14f, -r * 0.26f, fill)
    c.restore()
    return bmp
}

fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
    (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
    (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
    (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
)
