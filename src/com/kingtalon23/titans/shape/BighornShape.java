package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import javax.annotation.Nullable;

public final class BighornShape extends TitanShape implements QuadrupedShape {
    public static final double MIN = 0.8, MAX = 1.4;
    static final String[] LEGS = {"leg_l1", "leg_r1", "leg_l2", "leg_r2"};

    final double legL, hornK, curl, chest;
    private int band0;
    final double hipY, bodyY;
    private final Map<String, List<V>> horns = new HashMap<>();
    private final Map<String, double[]> hornLen = new HashMap<>();
    private final List<V> eyes = new ArrayList<>();
    private V muzzle = new V(0, 0, 0);
    private final Map<String, V[]> bent = new HashMap<>();
    static final double L = 21, W = 6.4;

    public BighornShape(TitanSkin skin, long seed, double scale, String cls) {
        super(
                TitanSpecies.of("bighorn"),
                skin,
                seed,
                scale = Math.max(MIN, Math.min(MAX, scale)),
                cls == null ? TitanHealthConfig.classFor(42 * scale) : cls);
        Random r = new Random(seed * 0x5DEECE66DL + 307);
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 4808);
        double hornMore = lerp(rv, 0.86, 1.16),
                curlMore = lerp(rv, 0.8, 1.22),
                flare = lerp(rv, 0.75, 1.35);
        int broken = rv.nextDouble() < 0.3 ? (rv.nextBoolean() ? 1 : -1) : 0;
        band0 = rv.nextInt(BANDS.length);
        final int form = rv.nextInt(3);
        if (form == 0) {
            curlMore = 1.45;
            flare = 0.45;
            broken = 0;
        } else if (form == 1) {
            curlMore = 0.78;
            flare = 2.6;
            hornMore *= 1.12;
            broken = 0;
        } else if (broken == 0) broken = rv.nextBoolean() ? 1 : -1;
        legL = lerp(r, 0.95, 1.08);
        hornK = lerp(r, 0.92, 1.1) * hornMore;
        curl = lerp(r, 0.9, 1.12) * curlMore;
        chest = lerp(r, 0.95, 1.08);
        hipY = 21 * legL;
        bodyY = hipY + 3.4;

        Part body = part("body", null, new V(0, bodyY, 0), null, 0, 0, 0, 0.6, true);
        body.ell(p(0, bodyY, 0), 6.4, 5.8, 17.5);
        body.ell(p(0, bodyY - 0.8, 11.5), 6.2, 6.8 * chest, 8.5);
        body.ell(p(0, bodyY + 0.4, -13.5), 6.0, 5.6, 7.5);
        body.ell(p(0, bodyY + 3.2, 0), 5.0, 3.4, 18.0);
        body.cap(p(0, bodyY + 2.4, -20.5), p(0, bodyY - 0.6, -22.0), 1.6, 1.1);

        for (int i = 0; i < 4; i++) {
            String n = LEGS[i];
            int d = i % 2 == 0 ? 1 : -1;
            boolean front = i < 2;
            double z = front ? 14.0 : -14.0, x = d * 4.0, y = front ? hipY + 0.6 : hipY + 1.0;
            V hip = new V(x, y, z);
            V knee =
                    front
                            ? new V(x + d * 0.2, y * 0.42, z + 0.4)
                            : new V(x + d * 0.2, y * 0.38, z - 3.8);
            V foot = new V(x + d * 0.3, 0, z + (front ? 0.6 : -1.6));
            bent.put(n, new V[] {hip, knee, foot});
            V ua = knee.sub(hip).norm(), la = foot.sub(knee).norm();
            Part up = part(n + "_upper", body, hip, ua, 1.8, 1.0, 2.3, 0.2, false);
            up.rootLen = 1.0;
            up.rootR = 0.5;
            up.seat = 0.5;
            if (front) up.cap(p(hip.add(ua.mul(1.0))), p(knee), 2.3, 1.45);
            else {
                up.cap(
                        p(hip.add(ua.mul(1.0))),
                        p(hip.add(knee.sub(hip).mul(0.45)).add(new V(0, 0, 1.6))),
                        3.0,
                        2.2);
                up.cap(
                        p(hip.add(knee.sub(hip).mul(0.45)).add(new V(0, 0, 1.6))),
                        p(knee),
                        2.2,
                        1.35);
            }
            Part lo = part(n + "_lower", up, knee, la, 1.2, 0.7, 1.6, 0.12, false);
            lo.rootLen = 0.6;
            lo.rootR = 0.3;
            lo.seat = 0.4;
            lo.sole = true;
            lo.cap(p(knee.add(la.mul(0.6))), p(foot.add(new V(0, 1.4, 0))), 1.3, 1.15);
            lo.ell(p(foot.add(new V(0, 0.8, 0.4))), 1.6, 1.0, 1.9);
        }

