package moe.okay.cosmd.theme

import android.view.Choreographer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure closed-form damped harmonic spring solver (zero androidx dependency for SystemUI safety).
 */
object ExpressiveSpringPhysics {
    private const val VALUE_THRESHOLD = 0.05f
    private const val VELOCITY_THRESHOLD = 0.5f

    data class State(
        val value: Float,
        val velocity: Float,
        val settled: Boolean
    )

    /**
     * Advances a spring starting at ([value], [velocity]) toward [target] over [dtSeconds].
     * Uses exact closed-form integration so high-stiffness springs (e.g. 3800) never explode.
     */
    fun stepSpring(
        value: Float,
        velocity: Float,
        target: Float,
        dampingRatio: Float,
        stiffness: Float,
        dtSeconds: Float
    ): State {
        val dt = dtSeconds.coerceIn(0f, 0.05f)
        if (dt == 0f) return State(value, velocity, false)

        val x0 = value - target
        val v0 = velocity
        val omega0 = sqrt(stiffness.toDouble())
        val zeta = dampingRatio.toDouble()

        val xNext: Double
        val vNext: Double

        if (zeta < 1.0 - 1e-4) {
            // Underdamped (spatial bounce)
            val omegaD = omega0 * sqrt(1.0 - zeta * zeta)
            val decay = exp(-zeta * omega0 * dt)
            val a = x0.toDouble()
            val b = (v0 + zeta * omega0 * x0) / omegaD
            val cosTerm = cos(omegaD * dt)
            val sinTerm = sin(omegaD * dt)

            xNext = decay * (a * cosTerm + b * sinTerm)
            vNext = decay * (
                (-zeta * omega0 * a + omegaD * b) * cosTerm +
                    (-zeta * omega0 * b - omegaD * a) * sinTerm
                )
        } else if (zeta > 1.0 + 1e-4) {
            // Overdamped
            val root = omega0 * sqrt(zeta * zeta - 1.0)
            val r1 = -omega0 * zeta + root
            val r2 = -omega0 * zeta - root
            val c1 = (v0 - r2 * x0) / (r1 - r2)
            val c2 = x0 - c1
            val e1 = exp(r1 * dt)
            val e2 = exp(r2 * dt)
            xNext = c1 * e1 + c2 * e2
            vNext = c1 * r1 * e1 + c2 * r2 * e2
        } else {
            // Critically damped (effects springs: zero overshoot)
            val decay = exp(-omega0 * dt)
            val a = x0.toDouble()
            val b = v0 + omega0 * x0
            xNext = (a + b * dt) * decay
            vNext = (b - omega0 * (a + b * dt)) * decay
        }

        val finalValue = (target + xNext).toFloat()
        val finalVelocity = vNext.toFloat()
        val settled = abs(finalValue - target) < VALUE_THRESHOLD && abs(finalVelocity) < VELOCITY_THRESHOLD
        return if (settled) {
            State(target, 0f, true)
        } else {
            State(finalValue, finalVelocity, false)
        }
    }
}

/**
 * Retargetable Choreographer-driven spring animator suitable for View / Drawable properties.
 */
class SpringValueAnimator(
    initialValue: Float = 0f,
    private var spec: SpringSpec = M3ExpressiveTokens.SPRING_FAST_SPATIAL,
    private val onUpdate: (Float) -> Unit
) : Choreographer.FrameCallback {

    var value: Float = initialValue
        private set
    private var velocity: Float = 0f
    private var target: Float = initialValue
    private var running: Boolean = false
    private var lastFrameNanos: Long = 0L

    fun snapTo(newValue: Float) {
        stop()
        value = newValue
        target = newValue
        velocity = 0f
        onUpdate(newValue)
    }

    fun animateTo(newTarget: Float, newSpec: SpringSpec = spec) {
        spec = newSpec
        target = newTarget
        if (abs(value - target) < 0.05f && abs(velocity) < 0.5f) {
            snapTo(newTarget)
            return
        }
        if (!running) {
            running = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun stop() {
        if (running) {
            running = false
            Choreographer.getInstance().removeFrameCallback(this)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val dt = if (lastFrameNanos == 0L) {
            1f / 60f
        } else {
            ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        }
        lastFrameNanos = frameTimeNanos

        val next = ExpressiveSpringPhysics.stepSpring(
            value = value,
            velocity = velocity,
            target = target,
            dampingRatio = spec.dampingRatio,
            stiffness = spec.stiffness,
            dtSeconds = dt
        )
        value = next.value
        velocity = next.velocity
        onUpdate(value)

        if (next.settled) {
            running = false
            lastFrameNanos = 0L
        } else {
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
}
