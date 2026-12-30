package com.alaacodes.chromasort

import com.alaacodes.chromasort.game.*
import org.junit.Assert.*
import org.junit.Test

class ChromaSortTest {
    private fun st(vararg tubes: List<Int>) = GameState(tubes.map { it.toList() })
    private fun e(s: GameState, par: Int = 5) = ChromaSortEngine(s, par)

    // ------------------------------------------------------------- rules
    @Test fun pourOntoSameColor() {
        val s = st(listOf(1, 0), listOf(0), listOf())
        val r = ChromaSortEngine.applyPour(s, 0, 1)!!
        assertEquals(listOf(1), r.state.tubes[0]); assertEquals(listOf(0, 0), r.state.tubes[1])
        assertEquals(1, r.move.count)
    }

    @Test fun pourAllContiguousTopSegments() {
        val s = st(listOf(1, 0, 0), listOf(0), listOf())
        val r = ChromaSortEngine.applyPour(s, 0, 1)!!
        assertEquals(2, r.move.count); assertEquals(listOf(1), r.state.tubes[0])
    }

    @Test fun pourLimitedBySpace() {
        val s = st(listOf(0, 0, 0), listOf(2, 0, 0), listOf())
        val r = ChromaSortEngine.applyPour(s, 0, 1)!!
        assertEquals(1, r.move.count); assertEquals(4, r.state.tubes[1].size)
    }

    @Test fun pourIntoEmptyAllowedForMixedSource() {
        val s = st(listOf(1, 0, 0), listOf())
        assertTrue(ChromaSortEngine.canPour(s, 0, 1))
        assertEquals(2, ChromaSortEngine.pourAmount(s, 0, 1))
    }

    @Test fun uniformTubeIntoEmptyRejected() {
        val s = st(listOf(0, 0), listOf())
        assertFalse(ChromaSortEngine.canPour(s, 0, 1))
    }

    @Test fun differentTopColorRejected() {
        assertFalse(ChromaSortEngine.canPour(st(listOf(0), listOf(1)), 0, 1))
    }

    @Test fun fullDestinationRejected() {
        assertFalse(ChromaSortEngine.canPour(st(listOf(0), listOf(1, 0, 0, 0)), 0, 1))
    }

    @Test fun emptySourceAndSameTubeRejected() {
        val s = st(listOf(), listOf(0))
        assertFalse(ChromaSortEngine.canPour(s, 0, 1))
        assertFalse(ChromaSortEngine.canPour(s, 1, 1))
        assertFalse(ChromaSortEngine.canPour(s, 5, 1))
    }

    @Test fun invalidPourDoesNotChangeEngine() {
        val g = e(st(listOf(0), listOf(1)))
        assertNull(g.pour(0, 1)); assertEquals(0, g.moves); assertFalse(g.canUndo)
    }

    @Test fun immutabilityOfStates() {
        val s = st(listOf(1, 0), listOf(0))
        ChromaSortEngine.applyPour(s, 0, 1)
        assertEquals(listOf(1, 0), s.tubes[0])
    }

    // ------------------------------------------------------------- win
    @Test fun winDetection() {
        assertTrue(ChromaSortEngine.isSolved(st(listOf(0, 0, 0, 0), listOf(1, 1, 1, 1), listOf())))
        assertFalse(ChromaSortEngine.isSolved(st(listOf(0, 0, 0), listOf(1, 1, 1, 1, ), listOf(0))))
        assertFalse(ChromaSortEngine.isSolved(st(listOf(0, 0, 1, 1), listOf())))
        assertTrue(ChromaSortEngine.isTubeComplete(listOf(2, 2, 2, 2)))
        assertFalse(ChromaSortEngine.isTubeComplete(listOf(2, 2, 2)))
    }

    @Test fun engineReportsWinAndStars() {
        val g = e(st(listOf(1, 0), listOf(0, 0, 0), listOf(1, 1, 1), listOf()), par = 2)
        assertFalse(g.isWon)
        assertNotNull(g.pour(0, 1)); assertFalse(g.isWon)
        assertNotNull(g.pour(0, 2)); assertTrue(g.isWon)
        assertEquals(2, g.moves); assertEquals(3, g.stars)
        assertNull(g.pour(2, 0))
    }

