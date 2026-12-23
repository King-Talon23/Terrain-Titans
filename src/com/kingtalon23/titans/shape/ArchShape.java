package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import javax.annotation.Nullable;

public final class ArchShape extends TitanShape {
    public static final double MIN = 1.0, MAX = 1.3;
    final double spread, legL, span, bulk;
    final double d, half;
    private final double H, keyBottom;

    public ArchShape(TitanSkin skin, long seed, double scale, String cls) {
        super(
                TitanSpecies.of("arch"),
                skin,
                seed,
                scale = Math.max(MIN, Math.min(MAX, scale)),
                "colossus");
        Random r = new Random(seed * 0x5DEECE66DL + 911);
        spread = lerp(r, 0.94, 1.08);
        legL = lerp(r, 0.95, 1.06);
        span = lerp(r, 0.95, 1.08);
        bulk = lerp(r, 0.94, 1.06);
        H = 46 * legL;
        d = 22 * spread;
        half = d + 8.5 * span;

        Part torso = part("torso", null, new V(0, H + 2, 0), null, 0, 0, 0, 0.9, true);
        int n = 13;
        for (int i = 0; i < n; i++) {
            double x = -half + 2 * half * i / (n - 1),
                    t = Math.abs(x) / half,
                    crown = 1.6 * (1 - t * t);
            double ry = (8.8 - 2.4 * t * t * t) * bulk,
                    rz = (10.6 - 2.4 * t * t * t) * bulk,
                    rx = 2 * half / (n - 1) * 0.95;
            torso.ell(
                    new V(x, H + 9.5 + crown - 1.4 * t * t * t, r.nextGaussian() * 0.35),
                    rx,
                    ry,
                    rz);
        }
        for (int s = -1; s <= 1; s += 2)
            torso.ell(new V(s * d, H + 5.5, 0), 11 * bulk, 9.5, 10.5 * bulk);
        int knobs = 2 + r.nextInt(2);
        for (int i = 0; i < knobs; i++) {
            double x = (r.nextDouble() * 2 - 1) * half * 0.75;
            if (Math.abs(x) < 7) x = Math.copySign(7 + r.nextDouble() * 4, x == 0 ? 1 : x);
            torso.ell(
                    new V(x, H + 18.5 + r.nextDouble(), (r.nextDouble() - 0.5) * 6),
                    5 + 2 * r.nextDouble(),
                    3.2,
                    4.5 + 1.5 * r.nextDouble());
        }
        torso.ell(new V(0, H + 18.2, 0), 6.5, 3.4, 7.5);

        for (int s = -1; s <= 1; s += 2) {
            String sd = s > 0 ? "l" : "r";
            double x = s * d, knee = H * 0.5;
            Part th =
                    part(
                            "leg_" + sd + "_upper",
                            torso,
                            new V(x, H, 0),
                            new V(0, -1, 0),
                            8.0 * bulk,
                            1.0,
                            0.9,
                            0.7,
                            false);
            th.cap(new V(x, H + 1, 0), new V(x, knee + 3.5, 0), 8.8 * bulk, 8.0 * bulk);
            th.cap(new V(x, knee + 3.5, 0), new V(x, knee + 0.5, 0), 8.0 * bulk, 6.5 * bulk);
            th.ell(
                    new V(x + s * 0.6, H - 6 - 8 * r.nextDouble(), r.nextGaussian()),
                    9.6 * bulk,
                    3.5,
                    9.2 * bulk);
            Part sh =
                    part(
                            "leg_" + sd + "_lower",
                            th,
                            new V(x, knee, 0),
                            new V(0, -1, 0),
                            6.6 * bulk,
                            1.0,
                            0.9,
                            0.7,
                            false);
            sh.cap(new V(x, knee + 0.5, 0), new V(x, knee - 2.5, 0.1), 6.5 * bulk, 8.2 * bulk);
            sh.cap(new V(x, knee - 2.5, 0.1), new V(x, 5, 0.6), 8.2 * bulk, 9.2 * bulk);
            sh.ell(
                    new V(x - s * 0.5, knee - 7 - 6 * r.nextDouble(), r.nextGaussian()),
                    9.4 * bulk,
                    3.2,
                    9.4 * bulk);
            Part ft =
                    part(
                            "leg_" + sd + "_foot",
                            sh,
                            new V(x, 4.5, 0.6),
                            new V(0, -1, 0),
                            7.8 * bulk,
                            0.8,
                            0.8,
                            0.5,
                            false);
            ft.ell(new V(x, 1.5, 1.4), 10.8 * bulk, 3.6, 12.0 * bulk);
            ft.sole = true;
        }

        Part head =
                part(
                        "head",
                        torso,
                        new V(0, H - 0.5, 1.5),
                        new V(0, -0.6, 0.8),
                        2.6,
                        1.2,
                        1.0,
                        0.35,
                        false);
        head.ell(new V(0, H - 4.5, 4.5), 4.0, 3.4, 4.8);
        head.ell(new V(0, H - 3.0, 7.6), 3.8, 1.4, 1.8);
        head.ell(new V(0, H - 6.6, 6.4), 3.0, 1.6, 3.4);
        eyes = List.of(new V(2.0, H - 4.6, 9.0), new V(-2.0, H - 4.6, 9.0));

        for (int s = -1; s <= 1; s += 2) {
            String sd = s > 0 ? "l" : "r";
            Part au =
                    part(
                            "arm_" + sd + "_upper",
                            torso,
                            new V(s * 6.5, H + 0.5, -1),
                            new V(0, -1, 0),
                            1.6,
                            0.8,
                            0.6,
                            0.25,
                            false);
            au.cap(new V(s * 6.5, H + 0.5, -1), new V(s * 6.8, H - 3.2, -0.8), 1.9, 1.6);
            Part al =
                    part(
                            "arm_" + sd + "_lower",
                            au,
                            new V(s * 6.8, H - 3.4, -0.8),
                            new V(0, -1, 0.15),
                            1.3,
                            0.6,
                            0.5,
                            0.2,
                            false);
            al.cap(new V(s * 6.8, H - 3.4, -0.8), new V(s * 6.9, H - 6.0, -0.3), 1.5, 1.0);
        }

        keyBottom = H + 7;
        proportions =
                String.format(
                        "legs apart %.2f, legs %.2f, span %.2f, bulk %.2f, %d knobs",
                        spread, legL, span, bulk, knobs);
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.equals("head") ? "head" : "arms";
        grow(torso, (int) Math.floor((H + 14) * scale), (int) Math.ceil((H + 8) * scale));
        clue(torso);
    }

