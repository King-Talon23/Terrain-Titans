package com.kingtalon23.titans.gear;

import com.kingtalon23.titans.core.TitanHealthConfig;

import org.joml.Vector3d;
import org.joml.Vector3i;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

public final class TitanBladeGeometry {
    public enum Kind {
        AIR,
        ROCK,
        ORE,
        CAGE,
        HEART
    }

    private static final int[][] N6 = {
        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    public static Vector3i face(
            Vector3d eye, Vector3d look, Vector3i at, Predicate<Vector3i> open) {
        double near = -1e9, far = 1e9;
        int axis = -1;
        for (int i = 0; i < 3; i++) {
            double o = eye.get(i), d = look.get(i), lo = at.get(i), hi = lo + 1;
            if (Math.abs(d) < 1e-9) {
                if (o < lo || o > hi) far = -1e9;
                continue;
            }
            double a = (lo - o) / d, b = (hi - o) / d;
            if (Math.min(a, b) > near) {
                near = Math.min(a, b);
                axis = i;
            }
            far = Math.min(far, Math.max(a, b));
        }
        if (axis >= 0 && near >= 0 && near <= far) {
            Vector3i n = new Vector3i().setComponent(axis, look.get(axis) > 0 ? -1 : 1);
            if (open.test(new Vector3i(at).add(n))) return n;
        }
        Vector3d to = new Vector3d(eye).sub(at.x + 0.5, at.y + 0.5, at.z + 0.5);
        Vector3i best = null;
        for (boolean free : new boolean[] {true, false}) {
            for (int[] d : N6) {
                Vector3i n = new Vector3i(d[0], d[1], d[2]);
                if ((!free || open.test(new Vector3i(at).add(n)))
                        && (best == null || to.dot(n.x, n.y, n.z) > to.dot(best.x, best.y, best.z)))
                    best = n;
            }
            if (best != null) break;
        }
        return best;
    }

    public static List<Vector3i> line(
            Vector3i at,
            Vector3i face,
            int deep,
            java.util.function.Function<Vector3i, Kind> what) {
        List<Vector3i> out = new ArrayList<>();
        for (int i = 0; i < deep; i++) {
            Vector3i v = new Vector3i(at).sub(face.x * i, face.y * i, face.z * i);
            Kind k = what.apply(v);
            if (k == Kind.AIR) break;
            out.add(v);
            if (k == Kind.HEART || k == Kind.CAGE) break;
        }
        return out;
    }

    public static final class Lay {
        public final Vector3i face;
        public final int n, a, b, sign;
        public final double slope, per;

        Lay(Vector3i face, Vector3d dir) {
            this(face, dir, 0.2);
        }

        public Lay(Vector3i face, Vector3d dir, double snaps) {
            this.face = face;
            n = face.x != 0 ? 0 : face.y != 0 ? 1 : 2;
            int u = (n + 1) % 3, v = (n + 2) % 3;
            a = Math.abs(dir.get(u)) >= Math.abs(dir.get(v)) ? u : v;
            b = a == u ? v : u;
            sign = dir.get(a) < 0 ? -1 : 1;
            double k = Math.abs(dir.get(a)) < 1e-6 ? 0 : dir.get(b) / Math.abs(dir.get(a));
            slope = Math.abs(k) < snaps ? 0 : k;
            per = Math.sqrt(1 + slope * slope);
        }

        Vector3i cell(Vector3i from, int i, int beside, int above) {
            Vector3i c = new Vector3i(from);
            c.setComponent(a, c.get(a) + sign * i);
            c.setComponent(b, c.get(b) + (int) Math.round(slope * i) + beside);
            c.setComponent(n, c.get(n) + face.get(n) * above);
            return c;
        }

        public int side(Vector3d to) {
            return to.get(b) < 0 ? -1 : 1;
        }

        int rows() {
            return (int) Math.round(2 * per);
        }

        public int steps(double length) {
            return Math.max(1, (int) Math.round(length / per));
        }
    }

    public static final class Sweep {
        public final Lay l;
        public final int beside, way;
        final java.util.function.Function<Vector3i, Kind> what;
        private final Vector3i from;
        private final int[] h;
        private final int gap, rise;
        private int i;

        public Sweep(
                Lay l,
                Vector3i from,
                int beside,
                int first,
                int way,
                int gap,
                int rise,
                java.util.function.Function<Vector3i, Kind> what) {
            this.l = l;
            this.from = new Vector3i(from);
            this.beside = beside;
            this.way = way;
            this.gap = gap;
            this.rise = rise;
            this.what = what;
            i = first;
            h = new int[l.rows()];
            if (first != 0) for (int r = 0; r < h.length; r++) follow(0, r);
        }

        private int off(int r) {
            return r == 2 ? -beside : r * beside;
        }

        private boolean follow(int i, int r) {
            int off = off(r);
            if (what.apply(l.cell(from, i, off, h[r])) == Kind.AIR) {
                for (int k = 1; k <= gap; k++)
                    if (what.apply(l.cell(from, i, off, h[r] - k)) != Kind.AIR) {
                        h[r] -= k;
                        return true;
                    }
                return false;
            }
            for (int k = 1; k <= rise + 1; k++)
                if (what.apply(l.cell(from, i, off, h[r] + k)) == Kind.AIR) {
                    h[r] += k - 1;
                    break;
                }
            return true;
        }

        public int finds() {
            int near = -1;
            for (int r = 0; r < h.length; r++) {
                int was = h[r];
                if (follow(i, r) && (near < 0 || Math.abs(h[r] - was) < near))
                    near = Math.abs(h[r] - was);
                h[r] = was;
            }
            return near;
        }

        public Vector3i at() {
            return l.cell(from, i, 0, h[0]);
        }

        public List<Vector3i> step(int deep, Predicate<Vector3i> reach) {
            List<Vector3i> out = new ArrayList<>();
            for (int r = 0; r < h.length; r++) {
                if (!follow(i, r)) continue;
                for (int k = 0; k < deep; k++) {
                    Vector3i c = l.cell(from, i, off(r), h[r] - k);
                    Kind is = what.apply(c);
                    if (is == Kind.AIR || !reach.test(c)) continue;
                    out.add(c);
                    if (is == Kind.HEART) break;
                }
            }
            i += way;
            return out;
        }
    }

    public static double reach(double middle, double length, int deep) {
        return Math.hypot(middle, length / 2) + deep;
    }

    public static int arc(int step, int n, int deep) {
        return Math.abs(step) > n / 4.0 ? Math.max(1, deep - 1) : deep;
    }

    public static Vector3i across(Vector3i face, Vector3d left, Vector3d look) {
        int n = face.x != 0 ? 0 : face.y != 0 ? 1 : 2, best = -1;
        if (new Vector3d(left).setComponent(n, 0).length() >= 0.5 * left.length()) return face;
        for (int i = 0; i < 3; i++)
            if (i != n && (best < 0 || Math.abs(look.get(i)) > Math.abs(look.get(best)))) best = i;
        return new Vector3i().setComponent(best, look.get(best) > 0 ? -1 : 1);
    }

    public static double longer(double speed, double most, double at) {
        double from = TitanHealthConfig.speed.getOrDefault("from", 7f);
        return Double.isNaN(speed)
                ? 1
                : 1 + most * Math.max(0, Math.min(1, (speed - from) / Math.max(1e-6, at - from)));
    }

    public static double factor(double speed) {
        double from = TitanHealthConfig.speed.getOrDefault("from", 7f),
                to = TitanHealthConfig.speed.getOrDefault("to", 25f),
                most = TitanHealthConfig.speed.getOrDefault("most", 2.5f);
        return Double.isNaN(speed)
                ? 1
                : 1
                        + (most - 1)
                                * Math.max(
                                        0, Math.min(1, (speed - from) / Math.max(1e-6, to - from)));
    }

    private TitanBladeGeometry() {}
}
