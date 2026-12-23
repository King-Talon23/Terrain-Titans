package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.FlyingBody;
import com.kingtalon23.titans.body.KinematicRig;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.annotation.Nullable;

public final class TerritoryScout {
    public record Spot(double x, double y, double z, double worth, double edge) {}

    private final FlyingBody k;
    private final Random rng;
    private final List<double[]> bad = new ArrayList<>();
    public final List<Spot> spots = new ArrayList<>();
    public final Vector3d home = new Vector3d();
    private double time;
    private int again;

    public TerritoryScout(FlyingBody k, long seed) {
        this.k = k;
        rng = new Random(seed * 211 + 9);
    }

    public void refuse(double x, double z, double seconds) {
        bad.add(new double[] {x, z, time + seconds});
        spots.removeIf(p -> Math.hypot(p.x - x, p.z - z) < 12 * k.s);
    }

    public static final int FEELS = 300;
    private final java.util.Map<Long, Double> sure = new java.util.HashMap<>();
    private final double[] col = new double[2];
    @Nullable private Spot feels;
    private int felt;
    @Nullable private List<Spot> row;
    private int next;

    private static long key(double x, double z) {
        return (long) Math.floor(x) << 32 ^ (long) Math.floor(z) & 0xffffffffL;
    }

    public boolean sure(double x, double z) {
        return k.sky == null || sure.getOrDefault(key(x, z), -1.0) > time;
    }

    @Nullable
    public String bars(double px, double py, double pz, int i) {
        double s = k.s,
                r =
                        i < 80
                                ? 14 * s * Math.sqrt(i / 80.0)
                                : 0.9 * k.span * Math.sqrt((i - 80) / 220.0),
                a = i * 2.39996,
                x = px + Math.sin(a) * r,
                z = pz + Math.cos(a) * r;
        k.sky.column(
                (int) Math.floor(x),
                (int) Math.floor(z),
                (int) Math.ceil(py + 60 * s + 10),
                (int) Math.floor(py - 4),
                col);
        if (Double.isNaN(col[1])) {
            if (!Double.isNaN(k.land.known(x, z))) return null;
            k.sky.column(
                    (int) Math.floor(x),
                    (int) Math.floor(z),
                    (int) Math.floor(py),
                    (int) Math.floor(py - 250),
                    col);
            return Double.isNaN(col[1]) ? "" : null;
        }
        boolean near = r < 14 * s;
        if (near
                ? col[0] >= py + 5.5 * s + 2.5 || col[1] >= Math.max(py, col[0]) + 3 * s + 2.5
                : col[1] >= py + 10 * s + 2.5)
            return String.format(
                    "%s, %.0f blocks higher",
                    col[1] - col[0] < 2 ? "the ground rises" : "something stands there",
                    col[1] - py);
        return near && i % 10 == 0 && !k.open(x, z) ? "somebody lives there" : null;
    }

    @Nullable
    private Boolean feel(Spot p, int many) {
        if (k.sky == null) return true;
        if (feels == null || feels.x != p.x || feels.z != p.z) {
            feels = p;
            felt = 0;
        }
        for (int i = 0; i < many && felt < FEELS; i++) {
            String no = bars(p.x, p.y, p.z, felt++ * 113 % FEELS);
            if (no == null) continue;
            feels = null;
            if (no.isEmpty()) bad.add(new double[] {p.x, p.z, time + 8});
            else {
                refuse(p.x, p.z, 900);
                against.merge(no.replaceAll(",.*", ""), 1, Integer::sum);
            }
            return false;
        }
        if (felt < FEELS) return null;
        feels = null;
        sure.put(key(p.x, p.z), time + 150);
        return true;
    }

    public void hunts() {
        row = null;
        against.clear();
    }

    public boolean hunting() {
        return row != null;
    }

    @Nullable
    public Spot hunt(double x, double z, double within) {
        if (row == null) {
            row = all(x, z, within);
            next = 0;
        }
        while (next < row.size()) {
            Spot p = row.get(next);
            if (sure(p.x, p.z)) {
                row = null;
                return p;
            }
            if (look(p.x, p.z) == null) {
                next++;
                continue;
            }
            Boolean will = feel(p, 24);
            if (will == null) return null;
            if (will) {
                row = null;
                return p;
            }
            next++;
            return null;
        }
        row = null;
        return null;
    }

    void tick(double dt) {
        time += dt;
        if (row == null) {
            Spot p = feels;
            if (p == null)
                for (Spot o : spots) if (!sure(o.x, o.z) && (p == null || o.worth > p.worth)) p = o;
            if (p != null) feel(p, 6);
        }
        if (sure.size() > 200) sure.values().removeIf(u -> u < time);
        bad.removeIf(b -> b[2] < time);
        double range = k.n("home", 250);
        for (int i = 0; i < 3; i++) {
            double a = rng.nextDouble() * 6.3,
                    d = (i == 0 ? range : 150 * k.s + 30) * Math.sqrt(rng.nextDouble());
            Vector3d c = i == 0 ? home : k.pos;
            k.land.top(c.x + Math.sin(a) * d, c.z + Math.cos(a) * d, k.pos.y);
        }
        if (!spots.isEmpty() && rng.nextInt(20) == 0) {
            Spot p = spots.get(again++ % spots.size()), q = look(p.x, p.z);
            if (q == null) spots.remove(p);
            else spots.set(spots.indexOf(p), q);
        }
        double a = rng.nextDouble() * 6.3,
                d = 140 * k.s * Math.sqrt(rng.nextDouble()),
                x = k.pos.x + Math.sin(a) * d,
                z = k.pos.z + Math.cos(a) * d;
        if (Math.hypot(x - home.x, z - home.z) < range) remember(look(x, z));
    }

