package com.marco90.mlninja

import android.content.SharedPreferences
import kotlin.math.min

/** Cosa conta una missione. Con [best] vale il risultato migliore, altrimenti si somma fra le partite. */
enum class Goal(val label: String, val base: Int, val step: Int, val best: Boolean = false) {
    FRUIT("Taglia %d frutti", 150, 100),
    COMBO("Fai %d combo", 10, 5),
    CLASSIC("Fai %d punti in Classica", 50, 25, true),
    CRITICAL("Fai %d tagli critici", 5, 3),
    TIMED("Fai %d punti in A tempo", 120, 25, true),
    BIG_COMBO("Fai una combo da %d", 4, 0, true),
    GOLD("Taglia %d frutti d'oro", 3, 2),
    ZEN("Fai %d punti in Zen", 200, 25, true),
    GAMES("Finisci %d partite", 5, 3),
    PEAR("Taglia %d pere del tempo", 3, 2),
    MEGA("Fai esplodere %d ananas", 1, 1),
    ICE("Taglia %d frutti di ghiaccio", 3, 2)
}

/** Una missione in corso. [serial] cresce sempre: ogni giro completo la rende più difficile. */
class Mission(val serial: Int, var progress: Int) {
    val goal = Goal.values()[serial % Goal.values().size]
    val target = goal.base + goal.step * min(serial / Goal.values().size, 6)
    val done get() = progress >= target
    val title = goal.label.format(target)
}

/** Tre missioni alla volta. Quelle finite si cambiano all'inizio della partita dopo. */
class Missions(private val prefs: SharedPreferences) {
    private var next = prefs.getInt("mission_next", SLOTS)
    val active = Array(SLOTS) { Mission(prefs.getInt("mission_$it", it), prefs.getInt("mission_p$it", 0)) }

    /** Aggiorna i progressi e restituisce le missioni completate proprio adesso. */
    fun report(goal: Goal, value: Int): List<Mission> = active.filter { m ->
        if (m.goal != goal || m.done) return@filter false
        m.progress = min(if (goal.best) maxOf(m.progress, value) else m.progress + value, m.target)
        m.done
    }

    fun renew() {
        for (i in active.indices) if (active[i].done) active[i] = Mission(next++, 0)
        save()
    }

    fun save() {
        val edit = prefs.edit().putInt("mission_next", next)
        active.forEachIndexed { i, m -> edit.putInt("mission_$i", m.serial).putInt("mission_p$i", m.progress) }
        edit.apply()
    }

    companion object {
        const val SLOTS = 3
        const val REWARD = 100
    }
}
