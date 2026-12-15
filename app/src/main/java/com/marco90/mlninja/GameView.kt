package com.marco90.mlninja

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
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

private enum class Screen { MENU, SHOP, SETTINGS, PLAY, PAUSED, OVER }

private class Body(
    val kind: Kind, var x: Float, var y: Float, var vx: Float, var vy: Float,
    var angle: Float, val spin: Float
) {
    var side = 0          // 0 = intero, +1 / -1 = metà tagliata
    var cut = 0f          // angolo del taglio rispetto al frutto
    var off = 0f          // distanza del taglio dal centro (colpi di striscio)
    var free = false      // uscito durante un bonus: se cade non costa vite
}

/** Il frutto finale del Crazy: resta al centro e si taglia tante volte. */
private class Mega(var x: Float, var y: Float) {
    var age = 0f
    var cuts = 0
    var inside = false    // il dito è già dentro
    var travel = 0f       // strada fatta dal dito dopo l'ultimo taglio
    var dirX = 0f         // direzione dell'ultimo taglio
    var dirY = 0f
    var lastCut = 0L
    var bump = 0f
}

private class Drop(var x: Float, var y: Float, var vx: Float, var vy: Float, val color: Int, val r: Float) {
    var life = 0.7f
}

/** Scritta che sale dal punto del taglio. */
private class Floating(val text: String, val x: Float, var y: Float) {
    var life = 1.1f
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
    private var ice: Bitmap? = null
    private val thumbs = HashMap<Backdrop, Bitmap>()
    private var blade = saved(Blade.values(), "blade")
    private var scenery = saved(Backdrop.values(), "backdrop")
    private val pending = IntArray(Stat.values().size)   // contatori non ancora salvati
    private var unlockedNow = ""
    private var vibration = prefs.getBoolean("vibration", true)
    private var confirmReset = false
    private val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    private val bodies = ArrayList<Body>()
    private val drops = ArrayList<Drop>()
    private val floating = ArrayList<Floating>()
    private val stains = ArrayList<Stain>()
    private val trail = ArrayList<Point>()
    private val buttons = ArrayList<Pair<RectF, () -> Unit>>()