    private void remember(@Nullable Spot p) {
        if (p == null) return;
        for (int i = 0; i < spots.size(); i++)
            if (Math.hypot(spots.get(i).x - p.x, spots.get(i).z - p.z) < 22 * k.s) {
                if (p.worth > spots.get(i).worth) spots.set(i, p);
                return;
            }
        spots.add(p);
        if (spots.size() > 16) {
            Spot w = p;
            for (Spot o : spots) if (o.worth < w.worth) w = o;
            spots.remove(w);
        }
    }

    private final java.util.Map<String, Integer> against = new java.util.TreeMap<>();
    private String last = "";

    boolean spoilt(double x, double z) {
        last = "";
        return look(x, z) == null && !last.equals("not seen yet") && !last.equals("tried already");
    }

    @Nullable
    private Spot no(String why) {
        last = why;
        against.merge(why, 1, Integer::sum);
        return null;
    }

    public String why() {
        return against.isEmpty()
                ? "nothing seen of it"
                : against.entrySet().stream()
                        .sorted((a, b) -> b.getValue() - a.getValue())
                        .map(e -> e.getKey() + " " + e.getValue() + "x")
                        .collect(java.util.stream.Collectors.joining(", "));
    }

    @Nullable
    Spot look(double x, double z) {
        double s = k.s,
                y = k.land.known(x, z),
                worst = 0,
                round = 0,
                drop = 0,
                edge = Double.NaN,
                steps = 5 * s + 2,
                low = 3 * s + 2;
        if (Double.isNaN(y)) return no("not seen yet");
        if (k.land.cover(x, z) > y + low) return no("something stands there");
        for (double[] b : bad)
            if (Math.hypot(b[0] - x, b[1] - z) < 12 * s) return no("tried already");
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4,
                    sn = Math.sin(a),
                    cs = Math.cos(a),
                    f = k.land.known(x + sn * 7 * s, z + cs * 7 * s);
            if (Double.isNaN(f)) return no("not seen yet");
            if (Math.abs(f - y) > steps) return no("too uneven");
            if (k.land.cover(x + sn * 7 * s, z + cs * 7 * s) > Math.max(y, f) + low)
                return no("something stands there");
            worst = Math.max(worst, Math.abs(f - y));
            for (double r : new double[] {0.3, 0.55, 0.85}) {
                double c = k.land.cover(x + sn * r * k.span, z + cs * r * k.span);
                if (Double.isNaN(c)) return no("not seen yet");
                if (c > y + 9 * s + 2) return no("no room for its wings");
            }
            double g = k.land.known(x + sn * 45 * s, z + cs * 45 * s),
                    h = k.land.known(x + sn * 20 * s, z + cs * 20 * s);
            if (Double.isNaN(g)) continue;
            if (g > y + 14 * s) return no("under a cliff");
            round += (y - g) / 8;
            double falls = Math.min(y - g, Double.isNaN(h) ? 0 : 2 * (y - h));
            if (falls > drop) {
                drop = falls;
                if (falls > 6 * s + 2) edge = a;
            }
        }
        if (k.wet(x, y, z)) return no("water");
        if (!k.open(x, z)) return no("somebody lives there");
        return new Spot(
                x,
                y,
                z,
                0.6 * KinematicRig.clamp(round, -20, 45)
                        + 0.5 * Math.min(30, drop)
                        - 3 * worst / Math.max(0.6, s)
                        + 3 * rng.nextDouble(),
                edge);
    }

    @Nullable
    public Spot best(
            double x, double z, double within, double far, java.util.function.Predicate<Spot> may) {
        Spot to = null;
        double most = -1e9;
        for (Spot p : spots) {
            double d = Math.hypot(p.x - x, p.z - z),
                    like = p.worth - far * d / k.s + 8 * rng.nextDouble();
            if (d < within && like > most && sure(p.x, p.z) && may.test(p)) {
                most = like;
                to = p;
            }
        }
        return to;
    }

    @Nullable
    public Spot near(double x, double z, double within) {
        List<Spot> l = all(x, z, within);
        return l.isEmpty() ? null : l.get(0);
    }

    private List<Spot> all(double x, double z, double within) {
        List<Spot> l = new ArrayList<>();
        List<Double> likes = new ArrayList<>();
        double high = k.land.known(x, z);
        for (double r = 0; r <= within; r += 5)
            for (int i = 0; i < Math.max(1, (int) (r * 0.6)); i++) {
                double a = i * 2 * Math.PI / Math.max(1, (int) (r * 0.6));
                Spot p = look(x + Math.sin(a) * r, z + Math.cos(a) * r);
                if (p == null) continue;
                double like =
                        0.35 * p.worth
                                - 0.7 * r / k.s
                                - (Double.isNaN(high) ? 0 : 0.8 * Math.max(0, high - p.y - 6));
                int i0 = 0;
                while (i0 < likes.size() && likes.get(i0) >= like) i0++;
                l.add(i0, p);
                likes.add(i0, like);
            }
        return l;
    }

    public double high(double x, double z, double r) {
        double top = -1e9;
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI / 4,
                    d = i == 8 ? 0 : r,
                    f = k.land.cover(x + Math.sin(a) * d, z + Math.cos(a) * d);
            if (!Double.isNaN(f)) top = Math.max(top, f);
        }
        return top < -1e8 ? k.pos.y - k.stand - 30 * k.s : top;
    }
}
