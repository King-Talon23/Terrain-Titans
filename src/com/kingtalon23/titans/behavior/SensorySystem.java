package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.KinematicRig;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

import javax.annotation.Nullable;

public final class SensorySystem {
    public enum Kind {
        HIT("a block of it was hit", 1, 5, 0.3),
        WEIGHT("weight moving on it", 0.8, 3, 1.2),
        LANDED("its own blow landed", 0.75, 3, 3),
        STEPS("running or jumping near its feet", 0.6, 2.5, 5),
        SHOT("hit from a distance", 0.55, 4, 8),
        SEEN("seen there last", 0.9, 5, 1);
        public final String what;
        final double sure, seconds, off;

        Kind(String what, double sure, double seconds, double off) {
            this.what = what;
            this.sure = sure;
            this.seconds = seconds;
            this.off = off;
        }
    }

    public static final class Clue {
        public final Kind kind;
        public final boolean body;
        public final double since, lasts;
        private final Supplier<Vector3d> where;
        private final Vector3d off;
        private double share = 1;
        @Nullable public String on;

        private Clue(
                Kind kind,
                boolean body,
                double since,
                double lasts,
                Supplier<Vector3d> where,
                Vector3d off) {
            this.kind = kind;
            this.body = body;
            this.since = since;
            this.lasts = lasts;
            this.where = where;
            this.off = off;
        }

        @Nullable
        public Vector3d place() {
            Vector3d v = where.get();
            return v == null ? null : new Vector3d(v).add(off);
        }

        public double sure(double now) {
            return kind.sure * share * Math.max(0, 1 - (now - since) / lasts);
        }

        public double age(double now) {
            return now - since;
        }
    }

    private final double s;
    private final Random rng;
    private final List<Clue> all = new ArrayList<>();

    public SensorySystem(double scale, Random rng) {
        s = scale;
        this.rng = rng;
    }

    public void add(Kind kind, boolean body, double now, double skill, Supplier<Vector3d> where) {
        add(kind, body, null, now, skill, where);
    }

    public void add(
            Kind kind,
            boolean body,
            @Nullable String on,
            double now,
            double skill,
            Supplier<Vector3d> where) {
        double a = rng.nextDouble() * Math.PI * 2,
                r = kind.off * s * (1.5 - skill) * Math.sqrt(rng.nextDouble());
        all.removeIf(c -> c.kind == kind || c.sure(now) <= 0);
        all.add(
                new Clue(
                        kind,
                        body,
                        now,
                        kind.seconds * (0.8 + 0.5 * skill) * Math.sqrt(s),
                        where,
                        new Vector3d(Math.cos(a) * r, 0, Math.sin(a) * r)));
        all.get(all.size() - 1).on = on;
    }

    @Nullable
    public Clue best(double now) {
        all.removeIf(c -> c.sure(now) < 0.08 || c.place() == null);
        Clue best = null;
        for (Clue c : all) if (best == null || c.sure(now) > best.sure(now)) best = c;
        return best;
    }

    public void used(Clue c) {
        c.share *= 0.45;
    }

    public void drop(Clue c) {
        all.remove(c);
    }

    public void drop(Kind k) {
        all.removeIf(c -> c.kind == k);
    }

    public void clear() {
        all.clear();
    }

    public Vector3d anywhere(Vector3d centre, double y) {
        double a = rng.nextDouble() * Math.PI * 2,
                r = s * Math.sqrt(KinematicRig.lerp(10 * 10, 32 * 32, rng.nextDouble()));
        return new Vector3d(centre.x + Math.cos(a) * r, y, centre.z + Math.sin(a) * r);
    }
}
