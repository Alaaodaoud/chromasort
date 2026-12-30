package com.alaacodes.chromasort.game

/**
 * Pure-Kotlin Color Tube Sort engine (no Android dependencies, fully unit-testable).
 *
 * Tubes are lists of color ids ordered bottom -> top. Each tube holds at most [capacity] segments.
 * A state is immutable: every action returns a new [GameState].
 */
data class Move(val from: Int, val to: Int, val count: Int, val color: Int)

data class GameState(
    val tubes: List<List<Int>>,
    val capacity: Int = ChromaSortEngine.CAPACITY,
) {
    val tubeCount: Int get() = tubes.size
}

/** Result of a pour attempt. */
data class PourResult(val state: GameState, val move: Move)

class ChromaSortEngine(
    initial: GameState,
    val par: Int,
    /** Identifies the level (level number, or "daily:YYYY-MM-DD") for persistence. */
    val levelKey: String = "",
) {
    companion object {
        const val CAPACITY = 4

        fun topRun(tube: List<Int>): Int {
            if (tube.isEmpty()) return 0
            val c = tube.last()
            var n = 0
            for (i in tube.indices.reversed()) {
                if (tube[i] == c) n++ else break
            }
            return n
        }

        fun isTubeComplete(tube: List<Int>, capacity: Int = CAPACITY): Boolean =
            tube.size == capacity && tube.all { it == tube[0] }

        fun isSolved(state: GameState): Boolean = state.tubes.all { t ->
            t.isEmpty() || isTubeComplete(t, state.capacity)
        }

        /** Number of segments that would move from [from] to [to]; 0 if the pour is illegal. */
        fun pourAmount(state: GameState, from: Int, to: Int): Int {
            if (from == to) return 0
            if (from !in state.tubes.indices || to !in state.tubes.indices) return 0
            val a = state.tubes[from]
            val b = state.tubes[to]
            if (a.isEmpty()) return 0
            if (b.size >= state.capacity) return 0
            if (b.isNotEmpty() && b.last() != a.last()) return 0
            // Pouring a uniform tube into an empty tube only relabels tubes: disallow as pointless.
            if (b.isEmpty() && topRun(a) == a.size) return 0
            return minOf(topRun(a), state.capacity - b.size)
        }

        fun canPour(state: GameState, from: Int, to: Int): Boolean = pourAmount(state, from, to) > 0

        /** Applies a pour without bookkeeping; returns null if illegal. */
        fun applyPour(state: GameState, from: Int, to: Int): PourResult? {
            val n = pourAmount(state, from, to)
            if (n == 0) return null
            val a = state.tubes[from]
            val color = a.last()
            val newTubes = state.tubes.mapIndexed { i, t ->
                when (i) {
                    from -> t.dropLast(n)
                    to -> t + List(n) { color }
                    else -> t
                }
            }
            return PourResult(state.copy(tubes = newTubes), Move(from, to, n, color))
        }

        fun legalMoves(state: GameState): List<Pair<Int, Int>> {
            val out = ArrayList<Pair<Int, Int>>()
            for (f in state.tubes.indices) for (t in state.tubes.indices) {
                if (canPour(state, f, t)) out.add(f to t)
            }
            return out
        }

        /** Stars: 3 if solved within par, 2 if within par + 40%, otherwise 1. Unsolved = 0. */
        fun stars(moves: Int, par: Int, solved: Boolean = true): Int {
            if (!solved) return 0
            if (moves <= par) return 3
            if (moves <= twoStarLimit(par)) return 2
            return 1
        }

        fun twoStarLimit(par: Int): Int = par + maxOf(2, Math.ceil(par * 0.4).toInt())

        /** True if adding an extra tube is allowed in this state. */
        const val MAX_EXTRA_TUBES = 1
    }

    val initialState: GameState = initial
    var state: GameState = initial
        private set
    var moves: Int = 0
        private set
    var extraTubesAdded: Int = 0
        private set
    var hintsUsed: Int = 0
        private set

    private data class Snapshot(val state: GameState, val moves: Int, val extra: Int)
    private val undoStack = ArrayDeque<Snapshot>()
    private val history = ArrayList<Move>()
    private val undoKinds = ArrayDeque<Boolean>() // true = pour, false = extra tube

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val undoDepth: Int get() = undoStack.size
    val moveHistory: List<Move> get() = history.toList()
    val isWon: Boolean get() = isSolved(state)
    val canAddExtraTube: Boolean get() = extraTubesAdded < MAX_EXTRA_TUBES && !isWon
    val stars: Int get() = stars(moves, par, isWon)

    /** Pours if legal. Returns the performed move or null. */
    fun pour(from: Int, to: Int): Move? {
        if (isWon) return null
        val r = applyPour(state, from, to) ?: return null
        undoStack.addLast(Snapshot(state, moves, extraTubesAdded))
        undoKinds.addLast(true)
        state = r.state
        moves++
        history.add(r.move)
        return r.move
    }

    fun undo(): Boolean {
        val s = undoStack.removeLastOrNull() ?: return false
        state = s.state
        moves = s.moves
        extraTubesAdded = s.extra
        val wasPour = undoKinds.removeLastOrNull() ?: true
        if (wasPour && history.isNotEmpty()) history.removeAt(history.size - 1)
        return true
    }

    /** Adds one empty tube (once per level). Returns true if added. */
    fun addExtraTube(): Boolean {
        if (!canAddExtraTube) return false
        undoStack.addLast(Snapshot(state, moves, extraTubesAdded))
        undoKinds.addLast(false)
        state = state.copy(tubes = state.tubes + listOf(emptyList()))
        extraTubesAdded++
        return true
    }

    fun restart() {
        state = initialState
        moves = 0
        extraTubesAdded = 0
        hintsUsed = 0
        undoStack.clear()
        undoKinds.clear()
        history.clear()
    }

    /** Smart hint: a good valid next move from the current state, or null if none / unsolvable. */
    fun hint(): Move? {
        if (isWon) return null
        val path = Solver.solve(state) ?: return null
        val mv = path.firstOrNull() ?: return null
        hintsUsed++
        return mv
    }

    /** Restores a previously saved in-progress game (used after process death / relaunch). */
    fun restore(saved: GameState, savedMoves: Int, savedExtra: Int) {
        state = saved
        moves = savedMoves
        extraTubesAdded = savedExtra
        undoStack.clear()
        undoKinds.clear()
        history.clear()
    }

    fun encodeState(): String = Codec.encode(state)
}

object Codec {
        fun encode(s: GameState): String = s.tubes.joinToString("|") { t -> t.joinToString(",") }

        fun decode(text: String, capacity: Int = ChromaSortEngine.CAPACITY): GameState {
            if (text.isEmpty()) return GameState(emptyList(), capacity)
            return GameState(text.split("|").map { part ->
                if (part.isEmpty()) emptyList() else part.split(",").map { it.toInt() }
            }, capacity)
        }
}
