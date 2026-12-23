package com.kingtalon23.titans.behavior;

import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import javax.annotation.Nullable;

public final class HearingSensor {
    public enum Noise {
        SNEAK("creeping", 7),
        WALK("steps", 30),
        RUN("running", 90),
        LAND("a landing", 70),
        DIG("digging", 110),
        FIGHT("fighting", 110);
        public final String word;
        private final double far;

        Noise(String word, double far) {
            this.word = word;
            this.far = far;
        }

        double range(double scale) {
            return TitanMind.n("ground", name().toLowerCase(java.util.Locale.ROOT), far)
                    * Math.sqrt(scale);
        }
    }

    @Nullable
    public static Noise of(int loud, double speed, boolean ground, boolean landed) {
        if (landed) return Noise.LAND;
        if (loud == 2 || ground && speed > 6.5) return Noise.RUN;
        if (!ground) return null;
        return loud == 1 ? Noise.WALK : speed > 1 ? Noise.SNEAK : null;
    }

    private static final class One {
        double felt = -99, turn;
        final Vector3d at = new Vector3d();
        Noise what = Noise.WALK;
    }

    private final Map<Object, One> all = new HashMap<>();
    private final Random rng;
    private final double s;

    public HearingSensor(double scale, long seed) {
        s = scale;
        rng = new Random(seed * 53 + 11);
    }

    public boolean feels(Object id, Noise what, Vector3d at, double far, double time) {
        if (far > what.range(s)) return false;
        One o = all.computeIfAbsent(id, x -> new One());
        if (time - o.felt > 0.6) o.turn = rng.nextDouble() * 2 * Math.PI;
        o.felt = time;
        o.at.set(at);
        o.what = what;
        return true;
    }

    public void gone(Object id) {
        all.remove(id);
    }

    public double quiet(Object id, double time) {
        One o = all.get(id);
        return o == null ? 1e9 : time - o.felt;
    }

    String what(Object id) {
        One o = all.get(id);
        return o == null ? "" : o.what.word;
    }

    static double loses() {
        return TitanMind.n("ground", "loses", 2.4);
    }

    public static double doubts() {
        return TitanMind.n("ground", "doubts", 1.6);
    }

    @Nullable
    public Vector3d guess(Object id, double time) {
        One o = all.get(id);
        double t = o == null ? 1e9 : time - o.felt;
        if (t > loses()) return null;
        double off = TitanMind.n("ground", "strays", 9) * Math.max(0, t - 0.5) * s;
        return new Vector3d(
                o.at.x + Math.sin(o.turn) * off, o.at.y, o.at.z + Math.cos(o.turn) * off);
    }
}
