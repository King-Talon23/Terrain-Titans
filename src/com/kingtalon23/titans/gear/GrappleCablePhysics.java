package com.kingtalon23.titans.gear;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.combat.MoveLibrary;

import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.annotation.Nullable;

public final class GrappleCablePhysics {
    static final Map<String, Double> set = new LinkedHashMap<>();

    public static double g(String name) {
        return set.getOrDefault(name, 0.0);
    }

    static void read(JsonObject o) {
        for (Map.Entry<String, JsonElement> e : o.entrySet())
            if (!e.getKey().startsWith("_") && MoveLibrary.scalar(e.getValue()))
                set.put(e.getKey(), MoveLibrary.num(e.getValue()));
    }

    static final double FALL = 32;
    private static final int SPAN = 4;

    final Vector3d v = new Vector3d();
    final Vector3d real = new Vector3d();
    private final ArrayDeque<Vector3d> was = new ArrayDeque<>(), wanted = new ArrayDeque<>();
    private double extra, flies;
    private int off;
    double length, dist, blocked;
    boolean hangs;
    boolean taut, guarded;

    private static final double MOVES = 3;
    private final Vector3d own = new Vector3d();
    private int still;
    private boolean moved;

    void seen(Vector3d at, double dt) {
        seen(at, new Vector3d(), dt);
    }

    void seen(Vector3d at, Vector3d told, double dt) {
        own.set(told);
        double far = was.isEmpty() ? 0 : was.peekLast().distance(at);
        if (far > 2.5 + 3 * Math.max(own.length(), real.length()) * dt) was.clear();
        still = !was.isEmpty() && far < 1e-3 ? still + 1 : 0;
        if (!was.isEmpty()) moved = false;
        was.addLast(new Vector3d(at));
        while (was.size() > SPAN + 1) was.pollFirst();
        real.set(at).sub(was.peekFirst());
        if (was.size() == 1) real.zero();
        else real.div((was.size() - 1) * dt);
        if (trusts(real)) real.set(own);
    }

    private boolean trusts(Vector3d measured) {
        return !moved && still < 10 && measured.length() < 0.5 && own.length() > MOVES;
    }

    Vector3d lately(double dt) {
        int n = Math.min(3, was.size() - 1), i = 0;
        if (n < 1) return trusts(new Vector3d()) ? new Vector3d(own) : new Vector3d();
        Vector3d from = was.peekLast();
        for (java.util.Iterator<Vector3d> it = was.descendingIterator();
                it.hasNext() && i <= n;
                i++) from = it.next();
        Vector3d v = new Vector3d(was.peekLast()).sub(from).div(n * dt);
        return trusts(v) ? v.set(own) : v;
    }

    void forget() {
        was.clear();
        real.zero();
        still = 0;
        moved = true;
    }

    private double most() {
        return g("topSpeed") + extra;
    }

    void begin(Vector3d at, Vector3d anchor) {
        begin();
        dist = at.distance(anchor);
        length = Math.max(dist, g("shortest"));
        hangs = dist < length;
    }

    void begin() {
        v.set(real);
        extra = flies = blocked = 0;
        off = 0;
        taut = guarded = hangs = false;
        wanted.clear();
        if (v.length() > g("topSpeed") * 1.2) v.normalize(g("topSpeed") * 1.2);
    }

