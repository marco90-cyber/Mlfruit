package com.marco90.mlninja

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class Mode(val title: String, val hint: String, val seconds: Int, val color: Int) {
    CLASSIC("Classica", "3 vite, attento alle bombe", 0, 0xFFB8352C.toInt()),
    TIMED("A tempo", "60 secondi, più punti possibile", 60, 0xFFA85508.toInt()),
    ZEN("Zen", "90 secondi senza bombe", 90, 0xFF2F7D32.toInt())
}

private enum class Screen { MENU, PLAY, PAUSED, OVER }

private class Body(
    val kind: Kind, var x: Float, var y: Float, var vx: Float, var vy: Float,
    var angle: Float, val spin: Float
) {
    var side = 0          // 0 = intero, +1 / -1 = metà tagliata
    var cut = 0f          // angolo del taglio rispetto al frutto
}

private class Drop(var x: Float, var y: Float, var vx: Float, var vy: Float, val color: Int, val r: Float) {
    var life = 0.7f
}

private class Stain(val x: Float, val y: Float, val color: Int, val r: Float) {
    var life = 3f
}

private class Point(val x: Float, val y: Float, val t: Long)

class GameView(context: Context) : View(context) {
    private val prefs = context.getSharedPreferences("mlninja", Context.MODE_PRIVATE)
    @Suppress("DEPRECATION")
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private var screen = Screen.MENU
    private var mode = Mode.CLASSIC
    private var score = 0
    private var lives = 3
    private var timeLeft = 0f
    private var elapsed = 0f
    private var nextWave = 0f
    private var slowLeft = 0f
    private var flash = 0f
    private var overAt = 0L
    private var newRecord = false

    private var unit = 1f
    private var radius = 1f
    private var gravity = 1f
    private val sprites = HashMap<Kind, Bitmap>()
    private val faces = HashMap<Kind, Bitmap>()
    // il filtro evita i bordi seghettati quando il frutto ruota
    private val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val faceBox = RectF()
    private val bodies = ArrayList<Body>()
    private val drops = ArrayList<Drop>()
    private val stains = ArrayList<Stain>()
    private val trail = ArrayList<Point>()
    private val buttons = ArrayList<Pair<RectF, () -> Unit>>()

