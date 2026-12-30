package com.alaacodes.chromasort.game

import java.util.Random

enum class Difficulty(val minColors: Int, val maxColors: Int) {
    EASY(3, 4), MEDIUM(5, 6), HARD(7, 8), EXPERT(9, 10);
}

data class Level(
    val number: Int,
    val difficulty: Difficulty,
    val colors: Int,
    val state: GameState,
    /** Solution length found by the solver (upper bound of optimal), used for star rating. */
    val par: Int,
    val solution: List<Move>,
    val key: String,
)

/**
 * Deterministic, guaranteed-solvable level generator.
 *
 * Method: rejection sampling with validation. Segments (each color exactly [capacity] times) are
 * shuffled with a seeded [Random] and dealt into the color tubes; 2 empty tubes are added.
 * A candidate is accepted only if it is not already solved, is not trivially grouped, and the
 * solver finds a solution, which is then replayed move by move to prove solvability.
 * Because the seed depends only on the level number (or the date), every device gets the same level.
 */
object LevelGenerator {
    const val LEVEL_COUNT = 120
    const val EMPTY_TUBES = 2

    fun difficultyFor(level: Int): Difficulty = when {
        level <= 30 -> Difficulty.EASY
        level <= 60 -> Difficulty.MEDIUM
        level <= 90 -> Difficulty.HARD
        else -> Difficulty.EXPERT
    }

    fun colorsFor(level: Int): Int {
        val d = difficultyFor(level)
        val idx = ((level - 1).coerceAtLeast(0)) % 30
        return if (idx < 15) d.minColors else d.maxColors
    }

    fun seedFor(level: Int): Long = 0x5DEECE66DL * level + 0xC4A5077EL + level.toLong() * 7919L

    fun level(number: Int): Level {
        require(number >= 1) { "level must be >= 1" }
        val colors = colorsFor(number)
        val (state, solution) = generate(seedFor(number), colors)
        return Level(number, difficultyFor(number), colors, state, parFor(solution, colors), solution, "level:$number")
    }

    /** Daily challenge seeded by the date string "YYYY-MM-DD" (7 colors). */
    fun daily(dateKey: String): Level {
        require(isValidDateKey(dateKey)) { "date must be YYYY-MM-DD" }
        var seed = 1125899906842597L
        for (ch in dateKey) seed = 31 * seed + ch.code
        val colors = 7
        val (state, solution) = generate(seed, colors)
        return Level(0, Difficulty.HARD, colors, state, parFor(solution, colors), solution, "daily:$dateKey")
    }

    fun isValidDateKey(s: String): Boolean = Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(s)

    private fun parFor(solution: List<Move>, colors: Int): Int = maxOf(solution.size, colors)

    private fun generate(seed: Long, colors: Int): Pair<GameState, List<Move>> {
        val rng = Random(seed)
        var attempt = 0
        while (attempt < 500) {
            attempt++
            val state = deal(rng, colors)
            if (ChromaSortEngine.isSolved(state)) continue
            if (Solver.heuristic(Array(state.tubes.size) { state.tubes[it].toIntArray() }) < colors) continue
            val sol = Solver.solve(state) ?: continue
            if (sol.isEmpty() || !Solver.verify(state, sol)) continue
            return state to sol
        }
        // Extremely unlikely fallback: a hand-made solvable layout derived from the solved state.
        val tubes = MutableList(colors) { c -> MutableList(ChromaSortEngine.CAPACITY) { c } }
        // swap top of tube 0 and tube 1 twice -> solvable in 2 moves
        val a = tubes[0].removeAt(tubes[0].size - 1)
        val b = tubes[1].removeAt(tubes[1].size - 1)
        tubes[0].add(b); tubes[1].add(a)
        val fallbackTubes: List<List<Int>> = tubes.map { it.toList() } + List(EMPTY_TUBES) { emptyList() }
        val st = GameState(fallbackTubes)
        val sol = Solver.solve(st) ?: emptyList()
        return st to sol
    }

    private fun deal(rng: Random, colors: Int): GameState {
        val bag = ArrayList<Int>()
        for (c in 0 until colors) repeat(ChromaSortEngine.CAPACITY) { bag.add(c) }
        // Fisher-Yates with seeded RNG
        for (i in bag.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val tmp = bag[i]; bag[i] = bag[j]; bag[j] = tmp
        }
        val tubes = ArrayList<List<Int>>()
        for (c in 0 until colors) tubes.add(bag.subList(c * ChromaSortEngine.CAPACITY, (c + 1) * ChromaSortEngine.CAPACITY).toList())
        repeat(EMPTY_TUBES) { tubes.add(emptyList()) }
        return GameState(tubes)
    }
}
