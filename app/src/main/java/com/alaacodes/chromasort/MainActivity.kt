package com.alaacodes.chromasort

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.alaacodes.chromasort.ads.AdsManager
import com.alaacodes.chromasort.game.ChromaSortEngine
import com.alaacodes.chromasort.game.Codec
import com.alaacodes.chromasort.game.Difficulty
import com.alaacodes.chromasort.game.GameState
import com.alaacodes.chromasort.game.LevelGenerator
import com.alaacodes.chromasort.game.Move
import com.alaacodes.chromasort.game.StatsRepository
import com.alaacodes.chromasort.ui.TubeBoardView
import java.util.Locale

class MainActivity : AppCompatActivity(), TubeBoardView.Listener {

    companion object {
        const val BG = 0xFF07060F.toInt()
        const val CARD = 0xFF13112A.toInt()
        const val CARD_BORDER = 0xFF2A2550.toInt()
        const val PURPLE = 0xFFA855F7.toInt()
        const val PINK = 0xFFF472B6.toInt()
        const val CYAN = 0xFF22D3EE.toInt()
        const val LIME = 0xFFA3E635.toInt()
        const val AMBER = 0xFFFBBF24.toInt()
        const val TEXT = 0xFFF8FAFC.toInt()
        const val MUTED = 0xFF9A94C0.toInt()
    }

    private lateinit var stats: StatsRepository
    private lateinit var ads: AdsManager
    private lateinit var sfx: SoundFx
    private lateinit var engine: ChromaSortEngine

    private var currentLevel = 1
    private var isDaily = false
    private var dailyKey = ""
    private var difficulty = Difficulty.EASY
    private var selected = -1
    private var busy = false
    private var winShown = false

    private lateinit var board: TubeBoardView
    private lateinit var badge: TextView
    private lateinit var movesLabel: TextView
    private lateinit var diffPill: TextView
    private lateinit var parLabel: TextView
    private lateinit var soundBtn: TextView
    private lateinit var hintBtn: LinearLayout
    private lateinit var hintSub: TextView
    private lateinit var tubeBtn: LinearLayout
    private lateinit var undoBtn: LinearLayout
    private var winDialog: AlertDialog? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun dpf(v: Float) = v * resources.displayMetrics.density
    private fun today() = StatsRepository.dateKey(System.currentTimeMillis())

    // ------------------------------------------------------------------ locale

