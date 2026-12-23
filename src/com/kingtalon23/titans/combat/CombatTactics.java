package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig;

import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import javax.annotation.Nullable;

public final class CombatTactics {
    private static final class Blow {
        double used, hit;
    }

    private static final class Habit {
        double side, out;
        int seen;
    }

    private static final java.util.Set<String> CLOSE =
            java.util.Set.of(
                    "slam",
                    "fist",
                    "stomp",
                    "kick",
                    "headbutt",
                    "drop",
                    "roll",
                    "stump",
                    "throw.drop");

    private final TitanMind mind;
    private final Random rng;
    private final long seed;
    private final double s;
    private final Map<String, Blow> blows = new HashMap<>();
    private final Map<Object, Habit> habits = new HashMap<>();
    private int chain;
    private boolean raging;
    @Nullable private String now;
    @Nullable private Object at;
    @Nullable private Vector3d locked, went;
    String reason = "";
    double heavy;

    CombatTactics(TitanMind mind, long seed, double scale) {
        this.mind = mind;
        this.seed = seed;
        s = scale;
        rng = new Random(seed * 977 + 5);
    }

    private static double n(String name, double d) {
        return TitanMind.n("fight", name, d);
    }

    boolean rages() {
        return chain > 0;
    }

    int left() {
        return chain;
    }

    private double taste(String name) {
        return Math.exp(
                (new Random(seed * 31 + name.hashCode()).nextDouble() * 2 - 1)
                        * Math.log(Math.max(1, n("taste", 3))));
    }

    public double likes(String name) {
        TitanMind.Temper t = mind.temper;
        boolean close = CLOSE.contains(name);
        double w =
                taste(name)
                        * (close
                                ? KinematicRig.lerp(0.5, 1.6, t.bold())
                                : KinematicRig.lerp(1.5, 0.7, t.bold()));
        Blow b = blows.get(name);
        if (b != null && b.used > 0)
            w *=
                    KinematicRig.lerp(
                            1,
                            0.35 + 1.5 * (b.hit + 0.5) / (b.used + 1),
                            KinematicRig.clamp(b.used / 3, 0, 1)
                                    * KinematicRig.lerp(0.35, 1, t.clever()));
        if (rages()) w *= close ? 2 : 0.6;
        return w;
    }

    @Nullable
    double[] starts(String name, @Nullable Object foe) {
        now = name;
        at = foe;
        locked = went = null;
        reason = "";
        heavy = 0;
        blows.computeIfAbsent(name, k -> new Blow()).used++;
        double angry = mind.get(TitanMind.Feeling.ANGRY);
        if (chain == 0 && angry > n("rage", 0.75)) {
            int from = (int) n("chainFrom", 2), to = (int) n("chainTo", 4);
            chain = from + rng.nextInt(Math.max(1, to - from + 1));
            raging = true;
            mind.log.accept(String.format("rage (angry %.2f): %d blows in a row", angry, chain));
        }
        if (!rages()) return null;
        double r = n("wild", 4) * s,
                a = rng.nextDouble() * Math.PI * 2,
                d = r * Math.sqrt(rng.nextDouble());
        return new double[] {Math.cos(a) * d, Math.abs(Math.sin(a)) * d};
    }

    private double picky;

    boolean waits(double worth, double dt) {
        if (rages() || worth >= n("content", 0.25)) {
            picky = 0;
            return false;
        }
        if ((picky += dt) < n("picky", 3) * KinematicRig.lerp(0.4, 1.4, mind.temper.patient()))
            return true;
        picky = 0;
        return false;
    }

    boolean late() {
        return rages() && rng.nextDouble() < n("late", 0.25);
    }

    void sees(boolean aimed, boolean strikes, Vector3d pos) {
        if (aimed && locked == null) locked = new Vector3d(pos);
        if (strikes && locked != null && went == null) went = new Vector3d(pos).sub(locked);
    }

