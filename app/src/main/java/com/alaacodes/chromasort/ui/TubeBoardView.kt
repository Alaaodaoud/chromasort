package com.alaacodes.chromasort.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import com.alaacodes.chromasort.game.ChromaSortEngine
import com.alaacodes.chromasort.game.GameState
import com.alaacodes.chromasort.game.Move
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Vibrant neon palette (index = color id). */
object NeonPalette {
    val COLORS = intArrayOf(
        0xFFFF3B6B.toInt(), // neon red / pink
        0xFF22D3EE.toInt(), // cyan
        0xFFA3E635.toInt(), // lime
        0xFFFBBF24.toInt(), // amber
        0xFFA855F7.toInt(), // purple
        0xFFFB923C.toInt(), // orange
        0xFF3B82F6.toInt(), // blue
        0xFFF472B6.toInt(), // pink
        0xFF2DD4BF.toInt(), // teal
        0xFFE879F9.toInt(), // fuchsia
        0xFFF8FAFC.toInt(), // white
        0xFF84CC16.toInt(), // green
    )
    fun color(id: Int) = COLORS[id % COLORS.size]
    fun light(id: Int): Int {
        val c = color(id)
        return Color.rgb(
            min(255, Color.red(c) + 70), min(255, Color.green(c) + 70), min(255, Color.blue(c) + 70))
    }
    fun dark(id: Int): Int {
        val c = color(id)
        return Color.rgb((Color.red(c) * 0.62f).toInt(), (Color.green(c) * 0.62f).toInt(), (Color.blue(c) * 0.62f).toInt())
    }
}

/**
 * Canvas-drawn tube board: glass tubes with rounded bottoms, glossy liquid segments,
 * lift on selection, pour animation, completion glow and particle bursts.
 *
 * The view is always drawn left-to-right (a puzzle board has no reading direction), so RTL
 * layouts do not mirror tube positions.
 */
class TubeBoardView(context: Context) : View(context) {

    interface Listener {
        fun onTubeTapped(index: Int)
        fun onPourAnimationEnd(move: Move, targetCompleted: Boolean)
    }

    var listener: Listener? = null

    private var state: GameState = GameState(emptyList())
    private var selected = -1
    private var hintFrom = -1
    private var hintTo = -1
    private var inputEnabled = true

    // geometry
    private var cols = 1
    private var rows = 1
    private var tubeW = 0f
    private var tubeH = 0f
    private val left = FloatArray(16)
    private val top = FloatArray(16)
    private var segH = 0f

    // selection lift animation (per tube 0..1)
    private var lift = FloatArray(16)
    private var liftAnim: ValueAnimator? = null

    // pour animation
    private class PourAnim(val move: Move, val before: GameState, val after: GameState)
    private var pour: PourAnim? = null
    private var pourT = 0f
    private var pourAnimator: ValueAnimator? = null
    val isAnimating: Boolean get() = pour != null

