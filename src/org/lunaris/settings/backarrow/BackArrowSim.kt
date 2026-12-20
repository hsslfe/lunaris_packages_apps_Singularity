/*
 * SPDX-FileCopyrightText: The Resurrected Remix Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.backarrow

import android.view.animation.PathInterpolator
import com.android.settingslib.backarrow.BackArrowFrame
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

class BackArrowSim {

    enum class State {
        GONE,
        ENTRY,
        ACTIVE,
        INACTIVE,
        COMMITTED,
        CANCELLED,
    }

    private class Spring {
        var position = 0f
        var velocity = 0f
        var target = 0f
        var stiffness = 600f
        var damping = .8f

        fun snap(value: Float) {
            position = value
            target = value
            velocity = 0f
        }

        fun force(stiffness: Float, damping: Float) {
            this.stiffness = stiffness
            this.damping = damping
        }
    }

    private val translation = Spring()
    private val scale = Spring()
    private val arrowLength = Spring()
    private val arrowHeight = Spring()
    private val arrowAlpha = Spring()
    private val width = Spring()
    private val height = Spring()
    private val edgeRadius = Spring()
    private val farRadius = Spring()
    private val alpha = Spring()
    private val arm = Spring()
    private val springs =
        arrayOf(
            translation,
            scale,
            arrowLength,
            arrowHeight,
            arrowAlpha,
            width,
            height,
            edgeRadius,
            farRadius,
            alpha,
            arm,
        )

    var state = State.GONE
        private set

    private var previousX = 0f
    private var deltaActive = 0f
    private var deltaInactive = 0f
    private var activeX = 0f
    private var pull = 0f
    private var committed = false

    fun hide() {
        state = State.GONE
    }

    fun down() {
        state = State.ENTRY
        translation.force(800f, .76f)
        scale.force(120f, .8f)
        arrowLength.force(600f, .4f)
        arrowHeight.force(600f, .4f)
        width.force(450f, .65f)
        height.force(1500f, .45f)
        farRadius.force(300f, .5f)
        edgeRadius.force(150f, .5f)
        arrowAlpha.force(2000f, .6f)
        alpha.force(1400f, 1f)
        arm.force(500f, .8f)
        translation.snap(4f)
        scale.snap(.98f)
        arrowLength.snap(8.6f)
        arrowHeight.snap(5f)
        width.snap(0f)
        height.snap(48f)
        edgeRadius.snap(6f)
        farRadius.snap(6f)
        arrowAlpha.snap(0f)
        alpha.snap(1f)
        arm.snap(0f)
        previousX = 0f
        deltaActive = 0f
        deltaInactive = 0f
        activeX = 0f
        pull = 0f
        committed = false
    }

    fun move(to: Float) {
        if (state != State.ENTRY && state != State.ACTIVE && state != State.INACTIVE) return
        val x = max(0f, to)
        val delta = x - previousX
        previousX = x
        if (delta != 0f) {
            deltaActive = if (sign(delta) == sign(deltaActive)) deltaActive + delta else delta
            deltaInactive = max(-8f, deltaInactive + delta)
        }
        when (state) {
            State.ENTRY -> if (x > 16f) activate()
            State.INACTIVE -> if (deltaInactive >= 32f) activate()
            else -> if (deltaActive <= -32f) deactivate()
        }
        when (state) {
            State.ENTRY -> {
                val p = (x / 16f).coerceIn(0f, 1f)
                val w = WIDTH.getInterpolation(p)
                arrowLength.target = lerp(8.6f, 8f, w)
                arrowHeight.target = lerp(5f, 5.6f, w)
                width.target = lerp(0f, 51f, w)
                height.target = lerp(48f, 46f, HEIGHT.getInterpolation(p))
                edgeRadius.target = lerp(6f, 16f, EDGE.getInterpolation(p))
                farRadius.target = lerp(6f, 20f, FAR.getInterpolation(p))
                arrowAlpha.target = if (p > .165f) 1f else 0f
            }
            State.ACTIVE -> {
                pull = max(0f, x - activeX)
                val p = (pull / 360f).coerceIn(0f, 1f)
                val w = WIDTH.getInterpolation(p)
                translation.target = lerp(14f, 18f, TRANSLATION.getInterpolation(p))
                scale.target = 1f
                arrowLength.target = lerp(6.4f, 5.6f, w)
                arrowHeight.target = lerp(7.2f, 8f, w)
                width.target = lerp(48f, 60f, ACTIVE_WIDTH.getInterpolation(p))
                height.target = 48f
                edgeRadius.target = 24f
                farRadius.target = 24f
                arrowAlpha.target = 1f
            }
            else -> {
                translation.target = 4f
                scale.target = .98f
                arrowLength.target = 8f
                arrowHeight.target = 5.6f
                width.target = 51f
                height.target = 46f
                edgeRadius.target = 16f
                farRadius.target = 20f
                arrowAlpha.target = 1f
            }
        }
    }

    fun up() {
        when (state) {
            State.ACTIVE -> commit()
            State.ENTRY,
            State.INACTIVE -> cancel()
            else -> {}
        }
    }

    fun step(dt: Float) {
        if (state == State.GONE) return
        val h = dt / STEPS
        repeat(STEPS) {
            for (s in springs) {
                val drag = 2f * s.damping * sqrt(s.stiffness)
                s.velocity += (-s.stiffness * (s.position - s.target) - drag * s.velocity) * h
                s.position += s.velocity * h
            }
        }
        if (width.position < 0f) width.snap(0f)
        if (alpha.position < 0f) alpha.snap(0f)
        val ending = state == State.COMMITTED || state == State.CANCELLED
        if (ending && alpha.position < .02f) state = State.GONE
    }

    fun fill(frame: BackArrowFrame) {
        frame.translation = translation.position
        frame.scale = max(.1f, scale.position)
        frame.arrowLength = arrowLength.position
        frame.arrowHeight = arrowHeight.position
        frame.arrowAlpha = arrowAlpha.position.coerceIn(0f, 1f)
        frame.width = max(0f, width.position)
        frame.height = max(1f, height.position)
        frame.edgeRadius = max(0f, edgeRadius.position)
        frame.farRadius = max(0f, farRadius.position)
        frame.alpha = alpha.position.coerceIn(0f, 1f)
        frame.arm = arm.position.coerceIn(0f, 1f)
        frame.pull = pull
        frame.out = if (committed) 1f - frame.alpha else 0f
    }

    private fun activate() {
        state = State.ACTIVE
        translation.force(1000f, .8f)
        scale.force(325f, .55f)
        arrowLength.force(1500f, .29f)
        arrowHeight.force(1500f, .29f)
        width.force(850f, .75f)
        height.force(10000f, 1f)
        edgeRadius.force(2600f, .855f)
        farRadius.force(1200f, .3f)
        arrowAlpha.force(180f, .9f)
        activeX = previousX
        scale.velocity -= 3.76f
        translation.velocity += 360f
        arm.target = 1f
    }

    private fun deactivate() {
        state = State.INACTIVE
        translation.force(6000f, 1f)
        scale.force(120f, .8f)
        arrowLength.force(100f, .6f)
        arrowHeight.force(100f, .6f)
        width.force(650f, 1f)
        height.force(1500f, .45f)
        farRadius.force(300f, 1f)
        edgeRadius.force(250f, .5f)
        arrowAlpha.force(180f, .9f)
        deltaInactive = -32f
        scale.velocity += 1.2f
        translation.velocity -= 115f
        arm.target = 0f
        pull = 0f
    }

    private fun commit() {
        state = State.COMMITTED
        committed = true
        scale.force(5700f, 1f)
        width.force(10000f, 1f)
        height.force(10000f, 1f)
        edgeRadius.force(10000f, 1f)
        farRadius.force(10000f, 1f)
        alpha.force(1400f, 1f)
        scale.target = .86f
        scale.velocity += 3f
        alpha.target = 0f
    }

    private fun cancel() {
        state = State.CANCELLED
        width.force(450f, .65f)
        alpha.force(450f, 1f)
        arrowAlpha.force(2000f, .6f)
        width.target = 0f
        alpha.target = 0f
        arrowAlpha.target = 0f
        arm.target = 0f
    }

    companion object {
        private const val STEPS = 8
        private val WIDTH = PathInterpolator(.19f, 1.27f, .71f, .86f)
        private val ACTIVE_WIDTH = PathInterpolator(.7f, -.24f, .48f, 1.21f)
        private val TRANSLATION = PathInterpolator(.2f, 1f, 1f, 1f)
        private val FAR = PathInterpolator(.03f, .19f, .14f, 1.09f)
        private val EDGE = PathInterpolator(0f, 1.11f, .85f, .84f)
        private val HEIGHT = PathInterpolator(1f, .05f, .9f, -.29f)

        private fun lerp(from: Float, to: Float, amount: Float) = from + (to - from) * amount
    }
}

class BackArrowDemo(
    private val cancelEvery: Int,
    private val phase: Float,
    private val period: Float,
    private val release: Float,
) {
    val sim = BackArrowSim()
    var long = false
    var twin = false
        private set

    private var time = phase
    private var count = 0
    private var down = false
    private var up = false

    fun restart() {
        sim.hide()
        time = RESTART
        count = 0
        down = false
        up = false
        twin = false
    }

    fun rest() {
        restart()
        repeat(156) { step(1f / 120f) }
    }

    fun step(dt: Float) {
        time += dt
        if (time >= period) {
            time -= period
            count++
            down = false
            up = false
            twin = false
        }
        val cancel = cancelEvery > 0 && count % cancelEvery == cancelEvery - 1
        val stretch = long && !cancel && count % 2 == 0
        if (time >= START && !down) {
            sim.down()
            down = true
        }
        if (down && !up) {
            if (time >= (if (cancel) 1.65f else release)) {
                sim.up()
                up = true
            } else {
                val x =
                    when {
                        cancel -> backOut(time)
                        stretch -> longPull(time)
                        else -> pull(time)
                    }
                sim.move(x)
                twin = stretch && x >= LONG
            }
        }
        sim.step(dt)
    }

    private fun pull(t: Float): Float {
        if (t > 1.1f) return 130f + 10f * sin((t - 1.1f) * 5f)
        val a = ((t - START) / .8f).coerceIn(0f, 1f)
        return 130f * (1f - (1f - a).pow(3))
    }

    private fun longPull(t: Float): Float {
        val b = ((t - 1.1f) / .45f).coerceIn(0f, 1f)
        return pull(min(t, 1.1f)) + 110f * b * b * (3f - 2f * b)
    }

    private fun backOut(t: Float): Float {
        if (t > .9f) {
            val b = ((t - .9f) / .6f).coerceIn(0f, 1f)
            return 80f - 70f * b * b * (3f - 2f * b)
        }
        val a = ((t - START) / .6f).coerceIn(0f, 1f)
        return 80f * (1f - (1f - a).pow(3))
    }

    private companion object {
        const val START = .15f
        const val RESTART = .22f
        const val LONG = 180f
    }
}