    void pull(
            double dt,
            Vector3d at,
            Vector3d anchor,
            Vector3d carried,
            Vector3d look,
            @Nullable Vector3d wish,
            double clear,
            double ahead,
            double delay) {
        if (hangs) {
            dist = at.distance(anchor);
            begin();
            if (dist < length) {
                hangs = true;
                return;
            }
        }
        meets(dt, delay);
        if (clear < 0.05 && v.y < 0) v.y = 0;
        Vector3d rel = new Vector3d(v).sub(carried),
                to = new Vector3d(anchor).sub(at).fma(-Math.min(delay, 0.2), rel);
        dist = to.length();
        if (dist < 1e-6) to.set(0, 1, 0);
        else to.div(dist);

        flies = Math.max(0, flies - dt);
        if (flies > 0) {
            length = Math.max(dist, g("shortest"));
            taut = false;
            remember(dt, delay, carried, rel);
            return;
        }
        double before = rel.length(), away = Math.max(0, -v.dot(to));
        rel.y -= FALL * g("gravity") * dt;
        double drive = g("steer"), upTo = g("driveTo");
        for (Vector3d w : new Vector3d[] {look, wish})
            if (w != null) {
                Vector3d s = new Vector3d(w);
                s.fma(-s.dot(to), to);
                double n = s.length();
                if (n < 0.05) continue;
                double room = upTo - Math.max(rel.dot(s), v.dot(s)) / n;
                if (room > 0) rel.fma(Math.min(drive * dt, room / n), s);
            }
        double in = rel.dot(to);
        Vector3d side = new Vector3d(rel).fma(-in, to);
        taut = dist > length - 0.05;
        double low = KinematicRig.clamp(1 - (clear - 0.5) / Math.max(0.5, g("clear")), 0, 1),
                near = KinematicRig.clamp((ahead - 1.5) / 4, 0, 1);
        double reel = KinematicRig.lerp(g("reel"), g("lift"), low) * near, least = g("shortest");
        if (taut) {
            length = Math.max(Math.min(length, least), length - reel * dt);
            boolean runs = dist - length > g("gives");
            if (runs) length = dist - g("gives");
            double need =
                    (length > least ? reel : 0) + KinematicRig.clamp(5 * (dist - length), 0, 12);
            need = Math.min(need, g("catches") - Math.max(0, carried.dot(to)));
            if (in < need) {
                double now = Math.min(need, in + g("grip") * dt), n = side.length();
                if (in < 0 && n > 0.5) {
                    double out = Math.min(-in, away),
                            rest = Math.min(out, Math.max(0, -now)),
                            all = Math.sqrt(n * n + out * out - rest * rest);
                    side.mul(KinematicRig.lerp(1, all / n, g("turns")));
                }
                in = now;
            }
        } else length = Math.max(Math.max(dist, Math.min(length, least)), length - g("slack") * dt);
        side.mul(Math.exp(-g("swingLoss") * dt));
        rel.set(side).fma(in, to);
        if (low > 0 && dist > least && to.y > 0.1 && rel.y < g("lift") * 0.5 * low)
            rel.y += (g("lift") * 0.5 * low - rel.y) * Math.min(1, 12 * dt);
        double top = Math.max(most(), before - 60 * dt);
        if (rel.length() > top) {
            Vector3d less = new Vector3d(rel).normalize(top);
            if (new Vector3d(less).add(carried).length() < new Vector3d(rel).add(carried).length())
                rel.set(less);
        }
        extra = Math.max(0, extra - g("burst") * dt);
        remember(dt, delay, carried, rel);
    }

    private void remember(double dt, double delay, Vector3d carried, Vector3d rel) {
        v.set(rel).add(carried);
        double hard = 1.2 * g("topSpeed") + extra;
        if (v.length() > hard) v.normalize(hard);
        wanted.addLast(new Vector3d(v));
        while (wanted.size() > Math.round(delay / dt + SPAN / 2.0) + 1) wanted.pollFirst();
    }

    private void meets(double dt, double delay) {
        guarded = real.length() > 1.3 * most() + 4;
        if (wanted.size() <= Math.round(delay / dt + SPAN / 2.0)) return;
        Vector3d then = wanted.peekFirst();
        double fast = then.length(), miss = real.distance(then);
        off = miss > 4 + 0.35 * fast ? off + 1 : 0;
        blocked =
                off > 2 && real.length() < 0.4 * fast
                        ? blocked + dt
                        : Math.max(0, blocked - 2 * dt);
        if (off > 2 && real.length() < fast) v.lerp(real, 0.25);
    }

    Vector3d send(double dt) {
        return new Vector3d(v).add(0, 0.5 * FALL * dt * Math.max(1, Math.round(g("every"))), 0);
    }

    void burst(Vector3d look) {
        Vector3d d = new Vector3d(look).normalize();
        double fast = Math.max(g("burst"), Math.max(0, v.dot(d)) + g("burstAdds"));
        v.set(d)
                .mul(Math.min(fast, g("topSpeed") * 1.2 + g("burstAdds")))
                .add(0, g("burstUp") * KinematicRig.clamp(1 + 1.6 * d.y, 0, 1), 0);
        extra = Math.max(0, v.length() - g("topSpeed"));
        flies = g("burstSeconds");
        wanted.clear();
        off = 0;
    }

    public interface Solid {
        boolean at(int x, int y, int z);
    }

    public static double ray(Vector3d from, Vector3d dir, double far, Solid s, int[] hit) {
        int[] c = {(int) Math.floor(from.x), (int) Math.floor(from.y), (int) Math.floor(from.z)},
                step = new int[3];
        double[] next = new double[3], per = new double[3];
        for (int i = 0; i < 3; i++) {
            double d = dir.get(i), o = from.get(i);
            step[i] = d > 0 ? 1 : d < 0 ? -1 : 0;
            per[i] = d == 0 ? 1e18 : Math.abs(1 / d);
            next[i] = d == 0 ? 1e18 : (d > 0 ? c[i] + 1 - o : o - c[i]) * per[i];
        }
        double t = 0;
        while (t <= far) {
            if (s.at(c[0], c[1], c[2])) {
                System.arraycopy(c, 0, hit, 0, 3);
                return t;
            }
            int i = next[0] < next[1] ? next[0] < next[2] ? 0 : 2 : next[1] < next[2] ? 1 : 2;
            t = next[i];
            next[i] += per[i];
            c[i] += step[i];
        }
        return -1;
    }
}
