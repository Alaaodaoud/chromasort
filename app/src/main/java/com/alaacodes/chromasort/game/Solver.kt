package com.alaacodes.chromasort.game

import java.util.PriorityQueue

/**
 * Smart solver for the tube sort puzzle.
 *
 * Weighted A* search (weight 1.6) over canonical states (tubes sorted, so permutations of
 * tubes are the same state), with a heuristic = number of color-group boundaries.
 * Returns a near-optimal list of moves from the given state to a solved state, or null
 * if unsolvable or the node budget is exhausted.
 */
object Solver {

    class Result(val moves: List<Move>?, val nodesExpanded: Int, val exhausted: Boolean)

    fun solve(start: GameState, maxNodes: Int = 300_000): List<Move>? = solveDetailed(start, maxNodes).moves

    fun isSolvable(start: GameState, maxNodes: Int = 300_000): Boolean = solve(start, maxNodes) != null

    private class Node(val tubes: Array<IntArray>, val parent: Node?, val move: Move?, val g: Int, val f: Double)

    fun canonicalKey(tubes: Array<IntArray>): String {
        val parts = Array(tubes.size) { i ->
            val t = tubes[i]
            val sb = StringBuilder(t.size)
            for (c in t) sb.append(('a' + c))
            sb.toString()
        }
        parts.sort()
        return parts.joinToString("|")
    }

    /** Heuristic: for each tube, number of positions where color differs from the one below. */
    fun heuristic(tubes: Array<IntArray>): Int {
        var h = 0
        for (t in tubes) for (i in 1 until t.size) if (t[i] != t[i - 1]) h++
        return h
    }

    private fun solved(tubes: Array<IntArray>, cap: Int): Boolean = tubes.all { t ->
        t.isEmpty() || (t.size == cap && t.all { it == t[0] })
    }

    fun solveDetailed(start: GameState, maxNodes: Int = 300_000): Result {
        val cap = start.capacity
        val startTubes = Array(start.tubes.size) { i -> start.tubes[i].toIntArray() }
        if (solved(startTubes, cap)) return Result(emptyList(), 0, false)

        val open = PriorityQueue<Node>(compareBy<Node> { it.f }.thenBy { -it.g })
        val best = HashMap<String, Int>()
        open.add(Node(startTubes, null, null, 0, 1.6 * heuristic(startTubes)))
        best[canonicalKey(startTubes)] = 0
        var expanded = 0

        while (open.isNotEmpty()) {
            val node = open.poll()
            val key = canonicalKey(node.tubes)
            if ((best[key] ?: Int.MAX_VALUE) < node.g) continue
            if (solved(node.tubes, cap)) {
                val path = ArrayList<Move>()
                var n: Node? = node
                while (n?.move != null) { path.add(n.move!!); n = n.parent }
                path.reverse()
                return Result(path, expanded, false)
            }
            expanded++
            if (expanded > maxNodes) return Result(null, expanded, true)

            val tubes = node.tubes
            var emptyTargetUsed = false
            for (f in tubes.indices) {
                val a = tubes[f]
                if (a.isEmpty()) continue
                val color = a[a.size - 1]
                var run = 1
                while (run < a.size && a[a.size - 1 - run] == color) run++
                val uniform = run == a.size
                // Completed tube: never move out of it.
                if (uniform && a.size == cap) continue
                emptyTargetUsed = false
                for (t in tubes.indices) {
                    if (t == f) continue
                    val b = tubes[t]
                    if (b.size >= cap) continue
                    if (b.isEmpty()) {
                        if (uniform) continue
                        if (emptyTargetUsed) continue
                        emptyTargetUsed = true
                    } else if (b[b.size - 1] != color) continue
                    val n = minOf(run, cap - b.size)
                    val nt = Array(tubes.size) { i -> tubes[i] }
                    nt[f] = a.copyOf(a.size - n)
                    nt[t] = IntArray(b.size + n).also { arr ->
                        System.arraycopy(b, 0, arr, 0, b.size)
                        for (k in 0 until n) arr[b.size + k] = color
                    }
                    val g = node.g + 1
                    val k = canonicalKey(nt)
                    val prev = best[k]
                    if (prev != null && prev <= g) continue
                    best[k] = g
                    open.add(Node(nt, node, Move(f, t, n, color), g, g + 1.6 * heuristic(nt)))
                }
            }
        }
        return Result(null, expanded, false)
    }

    /**
     * Replays [path] from [start] and checks every move is legal and the final state is solved.
     * The solver works on canonical tube order, so tube indices are translated by matching content.
     */
    fun verify(start: GameState, path: List<Move>): Boolean {
        var s = start
        for (m in path) {
            val r = ChromaSortEngine.applyPour(s, m.from, m.to) ?: return false
            s = r.state
        }
        return ChromaSortEngine.isSolved(s)
    }
}