        V shoulder = new V(0, bodyY + 1.4, 13.6), neck = new V(0, bodyY + 11.0, 21.5);
        Part nk =
                part("neck", body, shoulder, neck.sub(shoulder).norm(), 4.6, 0.6, 3.6, 0.3, false);
        nk.rootLen = 1.0;
        nk.rootR = 0.8;
        nk.seat = 0.8;
        nk.cap(p(0, bodyY + 2.2, 15.0), p(neck), 4.4, 3.2);
        Part head = part("head", nk, neck, new V(0, 0.3, 1), 3.0, 1.0, 3.4, 0.2, false);
        head.rootLen = 1.0;
        head.rootR = 0.6;
        head.seat = 0.8;
        V hc = new V(0, bodyY + 13.8, 23.4);
        head.ell(hc, 3.5, 3.6, 3.8);
        head.cap(p(hc.add(new V(0, 0.6, 1.6))), p(hc.add(new V(0, -6.4, 8.6))), 2.7, 1.6);
        head.ell(p(hc.add(new V(0, -6.9, 8.9))), 1.9, 1.6, 1.9);
        muzzle = hc.add(new V(0, -6.9, 8.9));
        for (int d = -1; d <= 1; d += 2) eyes.add(hc.add(new V(d * 3.2, 0.2, 1.4)));

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            List<V> line = new ArrayList<>();
            V root = hc.add(new V(d * 2.0, 3.0, -0.4));
            double R0 = 8.4 * hornK,
                    turns = 1.3 * curl,
                    a0 = Math.toRadians(-22),
                    shrink = Math.log(2.1) / (turns * 2 * Math.PI);
            V c = root.add(new V(0, -R0 * Math.cos(a0), R0 * Math.sin(a0)));
            int n = d == broken ? (form == 2 ? 26 : 44) : 64;
            for (int k = 0; k <= n; k++) {
                double u = (double) k / n,
                        th = u * turns * 2 * Math.PI,
                        a = a0 + th,
                        rr = R0 * Math.exp(-shrink * th);
                double out = d * (5.4 * KinematicRig.ease(u / 0.12) + 3.0 * flare * u * u);
                line.add(new V(root.x() + out, c.y() + rr * Math.cos(a), c.z() - rr * Math.sin(a)));
            }
            double[] len = new double[line.size()];
            for (int k = 1; k < line.size(); k++)
                len[k] = len[k - 1] + line.get(k).sub(line.get(k - 1)).len();
            horns.put(sd, line);
            hornLen.put(sd, len);
            Part h =
                    part(
                            "horn_" + sd,
                            head,
                            line.get(0),
                            new V(d, 0, 0),
                            2.6,
                            0.6,
                            2.8,
                            0.0,
                            false);
            h.rootLen = 0.8;
            h.rootR = 0.4;
            h.seat = 0.8;
            for (int k = 0; k + 1 < line.size(); k++) {
                double u0 = (double) k / (line.size() - 1),
                        u1 = (double) (k + 1) / (line.size() - 1);
                h.cap(p(line.get(k)), p(line.get(k + 1)), thick(u0), thick(u1));
            }
        }

        variety =
                String.format(
                        (form == 0
                                        ? "tight curls"
                                        : form == 1 ? "wide flared horns" : "a horn broken off")
                                + ", horns %.2f, curl %.2f, flare %.2f%s, bands from %s",
                        hornK,
                        curl,
                        flare,
                        broken == 0
                                ? ""
                                : broken > 0 ? ", left curl snapped" : ", right curl snapped",
                        BANDS[band0]);
        proportions =
                String.format(
                        "legs %.2f, horns %.2f, curl %.2f, chest %.2f", legL, hornK, curl, chest);
        for (Part q : parts) if (q.parent != null && q.parent.parent == null) q.deep = 1.6 * scale;
        for (Part q : parts)
            q.holds = q.parent == null ? "back" : q.name.startsWith("leg_") ? "legs" : "head";
        grow(body, (int) Math.ceil((bodyY + 2) * scale), (int) Math.floor((bodyY - 4) * scale));
        clue(body);
    }

    private void clue(Part t) {
        List<Long> glow = new ArrayList<>(), grown = new ArrayList<>();
        double sx = 0, sy = 0, sz = 0;
        int m = 0;
        for (Map.Entry<Long, String> e : t.blocks.entrySet()) {
            if (!e.getValue().startsWith("Rock_Crystal_")) continue;
            long k = e.getKey();
            int x = kx(k), y = ky(k), z = kz(k);
            boolean seen = false;
            for (int[] o :
                    new int[][] {
                        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
                    }) if (!t.vox.containsKey(key(x + o[0], y + o[1], z + o[2]))) seen = true;
            if (!seen) continue;
            (e.getValue().endsWith("_Block") ? glow : grown).add(k);
            if (e.getValue().endsWith("_Block")) {
                sx += x;
                sy += y;
                sz += z;
                m++;
            }
        }
        if (m == 0) return;
        final double cx = sx / m, cy = sy / m, cz = sz / m;
        java.util.Comparator<Long> mid =
                java.util.Comparator.<Long>comparingDouble(
                                k -> sq(kx(k) - cx) + sq(ky(k) - cy) + sq(kz(k) - cz))
                        .thenComparing(k -> k);
        glow.sort(mid);
        grown.sort(mid);
        for (int i = 3; i < glow.size(); i++) {
            t.blocks.put(glow.get(i), skin.side.pick(0.5));
            t.vox.put(glow.get(i), SIDE);
        }
        for (int i = 2; i < grown.size(); i++) {
            long k = grown.get(i);
            t.blocks.remove(k);
            t.vox.remove(k);
            t.rot.remove(k);
        }
    }

    private double thick(double u) {
        return (2.9 - 2.15 * Math.pow(u, 0.8)) * hornK;
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("left side of its chest", 1, -0.1, 0.25),
                new UndergroundChamber.Way("right side of its chest", -1, -0.1, 0.25));
    }

    private static final String[] BANDS = {
        "Rock_Chalk", "Rock_Marble", "Rock_Marble", "Rock_Stone"
    };

    @Override
    @Nullable
    String paint(Part q, byte layer, int x, int y, int z, double u) {
        double s = scale, bx = (x + 0.5) / s, by = (y - yShift + 0.5) / s, bz = (z + 0.5) / s;
        String n = q.name;
        if (n.startsWith("horn_")) {
            List<V> line = horns.get(n.substring(5));
            double[] len = hornLen.get(n.substring(5));
            int best = 0;
            double bd = 1e9;
            for (int k = 0; k < line.size(); k++) {
                V v = line.get(k);
                double dd = sq(v.x() - bx) + sq(v.y() - by) + sq(v.z() - bz);
                if (dd < bd) {
                    bd = dd;
                    best = k;
                }
            }
            int band = (int) Math.floor(len[best] / 1.5);
            return BANDS[Math.floorMod(band + band0, BANDS.length)];
        }
        if (skin.liveTerrain) {
            if (n.equals("head")) {
                for (V e : eyes)
                    if (sq(bx - e.x()) + sq(by - e.y()) + sq(bz - e.z()) < 0.9)
                        return skin.eye.pick(0);
                return null;
            }
            if (n.startsWith("leg_")) return by < 2.0 ? "Rock_Slate" : null;
            return null;
        }
        if (n.equals("neck")) return layer == TOP ? "Rock_Stone_Mossy" : null;
        if (n.startsWith("leg_"))
            return by < 2.0
                    ? "Rock_Slate"
                    : layer == TOP ? null : by < hipY * 0.5 ? "Rock_Shale" : null;
        if (n.equals("head")) {
            for (V e : eyes)
                if (sq(bx - e.x()) + sq(by - e.y()) + sq(bz - e.z()) < 0.9) return skin.eye.pick(0);
            if (sq(bx - muzzle.x()) + sq(by - muzzle.y()) + sq(bz - muzzle.z()) < 5.5)
                return "Rock_Chalk";
            return layer == TOP ? "Rock_Stone_Mossy" : "Rock_Stone";
        }
        return null;
    }

    @Override
    @Nullable
    String grows(Part q, int x, int y, int z, String plant) {
        return q.parent == null ? plant : null;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return true;
    }

    private static double sq(double v) {
        return v * v;
    }

    private V up(V v) {
        return new V(v.x() * scale, v.y() * scale + yShift, v.z() * scale);
    }

    public List<V> eyes() {
        return eyes.stream().map(this::up).toList();
    }

    List<V> horn(int side) {
        return horns.get(side > 0 ? "l" : "r").stream().map(this::up).toList();
    }

    public V[] bent(String leg) {
        V[] b = bent.get(leg);
        return new V[] {up(b[0]), up(b[1]), up(b[2])};
    }

    public V muzzle() {
        return up(muzzle.add(new V(0, -0.6, 1.6)));
    }

    public V hornFront(int side) {
        V b = null;
        for (V v : horns.get(side > 0 ? "l" : "r")) if (b == null || v.z() > b.z()) b = v;
        return up(b);
    }

    public V hornMid(int side) {
        double x = 0, y = 0, z = 0;
        List<V> l = horns.get(side > 0 ? "l" : "r");
        for (V v : l) {
            x += v.x();
            y += v.y();
            z += v.z();
        }
        return up(new V(x / l.size(), y / l.size(), z / l.size()));
    }

    public double belly() {
        return (bodyY - 6.8) * scale;
    }

    public double back() {
        return (bodyY + 6.6) * scale;
    }

    @Override
    public int reach() {
        return (int) (34 * scale) + 6;
    }

    @Override
    public double halfL() {
        return L;
    }

    @Override
    public double halfW() {
        return W;
    }
}