    // ------------------------------------------------------------- stars
    @Test fun starRatingThresholds() {
        assertEquals(3, ChromaSortEngine.stars(10, 10))
        assertEquals(3, ChromaSortEngine.stars(4, 10))
        assertEquals(2, ChromaSortEngine.stars(11, 10))
        assertEquals(2, ChromaSortEngine.stars(14, 10))
        assertEquals(1, ChromaSortEngine.stars(15, 10))
        assertEquals(0, ChromaSortEngine.stars(3, 10, solved = false))
        assertEquals(7, ChromaSortEngine.twoStarLimit(5))
    }

    // ------------------------------------------------------------- undo
    @Test fun undoRestoresPreviousState() {
        val g = e(st(listOf(1, 0), listOf(0), listOf()))
        val before = g.state
        g.pour(0, 1)
        assertTrue(g.canUndo); assertEquals(1, g.moves)
        assertTrue(g.undo())
        assertEquals(before, g.state); assertEquals(0, g.moves); assertFalse(g.canUndo)
        assertFalse(g.undo())
    }

    @Test fun multipleUndosWalkBackInOrder() {
        val g = e(st(listOf(1, 0, 0), listOf(), listOf(2, 1), listOf(2)))
        val s0 = g.state
        g.pour(0, 1); val s1 = g.state
        g.pour(2, 0); 
        g.undo(); assertEquals(s1, g.state)
        g.undo(); assertEquals(s0, g.state)
    }

    @Test fun undoAfterExtraTubeRemovesTubeAndKeepsHistory() {
        val g = e(st(listOf(1, 0), listOf(0), listOf()))
        g.pour(0, 1)
        assertTrue(g.addExtraTube())
        assertEquals(4, g.state.tubeCount)
        g.undo()
        assertEquals(3, g.state.tubeCount); assertEquals(0, g.extraTubesAdded); assertEquals(1, g.moves)
        assertEquals(1, g.moveHistory.size)
    }

    // ------------------------------------------------------------- extra tube
    @Test fun extraTubeOncePerLevel() {
        val g = e(st(listOf(1, 0), listOf(0), listOf()))
        assertTrue(g.canAddExtraTube)
        assertTrue(g.addExtraTube())
        assertTrue(g.state.tubes.last().isEmpty())
        assertFalse(g.canAddExtraTube)
        assertFalse(g.addExtraTube())
        assertEquals(4, g.state.tubeCount)
    }

    @Test fun restartResetsExtraTubeAndMoves() {
        val init = st(listOf(1, 0), listOf(0), listOf())
        val g = e(init)
        g.pour(0, 1); g.addExtraTube()
        g.restart()
        assertEquals(init, g.state); assertEquals(0, g.moves); assertTrue(g.canAddExtraTube); assertFalse(g.canUndo)
    }

    // ------------------------------------------------------------- hint / solver
    @Test fun solverSolvesSmallPuzzle() {
        val s = st(listOf(1, 0, 1, 0), listOf(0, 1, 0, 1), listOf(), listOf())
        val path = Solver.solve(s)
        assertNotNull(path); assertTrue(path!!.isNotEmpty())
        assertTrue(Solver.verify(s, path))
    }

    @Test fun solverReturnsEmptyForSolved() {
        assertEquals(0, Solver.solve(st(listOf(0, 0, 0, 0), listOf()))!!.size)
    }

    @Test fun solverDetectsUnsolvable() {
        // 2 tubes, no empty: impossible to separate
        val s = st(listOf(0, 1, 0, 1), listOf(1, 0, 1, 0))
        assertNull(Solver.solve(s))
    }

    @Test fun hintReturnsLegalMoveThatLeadsToSolution() {
        val lvl = LevelGenerator.level(40)
        val g = ChromaSortEngine(lvl.state, lvl.par)
        val h = g.hint()
        assertNotNull(h)
        assertTrue(ChromaSortEngine.canPour(g.state, h!!.from, h.to))
        assertEquals(1, g.hintsUsed)
        assertEquals(0, g.moves) // hint does not play the move
    }

