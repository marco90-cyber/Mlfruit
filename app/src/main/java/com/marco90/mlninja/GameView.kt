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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class Mode(val title: String, val hint: String, val seconds: Int, val color: Int) {
    CLASSIC("Classica", "3 vite, attento alle bombe", 0, 0xFFB8352C.toInt()),
    TIMED("A tempo", "60 secondi, più punti possibile", 60, 0xFFA85508.toInt()),
    ZEN("Zen", "90 secondi senza bombe", 90, 0xFF2F7D32.toInt())
}

private enum class Screen { MENU, SHOP, MISSIONS, SETTINGS, PLAY, PAUSED, OVER }

private class Body(
    val kind: Kind, var x: Float, var y: Float, var vx: Float, var vy: Float,
    var angle: Float, val spin: Float
) {
    var side = 0          // 0 = intero, +1 / -1 = metà tagliata
    var cut = 0f          // angolo del taglio rispetto al frutto
    var section: Section? = null   // faccia interna, calcolata al momento del taglio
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

/** Un frutto in attesa di essere lanciato: le ondate lo mettono in fila con un piccolo ritardo. */
private class Launch(
    var delay: Float, val kind: Kind, val from: Float, val apex: Float, val drift: Float,
    val side: Int = 0, val free: Boolean = false
)

/** Scritta che sale dal punto del taglio. */
private class Floating(val text: String, val x: Float, var y: Float, val size: Float, val color: Int) {
    var life = 1.1f
}

/** Il lampo del fendente che attraversa il frutto. */
private class Slash(val x: Float, val y: Float, val dir: Float, val length: Float, val color: Int) {
    var life = SLASH_LIFE
}

private class Stain(val x: Float, val y: Float, val color: Int, val shape: Path) {
    var life = 3f
    var age = 0f
}

private class Point(val x: Float, val y: Float, val t: Long)

/** Un dito sullo schermo, con la sua scia. */
private class Swipe(val id: Int, val startX: Float, val startY: Float) {
    var still = true              // non si è ancora mosso: è un tocco, non un fendente
    val points = ArrayList<Point>()
    var down = true
    var anchor: Point? = null     // da dove parte il prossimo tratto di taglio
}

private const val SLASH_LIFE = 0.18f

class GameView(context: Context, private val audio: GameAudio? = null) : View(context) {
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
    private var shake = 0f        // scossa dello schermo
    private var freeze = 0f       // fermo immagine di pochi centesimi sui colpi forti
    private var countdown = 0f    // attesa prima di partire o di riprendere dalla pausa
    private var doom = 0f         // la bomba sta esplodendo: poi la partita finisce
    private var doomX = 0f
    private var doomY = 0f
    private var scorePop = 0f
    private var nextLife = LIFE_EVERY
    private var cutCount = 0
    private var critCount = 0
    private var bestCombo = 0
    private var streak = 0        // combo fatte una dietro l'altra
    private var streakLeft = 0f
    private val missions = Missions(prefs)
    private var toast = ""
    private var toastLeft = 0f
    private var bladeTab = true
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
    private var sounds = prefs.getBoolean("sounds", true)
    private var music = prefs.getBoolean("music", true)
    private var confirmReset = false
    init {
        audio?.effects = sounds
        audio?.music = music
    }

    private val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    private val bodies = ArrayList<Body>()
    private val drops = ArrayList<Drop>()
    private val floating = ArrayList<Floating>()
    private val stains = ArrayList<Stain>()
    private val slashes = ArrayList<Slash>()
    private val launches = ArrayList<Launch>()
    private val swipes = ArrayList<Swipe>()
    private val glows = HashMap<Kind, Bitmap>()
    private var shadow: Bitmap? = null
    private var lastSwoosh = 0L
    private val buttons = ArrayList<Pair<RectF, () -> Unit>>()

    private var crazyLeft = 0f
    private var crazyIce = false                  // ghiaccio già uscito in questo Crazy
    private val due = HashMap<Kind, Float>()      // a quale secondo di gioco esce il prossimo bonus
    private var mega: Mega? = null
    private val bonus get() = crazyLeft > 0f || mega != null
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
        Backdrop.values().forEach { thumbs[it] = backdrop(it, (96 * unit).toInt(), (140 * unit).toInt(), unit * 0.3f) }
        glows.values.forEach { it.recycle() }
        glows.clear()
        GLOWS.forEach { (kind, color) -> glows[kind] = glow(color, radius * 1.9f) }
        shadow?.recycle()
        shadow = glow(0x70000000, radius * 1.25f)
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

    /** Tutti i punti passano da qui: punteggio, contatori e vita extra ogni 100 punti. */
    private fun earn(points: Int) {
        if (points <= 0) return
        score += points
        count(Stat.POINTS, points)
        scorePop = 1f
        while (score >= nextLife) {
            nextLife += LIFE_EVERY
            if (mode == Mode.CLASSIC && lives < 3) {
                lives++
                show("+1 VITA")
                audio?.play(Sfx.LIFE)
            }
        }
    }

    private fun report(goal: Goal, value: Int = 1) {
        for (m in missions.report(goal, value)) {
            count(Stat.POINTS, Missions.REWARD)
            toast = m.title
            toastLeft = 2.6f
            audio?.play(Sfx.LIFE)
        }
    }

    fun pause() {
        if (screen == Screen.PLAY) {
            swipes.clear()
            closeCombo()
            flush()
            missions.save()
            screen = Screen.PAUSED
            invalidate()
        }
    }

    private fun resumeGame() {
        screen = Screen.PLAY
        if (doom <= 0f) countdown = RESUME_SECONDS
    }

    /** Tasto indietro: true se l'ha gestito il gioco. */
    fun back(): Boolean {
        when (screen) {
            Screen.MENU -> return false
            Screen.PLAY -> pause()
            Screen.PAUSED -> resumeGame()
            else -> toMenu()
        }
        invalidate()
        return true
    }

    private fun toMenu() {
        flush()
        missions.save()
        crazyLeft = 0f; mega = null; slowLeft = 0f
        doom = 0f; countdown = 0f; freeze = 0f; shake = 0f; toastLeft = 0f; nextWave = 0f; combo = 0
        screen = Screen.MENU
        bodies.clear(); drops.clear(); stains.clear(); swipes.clear(); floating.clear()
        slashes.clear(); launches.clear()
    }

    private fun start(m: Mode) {
        toMenu()
        missions.renew()
        mode = m
        screen = Screen.PLAY
        score = 0; lives = 3; elapsed = 0f; nextWave = 0.3f
        flash = 0f; bannerLeft = 0f; newRecord = false
        nextLife = LIFE_EVERY; cutCount = 0; critCount = 0; bestCombo = 0; streak = 0; streakLeft = 0f
        countdown = START_SECONDS
        unlockedNow = ""
        SCHEDULE.keys.forEach { plan(it, FIRST) }
        before = unlocked()
        timeLeft = m.seconds.toFloat()
    }

    private var before: List<String> = emptyList()

    private fun gameOver() {
        swipes.clear()
        closeCombo()
        launches.clear()
        report(Goal.GAMES)
        report(when (mode) { Mode.CLASSIC -> Goal.CLASSIC; Mode.TIMED -> Goal.TIMED; Mode.ZEN -> Goal.ZEN }, score)
        missions.save()
        unlockedNow = (unlocked() - before.toSet()).joinToString(", ")
        flush()
        screen = Screen.OVER
        toastLeft = 0f
        overAt = SystemClock.uptimeMillis()
        newRecord = score > record(mode)
        if (newRecord) prefs.edit().putInt("record_${mode.name}", score).apply()
        audio?.play(if (newRecord) Sfx.RECORD else Sfx.OVER)
    }

    private fun record(m: Mode) = prefs.getInt("record_${m.name}", 0)

    // ---------- logica ----------

    /** Effetti che continuano sempre, anche quando la partita è ferma. */
    private fun updateEffects(dt: Float) {
        flash = (flash - dt * 2f).coerceAtLeast(0f)
        shake = (shake - dt * 2.2f).coerceAtLeast(0f)
        scorePop = (scorePop - dt * 5f).coerceAtLeast(0f)
        bannerLeft -= dt
        toastLeft -= dt
        floating.forEach { it.life -= dt; it.y -= 70f * unit * dt }
        floating.removeAll { it.life <= 0f }
        stains.forEach { it.life -= dt; it.age += dt }
        stains.removeAll { it.life <= 0f }
        slashes.forEach { it.life -= dt }
        slashes.removeAll { it.life <= 0f }
        drops.forEach { it.vy += gravity * dt; it.x += it.vx * dt; it.y += it.vy * dt; it.life -= dt }
        drops.removeAll { it.life <= 0f }
        if (drops.size > MAX_DROPS) drops.subList(0, drops.size - MAX_DROPS).clear()
    }

    private fun update(dt: Float) {
        updateEffects(dt)
        if (screen == Screen.PAUSED) return
        val playing = screen == Screen.PLAY
        if (playing && countdown > 0f) {
            val step = ceil(countdown / STEP).toInt()
            countdown -= dt
            if (countdown <= 0f) {
                countdown = 0f
                show("VIA!")
                audio?.play(Sfx.GO, 0.8f)
            } else if (ceil(countdown / STEP).toInt() != step) audio?.play(Sfx.TICK)
            return
        }

        val frozen = freeze > 0f
        freeze -= dt
        slowLeft -= dt
        val d = dt * when {
            doom > 0f -> 0.1f
            frozen -> 0.05f
            slowLeft > 0f -> 0.45f
            else -> 1f
        }
        val missed = moveBodies(d, dt)
        if (screen == Screen.MENU) {
            // nel menu la frutta continua a saltare dietro ai pulsanti
            nextWave -= dt
            if (nextWave <= 0f) { spawn(Launch(0f, NORMAL.random(), slot(0, 1), apex(), 0f)); nextWave = 0.9f }
        }
        if (!playing) return

        if (doom > 0f) {
            doom -= dt
            if (doom <= 0f) { doom = 0f; gameOver() }
            return
        }
        elapsed += dt
        streakLeft -= dt
        if (combo > 0 && SystemClock.uptimeMillis() - lastCut > COMBO_GAP) closeCombo()
        if (mode == Mode.CLASSIC && missed > 0) {
            lives -= missed
            buzz(60)
            shake = maxOf(shake, 0.35f)
            audio?.play(Sfx.MISS)
            if (lives <= 0) { lives = 0; gameOver(); return }
        }
        // durante il Crazy il tempo della partita è fermo
        if (mode.seconds > 0 && !bonus) {
            val second = ceil(timeLeft).toInt()
            timeLeft -= dt
            if (timeLeft <= 0f) { timeLeft = 0f; gameOver(); return }
            val now = ceil(timeLeft).toInt()
            if (now != second && now <= 10) audio?.play(Sfx.TICK, 0.8f, if (now <= 3) 1.5f else 1f)
        }
        val due = launches.iterator()
        val ready = ArrayList<Launch>()
        while (due.hasNext()) {
            val l = due.next()
            l.delay -= dt
            if (l.delay <= 0f) { ready.add(l); due.remove() }
        }
        ready.forEach { spawn(it) }

        if (crazyLeft > 0f) {
            crazyLeft -= dt
            nextWave -= dt
            if (crazyLeft <= 0f) {
                crazyLeft = 0f
                launches.clear()
                mega = Mega(width / 2f, height + radius * 3f)
                show("TAGLIALO!")
                audio?.play(Sfx.GO)
            } else if (nextWave <= 0f) {
                crazyWave()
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

    /** Muove tutto quello che vola; restituisce quanti frutti interi sono caduti. */
    private fun moveBodies(d: Float, dt: Float): Int {
        var missed = 0
        val it = bodies.iterator()
        while (it.hasNext()) {
            val b = it.next()
            b.vy += gravity * d
            b.x += b.vx * d
            b.y += b.vy * d
            b.angle += b.spin * d
            if (b.kind == Kind.BOMB && Random.nextFloat() < dt * 45f) sparkFuse(b)
            if (b.y > height + radius * 2 && b.vy > 0) {
                if (b.side == 0 && b.kind != Kind.BOMB && !b.kind.special && !b.free) {
                    missed++
                    if (screen == Screen.PLAY && mode == Mode.CLASSIC) pop("✕", b.x, height - 40f * unit, 46f, RED)
                }
                it.remove()
            }
        }
        return missed
    }

    private fun sparkFuse(b: Body) {
        val a = Math.toRadians(b.angle.toDouble())
        val fx = radius * 0.55f
        val fy = -radius * 1.3f
        val x = b.x + (fx * cos(a) - fy * sin(a)).toFloat()
        val y = b.y + (fx * sin(a) + fy * cos(a)).toFloat()
        val dir = Random.nextFloat() * 6.283f
        val v = (40f + Random.nextFloat() * 130f) * unit
        drops.add(Drop(x, y, cos(dir) * v, sin(dir) * v - 60f * unit,
            if (Random.nextBoolean()) 0xFFFFE45C.toInt() else 0xFFFF7A18.toInt(), (1.2f + Random.nextFloat() * 1.6f) * unit)
            .also { it.life = 0.35f })
    }

    private fun startCrazy() {
        crazyLeft = CRAZY_SECONDS
        crazyIce = false
        nextWave = 0f
        launches.clear()
        bodies.removeAll { it.kind == Kind.BOMB }
        bodies.forEach { it.free = true }
        show("CRAZY!")
        audio?.play(Sfx.CRAZY)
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
        earn(m.cuts / 4 - before / 4)   // un punto ogni 4 tagli
        slashes.add(Slash(m.x, m.y, Math.toDegrees(atan2(dy, dx).toDouble()).toFloat(), radius * 7f, Color.WHITE))
        shake = maxOf(shake, 0.18f)
        // il suono sale man mano che l'ananas cede
        audio?.play(Sfx.CUT, 0.9f, 0.8f + 0.8f * m.cuts / MEGA_CUTS)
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
            if (b.kind != Kind.BOMB) cutFruit(b, Random.nextFloat() * 180f, quiet = true)
        }
        cutFruit(Body(Kind.MEGA, m.x, m.y, 0f, -200f * unit, 0f, 0f), dir, quiet = true)
        earn(MEGA_BONUS)
        report(Goal.MEGA)
        repeat(70) {
            val a = Random.nextFloat() * 6.283f
            val v = (200f + Random.nextFloat() * 700f) * unit
            drops.add(Drop(m.x, m.y, cos(a) * v, sin(a) * v,
                if (it % 2 == 0) Kind.MEGA.juice else Color.WHITE, (4f + Random.nextFloat() * 7f) * unit))
        }
        flash = 0.8f
        shake = 1f
        freeze = 0.12f
        audio?.play(Sfx.BOOM)
        show("BOOM! +$MEGA_BONUS")
        buzz(300)
    }

    /** Le ondate hanno figure diverse, così si impara a leggerle e a cercare le combo. */
    private fun spawnWave() {
        val level = min(elapsed / 60f, 1f)
        // in Classica, dopo il primo minuto, la difficoltà continua a salire
        val hard = if (mode == Mode.CLASSIC) ((elapsed - 60f) / 120f).coerceIn(0f, 1f) else 0f
        val frozen = slowLeft > 0f
        val count = if (frozen) 2 + Random.nextInt(3)
            else 1 + Random.nextInt(2 + (level * 3).toInt()) + (hard * 2f * Random.nextFloat() + 0.3f * hard).toInt()
        val kinds = ArrayList<Kind>()
        // al massimo un bonus per ondata, quando è arrivato il suo momento
        val special = SCHEDULE.keys.firstOrNull { kind ->
            elapsed >= (due[kind] ?: 0f) && (mode != Mode.CLASSIC || kind == Kind.GOLD) &&
                !(kind == Kind.ICE && frozen)
        }
        if (special != null) {
            plan(special)
            kinds.add(special)
        }
        repeat(if (special != null) count - 1 else count) { kinds.add(NORMAL.random()) }
        if (!frozen && mode != Mode.ZEN && elapsed > 5f && Random.nextFloat() < 0.18f + level * 0.2f + hard * 0.2f) {
            kinds.add(Kind.BOMB)
            if (Random.nextFloat() < hard * 0.4f) kinds.add(Kind.BOMB)
        }
        kinds.shuffle()
        launch(kinds, if (kinds.size < 3) 0 else Random.nextInt(5))
        nextWave = (if (frozen) 0.8f else 1.9f - level * 0.6f - hard * 0.25f + Random.nextFloat() * 0.4f) +
            (launches.maxOfOrNull { it.delay } ?: 0f) * 0.6f
    }

    private fun crazyWave() {
        val kinds = List(3 + Random.nextInt(3)) { NORMAL.random() }.toMutableList<Kind>()
        // in ogni Crazy passa anche un ghiaccio, così i due bonus si sommano
        if (!crazyIce && mode != Mode.CLASSIC && slowLeft <= 0f && crazyLeft < CRAZY_SECONDS - 3f) {
            crazyIce = true
            kinds.add(Kind.ICE)
        }
        // nel Crazy la frutta arriva anche dai lati, come nel gioco vero
        launch(kinds, if (Random.nextFloat() < 0.4f) 4 else 0, free = true)
    }

    /** Figure: 0-1 mucchio, 2 fila, 3 ventaglio, 4 dai due lati. */
    private fun launch(kinds: List<Kind>, figure: Int, free: Boolean = false) {
        val n = kinds.size
        val turn = Random.nextBoolean()
        val peak = 0.18f + Random.nextFloat() * 0.18f
        kinds.forEachIndexed { i, kind ->
            val k = if (n > 1) i / (n - 1f) else 0.5f
            val along = if (turn) k else 1f - k
            launches.add(when (figure) {
                2 -> Launch(i * 0.13f, kind, 0.14f + along * 0.72f, peak, 0f, free = free)
                3 -> Launch(i * 0.05f, kind, 0.42f + along * 0.16f, peak + abs(k - 0.5f) * 0.2f, (along - 0.5f) * 0.42f, free = free)
                4 -> Launch(i * 0.12f, kind, 0f, 0.16f + Random.nextFloat() * 0.2f, 0f, if ((i % 2 == 0) == turn) -1 else 1, free)
                else -> Launch(Random.nextFloat() * 0.15f, kind, slot(i, n), apex(), Float.NaN, free = free)
            })
        }
    }

    /** Posizioni distribuite sulla larghezza: i frutti lanciati insieme non si coprono. */
    private fun slot(i: Int, n: Int) = 0.12f + 0.76f * (i + 0.1f + Random.nextFloat() * 0.8f) / n

    private fun apex() = 0.14f + Random.nextFloat() * 0.34f

    private fun plan(kind: Kind, times: Map<Kind, Pair<Float, Float>> = SCHEDULE) {
        val (from, to) = times.getValue(kind)
        due[kind] = elapsed + from + Random.nextFloat() * (to - from)
    }

    private fun spawn(l: Launch) {
        val apex = height * l.apex
        val angle = Random.nextFloat() * 360f
        val spin = Random.nextFloat() * 240f - 120f
        if (l.side != 0) {
            // da un bordo all'altro, con un arco che finisce dentro lo schermo
            val x = if (l.side < 0) -radius * 1.4f else width + radius * 1.4f
            val y = height * 0.75f
            val vy = -sqrt(2f * gravity * (y - apex))
            val fall = sqrt(2f * (height - apex) / gravity)
            val vx = -l.side * width * (0.7f + Random.nextFloat() * 0.25f) / (-vy / gravity + fall)
            bodies.add(Body(l.kind, x, y, vx, vy, angle, spin).also { it.free = l.free })
            return
        }
        val x = width * l.from
        val y = height + radius * 1.5f
        val vy = -sqrt(2f * gravity * (y - apex))
        val flight = -vy / gravity
        val vx = if (l.drift.isNaN()) (width / 2f - x) / flight * (0.15f + Random.nextFloat() * 0.45f)
            else l.drift * width / flight
        bodies.add(Body(l.kind, x, y, vx, vy, angle, spin).also { it.free = l.free })
    }

    /** Taglia lungo il tratto x1,y1 → x2,y2. [main] è il dito principale, l'unico che vale sull'ananas. */
    private fun slice(x1: Float, y1: Float, x2: Float, y2: Float, main: Boolean) {
        if (doom > 0f || countdown > 0f) return
        val dx = x2 - x1
        val dy = y2 - y1
        val len2 = dx * dx + dy * dy
        if (main) hitMega(x1, y1, x2, y2)
        val hit = bodies.filter { b ->
            if (b.side != 0) return@filter false
            val t = (((b.x - x1) * dx + (b.y - y1) * dy) / len2).coerceIn(0f, 1f)
            val reach = radius * b.kind.size * if (b.kind == Kind.BOMB) 0.85f else 1.05f
            hypot(b.x - x1 - dx * t, b.y - y1 - dy * t) <= reach
        }
        val dir = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
        for (b in hit) {
            if (screen != Screen.PLAY || doom > 0f) return
            if (!bodies.remove(b)) continue   // già tolto dall'avvio del Crazy
            // taglio sempre a metà: gli sfioramenti davano risultati sbagliati
            if (b.kind == Kind.BOMB) explode(b) else cutFruit(b, dir)
        }
    }

    private fun cutFruit(b: Body, dir: Float, quiet: Boolean = false) {
        val rad = Math.toRadians(dir.toDouble())
        val nx = -sin(rad).toFloat()
        val ny = cos(rad).toFloat()
        val r = radius * b.kind.size
        val critical = !quiet && !b.kind.special && !bonus && Random.nextFloat() < CRITICAL_CHANCE
        val push = (if (b.kind == Kind.MEGA) 320f else if (critical) 240f else 130f) * unit
        val open = section(b.kind, r, dir - b.angle)
        for (s in intArrayOf(1, -1)) {
            // le due metà partono un po' lungo il fendente e girano in versi opposti
            bodies.add(Body(b.kind, b.x, b.y, b.vx + nx * push * s + ny * 40f * unit, b.vy * 0.4f + ny * push * s,
                b.angle, s * (70f + Random.nextFloat() * 110f)).also { it.side = s; it.cut = dir - b.angle; it.section = open })
        }
        // il succo schizza soprattutto nel verso del taglio
        repeat(if (critical) 40 else 18) {
            val along = it % 3 != 0
            val a = if (along) rad.toFloat() + (Random.nextFloat() - 0.5f) * 1.1f else Random.nextFloat() * 6.283f
            val v = (80f + Random.nextFloat() * if (along) 520f else 280f) * unit
            drops.add(Drop(b.x, b.y, cos(a) * v, sin(a) * v, b.kind.juice, (2f + Random.nextFloat() * 4.5f) * unit))
        }
        slashes.add(Slash(b.x, b.y, dir, r * if (critical) 6f else 4f, if (critical) YELLOW else Color.WHITE))
        stains.add(Stain(b.x, b.y, b.kind.juice, splash(r)))
        if (stains.size > 12) stains.removeAt(0)

        cutCount++
        count(Stat.FRUIT)
        report(Goal.FRUIT)
        earn(if (b.kind == Kind.GOLD) 5 else 1)
        // a ogni frutto della stessa combo il suono sale di mezzo tono
        if (!quiet) audio?.play(Sfx.CUT, 0.9f, 0.94f + Random.nextFloat() * 0.1f + min(combo, 8) * 0.06f)
        if (critical) {
            critCount++
            earn(CRITICAL_BONUS)
            report(Goal.CRITICAL)
            pop("CRITICO! +$CRITICAL_BONUS", b.x, b.y - r, 28f, 0xFFFF8A3D.toInt())
            audio?.play(Sfx.CRITICAL)
            freeze = 0.07f
            shake = maxOf(shake, 0.4f)
            buzz(45)
        }
        when (b.kind) {
            Kind.GOLD -> { show("ORO +5"); audio?.play(Sfx.GOLD); report(Goal.GOLD) }
            Kind.ICE -> {
                slowLeft = ICE_SECONDS
                nextWave = 0f
                show("GHIACCIO!")
                audio?.play(Sfx.ICE)
                report(Goal.ICE)
            }
            Kind.TIME -> {
                timeLeft += 2f
                pop("+2 Sec", b.x, b.y, 34f, 0xFFD8F56A.toInt())
                audio?.play(Sfx.LIFE, 0.8f)
                report(Goal.PEAR)
            }
            Kind.CRAZY -> if (!bonus) startCrazy()
            else -> {}
        }
        combo++
        comboX = b.x
        comboY = b.y
        lastCut = SystemClock.uptimeMillis()
        buzz(12)
    }

    private fun explode(b: Body) {
        flash = 0.9f
        shake = 1f
        buzz(350)
        audio?.play(Sfx.BOMB)
        combo = 0
        streak = 0
        repeat(60) {
            val a = Random.nextFloat() * 6.283f
            val v = (100f + Random.nextFloat() * 700f) * unit
            drops.add(Drop(b.x, b.y, cos(a) * v, sin(a) * v,
                if (it % 2 == 0) 0xFFFF6A00.toInt() else 0xFFFFD21F.toInt(), (3f + Random.nextFloat() * 5f) * unit))
        }
        if (mode == Mode.CLASSIC) {
            doom = DOOM_SECONDS
            doomX = b.x
            doomY = b.y
            launches.clear()
        } else {
            score = (score - 10).coerceAtLeast(0)
            pop("−10", b.x, b.y, 44f, RED)
        }
    }

    private fun closeCombo() {
        val n = combo
        combo = 0
        if (n < 3) return
        bestCombo = maxOf(bestCombo, n)
        count(Stat.COMBOS)
        report(Goal.COMBO)
        report(Goal.BIG_COMBO, n)
        // combo ravvicinate: ognuna vale più della precedente
        streak = if (streakLeft > 0f) streak + 1 else 1
        streakLeft = STREAK_SECONDS
        val extra = min((streak - 1) * 3, 15)
        earn(n + extra)
        pop("COMBO x$n  +$n", comboX, comboY - radius, 30f + min(n, 8) * 1.5f, YELLOW)
        if (extra > 0) pop("IN SERIE! +$extra", comboX, comboY - radius + 34f * unit, 24f, 0xFFFF8A3D.toInt())
        if (n >= 4) { freeze = 0.06f; shake = maxOf(shake, 0.3f) }
        audio?.play(Sfx.COMBO, 1f, 2f.pow(min(n - 3 + streak - 1, 9) / 12f))
        buzz(40)
    }

    private fun show(message: String) {
        banner = message
        bannerLeft = BANNER_SECONDS
    }

    private fun pop(s: String, x: Float, y: Float, size: Float, color: Int) {
        text.textSize = size * unit
        val half = min(text.measureText(s) / 2f + 18f * unit, width / 2f)
        floating.add(Floating(s, x.coerceIn(half, width - half), y.coerceIn(120f * unit, height - 40f * unit), size, color))
    }

    private fun buzz(ms: Long) {
        if (vibration && vibrator.hasVibrator()) vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    // ---------- tocco ----------

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swipes.clear()
                if (screen != Screen.PLAY) {
                    // breve attesa a fine partita per non chiudere la schermata per sbaglio
                    if (screen != Screen.OVER || SystemClock.uptimeMillis() - overAt > 600) {
                        buttons.lastOrNull { it.first.contains(e.x, e.y) }?.let {
                            audio?.play(Sfx.TAP)
                            it.second.invoke()
                        }
                    }
                } else {
                    // i movimenti arrivano appena letti dallo schermo, senza aspettare il fotogramma
                    requestUnbufferedDispatch(e)
                    press(e, 0)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (screen == Screen.PLAY) press(e, e.actionIndex)
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) {
                if (screen != Screen.PLAY) break
                val swipe = swipes.firstOrNull { it.down && it.id == e.getPointerId(i) } ?: continue
                for (h in 0 until e.historySize) {
                    move(swipe, e.getHistoricalX(i, h), e.getHistoricalY(i, h), e.getHistoricalEventTime(h))
                }
                move(swipe, e.getX(i), e.getY(i), e.eventTime)
            }
            MotionEvent.ACTION_POINTER_UP -> lift(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // la pausa vuole un tocco fermo: un fendente che parte da lì continua a tagliare
                val tap = e.actionMasked == MotionEvent.ACTION_UP && screen == Screen.PLAY &&
                    swipes.any { it.down && it.still && onPause(it.startX, it.startY) }
                swipes.toList().forEach { lift(it.id) }
                if (tap) {
                    audio?.play(Sfx.TAP)
                    pause()
                }
            }
        }
        invalidate()
        return true
    }

    private fun onPause(x: Float, y: Float) = x > width - 80 * unit && y > 100 * unit && y < 160 * unit

    private fun press(e: MotionEvent, i: Int) {
        if (swipes.none { it.down }) mega?.inside = false
        val point = Point(e.getX(i), e.getY(i), e.eventTime)
        swipes.add(Swipe(e.getPointerId(i), point.x, point.y).also { it.points.add(point); it.anchor = point })
    }

    private fun lift(id: Int) {
        swipes.forEach { if (it.id == id) it.down = false }
        if (screen == Screen.PLAY && swipes.none { it.down }) closeCombo()
    }

    /**
     * Gli schermi veloci mandano centinaia di punti al secondo, vicinissimi fra loro: si taglia
     * quando il dito ha fatto abbastanza strada in poco tempo, non a ogni singolo punto.
     */
    private fun move(swipe: Swipe, x: Float, y: Float, t: Long) {
        if (screen != Screen.PLAY) return
        val point = Point(x, y, t)
        swipe.points.add(point)
        if (hypot(x - swipe.startX, y - swipe.startY) > 14f * unit) swipe.still = false
        val from = swipe.anchor ?: point
        val far = hypot(x - from.x, y - from.y)
        if (far < MIN_CUT * unit) {
            if (t - from.t > SLOW_MS) swipe.anchor = point   // dito quasi fermo: non taglia
            return
        }
        swipe.anchor = point
        if (far / unit / maxOf(t - from.t, 1L) > 1.3f && t - lastSwoosh > 280L) {
            lastSwoosh = t
            audio?.play(Sfx.SWOOSH, 0.35f, 0.9f + Random.nextFloat() * 0.3f)
        }
        slice(from.x, from.y, x, y, swipe === swipes.firstOrNull { it.down })
    }

    // ---------- disegno ----------

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(0.033f)
        lastFrame = now
        update(dt)
        buttons.clear()

        c.save()
        if (shake > 0f) {
            // lo zoom copre i bordi che la scossa lascerebbe scoperti
            val power = shake * shake
            c.translate(sin(now * 0.091f) * power * 0.022f * width, cos(now * 0.077f) * power * 0.022f * width)
            c.scale(1f + power * 0.06f, 1f + power * 0.06f, width / 2f, height / 2f)
        }
        drawBoard(c)
        bodies.forEach { drawShadow(c, it, now) }
        bodies.forEach { drawBody(c, it) }
        mega?.let { drawMega(c, it) }
        slashes.forEach { drawSlash(c, it) }
        drops.forEach { drawDrop(c, it) }
        c.restore()
        if (slowLeft > 0f && (screen == Screen.PLAY || screen == Screen.PAUSED)) drawIce(c)
        if (doom > 0f) drawDoom(c, now)
        swipes.forEach { drawTrail(c, it, now) }
        swipes.removeAll { !it.down && it.points.isEmpty() }
        if (screen == Screen.PLAY || screen == Screen.PAUSED) floating.forEach {
            // entra con un piccolo rimbalzo e poi svanisce
            val t = 1.1f - it.life
            label(c, it.text, it.x, it.y, it.size * bounce(t), it.color, fade = min(it.life * 3f, 1f))
        }
        when (screen) {
            Screen.MENU -> drawMenu(c, now)
            Screen.SHOP -> drawShop(c, now)
            Screen.MISSIONS -> drawMissions(c)
            Screen.SETTINGS -> drawSettings(c)
            Screen.PLAY -> drawHud(c)
            Screen.PAUSED -> drawPause(c)
            Screen.OVER -> drawOver(c)
        }
        if (flash > 0f) c.drawColor(Color.argb((flash * 220).toInt(), 255, 255, 255))
        postInvalidateOnAnimation()
    }

    /** Da 0 a 1 superando un po' il traguardo, in un quinto di secondo. */
    private fun bounce(t: Float): Float {
        val k = (t / 0.2f).coerceIn(0f, 1f) - 1f
        return 1f + 2.7f * k * k * k + 1.7f * k * k
    }

    private fun drawShadow(c: Canvas, b: Body, now: Long) {
        val size = b.kind.size * if (b.side == 0) 1f else 0.75f
        shadow?.let { spot(c, it, b.x + 13f * unit, b.y + 20f * unit, size, 1f) }
        if (b.side == 0) glows[b.kind]?.let { spot(c, it, b.x, b.y, size, 0.75f + 0.25f * sin(now / 110f)) }
    }

    private val area = RectF()

    private fun spot(c: Canvas, bmp: Bitmap, x: Float, y: Float, scale: Float, strength: Float) {
        val r = bmp.width / 2f * scale
        area.set(x - r, y - r, x + r, y + r)
        smooth.alpha = (strength * 255).toInt().coerceIn(0, 255)
        c.drawBitmap(bmp, null, area, smooth)
        smooth.alpha = 255
    }

    private fun drawDrop(c: Canvas, d: Drop) {
        paint.color = d.color
        paint.alpha = (d.life / 0.7f * 255).toInt().coerceIn(0, 255)
        // goccia allungata nel verso in cui vola
        paint.strokeWidth = d.r * 2f
        paint.strokeCap = Paint.Cap.ROUND
        c.drawLine(d.x - d.vx * 0.022f, d.y - d.vy * 0.022f, d.x, d.y, paint)
        paint.alpha = 255
    }

    private val shape = Path()

    private fun drawSlash(c: Canvas, s: Slash) {
        val k = (s.life / SLASH_LIFE).coerceIn(0f, 1f)
        val half = s.length / 2f * (1.15f - 0.35f * k)
        val thick = 9f * unit * k
        c.save()
        c.translate(s.x, s.y)
        c.rotate(s.dir)
        for (layer in 0..1) {
            shape.rewind()
            val w = if (layer == 0) thick * 2f else thick
            shape.moveTo(-half, 0f)
            shape.quadTo(0f, -w, half, 0f)
            shape.quadTo(0f, w, -half, 0f)
            paint.color = if (layer == 0) s.color else Color.WHITE
            paint.alpha = if (layer == 0) 110 else 245
            c.drawPath(shape, paint)
        }
        c.restore()
        paint.alpha = 255
    }

    /** Raggi di luce che escono dalla bomba e riempiono lo schermo. */
    private fun drawDoom(c: Canvas, now: Long) {
        val t = 1f - doom / DOOM_SECONDS
        c.drawColor(Color.argb((min(t * 3f, 1f) * 120).toInt(), 0, 0, 0))
        val reach = hypot(width.toFloat(), height.toFloat())
        c.save()
        c.translate(doomX, doomY)
        c.rotate(now / 40f)
        for (i in 0 until 9) {
            val open = ((t * 1.25f - i * 0.09f) * 2f).coerceIn(0f, 1f)
            if (open > 0f) {
                shape.rewind()
                shape.moveTo(0f, 0f)
                shape.lineTo(reach, -reach * 0.13f * open)
                shape.lineTo(reach, reach * 0.13f * open)
                shape.close()
                paint.color = if (i % 2 == 0) 0xFFFFF3C4.toInt() else Color.WHITE
                paint.alpha = (open * 235).toInt()
                c.save()
                c.rotate(i * 160f)
                c.drawPath(shape, paint)
                c.restore()
            }
        }
        paint.alpha = 255
        paint.color = Color.WHITE
        c.drawCircle(0f, 0f, radius * (0.8f + t * 1.4f), paint)
        c.restore()
        c.drawColor(Color.argb(((t - 0.75f).coerceAtLeast(0f) * 4f * 255).toInt().coerceAtMost(255), 255, 255, 255))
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
            // la macchia si allarga di colpo, poi cola appena
            val grow = 0.4f + 0.6f * min(it.age / 0.09f, 1f)
            c.scale(grow, grow * (1f + it.age * 0.05f))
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
            label(c, "CRAZY ${ceil(crazyLeft).toInt()}s", width / 2f, y + 10f * unit, 32f,
                if (now / 200 % 2 == 0L) 0xFFFF5FAE.toInt() else YELLOW)
        }
        val m = mega ?: return
        label(c, "${ceil((MEGA_SECONDS - m.age).coerceAtLeast(0f)).toInt()}s",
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
        label(c, "❄ ${ceil(slowLeft).toInt()}s", width / 2f, 76f * unit, 30f, 0xFFD6F2FF.toInt())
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
            drawHalf(c, b.kind, bmp, inside, radius * b.kind.size, b.cut, b.side, smooth, 0f, b.section)
        }
        c.restore()
    }

    private fun drawTrail(c: Canvas, swipe: Swipe, now: Long) {
        swipe.points.removeAll { now - it.t > TRAIL_MS }
        val pts = FloatArray(swipe.points.size * 2)
        swipe.points.forEachIndexed { i, p -> pts[i * 2] = p.x; pts[i * 2 + 1] = p.y }
        drawBlade(c, pts, blade, unit, now, paint)
    }

    private fun label(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int,
                      align: Paint.Align = Paint.Align.CENTER, outline: Boolean = true, fade: Float = 1f) {
        text.textSize = size * unit
        text.textAlign = align
        if (outline) {
            text.style = Paint.Style.STROKE
            text.strokeWidth = size * unit * 0.14f
            text.strokeJoin = Paint.Join.ROUND
            text.color = 0xFF2A1208.toInt()
            text.alpha = (fade * 255).toInt()
            c.drawText(s, x, y, text)
        }
        text.style = Paint.Style.FILL
        text.color = color
        text.alpha = (fade * 255).toInt()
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

    private fun button(c: Canvas, top: Float, height: Float, color: Int, title: String,
                       left: Float = 35f, w: Float = 320f, size: Float = 25f, action: () -> Unit) {
        // left e w sono misurati sulla colonna centrale larga 390
        val x = width / 2f + (left - 195f) * unit
        val box = RectF(x, top, x + w * unit, top + height * unit)
        panel(c, box, color, 22f)
        label(c, title, box.centerX(), box.centerY() + size * 0.28f * unit, size, Color.WHITE)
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
        val done = missions.active.count { it.done }
        button(c, y + 6f * unit, 60f, BROWN, "Lame e sfondi", 30f, 184f, 20f) { screen = Screen.SHOP }
        button(c, y + 6f * unit, 60f, 0xFF7A4B9E.toInt(), if (done > 0) "Missioni ✓" else "Missioni", 222f, 138f, 20f) {
            screen = Screen.MISSIONS
        }
        label(c, "Scorri il dito sulla frutta per tagliarla", cx, y + 100f * unit, 14f, CREAM)
    }

    private fun toggle(c: Canvas, top: Float, name: String, on: Boolean, key: String, set: (Boolean) -> Unit) {
        button(c, top, 60f, if (on) 0xFF2F7D32.toInt() else 0xFF5C5048.toInt(), "$name: ${if (on) "sì" else "no"}") {
            set(!on)
            prefs.edit().putBoolean(key, !on).apply()
        }
    }

    private fun drawSettings(c: Canvas) {
        shade(c)
        val cx = width / 2f
        val top = height / 2f - 270f * unit
        label(c, "Impostazioni", cx, top, 44f, YELLOW)
        toggle(c, top + 40f * unit, "Suoni", sounds, "sounds") { sounds = it; audio?.effects = it; audio?.play(Sfx.COMBO) }
        toggle(c, top + 116f * unit, "Musica", music, "music") { music = it; audio?.music = it }
        toggle(c, top + 192f * unit, "Vibrazione", vibration, "vibration") { vibration = it; buzz(40) }
        button(c, top + 292f * unit, 60f, 0xFFB8352C.toInt(),
            if (confirmReset) "Tocca per confermare" else "Azzera i record") {
            if (confirmReset) {
                val edit = prefs.edit()
                Mode.values().forEach { edit.remove("record_${it.name}") }
                edit.apply()
            }
            confirmReset = !confirmReset
        }
        button(c, top + 392f * unit, 60f, BROWN, "Indietro") { toMenu() }
        label(c, "MLNinja $version", cx, top + 490f * unit, 15f, CREAM)
    }

    /** Titolo, barra e conteggio di una missione. */
    private fun missionRow(c: Canvas, m: Mission, left: Float, top: Float, w: Float, size: Float) {
        label(c, (if (m.done) "✓ " else "") + m.title, left, top, size, if (m.done) YELLOW else Color.WHITE,
            Paint.Align.LEFT, outline = false)
        label(c, "${m.progress}/${m.target}", left + w, top, size, CREAM, Paint.Align.RIGHT, outline = false)
        val y = top + 8f * unit
        val h = 7f * unit
        paint.color = 0x88000000.toInt()
        c.drawRoundRect(left, y, left + w, y + h, h / 2f, h / 2f, paint)
        if (m.progress > 0) {
            paint.color = if (m.done) YELLOW else 0xFF6CC644.toInt()
            c.drawRoundRect(left, y, left + maxOf(w * m.progress / m.target, h), y + h, h / 2f, h / 2f, paint)
        }
        paint.alpha = 255
    }

    private fun drawMissions(c: Canvas) {
        shade(c)
        val cx = width / 2f
        val top = height / 2f - 220f * unit
        label(c, "Missioni", cx, top, 44f, YELLOW)
        label(c, "Ognuna vale ${Missions.REWARD} punti per sbloccare lame e sfondi", cx, top + 30f * unit, 13f, CREAM)
        missions.active.forEachIndexed { i, m ->
            val y = top + (54f + i * 88f) * unit
            val box = RectF(cx - 165f * unit, y, cx + 165f * unit, y + 76f * unit)
            tile(c, box, m.done)
            missionRow(c, m, box.left + 20f * unit, y + 36f * unit, box.width() - 40f * unit, 16f)
        }
        label(c, "Quelle completate cambiano alla prossima partita", cx, top + 342f * unit, 13f, CREAM)
        button(c, top + 368f * unit, 60f, BROWN, "Indietro") { toMenu() }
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
        val mid = height / 2f
        val on = 0xFFA85508.toInt()
        val off = 0xFF4A3527.toInt()
        button(c, mid - 310f * unit, 58f, if (bladeTab) on else off, "Lame", 35f, 156f, 23f) { bladeTab = true }
        button(c, mid - 310f * unit, 58f, if (bladeTab) off else on, "Sfondi", 199f, 156f, 23f) { bladeTab = false }
        if (bladeTab) drawBlades(c, now, mid - 232f * unit) else drawBackdrops(c, mid - 222f * unit)
        button(c, mid + 222f * unit, 58f, BROWN, "Indietro") { toMenu() }
    }

    private fun drawBlades(c: Canvas, now: Long, top: Float) {
        Blade.values().forEachIndexed { i, item ->
            val left = width / 2f + (if (i % 2 == 0) -160f else 4f) * unit
            val y = top + (i / 2) * 110f * unit
            val box = RectF(left, y, left + 156f * unit, y + 102f * unit)
            val open = total(item.stat) >= item.need
            tile(c, box, item == blade)
            val pts = FloatArray(24)
            for (k in 0 until 12) {
                pts[k * 2] = left + (30f + k * 8.7f) * unit
                pts[k * 2 + 1] = y + (48f - sin(k / 11f * 2.2f) * 22f) * unit
            }
            drawBlade(c, pts, item, unit, now, paint)
            label(c, item.title, box.centerX(), y + 73f * unit, 17f,
                if (open) Color.WHITE else 0xFFA98A75.toInt(), outline = false)
            label(c, status(item.stat, item.need, item == blade), box.centerX(), y + 90f * unit, 11f, CREAM, outline = false)
            if (open) buttons.add(box to {
                blade = item
                prefs.edit().putString("blade", item.name).apply()
            })
        }
    }

    private fun drawBackdrops(c: Canvas, top: Float) {
        Backdrop.values().forEachIndexed { i, item ->
            val x = width / 2f + (-160f + i % 3 * 108f) * unit
            val y = top + (i / 3) * 188f * unit
            val box = RectF(x, y, x + 104f * unit, y + 148f * unit)
            val open = total(item.stat) >= item.need
            tile(c, box, item == scenery)
            thumbs[item]?.let { c.drawBitmap(it, x + 4f * unit, y + 4f * unit, smooth) }
            if (!open) {
                paint.color = 0xAA000000.toInt()
                c.drawRect(x + 4f * unit, y + 4f * unit, x + 100f * unit, y + 144f * unit, paint)
                paint.alpha = 255
                label(c, "${total(item.stat)}/${item.need}", box.centerX(), box.centerY(), 17f, Color.WHITE)
                label(c, item.stat.label, box.centerX(), box.centerY() + 18f * unit, 11f, CREAM)
            }
            label(c, item.title, box.centerX(), box.bottom + 20f * unit, 15f, if (item == scenery) YELLOW else Color.WHITE)
            if (open) buttons.add(box to {
                scenery = item
                prefs.edit().putString("backdrop", item.name).apply()
                loadBoard(width, height)
            })
        }
    }

    private fun drawHud(c: Canvas) {
        val top = 76f * unit
        label(c, "$score", 24f * unit, top, 52f + 14f * scorePop, YELLOW, Paint.Align.LEFT)
        val best = record(mode)
        if (best in 1 until score) label(c, "nuovo record!", 26f * unit, top + 26f * unit, 14f, 0xFFFF8A3D.toInt(), Paint.Align.LEFT)
        else label(c, "record $best", 26f * unit, top + 26f * unit, 14f, CREAM, Paint.Align.LEFT)
        val right = width - 24f * unit
        if (mode == Mode.CLASSIC) {
            for (i in 0 until 3) {
                label(c, "✕", right - i * 34f * unit, top - 8f * unit, 34f,
                    if (i < 3 - lives) RED else 0xFFA98A75.toInt(), Paint.Align.RIGHT)
            }
        } else {
            // negli ultimi 10 secondi il tempo batte in rosso
            val hurry = timeLeft <= 10f && !bonus
            val beat = if (hurry) (timeLeft - kotlin.math.floor(timeLeft)) * 12f else 0f
            label(c, "${ceil(timeLeft).toInt()}s", right, top, 40f + beat, if (hurry) RED else Color.WHITE, Paint.Align.RIGHT)
        }
        paint.color = 0x66000000
        c.drawCircle(right - 14f * unit, 131f * unit, 21f * unit, paint)
        paint.color = CREAM
        for (x in floatArrayOf(-21f, -12f)) {
            c.drawRoundRect(right + x * unit, 122f * unit, right + (x + 5f) * unit, 140f * unit, 2f * unit, 2f * unit, paint)
        }
        drawCrazy(c, SystemClock.uptimeMillis())
        if (bannerLeft > 0f) label(c, banner, width / 2f, height * 0.42f, 48f * bounce(BANNER_SECONDS - bannerLeft),
            YELLOW, fade = min(bannerLeft * 4f, 1f))
        if (combo >= 3) label(c, "x$combo", comboX, comboY - radius, 32f + combo * 2f, Color.WHITE)
        if (toastLeft > 0f) drawToast(c)
        if (countdown > 0f) {
            val left = countdown / STEP
            val word = if (elapsed == 0f) "Pronti?" else "${ceil(left).toInt()}"
            label(c, word, width / 2f, height * 0.45f, (if (elapsed == 0f) 52f else 96f) * bounce((1f - (left % 1f)) * 0.5f), YELLOW)
            if (elapsed == 0f) label(c, mode.hint, width / 2f, height * 0.45f + 40f * unit, 16f, CREAM)
        }
    }

    private fun drawToast(c: Canvas) {
        val w = 300f * unit
        val slide = min(min((2.6f - toastLeft) * 5f, toastLeft * 5f), 1f)
        val y = height - 92f * unit * slide
        val box = RectF((width - w) / 2f, y, (width + w) / 2f, y + 64f * unit)
        panel(c, box, 0xFF7A4B9E.toInt(), 18f)
        label(c, "Missione completata! +${Missions.REWARD}", box.centerX(), y + 27f * unit, 16f, YELLOW)
        label(c, toast, box.centerX(), y + 46f * unit, 13f, Color.WHITE, outline = false)
    }

    private fun shade(c: Canvas) = c.drawColor(0xAA000000.toInt())

    private fun drawPause(c: Canvas) {
        shade(c)
        val mid = height / 2f
        label(c, "Pausa", width / 2f, mid - 150f * unit, 56f, YELLOW)
        button(c, mid - 100f * unit, 64f, 0xFF2F7D32.toInt(), "Riprendi") { resumeGame() }
        button(c, mid - 20f * unit, 64f, mode.color, "Ricomincia") { start(mode) }
        button(c, mid + 60f * unit, 64f, BROWN, "Menu") { toMenu() }
    }

    private fun drawOver(c: Canvas) {
        shade(c)
        val mid = height / 2f
        val cx = width / 2f
        label(c, "Fine partita", cx, mid - 262f * unit, 44f, Color.WHITE)
        val card = RectF(cx - 165f * unit, mid - 238f * unit, cx + 165f * unit, mid + 134f * unit)
        tile(c, card, newRecord)

        // il punteggio sale da zero
        val t = ((SystemClock.uptimeMillis() - overAt) / 900f).coerceIn(0f, 1f)
        val shown = (score * (1f - (1f - t) * (1f - t))).toInt()
        label(c, "$shown", cx, mid - 156f * unit, 78f, YELLOW)
        label(c, if (newRecord) "★ Nuovo record! ★" else "Record ${record(mode)}", cx, mid - 122f * unit, 21f,
            if (newRecord) YELLOW else CREAM)
        val stats = listOf("$cutCount" to "frutti", if (bestCombo > 0) "x$bestCombo" to "combo migliore" else "–" to "combo migliore",
            "$critCount" to "critici")
        stats.forEachIndexed { i, (value, name) ->
            val x = cx + (i - 1) * 104f * unit
            label(c, value, x, mid - 72f * unit, 27f, Color.WHITE)
            label(c, name, x, mid - 52f * unit, 12f, CREAM, outline = false)
        }
        missions.active.forEachIndexed { i, m ->
            missionRow(c, m, card.left + 22f * unit, mid + (-14f + i * 38f) * unit, card.width() - 44f * unit, 13f)
        }
        if (unlockedNow.isNotEmpty()) {
            label(c, "Sbloccato: $unlockedNow", cx, mid + 116f * unit, if (unlockedNow.length > 34) 11f else 15f, YELLOW)
        }
        button(c, mid + 150f * unit, 62f, mode.color, "Rigioca") { start(mode) }
        button(c, mid + 224f * unit, 62f, BROWN, "Menu") { toMenu() }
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
        const val MIN_CUT = 6f            // strada minima del dito per tagliare
        const val SLOW_MS = 45L           // più lento di così il dito non taglia
        const val LIFE_EVERY = 100        // in Classica una vita ogni 100 punti
        const val CRITICAL_CHANCE = 0.06f
        const val CRITICAL_BONUS = 5
        const val STREAK_SECONDS = 3.5f
        const val STEP = 0.7f
        const val START_SECONDS = 1.1f
        const val RESUME_SECONDS = STEP * 3f
        const val DOOM_SECONDS = 1.3f
        const val BANNER_SECONDS = 1.1f
        const val MAX_DROPS = 320
        val GLOWS = mapOf(
            Kind.GOLD to 0xAAFFE066.toInt(), Kind.ICE to 0xAA8FE3FF.toInt(), Kind.TIME to 0xAAD8F56A.toInt(),
            Kind.CRAZY to 0xAAFF5FAE.toInt(), Kind.BOMB to 0xAAFF3B1F.toInt()
        )
        val RED = 0xFFFF5A4F.toInt()
        val BROWN = 0xFF6B3A1F.toInt()
        val YELLOW = 0xFFFFD23F.toInt()
        val CREAM = 0xFFF7E3BD.toInt()
    }
}
