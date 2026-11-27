package com.badsmokes.client.anim;

/**
 * Easing + smoothing toolkit shared by every smoking / gesture animation.
 *
 * Everything here is C1-continuous (no velocity jumps) unless noted, which
 * is what makes motion read as "organic" rather than "robotic": the old
 * linear ramps and triangle windows started and stopped at full speed.
 */
public final class Ease {

    private Ease() {}

    public static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    public static float lerp(float t, float a, float b) {
        return a + (b - a) * t;
    }

    /** Classic smoothstep 3t^2 - 2t^3. */
    public static float smooth(float t) {
        t = clamp01(t);
        return t * t * (3f - 2f * t);
    }

    /** Ken Perlin's smootherstep - zero velocity AND acceleration at ends. */
    public static float smoother(float t) {
        t = clamp01(t);
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    public static float outCubic(float t) {
        t = 1f - clamp01(t);
        return 1f - t * t * t;
    }

    public static float inOutSine(float t) {
        t = clamp01(t);
        return (float) (0.5 - 0.5 * Math.cos(Math.PI * t));
    }

    /**
     * Human reach: gets moving straight away, then decelerates gently on
     * the approach (people slow down as the hand nears the face).
     */
    public static float reach(float t) {
        return 0.6f * smoother(t) + 0.4f * outCubic(t);
    }

    /** Smooth 0->1 transition while t goes a->b (drop-in for linear ramp). */
    public static float ramp(float t, float a, float b) {
        if (b <= a) return t >= b ? 1f : 0f;
        return smoother((t - a) / (b - a));
    }

    /** Smooth 0->1->0 bump over [a, b] (drop-in for a triangle window). */
    public static float bell(float t, float a, float b) {
        if (b <= a || t <= a || t >= b) return 0f;
        float s = (float) Math.sin(Math.PI * (t - a) / (b - a));
        return s * s;
    }

    /** Decaying oscillation; starts at 0. */
    public static float shake(float x, float freq, float decay) {
        return (float) (Math.sin(x * freq) * Math.exp(-x * decay));
    }

    /**
     * Cheap smooth pseudo-noise in [-1, 1]: three incommensurate sines, so
     * the pattern never visibly repeats. t is in ticks.
     */
    public static float noise(float t, float seed) {
        return (float) (0.55 * Math.sin(t * 0.071 + seed)
                      + 0.30 * Math.sin(t * 0.163 + seed * 1.7)
                      + 0.15 * Math.sin(t * 0.297 + seed * 2.9));
    }

    /**
     * Critically damped spring (the "SmoothDamp" integrator). Frame-rate
     * independent and unconditionally stable, never overshoots. Used as a
     * final per-frame filter so no discontinuity in the authored curves
     * (interrupted puffs, re-puffs, gestures) can ever reach the screen.
     */
    public static final class Spring {
        public float value;
        public float velocity;

        public void snap(float v) {
            value = v;
            velocity = 0f;
        }

        public float update(float target, float smoothTime, float dt) {
            if (dt <= 0f) return value;
            float omega = 2f / Math.max(0.0001f, smoothTime);
            float x = omega * dt;
            float exp = 1f / (1f + x + 0.48f * x * x + 0.235f * x * x * x);
            float change = value - target;
            float temp = (velocity + omega * change) * dt;
            velocity = (velocity - omega * temp) * exp;
            value = target + (change + temp) * exp;
            return value;
        }
    }
}