    @Test fun followingHintsSolvesLevel() {
        val lvl = LevelGenerator.level(75)
        val g = ChromaSortEngine(lvl.state, lvl.par)
        var guard = 0
        while (!g.isWon && guard++ < 300) {
            val h = g.hint() ?: break
            assertNotNull(g.pour(h.from, h.to))
        }
        assertTrue(g.isWon)
    }

    @Test fun hintNullWhenWon() {
        val g = e(st(listOf(0, 0, 0, 0), listOf()))
        assertNull(g.hint())
    }

    // ------------------------------------------------------------- generator
    @Test fun all120LevelsAreValidAndSolvable() {
        for (n in 1..LevelGenerator.LEVEL_COUNT) {
            val l = LevelGenerator.level(n)
            val colors = l.colors
            assertEquals("tubes level $n", colors + 2, l.state.tubeCount)
            for (c in 0 until colors) assertEquals("color count $c level $n", 4, l.state.tubes.sumOf { t -> t.count { it == c } })
            assertTrue(l.state.tubes.all { it.size <= 4 })
            assertFalse("already solved $n", ChromaSortEngine.isSolved(l.state))
            assertTrue("unsolvable $n", Solver.verify(l.state, l.solution))
            assertTrue(l.par >= colors)
            assertEquals(l.solution.size.coerceAtLeast(colors), l.par)
        }
    }

    @Test fun difficultyTiers() {
        assertEquals(Difficulty.EASY, LevelGenerator.difficultyFor(1))
        assertEquals(Difficulty.EASY, LevelGenerator.difficultyFor(30))
        assertEquals(Difficulty.MEDIUM, LevelGenerator.difficultyFor(31))
        assertEquals(Difficulty.HARD, LevelGenerator.difficultyFor(61))
        assertEquals(Difficulty.EXPERT, LevelGenerator.difficultyFor(91))
        assertEquals(Difficulty.EXPERT, LevelGenerator.difficultyFor(120))
        for (n in 1..120) {
            val c = LevelGenerator.colorsFor(n); val d = LevelGenerator.difficultyFor(n)
            assertTrue("level $n colors $c", c in d.minColors..d.maxColors)
        }
        assertEquals(3, LevelGenerator.colorsFor(1)); assertEquals(4, LevelGenerator.colorsFor(20))
        assertEquals(10, LevelGenerator.colorsFor(120))
    }

    @Test fun levelGenerationIsDeterministic() {
        for (n in listOf(1, 17, 45, 88, 119)) {
            assertEquals(LevelGenerator.level(n).state, LevelGenerator.level(n).state)
            assertEquals(LevelGenerator.level(n).par, LevelGenerator.level(n).par)
        }
        assertNotEquals(LevelGenerator.level(5).state, LevelGenerator.level(6).state)
    }

    @Test fun levelsBeyond120StillGenerate() {
        val l = LevelGenerator.level(135)
        assertTrue(Solver.verify(l.state, l.solution))
    }

    // ------------------------------------------------------------- daily
    @Test fun dailyChallengeDeterministicPerDate() {
        val a = LevelGenerator.daily("2026-12-22")
        val b = LevelGenerator.daily("2026-12-22")
        assertEquals(a.state, b.state)
        assertNotEquals(a.state, LevelGenerator.daily("2026-12-23").state)
        assertEquals("daily:2026-12-22", a.key)
        assertTrue(Solver.verify(a.state, a.solution))
    }

    @Test fun dailyDatesSolvableAndValidated() {
        for (d in listOf("2026-01-01", "2026-02-28", "2026-06-15", "2026-12-31", "2027-03-01")) {
            val l = LevelGenerator.daily(d)
            assertEquals(7, l.colors)
            assertTrue(Solver.verify(l.state, l.solution))
        }
        assertTrue(LevelGenerator.isValidDateKey("2026-12-22"))
        assertFalse(LevelGenerator.isValidDateKey("22-12-2026"))
    }