    override fun attachBaseContext(newBase: Context) {
        val lang = try {
            newBase.getSharedPreferences(StatsRepository.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(StatsRepository.KEY_LANGUAGE, null)
                ?: if (Locale.getDefault().language == "ar") "ar" else "en"
        } catch (t: Throwable) { "en" }
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        stats = statsFor(this)
        sfx = SoundFx(this)
        ads = AdsManager(this)

        currentLevel = savedInstanceState?.getInt("level", -1) ?: -1
        isDaily = savedInstanceState?.getBoolean("daily", false) ?: false
        loadGame(restore = true, savedInstance = savedInstanceState)

        buildRoot()
        ads.start()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("level", currentLevel)
        outState.putBoolean("daily", isDaily)
    }

    override fun onResume() { super.onResume(); ads.onResume() }
    override fun onPause() {
        ads.onPause()
        persistGame()
        super.onPause()
    }
    override fun onDestroy() {
        ads.onDestroy()
        sfx.release()
        winDialog?.dismiss()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ game loading

    private fun loadGame(restore: Boolean, savedInstance: Bundle? = null) {
        if (restore && savedInstance == null) {
            val saved = stats.loadGame()
            if (saved != null) {
                try {
                    val initial = Codec.decode(saved.initial)
                    val st = Codec.decode(saved.state)
                    if (saved.key.startsWith("daily:")) {
                        val dk = saved.key.removePrefix("daily:")
                        if (dk == today()) {
                            isDaily = true; dailyKey = dk
                            val lvl = LevelGenerator.daily(dk)
                            difficulty = lvl.difficulty
                            engine = ChromaSortEngine(initial, saved.par, saved.key)
                            engine.restore(st, saved.moves, saved.extra)
                            if (!engine.isWon) return
                        }
                    } else if (saved.key.startsWith("level:")) {
                        val n = saved.key.removePrefix("level:").toInt()
                        if (stats.isUnlocked(n)) {
                            isDaily = false; currentLevel = n
                            difficulty = LevelGenerator.difficultyFor(n)
                            engine = ChromaSortEngine(initial, saved.par, saved.key)
                            engine.restore(st, saved.moves, saved.extra)
                            if (!engine.isWon) return
                        }
                    }
                } catch (_: Throwable) { }
            }
        }
        if (isDaily) startDaily(fresh = true) else {
            if (currentLevel < 1) currentLevel = stats.highestUnlocked
            startLevel(currentLevel)
        }
    }

    private fun startLevel(n: Int) {
        val level = n.coerceIn(1, LevelGenerator.LEVEL_COUNT)
        currentLevel = level
        isDaily = false
        val lvl = LevelGenerator.level(level)
        difficulty = lvl.difficulty
        engine = ChromaSortEngine(lvl.state, lvl.par, lvl.key)
        resetUiState()
    }

    private fun startDaily(fresh: Boolean) {
        isDaily = true
        dailyKey = today()
        val lvl = LevelGenerator.daily(dailyKey)
        difficulty = lvl.difficulty
        engine = ChromaSortEngine(lvl.state, lvl.par, lvl.key)
        resetUiState()
    }

    private fun resetUiState() {
        selected = -1; busy = false; winShown = false
        if (::board.isInitialized) {
            board.setState(engine.state)
            board.setSelected(-1)
            board.clearHint()
            refreshHud()
        }
        persistGame()
    }

    private fun persistGame() {
        if (!::engine.isInitialized) return
        if (engine.isWon) { stats.clearGame(); return }
        stats.saveGame(engine.levelKey, engine.encodeState(), engine.moves, engine.extraTubesAdded, engine.par,
            Codec.encode(engine.initialState))
    }

    // ------------------------------------------------------------------ UI helpers

    private fun rounded(color: Int, radiusDp: Float, stroke: Int? = null, strokeDp: Float = 1.5f) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dpf(radiusDp)
            if (stroke != null) setStroke(dpf(strokeDp).toInt().coerceAtLeast(1), stroke)
        }

    private fun tv(text: CharSequence, sizeSp: Float, color: Int = TEXT, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        includeFontPadding = false
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun click(sound: SoundFx.Sfx = SoundFx.Sfx.TAP) {
        sfx.play(sound, stats.soundEnabled)
        sfx.haptic(stats.hapticsEnabled)
    }

    // ------------------------------------------------------------------ root layout

    private fun buildRoot() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        // ---- top HUD row 1: badge, difficulty, language, sound
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(4))
        }
        badge = tv("", 18f, TEXT, true).apply {
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = rounded(0x33A855F7, 16f, PURPLE)
        }
        diffPill = tv("", 13f, BG, true).apply {
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        val langBtn = tv(getString(R.string.lang_toggle), 14f, CYAN, true).apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(0x2222D3EE, 16f, CYAN)
            setOnClickListener { switchLanguage() }
        }
        soundBtn = tv("", 18f, TEXT).apply {
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = rounded(CARD, 16f, CARD_BORDER)
            setOnClickListener {
                stats.soundEnabled = !stats.soundEnabled
                click()
                refreshHud()
            }
        }
        row1.addView(badge)
        row1.addView(diffPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        row1.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        row1.addView(langBtn)
        row1.addView(soundBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        root.addView(row1)

        // ---- row 2: moves, par, levels, daily
        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(4), dp(14), dp(6))
        }
        movesLabel = tv("", 15f, TEXT, true)
        parLabel = tv("", 13f, MUTED)
        val levelsBtn = tv("▦  " + getString(R.string.levels), 14f, TEXT, true).apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(CARD, 16f, CARD_BORDER)
            setOnClickListener { click(); showLevelsDialog() }
        }
        val dailyBtn = tv("☀  " + getString(R.string.daily), 14f, AMBER, true).apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(0x22FBBF24, 16f, AMBER)
            setOnClickListener { click(); showDailyDialog() }
        }
        row2.addView(movesLabel)
        row2.addView(parLabel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(10) })
        row2.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        row2.addView(levelsBtn)
        row2.addView(dailyBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        root.addView(row2)

        // ---- board
        board = TubeBoardView(this).apply { listener = this@MainActivity }
        root.addView(board, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---- bottom action bar
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(8))
        }
        undoBtn = actionButton("↶", getString(R.string.undo), CYAN) { onUndo() }
        hintBtn = actionButton("✦", getString(R.string.hint), AMBER) { onHint() }
        hintSub = (hintBtn.getChildAt(2) as TextView)
        tubeBtn = actionButton("＋", getString(R.string.extra_tube), LIME) { onExtraTube() }
        val restartBtn = actionButton("⟳", getString(R.string.restart), PINK) { restartLevel() }
        for (b in listOf(undoBtn, hintBtn, tubeBtn, restartBtn)) {
            actions.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(5); marginEnd = dp(5)
            })
        }
        root.addView(actions)

        // ---- banner
        val banner = FrameLayout(this).apply { setBackgroundColor(0xFF0B0A18.toInt()) }
        root.addView(banner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        setContentView(root)
        ads.attachBanner(banner)

        board.setState(engine.state)
        refreshHud()
        if (engine.isWon) board.post { onLevelWon() }
    }

    private fun actionButton(icon: String, label: String, accent: Int, onClick: () -> Unit): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(8), dp(4), dp(8))
            background = rounded(CARD, 18f, CARD_BORDER)
            isClickable = true
            setOnClickListener { onClick() }
        }
        box.addView(tv(icon, 22f, accent, true).apply { gravity = Gravity.CENTER })
        box.addView(tv(label, 13f, TEXT, true).apply { gravity = Gravity.CENTER })
        box.addView(tv("", 10f, MUTED).apply { gravity = Gravity.CENTER })
        return box
    }

    private fun refreshHud() {
        if (!::badge.isInitialized) return
        badge.text = if (isDaily) "☀ " + getString(R.string.daily_badge) else getString(R.string.level_n, currentLevel)
        val (name, color) = when (difficulty) {
            Difficulty.EASY -> getString(R.string.diff_easy) to LIME
            Difficulty.MEDIUM -> getString(R.string.diff_medium) to CYAN
            Difficulty.HARD -> getString(R.string.diff_hard) to AMBER
            Difficulty.EXPERT -> getString(R.string.diff_expert) to PINK
        }
        diffPill.text = name
        diffPill.background = rounded(color, 14f)
        movesLabel.text = getString(R.string.moves_n, engine.moves)
        val best = if (isDaily) stats.dailyBestMoves(dailyKey) else stats.bestMoves(currentLevel)
        parLabel.text = getString(R.string.par_n, engine.par) + if (best > 0) "  ·  " + getString(R.string.best_n, best) else ""
        soundBtn.text = if (stats.soundEnabled) "🔊" else "🔇"
        soundBtn.contentDescription = getString(if (stats.soundEnabled) R.string.sound_on else R.string.sound_off)
        hintSub.text = if (stats.freeHints > 0) getString(R.string.free_hints_n, stats.freeHints) else "▶ AD"
        (tubeBtn.getChildAt(2) as TextView).text = if (engine.extraTubesAdded > 0) "✓" else "▶ AD"
        undoBtn.alpha = if (engine.canUndo) 1f else 0.5f
        tubeBtn.alpha = if (engine.canAddExtraTube) 1f else 0.5f
    }

    private fun switchLanguage() {
        click()
        val next = if (currentLang() == "ar") "en" else "ar"
        stats.language = next
        persistGame()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(next))
        recreate()
    }

    private fun currentLang(): String = stats.language ?: if (Locale.getDefault().language == "ar") "ar" else
        (resources.configuration.locales.get(0).language.let { if (it == "ar") "ar" else "en" })

    // ------------------------------------------------------------------ board interaction

    override fun onTubeTapped(index: Int) {
        if (busy || engine.isWon || board.isAnimating) return
        board.clearHint()
        if (selected == -1) {
            if (engine.state.tubes[index].isEmpty()) { click(SoundFx.Sfx.INVALID); return }
            selected = index
            board.setSelected(index)
            click(SoundFx.Sfx.SELECT)
            return
        }
        if (selected == index) {
            selected = -1
            board.setSelected(-1)
            click(SoundFx.Sfx.TAP)
            return
        }
        val from = selected
        if (ChromaSortEngine.canPour(engine.state, from, index)) {
            performPour(from, index)
        } else {
            // switch selection to the tapped tube if it has liquid
            sfx.play(SoundFx.Sfx.INVALID, stats.soundEnabled)
            if (engine.state.tubes[index].isNotEmpty()) {
                selected = index
                board.setSelected(index)
            } else {
                selected = -1
                board.setSelected(-1)
            }
        }
    }

    private fun performPour(from: Int, to: Int) {
        val before = engine.state
        val mv = engine.pour(from, to) ?: return
        selected = -1
        busy = true
        sfx.play(SoundFx.Sfx.POUR, stats.soundEnabled)
        sfx.haptic(stats.hapticsEnabled)
        board.animatePour(mv, before, engine.state)
        refreshHud()
    }

    override fun onPourAnimationEnd(move: Move, targetCompleted: Boolean) {
        busy = false
        persistGame()
        if (engine.isWon) {
            onLevelWon()
        } else if (targetCompleted) {
            sfx.play(SoundFx.Sfx.COMPLETE, stats.soundEnabled)
            sfx.haptic(stats.hapticsEnabled, strong = true)
        }
        refreshHud()
    }

    // ------------------------------------------------------------------ actions

    private fun onUndo() {
        if (busy || board.isAnimating) return
        if (!engine.canUndo) { toast(getString(R.string.nothing_undo)); return }
        click(SoundFx.Sfx.UNDO)
        engine.undo()
        selected = -1
        winShown = false
        board.setState(engine.state)
        board.setSelected(-1)
        board.clearHint()
        refreshHud()
        persistGame()
    }

    private fun restartLevel() {
        if (busy || board.isAnimating) return
        click()
        engine.restart()
        resetUiState()
        board.setState(engine.state)
    }

    private fun onHint() {
        if (busy || board.isAnimating || engine.isWon) return
        click()
        if (stats.freeHints > 0) {
            stats.freeHints = stats.freeHints - 1
            applyHint()
        } else {
            offerRewarded(getString(R.string.hint_offer_title), getString(R.string.hint_offer_msg)) { applyHint() }
        }
        refreshHud()
    }

    private fun applyHint() {
        val h = engine.hint()
        if (h == null) { toast(getString(R.string.no_hint)); return }
        selected = -1
        board.setSelected(-1)
        board.setHint(h.from, h.to)
        refreshHud()
    }

    private fun onExtraTube() {
        if (busy || board.isAnimating || engine.isWon) return
        click()
        if (!engine.canAddExtraTube) { toast(getString(R.string.tube_used)); return }
        offerRewarded(getString(R.string.tube_offer_title), getString(R.string.tube_offer_msg)) { grantExtraTube() }
    }

    private fun grantExtraTube() {
        if (engine.addExtraTube()) {
            board.setState(engine.state)
            selected = -1
            board.setSelected(-1)
            sfx.play(SoundFx.Sfx.COMPLETE, stats.soundEnabled)
            refreshHud()
            persistGame()
        }
    }

    private fun offerRewarded(title: String, msg: String, onGranted: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(msg)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.watch_ad) { _, _ ->
                ads.showRewarded(onReward = { if (!isFinishing) onGranted() }, onUnavailable = {
                    if (!isFinishing) {
                        // Never block the player because an ad failed to load.
                        toast(getString(R.string.ad_unavailable))
                        onGranted()
                    }
                })
            }
            .show()
    }

    // ------------------------------------------------------------------ win

    private fun onLevelWon() {
        if (winShown) return
        winShown = true
        val stars = engine.stars
        val moves = engine.moves
        if (isDaily) stats.recordDailyComplete(dailyKey, moves, stars)
        else stats.recordLevelComplete(currentLevel, moves, stars)
        stats.clearGame()
        sfx.play(SoundFx.Sfx.WIN, stats.soundEnabled)
        sfx.haptic(stats.hapticsEnabled, strong = true)
        board.celebrateWin()
        refreshHud()
        board.postDelayed({ if (!isFinishing && engine.isWon) showWinDialog(stars, moves) }, 900)
    }

    private fun showWinDialog(stars: Int, moves: Int) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(26), dp(24), dp(20))
            background = rounded(CARD, 28f, PURPLE, 2f)
        }
        box.addView(tv(getString(if (isDaily) R.string.daily_complete else R.string.level_complete), 24f, TEXT, true).apply { gravity = Gravity.CENTER })
        val starRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(6)) }
        for (i in 1..3) {
            starRow.addView(tv(if (i <= stars) "★" else "☆", if (i == 2) 54f else 44f, if (i <= stars) AMBER else 0xFF3B3666.toInt()).apply {
                setPadding(dp(6), 0, dp(6), 0)
            })
        }
        box.addView(starRow)
        box.addView(tv(getString(R.string.stars_n, stars), 14f, MUTED).apply { gravity = Gravity.CENTER })
        val info = getString(R.string.moves_n, moves) + "   ·   " + getString(R.string.par_n, engine.par)
        box.addView(tv(info, 16f, CYAN, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(4)) })
        if (isDaily) {
            box.addView(tv("🔥 " + getString(R.string.streak_n, stats.currentDailyStreak(today())), 15f, AMBER, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(4))
            })
        }

        val dialog = AlertDialog.Builder(this).setView(box).setCancelable(false).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(16), 0, 0) }
        val replay = tv("⟳  " + getString(R.string.replay), 15f, TEXT, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = rounded(0xFF1E1A3D.toInt(), 18f, CARD_BORDER)
        }
        val next = tv(getString(R.string.next_level) + "  ▶", 15f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = rounded(PURPLE, 18f)
        }
        btns.addView(replay, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        btns.addView(next, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f))
        box.addView(btns, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        fun afterDialog(action: () -> Unit) {
            dialog.dismiss()
            // Interstitial every 3 completed levels, only after the level-complete modal, never mid-move.
            ads.maybeShowInterstitial(stats.completedCount) { busy || board.isAnimating }
            action()
        }
        replay.setOnClickListener {
            click()
            afterDialog {
                engine.restart()
                resetUiState()
                board.setState(engine.state)
            }
        }
        next.setOnClickListener {
            click()
            afterDialog {
                if (isDaily) {
                    isDaily = false
                    startLevel(stats.highestUnlocked)
                } else if (currentLevel < LevelGenerator.LEVEL_COUNT) {
                    startLevel(currentLevel + 1)
                } else {
                    toast(getString(R.string.all_done))
                    startLevel(currentLevel)
                }
                board.setState(engine.state)
                refreshHud()
            }
        }
        if (isDaily) next.text = getString(R.string.levels) + "  ▶"
        winDialog = dialog
        dialog.show()
    }

    // ------------------------------------------------------------------ levels dialog

    private fun showLevelsDialog() {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(12))
            background = rounded(CARD, 26f, PURPLE, 2f)
        }
        wrap.addView(tv(getString(R.string.select_level), 22f, TEXT, true).apply { gravity = Gravity.CENTER })
        wrap.addView(tv(getString(R.string.total_stars, stats.totalStars, LevelGenerator.LEVEL_COUNT * 3) + "   ·   " +
            getString(R.string.solved_n, stats.totalSolved), 13f, MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(8)) })

        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        wrap.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(460)))

        val dialog = AlertDialog.Builder(this).setView(wrap).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val tiers = listOf(Difficulty.EASY to 1, Difficulty.MEDIUM to 31, Difficulty.HARD to 61, Difficulty.EXPERT to 91)
        for ((diff, start) in tiers) {
            val color = when (diff) {
                Difficulty.EASY -> LIME; Difficulty.MEDIUM -> CYAN; Difficulty.HARD -> AMBER; Difficulty.EXPERT -> PINK
            }
            val label = when (diff) {
                Difficulty.EASY -> R.string.diff_easy; Difficulty.MEDIUM -> R.string.diff_medium
                Difficulty.HARD -> R.string.diff_hard; Difficulty.EXPERT -> R.string.diff_expert
            }
            list.addView(tv(getString(label) + "  ·  " + start + "–" + (start + 29), 15f, color, true).apply { setPadding(dp(6), dp(12), dp(6), dp(6)) })
            val grid = GridLayout(this).apply { columnCount = 5 }
            for (n in start until start + 30) {
                val unlocked = stats.isUnlocked(n)
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, dp(4))
                    background = if (unlocked) rounded(if (n == currentLevel && !isDaily) 0x55A855F7 else 0xFF1C1840.toInt(), 14f, if (n == currentLevel && !isDaily) PURPLE else CARD_BORDER)
                    else rounded(0xFF100E22.toInt(), 14f, 0xFF1E1A3A.toInt())
                }
                cell.addView(tv(if (unlocked) n.toString() else "🔒", 16f, if (unlocked) TEXT else MUTED, true).apply { gravity = Gravity.CENTER })
                val st = stats.stars(n)
                cell.addView(tv(if (unlocked) (1..3).joinToString("") { if (it <= st) "★" else "☆" } else " ", 11f, AMBER).apply { gravity = Gravity.CENTER })
                val params = GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(58)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
                grid.addView(cell, params)
                if (unlocked) cell.setOnClickListener {
                    click()
                    dialog.dismiss()
                    isDaily = false
                    startLevel(n)
                    board.setState(engine.state)
                    refreshHud()
                }
            }
            list.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        if (ads.isPrivacyOptionsRequired) {
            wrap.addView(tv(getString(R.string.privacy_options), 13f, CYAN).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(4))
                setOnClickListener { ads.showPrivacyOptions() }
            })
        }
        dialog.show()
    }

    // ------------------------------------------------------------------ daily dialog

    private fun showDailyDialog() {
        val key = today()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(24), dp(24), dp(20))
            background = rounded(CARD, 28f, AMBER, 2f)
        }
        box.addView(tv("☀", 40f, AMBER).apply { gravity = Gravity.CENTER })
        box.addView(tv(getString(R.string.daily_title), 23f, TEXT, true).apply { gravity = Gravity.CENTER })
        box.addView(tv(key, 14f, MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(8)) })
        box.addView(tv(getString(R.string.daily_desc), 14f, MUTED).apply { gravity = Gravity.CENTER })
        val streakRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(6))
        }
        streakRow.addView(statChip("🔥", stats.currentDailyStreak(key).toString(), getString(R.string.streak_n, stats.currentDailyStreak(key)).substringBefore(":") , AMBER))
        streakRow.addView(statChip("🏆", stats.bestDailyStreak.toString(), getString(R.string.best_streak_n, stats.bestDailyStreak).substringBefore(":"), PINK))
        streakRow.addView(statChip("✓", stats.dailyTotalDone.toString(), getString(R.string.solved_n, stats.dailyTotalDone).substringBefore(":"), LIME))
        box.addView(streakRow)
        if (stats.isDailyDone(key)) {
            box.addView(tv(getString(R.string.daily_done_today) + "   ·   " + getString(R.string.best_n, stats.dailyBestMoves(key)), 14f, LIME, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(4))
            })
        }
        val dialog = AlertDialog.Builder(this).setView(box).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        box.addView(tv(getString(R.string.play_daily), 16f, BG, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(13), dp(20), dp(13))
            background = rounded(AMBER, 18f)
            setOnClickListener {
                click()
                dialog.dismiss()
                // resume saved daily if in progress, else fresh
                val saved = stats.loadGame()
                isDaily = true
                if (!(saved != null && saved.key == "daily:$key")) startDaily(fresh = true)
                else {
                    try {
                        dailyKey = key
                        val lvl = LevelGenerator.daily(key)
                        difficulty = lvl.difficulty
                        engine = ChromaSortEngine(Codec.decode(saved.initial), saved.par, saved.key)
                        engine.restore(Codec.decode(saved.state), saved.moves, saved.extra)
                        selected = -1; busy = false; winShown = false
                    } catch (t: Throwable) { startDaily(fresh = true) }
                }
                board.setState(engine.state)
                board.setSelected(-1)
                refreshHud()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        box.addView(tv(getString(R.string.close), 14f, MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(12), dp(10), dp(4))
            setOnClickListener { dialog.dismiss() }
        })
        dialog.show()
    }

    private fun statChip(icon: String, value: String, label: String, color: Int): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(0xFF1C1840.toInt(), 16f, CARD_BORDER)
        }
        c.addView(tv("$icon $value", 18f, color, true).apply { gravity = Gravity.CENTER })
        c.addView(tv(label.trim(), 11f, MUTED).apply { gravity = Gravity.CENTER })
        return LinearLayout(this).apply {
            addView(c)
            setPadding(dp(4), 0, dp(4), 0)
        }
    }
}