    void rests() {
        chain = 0;
        raging = false;
        reason = "";
        heavy = picky = 0;
    }

    double ends(boolean hit, double yaw, double lame) {
        TitanMind.Temper t = mind.temper;
        Blow b = now == null ? null : blows.get(now);
        if (b != null) {
            if (hit) b.hit++;
            if (b.used > 12) {
                b.used *= 0.5;
                b.hit *= 0.5;
            }
        }
        Habit h = at == null ? null : habits.computeIfAbsent(at, k -> new Habit());
        if (h != null && hit) {
            h.seen = Math.max(0, h.seen - 1);
        } else if (h != null && went != null && Math.hypot(went.x, went.z) > 2) {
            double side = went.x * Math.cos(yaw) - went.z * Math.sin(yaw),
                    out = went.x * Math.sin(yaw) + went.z * Math.cos(yaw);
            if (h.seen > 0 && side * h.side + out * h.out < 0) h.seen = 0;
            double q = h.seen == 0 ? 1 : 0.5;
            h.side += (side - h.side) * q;
            h.out += (out - h.out) * q;
            h.seen++;
        }
        if (!hit) mind.missed();
        now = null;
        if (chain > 0 && --chain > 0) {
            reason = "rage, no breath between";
            return n("between", 0.25) * (0.6 + 0.8 * rng.nextDouble()) * Math.sqrt(s);
        }
        if (raging) {
            raging = false;
            chain = 0;
            heavy = 1;
            mind.spent(n("spentTired", 0.3), n("spentAngry", 0.3));
            reason = "out of breath after its rage";
            return n("spent", 5) * (0.8 + 0.4 * rng.nextDouble()) * Math.sqrt(s);
        }
        double slow = KinematicRig.lerp(0.8, 1.25, t.patient()),
                tired = mind.get(TitanMind.Feeling.TIRED),
                wait;
        if (hit) {
            wait = span("afterHit", 1.2, 2.6);
            reason = "looks at what it hit";
        } else {
            wait = span("afterMiss", 0.8, 2.2);
            reason = "looks where they went";
        }
        if (lame > 0.05) {
            wait += n("balance", 1.2) * lame * rng.nextDouble();
            reason += ", gets its balance";
        }
        if (tired > 0.5) {
            wait += n("breath", 5) * (tired - 0.5);
            heavy = KinematicRig.clamp(2 * (tired - 0.4), 0, 1);
            reason += ", breathes hard";
        }
        return wait * slow;
    }

    private double span(String name, double a, double b) {
        return KinematicRig.lerp(n(name + "From", a), n(name + "To", b), rng.nextDouble());
    }

    @Nullable
    double[] lead(@Nullable Object foe) {
        Habit h = foe == null ? null : habits.get(foe);
        if (h == null
                || h.seen
                        < Math.round(
                                KinematicRig.lerp(
                                        n("learnsSlow", 3),
                                        n("learnsFast", 2),
                                        mind.temper.clever()))) return null;
        double q = n("lead", 0.8),
                most = n("leadMost", 8) * Math.sqrt(s),
                d = Math.hypot(h.side, h.out) * q,
                k = d > most ? most / d * q : q;
        return new double[] {h.side * k, h.out * k};
    }

    String status() {
        StringBuilder b = new StringBuilder(rages() ? "rages, " + chain + " blows to go" : reason);
        blows.forEach((k, v) ->
                b.append(
                        String.format(
                                "%s%s %.0f of %.0f", b.isEmpty() ? "" : ", ", k, v.hit, v.used)));
        for (Habit h : habits.values())
            if (h.seen > 1)
                b.append(
                        String.format(
                                ", they dodge %.0f to its %s and %.0f %s",
                                Math.abs(h.side),
                                h.side > 0 ? "left" : "right",
                                Math.abs(h.out),
                                h.out > 0 ? "away" : "closer"));
        return b.toString();
    }
}