    // ------------------------------------------------------------- persistence / stats
    @Test fun statsDefaultsAndProgress() {
        val r = StatsRepository(MemoryStore())
        assertEquals(1, r.highestUnlocked); assertTrue(r.isUnlocked(1)); assertFalse(r.isUnlocked(2))
        assertTrue(r.soundEnabled); assertTrue(r.hapticsEnabled); assertEquals(3, r.freeHints)
        assertTrue(r.recordLevelComplete(1, 12, 2))
        assertEquals(2, r.highestUnlocked); assertEquals(12, r.bestMoves(1)); assertEquals(2, r.stars(1))
        assertEquals(1, r.totalSolved)
        assertFalse(r.recordLevelComplete(1, 15, 1)) // replay worse: keep best
        assertEquals(12, r.bestMoves(1)); assertEquals(2, r.stars(1)); assertEquals(1, r.totalSolved)
        r.recordLevelComplete(1, 9, 3)
        assertEquals(9, r.bestMoves(1)); assertEquals(3, r.stars(1)); assertEquals(3, r.totalStars)
    }

    @Test fun settingsPersistTogglesAndLanguage() {
        val m = MemoryStore()
        val r = StatsRepository(m)
        r.soundEnabled = false; r.hapticsEnabled = false; r.language = "ar"; r.freeHints = 5
        val r2 = StatsRepository(m)
        assertFalse(r2.soundEnabled); assertFalse(r2.hapticsEnabled); assertEquals("ar", r2.language); assertEquals(5, r2.freeHints)
    }

    @Test fun dailyStreakLogic() {
        val r = StatsRepository(MemoryStore())
        assertEquals(0, r.currentDailyStreak("2026-12-22"))
        assertTrue(r.recordDailyComplete("2026-12-20", 20, 3))
        assertFalse(r.recordDailyComplete("2026-12-20", 25, 1))
        assertEquals(1, r.currentDailyStreak("2026-12-20"))
        r.recordDailyComplete("2026-12-21", 18, 2)
        r.recordDailyComplete("2026-12-22", 18, 2)
        assertEquals(3, r.currentDailyStreak("2026-12-22"))
        assertEquals(3, r.currentDailyStreak("2026-12-23"))
        assertEquals(0, r.currentDailyStreak("2026-12-24")) // missed a day
        r.recordDailyComplete("2026-12-25", 10, 3)
        assertEquals(1, r.currentDailyStreak("2026-12-25"))
        assertEquals(3, r.bestDailyStreak)
        assertEquals(4, r.dailyTotalDone)
        assertEquals(18, r.dailyBestMoves("2026-12-21"))
        assertEquals("2026-02-28", StatsRepository.previousDay("2026-03-01"))
        assertEquals("2025-12-31", StatsRepository.previousDay("2026-01-01"))
    }

    @Test fun stateEncodingRoundTripAndSavedGame() {
        val s = LevelGenerator.level(33).state
        assertEquals(s, Codec.decode(Codec.encode(s)))
        val r = StatsRepository(MemoryStore())
        assertNull(r.loadGame())
        r.saveGame("level:33", Codec.encode(s), 4, 1, 20, Codec.encode(s))
        val g = r.loadGame()!!
        assertEquals("level:33", g.key); assertEquals(4, g.moves); assertEquals(1, g.extra)
        r.clearGame(); assertNull(r.loadGame())
    }

    @Test fun restoreKeepsExtraTubeFlag() {
        val lvl = LevelGenerator.level(3)
        val g = ChromaSortEngine(lvl.state, lvl.par)
        g.addExtraTube()
        val saved = g.state
        val g2 = ChromaSortEngine(lvl.state, lvl.par)
        g2.restore(saved, 0, 1)
        assertEquals(saved, g2.state); assertFalse(g2.canAddExtraTube)
    }

    @Test fun adInterstitialPolicyEveryThreeLevelsNeverMidMove() {
        val c = com.alaacodes.chromasort.ads.AdConfig
        assertFalse(c.shouldShowInterstitial(1, false))
        assertFalse(c.shouldShowInterstitial(2, false))
        assertTrue(c.shouldShowInterstitial(3, false))
        assertTrue(c.shouldShowInterstitial(6, false))
        assertFalse(c.shouldShowInterstitial(3, true))
        assertFalse(c.shouldShowInterstitial(0, false))
        assertTrue(c.isValidAppId(c.TEST_APP_ID)); assertTrue(c.isValidAdUnitId(c.TEST_REWARDED_ID))
    }
}