    private void clue(Part t) {
        List<Long> grown = new ArrayList<>(), glow = new ArrayList<>();
        for (Map.Entry<Long, String> e : t.blocks.entrySet()) {
            String b = e.getValue();
            if (!b.startsWith("Rock_Crystal_")) continue;
            long k = e.getKey();
            int x = kx(k), y = ky(k), z = kz(k);
            boolean sky = true;
            for (int d = 1; d <= 12 && sky; d++)
                if (t.vox.containsKey(key(x, y + d, z))) sky = false;
            if (!sky) continue;
            (b.endsWith("_Block") ? glow : grown).add(k);
        }
        java.util.Comparator<Long> mid =
                java.util.Comparator.<Long>comparingDouble(
                                k -> Math.abs(kx(k) + 0.5) + 0.4 * Math.abs(kz(k) + 0.5))
                        .thenComparing(k -> k);
        glow.sort(mid);
        grown.sort(mid);
        for (int i = 2; i < glow.size(); i++) {
            t.blocks.put(glow.get(i), skin.iris.pick(0.5));
            t.vox.put(glow.get(i), SIDE);
        }
        for (int i = 3; i < grown.size(); i++) {
            long k = grown.get(i);
            t.blocks.remove(k);
            t.vox.remove(k);
            t.rot.remove(k);
        }
    }

    private final List<V> eyes;

    private V up(V v) {
        return new V(v.x() * scale, v.y() * scale + yShift, v.z() * scale);
    }

    public List<V> eyes() {
        return eyes.stream().map(this::up).toList();
    }

    public V top() {
        return up(new V(0, H + 19, 0));
    }

    public V end(int side) {
        return up(new V(side * half * 0.92, H + 8.4, 0));
    }

    public V under() {
        return up(new V(0, H + 1.5, 0));
    }

    double spanR() {
        return 6.6 * bulk * scale;
    }

    public double apart() {
        return d * scale;
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(new UndergroundChamber.Way("keystone", 0, 1, 0));
    }

    private boolean onTop(Part q, int x, int y, int z) {
        if (q.parent != null || (y - yShift + 0.5) / scale < H + 12) return false;
        for (int d = 1; d <= 6; d++) if (q.vox.containsKey(key(x, y + d, z))) return false;
        return true;
    }

    private String band(int y, int x, int z) {
        double b =
                (y + 2.2 * noise.fbm(x * 0.07, 9.5, z * 0.07, 2))
                        / (skin.strata * Math.max(1, scale * 0.75));
        return skin.side.pick(noise.u((int) Math.floor(b), 777, 0));
    }

    @Override
    @Nullable
    String paint(Part q, byte layer, int x, int y, int z, double u) {
        double s = scale, yy = y - yShift + 0.5;
        if (q.name.equals("head")) {
            for (V e : eyes)
                if (Math.abs(x + 0.5 - e.x() * s) < 1.2 * s
                        && Math.abs(yy - e.y() * s) < 0.9 * s
                        && z + 0.5 > e.z() * s - 1.5 * s) return skin.eye.pick(0);
            return null;
        }
        if (q.parent == null
                && Math.abs(x + 0.5) / s < 1.6
                && Math.abs(z + 0.5) / s < 4.5
                && yy / s > H + 15) return skin.iris.pick(u);
        if (layer == TOP && !onTop(q, x, y, z)) return band(y, x, z);
        return null;
    }

    @Override
    @Nullable
    String grows(Part q, int x, int y, int z, String plant) {
        if (onTop(q, x, y, z))
            return 0.5 + 0.5 * noise.fbm(x * 0.06 + 40, 3.5, z * 0.06 - 12, 2) > 0.7 ? plant : null;
        int n = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                if ((dx != 0 || dz != 0)
                        && q.vox.containsKey(key(x + dx, y, z + dz))
                        && !q.vox.containsKey(key(x + dx, y + 1, z + dz))) n++;
        return n >= 8 && noise.u(x, y + 7100, z) < 0.3 ? "Rubble_Sandstone" : null;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return true;
    }

    @Override
    public int reach() {
        return (int) (40 * scale) + 8;
    }
}