    private var crazyLeft = 0f
    private var crazyIce = false                  // ghiaccio già uscito in questo Crazy
    private val due = HashMap<Kind, Float>()      // a quale secondo di gioco esce il prossimo bonus
    private var mega: Mega? = null
    private val bonus get() = crazyLeft > 0f || mega != null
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
        ice?.recycle()
        ice = frost(w, h, unit)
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
        crazyLeft = 0f; mega = null; slowLeft = 0f
        screen = Screen.MENU
        bodies.clear(); drops.clear(); stains.clear(); trail.clear(); floating.clear()
    }

    private fun start(m: Mode) {
        toMenu()
        mode = m
        screen = Screen.PLAY
        score = 0; lives = 3; elapsed = 0f; nextWave = 0.6f; slowLeft = 0f
        flash = 0f; bannerLeft = 0f; combo = 0; newRecord = false
        unlockedNow = ""
        SCHEDULE.keys.forEach { plan(it, FIRST) }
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
        floating.forEach { it.life -= dt; it.y -= 70f * unit * dt }
        floating.removeAll { it.life <= 0f }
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
                if (b.side == 0 && b.kind != Kind.BOMB && !b.kind.special && !b.free) missed++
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
        // durante il Crazy il tempo della partita è fermo
        if (mode.seconds > 0 && !bonus) {
            timeLeft -= dt
            if (timeLeft <= 0f) { timeLeft = 0f; gameOver(); return }
        }
        if (crazyLeft > 0f) {
            crazyLeft -= dt
            nextWave -= dt
            if (crazyLeft <= 0f) {
                crazyLeft = 0f
                mega = Mega(width / 2f, height + radius * 3f)
                show("TAGLIALO!")
            } else if (nextWave <= 0f) {
                repeat(3 + Random.nextInt(3)) { spawn(NORMAL.random(), free = true) }
                // in ogni Crazy passa anche un ghiaccio, così i due bonus si sommano
                if (!crazyIce && mode != Mode.CLASSIC && slowLeft <= 0f && crazyLeft < CRAZY_SECONDS - 3f) {
                    crazyIce = true
                    spawn(Kind.ICE, free = true)
                }
                nextWave = 0.6f
            }
            return
        }
        if (mega != null) {
            updateMega(dt)
            return
        }
        nextWave -= dt
        if (nextWave <= 0f) spawnWave()
    }

    private fun startCrazy() {
        crazyLeft = CRAZY_SECONDS
        crazyIce = false
        nextWave = 0f
        bodies.removeAll { it.kind == Kind.BOMB }
        bodies.forEach { it.free = true }
        show("CRAZY!")
        buzz(120)
    }

    private fun updateMega(dt: Float) {
        val m = mega ?: return
        m.age += dt
        m.bump = (m.bump - dt * 5f).coerceAtLeast(0f)
        val target = height * 0.45f
        if (m.age < MEGA_SECONDS) {
            m.y += (target - m.y) * min(dt * 4f, 1f)
            m.x = width / 2f + sin(m.age * 2.2f) * 36f * unit
        } else {
            // non è esploso: se ne va e la partita continua
            m.y += gravity * (m.age - MEGA_SECONDS) * dt * 2f
            if (m.y > height + radius * 4f) {
                mega = null
                nextWave = 0.8f
            }
        }
    }

    /** Un tratto del dito sopra il frutto finale: ogni passata vale un taglio. */
    private fun hitMega(x1: Float, y1: Float, x2: Float, y2: Float) {
        val m = mega ?: return
        if (m.age >= MEGA_SECONDS) return
        val dx = x2 - x1
        val dy = y2 - y1
        val len2 = dx * dx + dy * dy
        val t = (((m.x - x1) * dx + (m.y - y1) * dy) / len2).coerceIn(0f, 1f)
        val reach = radius * Kind.MEGA.size * (1f + MEGA_ZOOM * zoom(m))
        if (hypot(m.x - x1 - dx * t, m.y - y1 - dy * t) > reach) {
            m.inside = false
            return
        }
        // conta solo una passata vera: si entra da fuori oppure si torna indietro
        val len = sqrt(len2)
        m.travel += len
        val turned = (dx * m.dirX + dy * m.dirY) / len < -0.3f
        val swipe = !m.inside || (turned && m.travel > radius * 1.2f)
        m.inside = true
        val now = SystemClock.uptimeMillis()
        if (!swipe || now - m.lastCut < MEGA_GAP) return
        m.travel = 0f
        m.dirX = dx / len
        m.dirY = dy / len
        m.lastCut = now
        val before = m.cuts
        m.cuts = min(m.cuts + 1, MEGA_CUTS)
        m.bump = 1f
        val points = m.cuts / 4 - before / 4   // un punto ogni 4 tagli
        score += points
        count(Stat.POINTS, points)
        buzz(12)
        repeat(4) {
            val a = Random.nextFloat() * 6.283f
            val v = (120f + Random.nextFloat() * 320f) * unit
            drops.add(Drop(m.x, m.y, cos(a) * v, sin(a) * v, Kind.MEGA.juice, (3f + Random.nextFloat() * 5f) * unit))
        }
        if (m.cuts >= MEGA_CUTS) megaExplodes(Math.toDegrees(atan2(dy, dx).toDouble()).toFloat())
    }

    private fun megaExplodes(dir: Float) {
        val m = mega ?: return
        mega = null
        nextWave = 1.8f
        // l'esplosione taglia tutto quello che c'è a schermo
        for (b in bodies.filter { it.side == 0 }) {
            bodies.remove(b)
            if (b.kind != Kind.BOMB) cutFruit(b, Random.nextFloat() * 180f)
        }
        cutFruit(Body(Kind.MEGA, m.x, m.y, 0f, -200f * unit, 0f, 0f), dir)
        score += MEGA_BONUS
        count(Stat.POINTS, MEGA_BONUS)
        repeat(70) {
            val a = Random.nextFloat() * 6.283f
            val v = (200f + Random.nextFloat() * 700f) * unit
            drops.add(Drop(m.x, m.y, cos(a) * v, sin(a) * v,
                if (it % 2 == 0) Kind.MEGA.juice else Color.WHITE, (4f + Random.nextFloat() * 7f) * unit))
        }
        flash = 0.8f
        show("BOOM! +$MEGA_BONUS")
        buzz(300)
    }

    private fun spawnWave() {
        val level = min(elapsed / 60f, 1f)
        val frozen = slowLeft > 0f
        val count = if (frozen) 2 + Random.nextInt(3) else 1 + Random.nextInt(2 + (level * 3).toInt())
        // al massimo un bonus per ondata, quando è arrivato il suo momento
        val special = SCHEDULE.keys.firstOrNull { kind ->
            elapsed >= (due[kind] ?: 0f) && (mode != Mode.CLASSIC || kind == Kind.GOLD) &&
                !(kind == Kind.ICE && frozen)
        }
        if (special != null) {
            plan(special)
            spawn(special)
        }
        repeat(if (special != null) count - 1 else count) { spawn(NORMAL.random()) }
        if (!frozen && mode != Mode.ZEN && elapsed > 5f && Random.nextFloat() < 0.18f + level * 0.2f) spawn(Kind.BOMB)
        nextWave = if (frozen) 0.8f else 1.9f - level * 0.6f + Random.nextFloat() * 0.4f
    }

    private fun plan(kind: Kind, times: Map<Kind, Pair<Float, Float>> = SCHEDULE) {
        val (from, to) = times.getValue(kind)
        due[kind] = elapsed + from + Random.nextFloat() * (to - from)
    }

    private fun spawn(kind: Kind, free: Boolean = false) {
        val x = width * (0.12f + Random.nextFloat() * 0.76f)
        val y = height + radius * 1.5f
        val apex = height * (0.14f + Random.nextFloat() * 0.34f)
        val vy = -sqrt(2f * gravity * (y - apex))
        val flight = -vy / gravity
        val vx = (width / 2f - x) / flight * (0.15f + Random.nextFloat() * 0.45f)
        bodies.add(Body(kind, x, y, vx, vy, Random.nextFloat() * 360f, Random.nextFloat() * 240f - 120f)
            .also { it.free = free })
    }

    private fun slice(x1: Float, y1: Float, x2: Float, y2: Float) {
        val dx = x2 - x1
        val dy = y2 - y1
        val len2 = dx * dx + dy * dy
        if (len2 < (6f * unit) * (6f * unit)) return   // dito quasi fermo: non taglia
        hitMega(x1, y1, x2, y2)
        val hit = bodies.filter { b ->
            if (b.side != 0) return@filter false
            val t = (((b.x - x1) * dx + (b.y - y1) * dy) / len2).coerceIn(0f, 1f)
            val reach = radius * b.kind.size * if (b.kind == Kind.BOMB) 0.85f else 1.05f
            hypot(b.x - x1 - dx * t, b.y - y1 - dy * t) <= reach
        }
        val dir = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
        for (b in hit) {
            if (screen != Screen.PLAY) return
            if (!bodies.remove(b)) continue   // già tolto dall'avvio del Crazy
            if (b.kind == Kind.BOMB) explode(b) else {
                // il taglio passa dove il dito ha davvero attraversato il frutto
                val t = (((b.x - x1) * dx + (b.y - y1) * dy) / len2).coerceIn(0f, 1f)
                val rad = Math.toRadians(dir.toDouble())
                val off = (x1 + dx * t - b.x) * -sin(rad).toFloat() + (y1 + dy * t - b.y) * cos(rad).toFloat()
                val lim = 0f   // taglio sempre a metà: gli sfioramenti davano risultati sbagliati
                cutFruit(b, dir, off.coerceIn(-lim, lim))
            }
        }
    }

    private fun cutFruit(b: Body, dir: Float, off: Float = 0f) {
        val rad = Math.toRadians(dir.toDouble())
        val nx = -sin(rad).toFloat()
        val ny = cos(rad).toFloat()
        val push = (if (b.kind == Kind.MEGA) 320f else 130f) * unit
        for (s in intArrayOf(1, -1)) {
            bodies.add(Body(b.kind, b.x, b.y, b.vx + nx * push * s, b.vy * 0.4f + ny * push * s,
                b.angle, s * 90f).also { it.side = s; it.cut = dir - b.angle; it.off = off })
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
        if (b.kind == Kind.ICE) {
            slowLeft = ICE_SECONDS
            nextWave = 0f
            show("GHIACCIO!")
        }
        if (b.kind == Kind.TIME) { timeLeft += 2f; floating.add(Floating("+2 Sec", b.x, b.y)) }
        if (b.kind == Kind.CRAZY && !bonus) startCrazy()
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
        if (vibration && vibrator.hasVibrator()) vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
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
                    mega?.inside = false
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
        mega?.let { drawMega(c, it) }
        if (slowLeft > 0f && (screen == Screen.PLAY || screen == Screen.PAUSED)) drawIce(c)
        drops.forEach {
            paint.color = it.color
            paint.alpha = (it.life / 0.7f * 255).toInt().coerceIn(0, 255)
            c.drawCircle(it.x, it.y, it.r, paint)
        }
        drawTrail(c, now)
        if (screen == Screen.PLAY || screen == Screen.PAUSED) {
            floating.forEach { label(c, it.text, it.x, it.y, 34f, 0xFFD8F56A.toInt()) }
        }
        when (screen) {
            Screen.MENU -> drawMenu(c, now)
            Screen.SHOP -> drawShop(c, now)
            Screen.SETTINGS -> drawSettings(c)
            Screen.PLAY -> drawHud(c)
            Screen.PAUSED -> drawPause(c)
            Screen.OVER -> drawOver(c)
        }
        if (flash > 0f) c.drawColor(Color.argb((flash * 220).toInt(), 255, 255, 255))
        postInvalidateOnAnimation()
    }

    private fun drawBoard(c: Canvas) {
        // con l'ananas lo sfondo si avvicina e si scurisce
        val focus = mega?.let { zoom(it) } ?: 0f
        c.save()
        c.scale(1f + 0.15f * focus, 1f + 0.15f * focus, width / 2f, height * 0.45f)
        board?.let { c.drawBitmap(it, 0f, 0f, smooth) }
        c.restore()
        if (focus > 0f) c.drawColor(Color.argb((focus * 90).toInt(), 0, 0, 0))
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

    /** Da 0 a 1 nel primo mezzo secondo dell'ananas, con un rallentamento finale. */
    private fun zoom(m: Mega): Float {
        val t = (m.age / 0.5f).coerceIn(0f, 1f)
        return 1f - (1f - t) * (1f - t)
    }

    private fun drawMega(c: Canvas, m: Mega) {
        val bmp = sprites[Kind.MEGA] ?: return
        val scale = 1f + MEGA_ZOOM * zoom(m) + m.bump * 0.1f
        c.save()
        c.translate(m.x, m.y)
        c.rotate(sin(m.age * 3f) * 8f)
        c.scale(scale, scale)
        c.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, smooth)
        c.restore()
    }

    private fun drawCrazy(c: Canvas, now: Long) {
        val w = 220f * unit
        val left = (width - w) / 2f
        val y = 120f * unit
        if (crazyLeft > 0f) {
            label(c, "CRAZY ${kotlin.math.ceil(crazyLeft).toInt()}s", width / 2f, y + 10f * unit, 32f,
                if (now / 200 % 2 == 0L) 0xFFFF5FAE.toInt() else YELLOW)
        }
        val m = mega ?: return
        label(c, "${kotlin.math.ceil((MEGA_SECONDS - m.age).coerceAtLeast(0f)).toInt()}s",
            width / 2f, y - 8f * unit, 26f, YELLOW)
        paint.color = 0xCC2A1208.toInt()
        c.drawRoundRect(left, y, left + w, y + 20f * unit, 10f * unit, 10f * unit, paint)
        paint.color = 0xFFFF5FAE.toInt()
        c.drawRoundRect(left + 3f * unit, y + 3f * unit,
            left + 3f * unit + (w - 6f * unit) * m.cuts / MEGA_CUTS, y + 17f * unit, 7f * unit, 7f * unit, paint)
        paint.alpha = 255
        label(c, "${m.cuts} / $MEGA_CUTS tagli", width / 2f, y + 46f * unit, 20f, Color.WHITE)
    }

    private fun drawIce(c: Canvas) {
        // entra in un attimo, svanisce nell'ultimo secondo
        val strength = min((ICE_SECONDS - slowLeft) * 4f, min(slowLeft, 1f)).coerceIn(0f, 1f)
        c.drawColor(Color.argb((strength * 28).toInt(), 140, 210, 255))
        smooth.alpha = (strength * 255).toInt()
        ice?.let { c.drawBitmap(it, 0f, 0f, smooth) }
        smooth.alpha = 255
        label(c, "❄ ${kotlin.math.ceil(slowLeft).toInt()}s", width / 2f, 76f * unit, 30f, 0xFFD6F2FF.toInt())
    }

    private fun drawBody(c: Canvas, b: Body) {
        val bmp = sprites[b.kind] ?: return
        val inside = faces[b.kind] ?: return
        c.save()
        c.translate(b.x, b.y)
        c.rotate(b.angle)
        if (b.side == 0) c.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, smooth)
        else {
            if (b.kind == Kind.MEGA) c.scale(1f + MEGA_ZOOM, 1f + MEGA_ZOOM)
            drawHalf(c, b.kind, bmp, inside, radius * b.kind.size, b.cut, b.side, smooth, b.off)
        }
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

    /** Pulsante in rilievo: bordo scuro, spessore sotto, sfumatura e riflesso in alto. */
    private fun panel(c: Canvas, box: RectF, color: Int, round: Float) {
        val r = round * unit
        paint.color = 0x66000000
        c.drawRoundRect(RectF(box).apply { offset(0f, 6f * unit) }, r, r, paint)
        paint.color = 0xFF2A1208.toInt()
        c.drawRoundRect(box, r, r, paint)
        val inner = RectF(box).apply { inset(4f * unit, 4f * unit) }
        paint.color = blend(color, Color.BLACK, 0.45f)
        c.drawRoundRect(inner, r * 0.8f, r * 0.8f, paint)
        inner.bottom -= 5f * unit
        paint.color = Color.BLACK // lo shader eredita l'opacità del pennello
        paint.shader = LinearGradient(0f, inner.top, 0f, inner.bottom,
            blend(color, Color.WHITE, 0.22f), color, Shader.TileMode.CLAMP)
        c.drawRoundRect(inner, r * 0.8f, r * 0.8f, paint)
        paint.shader = null
        paint.color = 0x2EFFFFFF
        c.drawRoundRect(inner.left + 8f * unit, inner.top + 4f * unit, inner.right - 8f * unit,
            inner.top + inner.height() * 0.34f, r * 0.5f, r * 0.5f, paint)
        paint.alpha = 255
    }

    private fun button(c: Canvas, top: Float, height: Float, color: Int, title: String, action: () -> Unit) {
        val w = 320f * unit
        val box = RectF((width - w) / 2f, top, (width + w) / 2f, top + height * unit)
        panel(c, box, color, 22f)
        label(c, title, box.centerX(), box.centerY() + 7f * unit, 25f, Color.WHITE)
        buttons.add(box to action)
    }

    private fun fruitIcon(c: Canvas, kind: Kind, x: Float, y: Float, scale: Float, angle: Float) {
        val bmp = sprites[kind] ?: return
        c.save()
        c.translate(x, y)
        c.rotate(angle)
        c.scale(scale, scale)
        c.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, smooth)
        c.restore()
    }

    private fun modeCard(c: Canvas, top: Float, m: Mode, icon: Kind) {
        val w = 330f * unit
        val box = RectF((width - w) / 2f, top, (width + w) / 2f, top + 86f * unit)
        panel(c, box, m.color, 24f)
        paint.color = 0x55000000
        c.drawCircle(box.left + 48f * unit, box.centerY() - 2f * unit, 32f * unit, paint)
        paint.alpha = 255
        fruitIcon(c, icon, box.left + 48f * unit, box.centerY(), if (icon == Kind.MELON) 0.48f else 0.58f, -10f)
        val x = box.left + 92f * unit
        label(c, m.title, x, box.top + 38f * unit, 28f, Color.WHITE, Paint.Align.LEFT)
        label(c, m.hint, x, box.top + 62f * unit, 12f, Color.WHITE, Paint.Align.LEFT, outline = false)
        // record in una targhetta a destra
        val tag = RectF(box.right - 66f * unit, box.top + 14f * unit, box.right - 14f * unit, box.top + 44f * unit)
        paint.color = 0x77000000
        c.drawRoundRect(tag, 10f * unit, 10f * unit, paint)
        paint.alpha = 255
        label(c, "★ ${record(m)}", tag.centerX(), tag.centerY() + 5f * unit, 14f, YELLOW, outline = false)
        buttons.add(box to { start(m) })
    }

    private fun gear(c: Canvas, x: Float, y: Float) {
        val box = RectF(x - 27f * unit, y - 27f * unit, x + 27f * unit, y + 27f * unit)
        panel(c, box, 0xFF6B3A1F.toInt(), 18f)
        c.save()
        c.translate(x, y - 2f * unit)
        paint.color = CREAM
        for (i in 0 until 8) {
            c.drawRoundRect(-3.5f * unit, -16f * unit, 3.5f * unit, -8f * unit, 2f * unit, 2f * unit, paint)
            c.rotate(45f)
        }
        c.drawCircle(0f, 0f, 11f * unit, paint)
        paint.color = 0xFF6B3A1F.toInt()
        c.drawCircle(0f, 0f, 4.5f * unit, paint)
        c.restore()
        buttons.add(box to { confirmReset = false; screen = Screen.SETTINGS })
    }

    private fun logo(c: Canvas, cx: Float, y: Float, now: Long) {
        val bob = sin(now / 500f) * 4f * unit
        fruitIcon(c, Kind.MELON, cx - 130f * unit, y - 66f * unit + bob, 0.95f, -20f)
        fruitIcon(c, Kind.ORANGE, cx + 100f * unit, y - 76f * unit - bob, 0.9f, 18f)
        fruitIcon(c, Kind.APPLE, cx - 4f * unit, y - 90f * unit + bob * 0.6f, 0.8f, -6f)

        text.textSize = 76f * unit
        text.textAlign = Paint.Align.CENTER
        text.strokeJoin = Paint.Join.ROUND
        // ombra, doppio contorno e riempimento sfumato
        text.style = Paint.Style.FILL_AND_STROKE
        text.color = 0x88000000.toInt()
        text.strokeWidth = 16f * unit
        c.drawText("MLNinja", cx, y + 8f * unit, text)
        text.color = 0xFF2A1208.toInt()
        c.drawText("MLNinja", cx, y, text)
        text.color = CREAM
        text.strokeWidth = 6f * unit
        c.drawText("MLNinja", cx, y, text)
        text.style = Paint.Style.FILL
        text.color = Color.BLACK
        text.shader = LinearGradient(0f, y - 58f * unit, 0f, y,
            0xFFFFF176.toInt(), 0xFFFF7A18.toInt(), Shader.TileMode.CLAMP)
        c.drawText("MLNinja", cx, y, text)
        text.shader = null

        // il fendente sotto il nome
        val slash = Path()
        slash.moveTo(cx - 160f * unit, y + 34f * unit)
        slash.quadTo(cx, y + 6f * unit, cx + 165f * unit, y + 14f * unit)
        slash.quadTo(cx, y + 22f * unit, cx - 160f * unit, y + 34f * unit)
        paint.color = 0xFF9FE8FF.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f * unit
        c.drawPath(slash, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        c.drawPath(slash, paint)
    }

    private fun drawMenu(c: Canvas, now: Long) {
        val cx = width / 2f
        val top = height / 2f - 330f * unit
        gear(c, width - 46f * unit, maxOf(top, 36f * unit) + 26f * unit)
        logo(c, cx, top + 180f * unit, now)
        var y = top + 236f * unit
        val icons = listOf(Kind.APPLE, Kind.ORANGE, Kind.MELON)
        Mode.values().forEachIndexed { i, m ->
            modeCard(c, y, m, icons[i])
            y += 100f * unit
        }
        button(c, y + 6f * unit, 60f, 0xFF6B3A1F.toInt(), "Lame e sfondi") { screen = Screen.SHOP }
        label(c, "Scorri il dito sulla frutta per tagliarla", cx, y + 100f * unit, 14f, CREAM)
    }

    private fun drawSettings(c: Canvas) {
        shade(c)
        val cx = width / 2f
        val top = height / 2f - 200f * unit
        label(c, "Impostazioni", cx, top, 44f, YELLOW)
        button(c, top + 50f * unit, 64f, if (vibration) 0xFF2F7D32.toInt() else 0xFF5C5048.toInt(),
            "Vibrazione: ${if (vibration) "sì" else "no"}") {
            vibration = !vibration
            prefs.edit().putBoolean("vibration", vibration).apply()
            buzz(40)
        }
        button(c, top + 134f * unit, 64f, 0xFFB8352C.toInt(),
            if (confirmReset) "Tocca per confermare" else "Azzera i record") {
            if (confirmReset) {
                val edit = prefs.edit()
                Mode.values().forEach { edit.remove("record_${it.name}") }
                edit.apply()
            }
            confirmReset = !confirmReset
        }
        button(c, top + 240f * unit, 64f, 0xFF6B3A1F.toInt(), "Indietro") { toMenu() }
        label(c, "MLNinja $version", cx, top + 350f * unit, 15f, CREAM)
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
        drawCrazy(c, SystemClock.uptimeMillis())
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
        const val ICE_SECONDS = 8f
        const val CRAZY_SECONDS = 10f
        const val MEGA_SECONDS = 5f
        const val MEGA_CUTS = 50
        const val MEGA_ZOOM = 0.35f
        const val MEGA_GAP = 75L      // al massimo circa 13 tagli al secondo
        val NORMAL = listOf(Kind.ORANGE, Kind.APPLE, Kind.MELON, Kind.LEMON, Kind.KIWI, Kind.PLUM,
            Kind.BANANA, Kind.MANGO, Kind.PEACH, Kind.LIME, Kind.AVOCADO, Kind.STRAWBERRY)
        /** La prima uscita è più vicina, così i bonus si vedono anche nella partita da 60 secondi. */
        val FIRST = mapOf(
            Kind.CRAZY to (20f to 30f),
            Kind.ICE to (10f to 18f),
            Kind.TIME to (15f to 25f),
            Kind.GOLD to (8f to 15f)
        )
        /** Ogni quanti secondi di gioco (da, a) esce ciascun bonus. */
        val SCHEDULE = linkedMapOf(
            Kind.CRAZY to (40f to 60f),
            Kind.ICE to (25f to 35f),
            Kind.TIME to (20f to 30f),
            Kind.GOLD to (15f to 25f)
        )
        const val MEGA_BONUS = 30
        const val COMBO_GAP = 220L
        val YELLOW = 0xFFFFD23F.toInt()
        val CREAM = 0xFFF7E3BD.toInt()
    }
}