    // particles & glows
    private class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float, val color: Int, var life: Float, val size: Float)
    private val particles = ArrayList<Particle>()
    private val glow = FloatArray(16) // completion glow 0..1 remaining
    private var lastFrame = 0L
    private var frameLoop = false

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        isClickable = true
    }

    fun setState(s: GameState) {
        pourAnimator?.cancel()
        pour = null
        state = s
        if (selected >= s.tubeCount) selected = -1
        if (lift.size < s.tubeCount + 1) { lift = FloatArray(s.tubeCount + 1); }
        requestLayout()
        invalidate()
    }

    fun currentState() = state

    fun setSelected(index: Int) {
        selected = index
        animateLifts()
    }

    fun setHint(from: Int, to: Int) { hintFrom = from; hintTo = to; invalidate() }
    fun clearHint() { hintFrom = -1; hintTo = -1; invalidate() }
    fun setInputEnabled(e: Boolean) { inputEnabled = e }

    private fun animateLifts() {
        liftAnim?.cancel()
        val start = lift.copyOf()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 160
        a.addUpdateListener {
            val t = it.animatedValue as Float
            for (i in lift.indices) {
                val target = if (i == selected) 1f else 0f
                lift[i] = start[i] + (target - start[i]) * t
            }
            invalidate()
        }
        liftAnim = a
        a.start()
    }

    /** Starts the pour animation from [before] to [after]. The state becomes [after] at the end. */
    fun animatePour(move: Move, before: GameState, after: GameState) {
        pourAnimator?.cancel()
        pour = PourAnim(move, before, after)
        pourT = 0f
        selected = -1
        for (i in lift.indices) lift[i] = 0f
        clearHint()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 520
        a.interpolator = AccelerateDecelerateInterpolator()
        a.addUpdateListener { pourT = it.animatedValue as Float; invalidate() }
        a.addListener(object : android.animation.AnimatorListenerAdapter() {
            var cancelled = false
            override fun onAnimationCancel(animation: android.animation.Animator) { cancelled = true }
            override fun onAnimationEnd(animation: android.animation.Animator) {
                val pa = pour ?: return
                pour = null
                state = pa.after
                val completed = ChromaSortEngine.isTubeComplete(state.tubes[pa.move.to], state.capacity)
                if (completed) celebrateTube(pa.move.to)
                invalidate()
                if (!cancelled) listener?.onPourAnimationEnd(pa.move, completed)
            }
        })
        pourAnimator = a
        a.start()
    }

    fun celebrateTube(index: Int) {
        if (index !in state.tubes.indices) return
        glow[index] = 1f
        val cx = left[index] + tubeW / 2
        val cy = top[index]
        val col = NeonPalette.light(state.tubes[index].lastOrNull() ?: 0)
        repeat(26) {
            val ang = Random.nextFloat() * Math.PI.toFloat() * 2
            val sp = dp(60f + Random.nextFloat() * 220f)
            particles.add(Particle(cx, cy + tubeH * 0.2f, cos(ang) * sp, sin(ang) * sp - dp(80f), if (it % 3 == 0) Color.WHITE else col,
                1f, dp(2.5f + Random.nextFloat() * 3.5f)))
        }
        startLoop()
    }

    fun celebrateWin() {
        for (i in state.tubes.indices) if (state.tubes[i].isNotEmpty()) { glow[i] = 1f }
        repeat(90) {
            val x = Random.nextFloat() * width
            val col = NeonPalette.color(Random.nextInt(10))
            particles.add(Particle(x, -dp(10f) - Random.nextFloat() * dp(200f), (Random.nextFloat() - 0.5f) * dp(120f),
                dp(160f + Random.nextFloat() * 260f), col, 1.6f, dp(3f + Random.nextFloat() * 4f)))
        }
        startLoop()
    }

    private fun startLoop() {
        if (!frameLoop) { frameLoop = true; lastFrame = SystemClock.uptimeMillis(); postInvalidateOnAnimation() }
    }

    private fun stepParticles() {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrame).coerceIn(0, 50)) / 1000f
        lastFrame = now
        val it = particles.iterator()
        while (it.hasNext()) {
            val q = it.next()
            q.x += q.vx * dt; q.y += q.vy * dt; q.vy += dp(420f) * dt
            q.life -= dt * 0.9f
            if (q.life <= 0f) it.remove()
        }
        for (i in glow.indices) if (glow[i] > 0f) glow[i] = (glow[i] - dt * 0.8f).coerceAtLeast(0f)
        val active = particles.isNotEmpty() || glow.any { it > 0f }
        if (active) postInvalidateOnAnimation() else frameLoop = false
    }

    // ------------------------------------------------------------ layout

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun computeGeometry() {
        val n = state.tubeCount
        if (n == 0 || width == 0 || height == 0) return
        rows = if (n <= 5) 1 else 2
        cols = Math.ceil(n / rows.toDouble()).toInt()
        val gapX = dp(10f)
        val maxW = (width - gapX * (cols + 1)) / cols
        val rowGap = dp(64f)
        val maxH = (height - rowGap * (rows + 1) - dp(30f)) / rows
        tubeW = min(maxW * 0.78f, dp(74f))
        tubeH = min(tubeW * 4.3f, maxH)
        tubeW = min(tubeW, tubeH / 3.4f)
        segH = (tubeH - tubeW * 0.5f) / state.capacity
        val totalW = cols * tubeW
        val spacing = (width - totalW) / (cols + 1)
        val totalH = rows * tubeH + (rows - 1) * rowGap
        val startY = (height - totalH) / 2f + dp(14f)
        for (i in 0 until n) {
            val r = i / cols
            val inRow = if (r == rows - 1) n - cols * (rows - 1) else cols
            val c = i % cols
            val rowW = inRow * tubeW
            val sp = (width - rowW) / (inRow + 1)
            left[i] = sp + c * (tubeW + sp)
            top[i] = startY + r * (tubeH + rowGap)
        }
    }

    // ------------------------------------------------------------ drawing

    private fun tubePath(l: Float, t: Float, w: Float, h: Float, inset: Float): Path {
        val pp = Path()
        val rr = w / 2f - inset
        val cx = l + w / 2
        val bottom = t + h - inset
        pp.moveTo(l + inset, t)
        pp.lineTo(l + inset, bottom - rr)
        pp.arcTo(RectF(cx - rr, bottom - 2 * rr, cx + rr, bottom), 180f, -180f, false)
        pp.lineTo(l + w - inset, t)
        return pp
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        computeGeometry()
        val pa = pour
        val drawState = pa?.before ?: state
        for (i in drawState.tubes.indices) {
            drawTube(canvas, i, drawState, pa)
        }
        if (pa != null) drawStream(canvas, pa)
        // particles
        for (q in particles) {
            p.style = Paint.Style.FILL
            p.shader = null
            p.color = q.color
            p.alpha = (255 * q.life.coerceIn(0f, 1f)).toInt()
            canvas.drawCircle(q.x, q.y, q.size, p)
        }
        p.alpha = 255
        if (frameLoop) stepParticles()
    }

    private fun drawTube(canvas: Canvas, i: Int, st: GameState, pa: PourAnim?) {
        var l = left[i]
        var t = top[i] - lift[i] * dp(22f)
        var tube = st.tubes[i]
        var fillExtra = 0f // fractional segments being poured in
        var drain = 0f
        if (pa != null) {
            val m = pa.move
            if (i == m.from) {
                // lift and glide toward target
                val travel = ((pourT - 0.15f) / 0.25f).coerceIn(0f, 1f)
                val back = ((pourT - 0.8f) / 0.2f).coerceIn(0f, 1f)
                val k = travel * (1 - back)
                val tx = left[m.to] + (if (left[m.from] < left[m.to]) -tubeW * 0.55f else tubeW * 0.55f)
                val ty = top[m.to] - tubeH * 0.42f
                l = left[i] + (tx - left[i]) * k
                t = top[i] - dp(26f) * (1 - back) * (if (travel > 0) 1f else pourT / 0.15f) + (ty - (top[i] - dp(26f))) * k
                val pourPhase = ((pourT - 0.4f) / 0.4f).coerceIn(0f, 1f)
                drain = pourPhase * m.count
            } else if (i == m.to) {
                val pourPhase = ((pourT - 0.4f) / 0.4f).coerceIn(0f, 1f)
                fillExtra = pourPhase * m.count
            }
        }
        val w = tubeW
        val h = tubeH
        val r = w / 2
        val complete = pa == null && ChromaSortEngine.isTubeComplete(tube, st.capacity)

        // glow for completed / hint
        val g = if (i < glow.size) glow[i] else 0f
        if (complete || g > 0f) {
            val col = NeonPalette.color(tube.lastOrNull() ?: 0)
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(l + w / 2, t + h / 2, h * 0.7f, (col and 0x00FFFFFF) or 0x55000000, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawCircle(l + w / 2, t + h / 2, h * 0.7f, p)
            p.shader = null
        }

        // liquid
        canvas.save()
        val clip = tubePath(l, t, w, h, dp(3f))
        clip.close()
        canvas.clipPath(clip)
        val bottom = t + h - dp(3f)
        var segIndex = 0f
        val n = tube.size
        val drainedCount = drain
        // draw segments; while draining, the top segments shrink
        val visible = n - drainedCount
        var idx = 0
        while (idx < n) {
            val c = tube[idx]
            var j = idx
            while (j + 1 < n && tube[j + 1] == c) j++
            idx = j + 1
        }
        for (s in 0 until n) {
            val segTop = s + 1f
            var topLevel = segTop
            if (segTop > visible) topLevel = maxOf(s.toFloat(), visible)
            if (topLevel <= s) continue
            drawSegment(canvas, l, bottom, s.toFloat(), topLevel, tube[s], w)
        }
        if (fillExtra > 0f && pa != null) {
            drawSegment(canvas, l, bottom, n.toFloat(), n + fillExtra, pa.move.color, w)
        }
        // glass shading: side highlight and inner shadow
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(l, 0f, l + w, 0f, intArrayOf(0x33FFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x33000000), floatArrayOf(0f, 0.25f, 0.75f, 1f), Shader.TileMode.CLAMP)
        rect.set(l, t, l + w, t + h)
        canvas.drawRect(rect, p)
        p.shader = null
        canvas.restore()

        // glass outline
        val outline = tubePath(l, t, w, h, dp(1.5f))
        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(2.2f)
        p.strokeCap = Paint.Cap.ROUND
        val selectedNow = i == selected && pa == null
        val hintNow = (i == hintFrom || i == hintTo) && pa == null
        p.color = when {
            selectedNow -> 0xFFF0ABFC.toInt()
            hintNow -> if (i == hintFrom) 0xFFFDE047.toInt() else 0xFF4ADE80.toInt()
            complete -> (NeonPalette.light(tube.last()) and 0x00FFFFFF) or 0xCC000000.toInt()
            else -> 0x99CBD5E1.toInt()
        }
        if (selectedNow || hintNow) {
            p.setShadowLayer(dp(12f), 0f, 0f, p.color)
        }
        canvas.drawPath(outline, p)
        p.clearShadowLayer()
        // rim
        p.strokeWidth = dp(3f)
        canvas.drawLine(l - dp(2f), t, l + w + dp(2f), t, p)
        // glass reflection stripe
        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(2f)
        p.color = 0x55FFFFFF
        canvas.drawLine(l + w * 0.22f, t + h * 0.08f, l + w * 0.22f, t + h * 0.72f, p)
    }

    private fun drawSegment(canvas: Canvas, l: Float, bottom: Float, from: Float, to: Float, color: Int, w: Float) {
        val y0 = bottom - from * segH
        val y1 = bottom - to * segH
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(l, 0f, l + w, 0f, intArrayOf(NeonPalette.dark(color), NeonPalette.color(color), NeonPalette.light(color), NeonPalette.color(color), NeonPalette.dark(color)),
            floatArrayOf(0f, 0.3f, 0.5f, 0.72f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(l, y1, l + w, y0 + 1f, p)
        p.shader = null
        // subtle separator
        p.color = 0x33000000
        canvas.drawRect(l, y0 - dp(1f), l + w, y0, p)
    }

    private fun drawStream(canvas: Canvas, pa: PourAnim) {
        val phase = pourT
        if (phase < 0.38f || phase > 0.82f) return
        val m = pa.move
        // source mouth position at full travel
        val tx = left[m.to] + (if (left[m.from] < left[m.to]) -tubeW * 0.55f else tubeW * 0.55f)
        val ty = top[m.to] - tubeH * 0.42f
        val mouthX = tx + tubeW / 2 + (if (left[m.from] < left[m.to]) tubeW * 0.45f else -tubeW * 0.45f)
        val mouthY = ty + tubeW * 0.2f
        val destX = left[m.to] + tubeW / 2
        val destLevel = top[m.to] + tubeH - dp(3f) - (pa.before.tubes[m.to].size + m.count) * segH
        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(6f)
        p.strokeCap = Paint.Cap.ROUND
        p.color = NeonPalette.color(m.color)
        p.setShadowLayer(dp(8f), 0f, 0f, NeonPalette.color(m.color))
        canvas.drawLine(destX, mouthY + dp(4f), destX, destLevel, p)
        p.clearShadowLayer()
    }

    // ------------------------------------------------------------ touch

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            performClick()
            if (!inputEnabled || isAnimating) return true
            computeGeometry()
            for (i in state.tubes.indices) {
                val l = left[i]; val t = top[i]
                if (event.x >= l - dp(8f) && event.x <= l + tubeW + dp(8f) && event.y >= t - dp(36f) && event.y <= t + tubeH + dp(12f)) {
                    listener?.onTubeTapped(i)
                    return true
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