    private var finger = -1
    private var combo = 0
    private var comboX = 0f
    private var comboY = 0f
    private var lastCut = 0L
    private var banner = ""
    private var bannerLeft = 0f
    private var lastFrame = 0L

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        unit = min(w / 390f, h / 700f)
        radius = 46f * unit
        gravity = h * 0.85f
        sprites.values.forEach { it.recycle() }
        sprites.clear()
        faces.values.forEach { it.recycle() }
        faces.clear()
        Kind.values().forEach {
            sprites[it] = sprite(it, radius * it.size)
            faces[it] = face(it, radius * it.size)
        }
    }

    fun pause() {
        if (screen == Screen.PLAY) {
            endSwipe()
            screen = Screen.PAUSED
            invalidate()
        }
    }

    /** Tasto indietro: true se l'ha gestito il gioco. */
    fun back(): Boolean {
        when (screen) {
            Screen.MENU -> return false
            Screen.PLAY -> pause()
            else -> toMenu()
        }
        invalidate()
        return true
    }

    private fun toMenu() {
        screen = Screen.MENU
        bodies.clear(); drops.clear(); stains.clear(); trail.clear()
    }

    private fun start(m: Mode) {
        toMenu()
        mode = m
        screen = Screen.PLAY
        score = 0; lives = 3; elapsed = 0f; nextWave = 0.6f; slowLeft = 0f
        flash = 0f; bannerLeft = 0f; combo = 0; newRecord = false
        timeLeft = m.seconds.toFloat()
    }

    private fun gameOver() {
        endSwipe()
        screen = Screen.OVER
        overAt = SystemClock.uptimeMillis()
        newRecord = score > record(mode)
        if (newRecord) prefs.edit().putInt("record_${mode.name}", score).apply()
    }

    private fun record(m: Mode) = prefs.getInt("record_${m.name}", 0)

    // ---------- logica ----------

    private fun update(dt: Float) {
        flash = (flash - dt * 2f).coerceAtLeast(0f)
        bannerLeft -= dt
        stains.forEach { it.life -= dt }
        stains.removeAll { it.life <= 0f }
        drops.forEach { it.vy += gravity * dt; it.x += it.vx * dt; it.y += it.vy * dt; it.life -= dt }
        drops.removeAll { it.life <= 0f }
        if (screen == Screen.PAUSED) return

        val slow = if (slowLeft > 0f) 0.45f else 1f
        slowLeft -= dt
        val d = dt * slow
        val playing = screen == Screen.PLAY
        val it = bodies.iterator()
        var missed = 0
        while (it.hasNext()) {
            val b = it.next()
            b.vy += gravity * d
            b.x += b.vx * d
            b.y += b.vy * d
            b.angle += b.spin * d
            if (b.y > height + radius * 2 && b.vy > 0) {
                if (b.side == 0 && b.kind != Kind.BOMB && !b.kind.special) missed++
                it.remove()
            }
        }
        if (!playing) return

        elapsed += dt
        if (combo > 0 && SystemClock.uptimeMillis() - lastCut > COMBO_GAP) closeCombo()
        if (mode == Mode.CLASSIC && missed > 0) {
            lives -= missed
            buzz(60)
            if (lives <= 0) { lives = 0; gameOver(); return }
        }
        if (mode.seconds > 0) {
            timeLeft -= dt
            if (timeLeft <= 0f) { timeLeft = 0f; gameOver(); return }
        }
        nextWave -= d
        if (nextWave <= 0f) spawnWave()
    }

    private fun spawnWave() {
        val level = min(elapsed / 60f, 1f)
        val count = 1 + Random.nextInt(2 + (level * 3).toInt())
        repeat(count) { spawn(pickFruit()) }
        if (mode != Mode.ZEN && elapsed > 5f && Random.nextFloat() < 0.18f + level * 0.2f) spawn(Kind.BOMB)
        nextWave = 1.9f - level * 0.6f + Random.nextFloat() * 0.4f
    }

    private fun pickFruit(): Kind {
        val roll = Random.nextFloat()
        return when {
            roll < 0.03f -> Kind.GOLD
            roll < 0.06f && mode != Mode.CLASSIC -> Kind.ICE
            else -> Kind.values()[Random.nextInt(6)]
        }
    }

    private fun spawn(kind: Kind) {
        val x = width * (0.12f + Random.nextFloat() * 0.76f)
        val y = height + radius * 1.5f
        val apex = height * (0.14f + Random.nextFloat() * 0.34f)
        val vy = -sqrt(2f * gravity * (y - apex))
        val flight = -vy / gravity
        val vx = (width / 2f - x) / flight * (0.15f + Random.nextFloat() * 0.45f)
        bodies.add(Body(kind, x, y, vx, vy, Random.nextFloat() * 360f, Random.nextFloat() * 240f - 120f))
    }

    private fun slice(x1: Float, y1: Float, x2: Float, y2: Float) {
        val dx = x2 - x1
        val dy = y2 - y1
        val len2 = dx * dx + dy * dy
        if (len2 < (6f * unit) * (6f * unit)) return   // dito quasi fermo: non taglia
        val hit = bodies.filter { b ->
            if (b.side != 0) return@filter false
            val t = (((b.x - x1) * dx + (b.y - y1) * dy) / len2).coerceIn(0f, 1f)
            val reach = radius * b.kind.size * if (b.kind == Kind.BOMB) 0.85f else 1.05f
            hypot(b.x - x1 - dx * t, b.y - y1 - dy * t) <= reach
        }
        val dir = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
        for (b in hit) {
            if (screen != Screen.PLAY) return
            bodies.remove(b)
            if (b.kind == Kind.BOMB) explode(b) else cutFruit(b, dir)
        }
    }

    private fun cutFruit(b: Body, dir: Float) {
        val rad = Math.toRadians(dir.toDouble())
        val nx = -sin(rad).toFloat()
        val ny = cos(rad).toFloat()
        val push = 130f * unit
        for (s in intArrayOf(1, -1)) {
            bodies.add(Body(b.kind, b.x, b.y, b.vx + nx * push * s, b.vy * 0.4f + ny * push * s,
                b.angle, s * 90f).also { it.side = s; it.cut = dir - b.angle })
        }
        repeat(14) {
            val a = Random.nextFloat() * 6.283f
            val v = (80f + Random.nextFloat() * 280f) * unit
            drops.add(Drop(b.x, b.y, cos(a) * v, sin(a) * v, b.kind.juice, (2f + Random.nextFloat() * 5f) * unit))
        }
        stains.add(Stain(b.x, b.y, b.kind.juice, radius * b.kind.size * 0.9f))
        if (stains.size > 12) stains.removeAt(0)

        score += if (b.kind == Kind.GOLD) 5 else 1
        if (b.kind == Kind.GOLD) show("ORO +5")
        if (b.kind == Kind.ICE) { slowLeft = 4f; show("GHIACCIO!") }
        combo++
        comboX = b.x
        comboY = b.y
        lastCut = SystemClock.uptimeMillis()
        buzz(12)
    }

    private fun explode(b: Body) {
        flash = 1f
        buzz(350)
        combo = 0
        repeat(40) {
            val a = Random.nextFloat() * 6.283f
            val v = (100f + Random.nextFloat() * 500f) * unit
            drops.add(Drop(b.x, b.y, cos(a) * v, sin(a) * v,
                if (it % 2 == 0) 0xFFFF6A00.toInt() else 0xFFFFD21F.toInt(), 6f * unit))
        }
        if (mode == Mode.CLASSIC) gameOver() else { score = (score - 10).coerceAtLeast(0); show("BOMBA −10") }
    }

    private fun closeCombo() {
        if (combo >= 3) {
            score += combo
            show("COMBO x$combo!")
            buzz(40)
        }
        combo = 0
    }

    private fun endSwipe() {
        if (combo > 0 && screen == Screen.PLAY) closeCombo()
        finger = -1
    }

    private fun show(message: String) {
        banner = message
        bannerLeft = 1.1f
    }

    private fun buzz(ms: Long) {
        if (vibrator.hasVibrator()) vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    // ---------- tocco ----------

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                trail.clear()
                finger = e.getPointerId(0)
                if (screen != Screen.PLAY) {
                    // breve attesa a fine partita per non chiudere la schermata per sbaglio
                    if (screen != Screen.OVER || SystemClock.uptimeMillis() - overAt > 600) {
                        buttons.firstOrNull { it.first.contains(e.x, e.y) }?.second?.invoke()
                    }
                    finger = -1
                } else if (e.x > width - 80 * unit && e.y < 160 * unit && e.y > 100 * unit) {
                    pause()
                } else {
                    trail.add(Point(e.x, e.y, SystemClock.uptimeMillis()))
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(finger)
                if (i >= 0 && screen == Screen.PLAY) {
                    for (h in 0 until e.historySize) move(e.getHistoricalX(i, h), e.getHistoricalY(i, h))
                    move(e.getX(i), e.getY(i))
                }
            }
            MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(e.actionIndex) == finger) endSwipe()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> endSwipe()
        }
        invalidate()
        return true
    }

    private fun move(x: Float, y: Float) {
        val last = trail.lastOrNull()
        trail.add(Point(x, y, SystemClock.uptimeMillis()))
        if (last != null) slice(last.x, last.y, x, y)
    }

    // ---------- disegno ----------

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(0.033f)
        lastFrame = now
        update(dt)
        buttons.clear()

        drawBoard(c)
        bodies.forEach { drawBody(c, it) }
        drops.forEach {
            paint.color = it.color
            paint.alpha = (it.life / 0.7f * 255).toInt().coerceIn(0, 255)
            c.drawCircle(it.x, it.y, it.r, paint)
        }
        drawTrail(c, now)
        when (screen) {
            Screen.MENU -> drawMenu(c)
            Screen.PLAY -> drawHud(c)
            Screen.PAUSED -> drawPause(c)
            Screen.OVER -> drawOver(c)
        }
        if (flash > 0f) c.drawColor(Color.argb((flash * 220).toInt(), 255, 255, 255))
        postInvalidateOnAnimation()
    }

    private fun drawBoard(c: Canvas) {
        val plank = 130f * unit
        var i = 0
        var y = 0f
        while (y < height) {
            paint.color = if (i % 2 == 0) 0xFF4A2714.toInt() else 0xFF44230F.toInt()
            c.drawRect(0f, y, width.toFloat(), y + plank, paint)
            paint.color = 0xFF2F170A.toInt()
            c.drawRect(0f, y, width.toFloat(), y + 3f * unit, paint)
            y += plank
            i++
        }
        stains.forEach {
            paint.color = it.color
            paint.alpha = (min(it.life, 1f) * 80).toInt()
            c.drawCircle(it.x, it.y, it.r, paint)
            for (k in 0 until 7) {
                val a = k * 0.9f + it.x
                c.drawCircle(it.x + cos(a) * it.r * 1.25f, it.y + sin(a) * it.r * 1.25f, it.r * 0.22f, paint)
            }
        }
        paint.alpha = 255
    }

    private fun drawBody(c: Canvas, b: Body) {
        val bmp = sprites[b.kind] ?: return
        val r = radius * b.kind.size
        c.save()
        c.translate(b.x, b.y)
        c.rotate(b.angle)
        if (b.side != 0) {
            c.rotate(b.cut)
            if (b.side > 0) c.clipRect(-r * 1.5f, 0f, r * 1.5f, r * 1.5f)
            else c.clipRect(-r * 1.5f, -r * 1.5f, r * 1.5f, 0f)
            c.rotate(-b.cut)
        }
        c.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, smooth)
        if (b.side != 0) {
            // faccia tagliata, schiacciata per dare prospettiva
            c.rotate(b.cut)
            val w = r * if (b.kind == Kind.LEMON) 1.1f else 0.98f
            faceBox.set(-w, -r * 0.4f, w, r * 0.4f)
            faces[b.kind]?.let { c.drawBitmap(it, null, faceBox, smooth) }
        }
        c.restore()
    }

    private fun drawTrail(c: Canvas, now: Long) {
        trail.removeAll { now - it.t > TRAIL_MS }
        for (i in 1 until trail.size) {
            val a = trail[i - 1]
            val b = trail[i]
            val k = i / trail.size.toFloat()
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = 0x889FE8FF.toInt()
            paint.strokeWidth = 18f * unit * k
            c.drawLine(a.x, a.y, b.x, b.y, paint)
            paint.color = Color.WHITE
            paint.strokeWidth = 9f * unit * k
            c.drawLine(a.x, a.y, b.x, b.y, paint)
        }
    }

    private fun label(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int,
                      align: Paint.Align = Paint.Align.CENTER, outline: Boolean = true) {
        text.textSize = size * unit
        text.textAlign = align
        if (outline) {
            text.style = Paint.Style.STROKE
            text.strokeWidth = size * unit * 0.14f
            text.strokeJoin = Paint.Join.ROUND
            text.color = 0xFF2A1208.toInt()
            c.drawText(s, x, y, text)
        }
        text.style = Paint.Style.FILL
        text.color = color
        c.drawText(s, x, y, text)
    }

    private fun button(c: Canvas, top: Float, height: Float, color: Int, title: String,
                       hint: String? = null, action: () -> Unit) {
        val w = 320f * unit
        val box = RectF((width - w) / 2f, top, (width + w) / 2f, top + height * unit)
        paint.color = 0xFF2A1208.toInt()
        c.drawRoundRect(box, 22f * unit, 22f * unit, paint)
        paint.color = color
        val inner = RectF(box).apply { inset(4f * unit, 4f * unit) }
        c.drawRoundRect(inner, 18f * unit, 18f * unit, paint)
        if (hint == null) {
            label(c, title, box.centerX(), box.centerY() + 9f * unit, 26f, Color.WHITE, outline = false)
        } else {
            label(c, title, box.centerX(), box.top + 40f * unit, 28f, Color.WHITE, outline = false)
            label(c, hint, box.centerX(), box.top + 64f * unit, 14f, Color.WHITE, outline = false)
        }
        buttons.add(box to action)
    }

    private fun drawMenu(c: Canvas) {
        val cx = width / 2f
        var y = height / 2f - 250f * unit
        label(c, "MLNinja", cx, y + 40f * unit, 72f, YELLOW)
        y += 90f * unit
        for (m in Mode.values()) {
            button(c, y, 80f, m.color, m.title, "${m.hint} · record ${record(m)}") { start(m) }
            y += 96f * unit
        }
        label(c, "Scorri il dito sulla frutta per tagliarla", cx, y + 30f * unit, 15f, CREAM)
    }

    private fun drawHud(c: Canvas) {
        val top = 76f * unit
        label(c, "$score", 24f * unit, top, 52f, YELLOW, Paint.Align.LEFT)
        label(c, "record ${maxOf(record(mode), score)}", 26f * unit, top + 26f * unit, 14f, CREAM, Paint.Align.LEFT)
        val right = width - 24f * unit
        if (mode == Mode.CLASSIC) {
            for (i in 0 until 3) {
                label(c, "✕", right - i * 34f * unit, top - 8f * unit, 34f,
                    if (i < 3 - lives) 0xFFFF5A4F.toInt() else 0xFFA98A75.toInt(), Paint.Align.RIGHT)
            }
        } else {
            label(c, "${kotlin.math.ceil(timeLeft).toInt()}s", right, top, 40f, Color.WHITE, Paint.Align.RIGHT)
        }
        label(c, "II", right, 142f * unit, 30f, CREAM, Paint.Align.RIGHT)
        if (bannerLeft > 0f) label(c, banner, width / 2f, height * 0.42f, 44f, YELLOW)
        if (combo >= 3) label(c, "x$combo", comboX, comboY - radius, 32f, Color.WHITE)
    }

    private fun shade(c: Canvas) = c.drawColor(0xAA000000.toInt())

    private fun drawPause(c: Canvas) {
        shade(c)
        val mid = height / 2f
        label(c, "Pausa", width / 2f, mid - 110f * unit, 56f, YELLOW)
        button(c, mid - 60f * unit, 64f, 0xFF2F7D32.toInt(), "Riprendi") { screen = Screen.PLAY }
        button(c, mid + 20f * unit, 64f, 0xFF6B3A1F.toInt(), "Menu") { toMenu() }
    }

    private fun drawOver(c: Canvas) {
        shade(c)
        val mid = height / 2f
        val cx = width / 2f
        label(c, "Fine partita", cx, mid - 170f * unit, 46f, Color.WHITE)
        label(c, "$score", cx, mid - 80f * unit, 84f, YELLOW)
        label(c, if (newRecord) "Nuovo record!" else "Record ${record(mode)}", cx, mid - 40f * unit, 22f, CREAM)
        button(c, mid, 64f, mode.color, "Rigioca") { start(mode) }
        button(c, mid + 80f * unit, 64f, 0xFF6B3A1F.toInt(), "Menu") { toMenu() }
    }

    private companion object {
        const val TRAIL_MS = 140L
        const val COMBO_GAP = 220L
        val YELLOW = 0xFFFFD23F.toInt()
        val CREAM = 0xFFF7E3BD.toInt()
    }
}
