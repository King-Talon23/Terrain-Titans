package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class MammothShape extends TitanShape {
    public static final String[] LEGS = {"leg_l1", "leg_r1", "leg_l2", "leg_r2"};
    public static final String[] TRUNK = {"trunk1", "trunk2", "trunk3", "trunk4"};

    private final Map<String, V[]> bent = new HashMap<>();
    private final Map<String, V[]> tusks = new HashMap<>();
    private final List<V> trunkAt = new ArrayList<>();
    public final double legL, hump, tuskL, shag, bodyY, bodyRx, bodyRy, bodyRz, belly;

    public MammothShape(TitanSkin skin, long seed, double scale, String cls) {
        super(
                TitanSpecies.of("mammoth"),
                skin,
                seed,
                scale,
                cls == null ? TitanHealthConfig.classFor(44 * scale) : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 211);
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 4505);
        double tuskMore = lerp(rv, 0.82, 1.2),
                curlK = lerp(rv, 0.7, 1.4),
                humpMore = lerp(rv, 0.85, 1.3),
                shagMore = lerp(rv, 0.8, 1.3);
        int shortSide = rv.nextDouble() < 0.3 ? (rv.nextBoolean() ? 1 : -1) : 0;
        final int form = rv.nextInt(3);
        if (form == 1) {
            tuskMore *= 1.15;
            curlK = 1.6;
        } else if (form == 2) {
            tuskMore *= 0.62;
            shortSide = 0;
        }
        legL = lerp(r, 0.94, 1.08);
        hump = lerp(r, 0.85, 1.2) * humpMore;
        tuskL = lerp(r, 0.88, 1.15) * tuskMore;
        shag = lerp(r, 0.8, 1.2) * shagMore;
        double fat = lerp(r, 0.95, 1.06);
        double hipY = 18.5 * legL;
        bodyY = hipY + 4.5;
        bodyRx = 10.2 * fat;
        bodyRy = 8.6;
        bodyRz = 17;
        belly = bodyY - bodyRy * 0.82;

        Part body = part("body", null, new V(0, bodyY, 0), null, 0, 0, 0, 0.7, true);
        body.ell(p(0, bodyY, -1), bodyRx, bodyRy, bodyRz);
        body.ell(p(0, bodyY + 4.5 + 2.2 * hump, 6.5), 8.2 * fat, 5.6 + 1.6 * hump, 8.6);
        body.ell(p(0, bodyY + 2.4, 1), 9.2 * fat, 6.4, 13);
        body.ell(p(0, bodyY - 0.6, -11.5), 9.4 * fat, 7.4, 7.6);
        body.cap(p(0, bodyY + 1.5, -17.5), p(0, bodyY - 5.5, -20), 1.5, 0.9);
        body.ell(p(0, bodyY + 3.8, 14.5), 7.0, 7.6, 5.4);

        for (int i = 0; i < 4; i++) {
            String n = LEGS[i];
            int d = i % 2 == 0 ? 1 : -1;
            boolean front = i < 2;
            double z = front ? 11.2 : -11.4, y = front ? hipY + 0.6 : hipY - 0.4, x = d * 6.4;
            V hip = new V(x, y, z),
                    foot = new V(x + d * 0.4, 0, z + (front ? 0.6 : -0.3)),
                    knee = new V(x + d * 0.2, y * 0.48, z + (front ? 1.45 : 0.9));
            bent.put(n, new V[] {hip, knee, foot});
            V ua = knee.sub(hip).norm(), la = foot.sub(knee).norm();
            Part up = part(n + "_upper", body, hip, ua, 2.6, 1.2, 3.4, 0.3, false);
            up.rootLen = 1.2;
            up.rootR = 0.6;
            up.seat = 0.6;
            up.cap(p(hip.add(ua.mul(1.4))), p(knee), 3.55, 3.0);
            Part lo = part(n + "_lower", up, knee, la, 2.4, 1.0, 3.0, 0.25, false);
            lo.rootLen = 0.8;
            lo.rootR = 0.4;
            lo.seat = 0.5;
            lo.cap(p(knee.add(la.mul(1.1))), p(foot.add(new V(0, 3.1, 0))), 2.95, 2.8);
            Part pad =
                    part(
                            n + "_foot",
                            lo,
                            foot.add(new V(0, 2.7, 0)),
                            new V(0, -1, 0),
                            2.1,
                            0.8,
                            2.6,
                            0.16,
                            false);
            pad.rootLen = 0.5;
            pad.rootR = 0.3;
            pad.seat = 0.3;
            pad.sole = true;
            pad.ell(p(foot.add(new V(0, 1.7, 0))), 3.5, 2.1, 3.6);
        }

        V neck = new V(0, bodyY + 4.6, 16.5);
        Part head = part("head", body, neck, new V(0, 0.15, 1), 4.2, 1.4, 4.8, 0.35, false);
        head.rootLen = 1.4;
        head.rootR = 0.8;
        head.seat = 1.0;
        V hc = new V(0, bodyY + 7.0, 21.8);
        head.ell(hc, 6.9, 7.8, 6.2);
        head.ell(hc.add(new V(0, 5.2, -1.6)), 5.6, 5.6, 4.8);
        for (int d = -1; d <= 1; d += 2)
            head.cap(
                    p(hc.add(new V(d * 5.0, 1.6, 4.0))),
                    p(hc.add(new V(d * 1.2, 2.4, 5.2))),
                    1.7,
                    1.9);
        for (int d = -1; d <= 1; d += 2)
            head.ell(p(hc.add(new V(d * 5.6, 0.4, -3.4))), 1.3, 3.6, 3.0);
        head.ell(p(hc.add(new V(0, -4.0, 3.2))), 3.6, 2.6, 2.8);

        V t0 = hc.add(new V(0, -3.0, 5.6));
        double tl = lerp(r, 0.95, 1.05);
        V[] tp = {
            t0,
            t0.add(new V(0, -7.2 * tl, 1.6)),
            t0.add(new V(0, -14.4 * tl, 2.2)),
            t0.add(new V(0, -21.0 * tl, 1.6)),
            t0.add(new V(0, -25.6 * tl, 3.4))
        };
        double[] tr = {2.7, 2.35, 2.0, 1.7, 1.45};
        Part prev = head;
        for (int i = 0; i < 4; i++) {
            V a = tp[i], b = tp[i + 1], ax = b.sub(a).norm();
            Part t = part(TRUNK[i], prev, a, ax, tr[i] * 0.8, 0.6, tr[i] * 0.95, 0.12, false);
            t.rootLen = 0.5;
            t.rootR = 0.25;
            t.seat = 0.4;
            t.cap(p(a.add(ax.mul(0.7))), p(b), tr[i], tr[i + 1]);
            if (i == 3) t.ell(p(b.add(new V(0, 0.3, 0.9))), 1.6, 1.3, 1.8);
            trunkAt.add(a);
            prev = t;
        }
        trunkAt.add(tp[4]);

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            double k = tuskL * (d == shortSide ? 0.72 : 1), curl = lerp(r, 0.85, 1.15) * curlK;
            V root = hc.add(new V(d * 4.2, -3.2, 4.4));
            V[] c =
                    form == 0
                            ? new V[] {
                                root,
                                root.add(new V(d * 1.6 * k, -2.4 * k, 4.2 * k)),
                                root.add(new V(d * 2.6 * k, -3.8 * k, 9.6 * k)),
                                root.add(new V(d * 3.2 * k, -4.2 * k, 15.0 * k)),
                                root.add(new V(d * 3.3 * k, -3.4 * k, 20.0 * k)),
                                root.add(new V(d * 3.1 * k, -2.0 * k, 23.5 * k))
                            }
                            : new V[] {
                                root,
                                root.add(new V(d * 2.6 * k, -5.0 * k, 4.0 * k)),
                                root.add(new V(d * 4.6 * k, -7.6 * k, 10.0 * k)),
                                root.add(new V(d * 5.2 * k, -3.0 * k, 16.4 * k)),
                                root.add(new V(d * 4.6 * k, 2.6 * k, 17.0 * k)),
                                root.add(
                                        new V(
                                                d * (3.6 - 0.6 * (curl - 1)) * k,
                                                (-2.6 - 2 * (curl - 1)) * k,
                                                (10.8 - 2 * (curl - 1)) * k))
                            };
            tusks.put(sd, c);
            Part t =
                    part(
                            "tusk_" + sd,
                            head,
                            root,
                            c[1].sub(root).norm(),
                            1.5,
                            0.8,
                            1.8,
                            0.05,
                            false);
            t.rootLen = 0.8;
            t.rootR = 0.3;
            t.seat = 0.6;
            double th = form == 2 ? 1.55 : 1,
                    rr[] = {1.9 * th, 1.8 * th, 1.6 * th, 1.35 * th, 1.1 * th, 0.75 * th};
            for (int i = 0; i < c.length - 1; i++) t.cap(p(c[i]), p(c[i + 1]), rr[i], rr[i + 1]);
        }

        variety =
                String.format(
                        (form == 0
                                        ? "straight tusks"
                                        : form == 1 ? "spiral tusks" : "short thick tusks")
                                + ", tusks %.2f long, curl %.2f%s, hump %.2f, fur %.2f",
                        tuskL,
                        curlK,
                        shortSide == 0
                                ? ""
                                : shortSide > 0
                                        ? ", left tusk worn short"
                                        : ", right tusk worn short",
                        hump,
                        shag);
        proportions =
                String.format(
                        "legs %.2f, hump %.2f, tusks %.2f, fur %.2f, body %.0f long and %.0f wide",
                        legL, hump, tuskL, shag, 2 * bodyRz + 4, 2 * bodyRx);
        for (Part q : parts) if (q.parent != null && q.parent.parent == null) q.deep = 2.0 * s;
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.startsWith("head") || q.name.startsWith("tusk")
                                            ? "head"
                                            : "arms";
        grow(body, (int) Math.ceil((bodyY + 2) * s), (int) Math.floor((bodyY - 5) * s));
        icicles();
    }

    private static double sq(double v) {
        return v * v;
    }

    private void icicles() {
        if (skin.tip.isEmpty()) return;
        String ice = skin.tip.pick(0);
        Map<Long, String> all = new HashMap<>();
        for (Part q : parts) all.putAll(q.blocks);
        Part body = parts.get(0);
        for (long k : List.copyOf(body.blocks.keySet())) {
            int x = kx(k), y = ky(k), z = kz(k);
            long below = key(x, y - 1, z);
            if (all.containsKey(below) || all.containsKey(key(x, y - 2, z)) || y < 3) continue;
            double py = (y - yShift + 0.5) / scale;
            if (py > bodyY - 2 || Math.floorMod(Noise.mix(seed * 31 + k), 100) >= 22) continue;
            body.blocks.put(below, ice);
            all.put(below, ice);
        }
    }

    public V[] bent(String leg) {
        V[] b = bent.get(leg), o = new V[3];
        for (int i = 0; i < 3; i++) o[i] = blocks(b[i]);
        return o;
    }

    public V[] tusk(String side) {
        V[] b = tusks.get(side), o = new V[b.length];
        for (int i = 0; i < b.length; i++) o[i] = blocks(b[i]);
        return o;
    }

    public List<V> trunk() {
        List<V> o = new ArrayList<>();
        for (V v : trunkAt) o.add(blocks(v));
        return o;
    }

    private V blocks(V v) {
        return new V(v.x() * scale, v.y() * scale + yShift, v.z() * scale);
    }

    @Override
    public int reach() {
        return (int) (40 * scale) + 6;
    }

    @Override
    boolean stands(Part q, int x, int y, int z) {
        return q.parent == null && (y - yShift + 0.5) / scale > bodyY + 3;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return q.parent == null && (y - yShift + 0.5) / scale > bodyY + 4
                || q.name.startsWith("tusk");
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale, x = (bx + 0.5) / s, y = (by - yShift + 0.5) / s, z = (bz + 0.5) / s;
        if (layer == NECK) return skin.neck.pick(u);
        if (q.name.startsWith("tusk")) {
            V[] c = tusks.get(q.name.substring(5));
            return new V(x, y, z).sub(c[c.length - 1]).len() < 4.5
                    ? skin.beak.pick(0.99)
                    : skin.beak.pick(u * 0.9);
        }
        if (skin.liveTerrain) {
            if (layer == CORE) return null;
            if (q.name.equals("head")) {
                V hc = new V(0, bodyY + 7.0, 21.8);
                for (int d = -1; d <= 1; d += 2) {
                    V e = hc.add(new V(d * 4.9, 0.4, 4.0)), o = new V(x, y, z).sub(e);
                    if (o.len() < 0.95) return skin.eye.pick(0);
                    if (o.len() < 1.6 && y < e.y() + 0.4) return skin.iris.pick(0);
                }
            } else if (q.name.startsWith("leg_") && q.name.endsWith("_foot") && y < 1.6)
                return skin.band.pick(u);
            return null;
        }
        if (q.name.startsWith("trunk")) {
            int i = Integer.parseInt(q.name.substring(5)) - 1;
            V a = trunkAt.get(i), b = trunkAt.get(i + 1), d = b.sub(a);
            double t = new V(x, y, z).sub(a).dot(d) / d.dot(d) * d.len();
            return ((int) Math.floor(t / 1.6)) % 2 == 0 && layer != CORE
                    ? skin.band.pick(u)
                    : skin.leg.pick(u);
        }
        if (q.name.equals("head")) {
            if (layer == CORE) return null;
            V hc = new V(0, bodyY + 7.0, 21.8);
            for (int d = -1; d <= 1; d += 2) {
                V e = hc.add(new V(d * 4.9, 0.4, 4.0)), o = new V(x, y, z).sub(e);
                if (o.len() < 0.95) return skin.eye.pick(0);
                if (o.len() < 1.6 && y < e.y() + 0.4) return skin.iris.pick(0);
            }
            if (y > hc.y() + 1.0 && z > hc.z() + 2.6) return skin.skull.pick(u);
            if (layer == TOP) return skin.top.pick(u);
            return y > hc.y() + 4 ? skin.scute.pick(u) : skin.skull.pick(u);
        }
        if (q.name.startsWith("leg_")) {
            if (layer == CORE) return null;
            V[] b = bent.get(q.name.substring(0, 6));
            if (q.name.endsWith("_foot") && y < 1.6) return skin.band.pick(u);
            if (q.name.endsWith("_upper") && y > b[1].y() + 3.5) return skin.scute.pick(u);
            return skin.leg.pick(u);
        }
        if (q.parent == null) {
            if (layer == TOP) return null;
            if (layer == SIDE && y > belly + 3 && !q.vox.containsKey(key(bx, by + 1, bz)))
                return skin.top.pick(u);
            if (layer == CORE) return null;
            if (y < belly + 2) return skin.scute.pick(u);
        }
        return null;
    }
}
