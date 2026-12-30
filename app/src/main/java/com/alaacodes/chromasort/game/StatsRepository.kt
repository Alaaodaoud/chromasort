package com.alaacodes.chromasort.game

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Minimal key-value storage so the repository is unit-testable without Android. */
interface KeyValueStore {
    fun getInt(key: String, def: Int): Int
    fun getString(key: String, def: String?): String?
    fun getBoolean(key: String, def: Boolean): Boolean
    fun putInt(key: String, value: Int)
    fun putString(key: String, value: String)
    fun putBoolean(key: String, value: Boolean)
    fun remove(key: String)
}

class MemoryStore : KeyValueStore {
    val map = HashMap<String, Any>()
    override fun getInt(key: String, def: Int) = map[key] as? Int ?: def
    override fun getString(key: String, def: String?) = map[key] as? String ?: def
    override fun getBoolean(key: String, def: Boolean) = map[key] as? Boolean ?: def
    override fun putInt(key: String, value: Int) { map[key] = value }
    override fun putString(key: String, value: String) { map[key] = value }
    override fun putBoolean(key: String, value: Boolean) { map[key] = value }
    override fun remove(key: String) { map.remove(key) }
}

/** Local persistence for progress, best scores, daily challenge, settings and language. */
class StatsRepository(private val store: KeyValueStore) {

    companion object {
        const val PREFS_NAME = "chromasort"
        const val KEY_LANGUAGE = "language"

        fun dateKey(timeMillis: Long, zone: TimeZone = TimeZone.getDefault()): String {
            val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            f.timeZone = zone
            return f.format(java.util.Date(timeMillis))
        }

        fun previousDay(dateKey: String): String {
            val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            f.timeZone = TimeZone.getTimeZone("UTC")
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US)
            cal.time = f.parse(dateKey)!!
            cal.add(Calendar.DAY_OF_MONTH, -1)
            return f.format(cal.time)
        }
    }

    // ------------------------------------------------------------ campaign progress

    var highestUnlocked: Int
        get() = store.getInt("highest_unlocked", 1).coerceIn(1, LevelGenerator.LEVEL_COUNT)
        private set(v) = store.putInt("highest_unlocked", v.coerceIn(1, LevelGenerator.LEVEL_COUNT))

    fun isUnlocked(level: Int) = level in 1..highestUnlocked

    fun bestMoves(level: Int): Int = store.getInt("best_moves_$level", 0)
    fun stars(level: Int): Int = store.getInt("stars_$level", 0)
    fun isLevelSolved(level: Int) = stars(level) > 0

    val totalSolved: Int get() = store.getInt("total_solved", 0)
    val totalStars: Int get() = (1..LevelGenerator.LEVEL_COUNT).sumOf { stars(it) }

    /** Records a completed campaign level. Returns true if this is the first completion. */
    fun recordLevelComplete(level: Int, moves: Int, stars: Int): Boolean {
        val first = !isLevelSolved(level)
        val prevBest = bestMoves(level)
        if (prevBest == 0 || moves < prevBest) store.putInt("best_moves_$level", moves)
        if (stars > stars(level)) store.putInt("stars_$level", stars)
        if (first) store.putInt("total_solved", totalSolved + 1)
        if (level >= highestUnlocked && level < LevelGenerator.LEVEL_COUNT) highestUnlocked = level + 1
        store.putInt("completed_count", completedCount + 1)
        return first
    }

    /** Number of level completions (including replays and daily), used for interstitial pacing. */
    val completedCount: Int get() = store.getInt("completed_count", 0)

    // ------------------------------------------------------------ daily challenge

    fun isDailyDone(dateKey: String) = store.getBoolean("daily_done_$dateKey", false)
    fun dailyBestMoves(dateKey: String) = store.getInt("daily_moves_$dateKey", 0)
    fun dailyStars(dateKey: String) = store.getInt("daily_stars_$dateKey", 0)
    val dailyTotalDone: Int get() = store.getInt("daily_total", 0)

    /** Records daily completion. Returns true if this is the first completion for that date. */
    fun recordDailyComplete(dateKey: String, moves: Int, stars: Int): Boolean {
        val first = !isDailyDone(dateKey)
        val prev = dailyBestMoves(dateKey)
        if (prev == 0 || moves < prev) store.putInt("daily_moves_$dateKey", moves)
        if (stars > dailyStars(dateKey)) store.putInt("daily_stars_$dateKey", stars)
        if (first) {
            store.putBoolean("daily_done_$dateKey", true)
            store.putInt("daily_total", dailyTotalDone + 1)
            val last = store.getString("daily_last_date", null)
            val streak = store.getInt("daily_streak", 0)
            val newStreak = when {
                last == null -> 1
                last == dateKey -> streak
                previousDay(dateKey) == last -> streak + 1
                dateKey < last -> streak
                else -> 1
            }
            store.putInt("daily_streak", newStreak)
            if (last == null || dateKey > last) store.putString("daily_last_date", dateKey)
            if (newStreak > bestDailyStreak) store.putInt("daily_best_streak", newStreak)
        }
        store.putInt("completed_count", completedCount + 1)
        return first
    }

    val bestDailyStreak: Int get() = store.getInt("daily_best_streak", 0)

    /** Current streak as of [todayKey]: alive if last completion was today or yesterday. */
    fun currentDailyStreak(todayKey: String): Int {
        val last = store.getString("daily_last_date", null) ?: return 0
        val streak = store.getInt("daily_streak", 0)
        return if (last == todayKey || last == previousDay(todayKey)) streak else 0
    }

    // ------------------------------------------------------------ settings

    var soundEnabled: Boolean
        get() = store.getBoolean("sound", true)
        set(v) = store.putBoolean("sound", v)

    var hapticsEnabled: Boolean
        get() = store.getBoolean("haptics", true)
        set(v) = store.putBoolean("haptics", v)

    /** "en", "ar", or null if never chosen. */
    var language: String?
        get() = store.getString(KEY_LANGUAGE, null)
        set(v) { if (v == null) store.remove(KEY_LANGUAGE) else store.putString(KEY_LANGUAGE, v) }

    /** Free hints remaining (rewarded ads grant more). */
    var freeHints: Int
        get() = store.getInt("free_hints", 3)
        set(v) = store.putInt("free_hints", v.coerceAtLeast(0))

    // ------------------------------------------------------------ in-progress game

    fun saveGame(key: String, state: String, moves: Int, extra: Int, par: Int, initial: String) {
        store.putString("game_key", key)
        store.putString("game_state", state)
        store.putInt("game_moves", moves)
        store.putInt("game_extra", extra)
        store.putInt("game_par", par)
        store.putString("game_initial", initial)
    }

    class SavedGame(val key: String, val state: String, val moves: Int, val extra: Int, val par: Int, val initial: String)

    fun loadGame(): SavedGame? {
        val key = store.getString("game_key", null) ?: return null
        val state = store.getString("game_state", null) ?: return null
        val initial = store.getString("game_initial", null) ?: return null
        return SavedGame(key, state, store.getInt("game_moves", 0), store.getInt("game_extra", 0),
            store.getInt("game_par", 1), initial)
    }

    fun clearGame() { store.remove("game_key") }
}
