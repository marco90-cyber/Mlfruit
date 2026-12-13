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

private enum class Screen { MENU, SHOP, PLAY, PAUSED, OVER }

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

private class Stain(val x: Float, val y: Float, val color: Int, val shape: Path) {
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
    private var board: Bitmap? = null
    private val thumbs = HashMap<Backdrop, Bitmap>()
    private var blade = saved(Blade.values(), "blade")
    private var scenery = saved(Backdrop.values(), "backdrop")
    private val pending = IntArray(Stat.values().size)   // contatori non ancora salvati
    private var unlockedNow = ""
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
        loadBoard(w, h)
        thumbs.values.forEach { it.recycle() }
        thumbs.clear()
        Backdrop.values().forEach { thumbs[it] = backdrop(it, (96 * unit).toInt(), (104 * unit).toInt(), unit * 0.3f) }
        faces.values.forEach { it.recycle() }
        faces.clear()
        Kind.values().forEach {
            sprites[it] = sprite(it, radius * it.size)
            faces[it] = face(it, radius * it.size)
        }
    }

    private fun loadBoard(w: Int, h: Int) {
        board?.recycle()
        board = backdrop(scenery, w, h, unit)
    }

    private fun <T : Enum<T>> saved(all: Array<T>, key: String): T =
        all.firstOrNull { it.name == prefs.getString(key, null) } ?: all[0]

    private fun total(stat: Stat) = prefs.getInt("tot_${stat.name}", 0) + pending[stat.ordinal]

    private fun count(stat: Stat, n: Int = 1) { pending[stat.ordinal] += n }

    private fun unlocked(): List<String> =
        Blade.values().filter { total(it.stat) >= it.need }.map { "lama ${it.title}" } +
            Backdrop.values().filter { total(it.stat) >= it.need }.map { "sfondo ${it.title}" }

    private fun flush() {
        val edit = prefs.edit()
        Stat.values().forEach { edit.putInt("tot_${it.name}", total(it)) }
        edit.apply()
        pending.fill(0)
    }

    fun pause() {
        if (screen == Screen.PLAY) {
            endSwipe()
            flush()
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
        flush()
        screen = Screen.MENU
        bodies.clear(); drops.clear(); stains.clear(); trail.clear()
    }

    private fun start(m: Mode) {
        toMenu()
        mode = m
        screen = Screen.PLAY
        score = 0; lives = 3; elapsed = 0f; nextWave = 0.6f; slowLeft = 0f
        flash = 0f; bannerLeft = 0f; combo = 0; newRecord = false
        unlockedNow = ""
        before = unlocked()
        timeLeft = m.seconds.toFloat()
    }

    private var before: List<String> = emptyList()

    private fun gameOver() {
        endSwipe()
        unlockedNow = (unlocked() - before.toSet()).joinToString(", ")
        flush()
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
        stains.add(Stain(b.x, b.y, b.kind.juice, splash(radius * b.kind.size)))
        if (stains.size > 12) stains.removeAt(0)

        val points = if (b.kind == Kind.GOLD) 5 else 1
        score += points
        count(Stat.POINTS, points)
        count(Stat.FRUIT)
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
            count(Stat.POINTS, combo)
            count(Stat.COMBOS)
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
            Screen.SHOP -> drawShop(c, now)
            Screen.PLAY -> drawHud(c)
            Screen.PAUSED -> drawPause(c)
            Screen.OVER -> drawOver(c)
        }
        if (flash > 0f) c.drawColor(Color.argb((flash * 220).toInt(), 255, 255, 255))
        postInvalidateOnAnimation()
    }

    private fun drawBoard(c: Canvas) {
        board?.let { c.drawBitmap(it, 0f, 0f, null) }
        stains.forEach {
            c.save()
            c.translate(it.x, it.y)
            paint.color = it.color
            paint.alpha = (min(it.life, 1f) * 150).toInt()
            c.drawPath(it.shape, paint)
            // cuore più chiaro
            c.scale(0.5f, 0.5f)
            paint.color = blend(it.color, Color.WHITE, 0.35f)
            paint.alpha = (min(it.life, 1f) * 110).toInt()
            c.drawPath(it.shape, paint)
            c.restore()
        }
        paint.alpha = 255
    }

    private fun drawBody(c: Canvas, b: Body) {
        val bmp = sprites[b.kind] ?: return
        val inside = faces[b.kind] ?: return
        c.save()
        c.translate(b.x, b.y)
        c.rotate(b.angle)
        if (b.side == 0) c.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, smooth)
        else drawHalf(c, b.kind, bmp, inside, radius * b.kind.size, b.cut, b.side, smooth)
        c.restore()
    }

    private fun drawTrail(c: Canvas, now: Long) {
        trail.removeAll { now - it.t > TRAIL_MS }
        val pts = FloatArray(trail.size * 2)
        trail.forEachIndexed { i, p -> pts[i * 2] = p.x; pts[i * 2 + 1] = p.y }
        drawBlade(c, pts, blade, unit, now, paint)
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
        button(c, y, 60f, 0xFF6B3A1F.toInt(), "Lame e sfondi") { screen = Screen.SHOP }
        label(c, "Scorri il dito sulla frutta per tagliarla", cx, y + 92f * unit, 15f, CREAM)
    }

    private fun tile(c: Canvas, box: RectF, selected: Boolean) {
        paint.color = if (selected) YELLOW else 0xFF2A1208.toInt()
        c.drawRoundRect(box, 16f * unit, 16f * unit, paint)
        paint.color = 0xEE2A1208.toInt()
        c.drawRoundRect(RectF(box).apply { inset(4f * unit, 4f * unit) }, 12f * unit, 12f * unit, paint)
        paint.alpha = 255
    }

    private fun status(stat: Stat, need: Int, selected: Boolean) = when {
        selected -> "In uso"
        total(stat) >= need -> "Tocca per usarla"
        else -> "${total(stat)} / $need ${stat.label}"
    }

    private fun drawShop(c: Canvas, now: Long) {
        shade(c)
        val w = 320f * unit
        val left = (width - w) / 2f
        var y = height / 2f - 325f * unit
        label(c, "Lame", width / 2f, y + 40f * unit, 36f, YELLOW)
        y += 56f * unit
        for (item in Blade.values()) {
            val box = RectF(left, y, left + w, y + 66f * unit)
            val open = total(item.stat) >= item.need
            tile(c, box, item == blade)
            val pts = FloatArray(24)
            for (i in 0 until 12) {
                pts[i * 2] = left + (20f + i * 7f) * unit
                pts[i * 2 + 1] = y + (44f - sin(i / 11f * 2.2f) * 24f) * unit
            }
            drawBlade(c, pts, item, unit, now, paint)
            label(c, item.title, left + 118f * unit, y + 30f * unit, 19f,
                if (open) Color.WHITE else 0xFFA98A75.toInt(), Paint.Align.LEFT, outline = false)
            label(c, status(item.stat, item.need, item == blade), left + 118f * unit, y + 50f * unit, 13f,
                CREAM, Paint.Align.LEFT, outline = false)
            if (open) buttons.add(box to {
                blade = item
                prefs.edit().putString("blade", item.name).apply()
            })
            y += 74f * unit
        }
        label(c, "Sfondi", width / 2f, y + 38f * unit, 36f, YELLOW)
        y += 54f * unit
        Backdrop.values().forEachIndexed { i, item ->
            val x = left + i * 108f * unit
            val box = RectF(x, y, x + 104f * unit, y + 112f * unit)
            val open = total(item.stat) >= item.need
            tile(c, box, item == scenery)
            thumbs[item]?.let { c.drawBitmap(it, x + 4f * unit, y + 4f * unit, smooth) }
            if (!open) {
                paint.color = 0xAA000000.toInt()
                c.drawRect(x + 4f * unit, y + 4f * unit, x + 100f * unit, y + 108f * unit, paint)
                paint.alpha = 255
                label(c, "${total(item.stat)}/${item.need}", box.centerX(), box.centerY() + 6f * unit, 17f, Color.WHITE)
            }
            label(c, item.title, box.centerX(), box.bottom + 20f * unit, 15f, Color.WHITE)
            if (open) buttons.add(box to {
                scenery = item
                prefs.edit().putString("backdrop", item.name).apply()
                loadBoard(width, height)
            })
        }
        button(c, y + 146f * unit, 56f, 0xFF6B3A1F.toInt(), "Indietro") { toMenu() }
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
        if (unlockedNow.isNotEmpty()) {
            label(c, "Sbloccato: $unlockedNow", cx, mid - 14f * unit, 16f, YELLOW)
        }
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
