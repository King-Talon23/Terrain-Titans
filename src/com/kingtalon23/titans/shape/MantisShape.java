package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import javax.annotation.Nullable;

public final class MantisShape extends TitanShape implements QuadrupedShape {
    public static final double MIN = 0.85, MAX = 1.25;
    static final String EYE = "Rock_Crystal_Green_Block";
    static final String[][] COATS = {
        {
            "Wood_Petrified_Trunk_Full",
            "Wood_Petrified_Trunk",
            "Wood_Petrified_Roots",
            "Wood_Burnt_Trunk_Full"
        },
        {
            "Wood_Birch_Trunk_Full",
            "Wood_Dry_Trunk_Full",
            "Wood_Ash_Trunk_Full",
            "Wood_Petrified_Trunk_Full"
        },
        {"Wood_Burnt_Trunk_Full", "Wood_Ash_Trunk_Full", "Wood_Petrified_Roots", "Soil_Ash"}
    };
    static final String[] COAT_NAME = {"petrified grey", "bleached", "burnt"};
    final double S, H, armK, wingK;
    final boolean crest, lobes;
    final int coat, thorns;
    public String bark, bark2, joint, vein;
    public V cox, fem, tib;
    private final Map<String, V[]> bent = new HashMap<>();
    private final List<V> eyes = new ArrayList<>();
    private final V[][] scythe = new V[2][];
    private V muzzle;

    public MantisShape(TitanSkin skin, long seed, double scale, String cls) {
        super(
                TitanSpecies.of("mantis"),
                skin,
                seed,
                scale = Math.max(MIN, Math.min(MAX, scale * sized(seed))),
                "titan");
        S = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 1291);
        long hc0 = (seed + 0x3A17L) * 0x9E3779B97F4A7C15L;
        hc0 ^= hc0 >>> 31;
        hc0 *= 0xBF58476D1CE4E5B9L;
        hc0 ^= hc0 >>> 29;
        int pc = (int) Math.floorMod(hc0, 100L);
        coat = pc < 60 ? 0 : pc < 75 ? 1 : 2;
        bark = COATS[coat][0];
        bark2 = COATS[coat][1];
        joint = COATS[coat][2];
        vein = COATS[coat][3];
        armK = lerp(r, 0.88, 1.15);
        wingK = lerp(r, 0.85, 1.12);
        crest = r.nextDouble() < 0.5;
        lobes = r.nextDouble() < 0.5;
        thorns = 3 + r.nextInt(4);
        double legK = lerp(r, 0.94, 1.08);
        H = 20 * legK;

        Part body = part("body", null, new V(0, H, 0), null, 0, 0, 0, 0.35, true);
        body.ell(p(0, H, 1), 5.6, 5.2, 8.5);
        double[][] ab = {
            {-6, 6.2, 5.0, 0},
            {-12, 8.6, 5.4, 0.8},
            {-18, 10.6, 5.4, 1.4},
            {-24, 11.6, 5.0, 1.6},
            {-30, 11.0, 4.5, 1.2},
            {-35, 8.6, 3.8, 0.4},
            {-39, 5.6, 3.0, -0.6},
            {-43, 2.8, 2.0, -1.6}
        };
        for (double[] a : ab) body.ell(p(0, H + a[3], a[0]), a[1], a[2], 4.0);
        if (lobes)
            for (double[] a : ab)
                for (int d = -1; d <= 1; d += 2)
                    if (a[0] < -8 && a[0] > -40)
                        body.ell(p(d * (a[1] + 1.2), H + a[3] - 1.2, a[0] - 1), 2.6, 0.8, 2.8);

        for (int d = -1; d <= 1; d += 2) {
            V wj = new V(d * 2.2, H + 4.2, -3);
            Part wg =
                    part(
                            d > 0 ? "wing_l" : "wing_r",
                            body,
                            wj,
                            new V(0, 0, -1),
                            1.6,
                            0.6,
                            1.8,
                            0.15,
                            false);
            wg.rootLen = 0.6;
            wg.rootR = 0.4;
            wg.seat = 0.6;
            double len = 41 * wingK;
            for (int i = 0; i <= 12; i++) {
                double u = i / 12.0,
                        z = -3 - len * u,
                        w = 2.6 + 3.6 * Math.sin(Math.PI * Math.min(1, u * 1.1)),
                        y = H + 5.6 + 1.2 * Math.sin(Math.PI * u) - 2.2 * u * u;
                wg.ell(
                        p(d * (2.6 + 3.4 * Math.sin(Math.PI * Math.min(1, u * 1.1))), y, z),
                        w + 1.8 * Math.sin(Math.PI * u),
                        0.9,
                        2.2);
            }
        }

        V nj = new V(0, H + 2, 6), nTop = new V(0, H + 24, 15);
        Part neck = part("neck", body, nj, nTop.sub(nj).norm(), 2.6, 1.0, 2.8, 0.2, false);
        neck.rootLen = 1.0;
        neck.rootR = 0.6;
        neck.seat = 0.8;
        neck.cap(p(nj.add(new V(0, 0.5, 0.5))), p(nTop), 4.0, 3.0);
        neck.ell(p(nj.add(new V(0, 2, 2))), 3.8, 3.2, 4.0);

        V hj = nTop.add(new V(0, 1.2, 1.2));
        Part head = part("head", neck, hj, new V(0, 0.3, 1).norm(), 2.0, 0.8, 2.2, 0.15, false);
        head.rootLen = 0.8;
        head.rootR = 0.5;
        head.seat = 0.8;
        V hc = hj.add(new V(0, 2.0, 2.5));
        head.ell(p(hc.add(new V(0, 1.4, 0))), 7.6, 2.4, 2.8);
        head.ell(p(hc.add(new V(0, -1.4, 0.6))), 4.6, 2.4, 2.6);
        head.ell(p(hc.add(new V(0, -3.8, 1.2))), 2.6, 2.0, 2.2);
        head.cap(p(hc.add(new V(0, -4.4, 1.4))), p(hc.add(new V(0, -7.4, 2.4))), 1.8, 0.8);
        muzzle = hc.add(new V(0, -7.4, 2.4));
        for (int d = -1; d <= 1; d += 2) {
            head.ell(p(hc.add(new V(d * 7.4, 2.2, 0.4))), 2.6, 2.8, 2.6);
            eyes.add(hc.add(new V(d * 7.4, 2.2, 0.4)));
            V a0 = hc.add(new V(d * 1.6, 3.4, 1.0)),
                    a1 = a0.add(new V(d * 4, 8, -5)),
                    a2 = a1.add(new V(d * 3, 4, -10));
            head.cap(p(a0), p(a1), 0.6, 0.55);
            head.cap(p(a1), p(a2), 0.55, 0.5);
        }
        if (crest)
            for (int i = 0; i <= 5; i++) {
                double u = i / 5.0;
                head.ell(
                        p(hc.add(new V(0, 3.6 + 4.5 * Math.sin(Math.PI * u * 0.9), -1 - 3 * u))),
                        0.8,
                        1.6,
                        1.4);
            }

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            V sh = new V(d * 3.4, H + 8, 10),
                    kneeC = new V(d * 4.2, H + 3, 17).sub(sh).mul(armK).add(sh),
                    tip = new V(d * 4.0, H + 17, 21).sub(kneeC).mul(armK).add(kneeC);
            if (d > 0) {
                cox = kneeC.sub(sh).norm();
                fem = tip.sub(kneeC).norm();
                tib = new V(0, -12, -3.6).norm();
            }
            Part up =
                    part(
                            "arm_" + sd + "_upper",
                            neck,
                            sh,
                            kneeC.sub(sh).norm(),
                            2.0,
                            1.0,
                            2.2,
                            0.2,
                            false);
            up.rootLen = 1.0;
            up.rootR = 0.5;
            up.seat = 0.7;
            up.cap(p(sh), p(kneeC), 2.9, 2.6);
            Part mid =
                    part(
                            "arm_" + sd + "_mid",
                            up,
                            kneeC,
                            tip.sub(kneeC).norm(),
                            2.4,
                            0.8,
                            2.6,
                            0.15,
                            false);
            mid.rootLen = 0.8;
            mid.rootR = 0.5;
            mid.seat = 0.8;
            mid.ell(p(kneeC), 3.6, 3.6, 3.6);
            mid.cap(p(kneeC), p(tip), 4.2, 3.0);
            mid.cap(p(kneeC.add(new V(0, 1, -2.2))), p(tip.add(new V(0, -1, -1.8))), 2.4, 1.6);
            V fa = tip.sub(kneeC);
            for (int i = 0; i < thorns + 2; i++) {
                V at = kneeC.add(fa.mul(0.2 + 0.7 * i / (thorns + 1.0)));
                mid.cap(
                        p(at.add(new V(0, 0, -2.6))),
                        p(at.add(new V(-d * 0.6, -0.8 - 0.4 * (i % 2), -5.4))),
                        0.9,
                        0.5);
            }
            V hook = tip.add(new V(0, -12 * armK, -3.6 * armK)),
                    claw = hook.add(new V(0, 3.2, 1.6));
            Part lo =
                    part(
                            "arm_" + sd + "_lower",
                            mid,
                            tip,
                            hook.sub(tip).norm(),
                            1.6,
                            0.8,
                            1.8,
                            0.15,
                            false);
            lo.rootLen = 0.8;
            lo.rootR = 0.4;
            lo.seat = 0.6;
            lo.cap(p(tip.add(new V(0, 0, -3.4))), p(hook.add(new V(0, 0, -3.0))), 2.2, 1.4);
            lo.cap(p(hook.add(new V(0, 0, -3.0))), p(claw.add(new V(0, 0, -3.0))), 1.4, 0.7);
            scythe[d > 0 ? 0 : 1] =
                    new V[] {
                        tip.add(new V(0, 0, -3.4)),
                        hook.add(new V(0, 0, -3.0)),
                        claw.add(new V(0, 0, -3.0)),
                        kneeC,
                        tip
                    };
            V ta = hook.sub(tip);
            for (int i = 0; i < thorns; i++) {
                V at =
                        tip.add(new V(0, 0, -3.4))
                                .add(ta.mul(0.25 + 0.6 * i / Math.max(1.0, thorns - 1)));
                lo.cap(p(at), p(at.add(new V(0, 0.6, 1.8))), 0.6, 0.4);
            }
        }

        double[][] legs = {
            {3.6, -1, 2, 17, H + 9, 8, 22, 0, 14}, {3.6, -1.5, -4, 18, H + 7, -16, 25, 0, -30}
        };
        for (int i = 0; i < 4; i++) {
            int d = i % 2 == 0 ? 1 : -1;
            double[] L = legs[i / 2];
            String n = "leg_" + (d > 0 ? "l" : "r") + (i / 2 + 1);
            V hip = new V(d * L[0], H + L[1], L[2]),
                    knee = new V(d * L[3], L[4], L[5]),
                    foot = new V(d * L[6], L[7], L[8]);
            bent.put(n, new V[] {hip, knee, foot});
            Part up =
                    part(n + "_upper", body, hip, knee.sub(hip).norm(), 1.6, 0.8, 1.8, 0.15, false);
            up.rootLen = 0.8;
            up.rootR = 0.4;
            up.seat = 0.6;
            up.cap(p(hip), p(knee), 2.0, 1.6);
            Part lo =
                    part(n + "_lower", up, knee, foot.sub(knee).norm(), 1.2, 0.6, 1.4, 0.1, false);
            lo.rootLen = 0.6;
            lo.rootR = 0.3;
            lo.seat = 0.5;
            lo.sole = true;
            lo.ell(p(knee), 1.8, 1.8, 1.8);
            lo.cap(p(knee), p(foot.add(new V(0, 1, 0))), 1.6, 1.1);
            lo.ell(p(foot.add(new V(0, 0.6, 0))), 1.4, 0.8, 1.8);
        }
        proportions =
                String.format(
                        "size %.2f, %s; scythes %.2f, wing-bark %.2f, legs %.2f, %d thorns%s%s",
                        sized(seed),
                        COAT_NAME[coat],
                        armK,
                        wingK,
                        legK,
                        thorns,
                        crest ? ", head crest" : "",
                        lobes ? ", leaf lobes" : "");
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.startsWith("arm_") ? "arms" : "head";
        grow(body, (int) Math.ceil((H + 3) * scale), (int) Math.floor((H - 3) * scale));
        if (skin.liveTerrain) paintEyes();
        else paint();
    }

    double sizeY() {
        return H;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return true;
    }

    @Override
    public boolean marksThin() {
        return false;
    }

    @Override
    @Nullable
    String grows(Part q, int x, int y, int z, String plant) {
        if (q.parent == null) return (z + 0.5) / S < -8 ? plant : null;
        return q.name.startsWith("wing_") || q.name.startsWith("leg_") && q.name.endsWith("_upper")
                ? plant
                : null;
    }

    @Override
    boolean stands(Part q, int x, int y, int z) {
        return q.name.startsWith("wing_");
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("left side of its thorax", 1, 0, 0.2),
                new UndergroundChamber.Way("right side of its thorax", -1, 0, 0.2));
    }

    @Override
    public int reach() {
        return (int) (48 * scale) + 6;
    }

    static double sized(long seed) {
        return 0.9 + 0.2 * new Random(seed * 7187 + 41).nextDouble();
    }

    private V up(V v) {
        return new V(v.x() * scale, v.y() * scale + yShift, v.z() * scale);
    }

    @Override
    public List<V> eyes() {
        return eyes.stream().map(this::up).toList();
    }

    @Override
    public V[] bent(String leg) {
        V[] b = bent.get(leg);
        return new V[] {up(b[0]), up(b[1]), up(b[2])};
    }

    @Override
    public V muzzle() {
        return up(muzzle);
    }

    @Override
    public V hornFront(int side) {
        return up(scythe[side > 0 ? 0 : 1][2]);
    }

    @Override
    public V hornMid(int side) {
        return up(scythe[side > 0 ? 0 : 1][4]);
    }

    @Override
    public String hornPart(int side) {
        return side > 0 ? "arm_l_lower" : "arm_r_lower";
    }

    public V[] scythe(int side) {
        V[] s = scythe[side > 0 ? 0 : 1];
        V[] o = new V[s.length];
        for (int i = 0; i < s.length; i++) o[i] = up(s[i]);
        return o;
    }

    @Override
    public double belly() {
        return (H - 5) * scale;
    }

    @Override
    public double back() {
        return (H + 6) * scale;
    }

    @Override
    public double halfL() {
        return 24;
    }

    @Override
    public double halfW() {
        return 9;
    }

    public double sleepDrop() {
        return (H - 4.5) * scale;
    }

    private void paintEyes() {
        for (Part q : parts)
            if (q.name.equals("head"))
                for (var e : q.blocks.entrySet()) {
                    long k = e.getKey();
                    double x = (kx(k) + 0.5) / S, y = (ky(k) - yShift + 0.5) / S;
                    String b = e.getValue();
                    if (b.startsWith("Titan_Core")
                            || b.equals("Rock_Crystal_Void_Block")
                            || b.startsWith("Plant_")) continue;
                    if (Math.abs(Math.abs(x) - 5.0) < 2.0 && y > H + 17) e.setValue(EYE);
                }
    }

    private void paint() {
        for (Part q : parts)
            for (var e : q.blocks.entrySet()) {
                long k = e.getKey();
                double x = (kx(k) + 0.5) / S, y = (ky(k) - yShift + 0.5) / S, z = (kz(k) + 0.5) / S;
                String b = e.getValue();
                if (b.startsWith("Titan_Core")
                        || b.equals("Rock_Crystal_Void_Block")
                        || b.startsWith("Plant_")) continue;
                double h = hash(kx(k) * 92821 + ky(k) * 7 + kz(k) * 68917);
                String n;
                if (q.name.equals("head") && Math.abs(Math.abs(x) - 5.0) < 2.0 && y > H + 17)
                    n = EYE;
                else if (q.name.startsWith("wing"))
                    n =
                            Math.floorMod((int) Math.floor((z + Math.abs(x) * 0.7) / 3.2), 3) == 0
                                    ? vein
                                    : h < 0.7 ? bark : bark2;
                else if (q.name.equals("body") && z < -5)
                    n = Math.floorMod((int) Math.floor(z / 3.0), 2) == 0 ? bark2 : bark;
                else if (q.name.contains("_lower") || q.name.contains("_upper"))
                    n = h < 0.12 ? joint : h < 0.85 ? bark : bark2;
                else n = h < 0.82 ? bark : bark2;
                e.setValue(n);
            }
    }

    static double hash(int i) {
        long s = i * 0x9E3779B97F4A7C15L;
        s = (s ^ (s >>> 31)) * 0xBF58476D1CE4E5B9L;
        return ((s ^ (s >>> 29)) >>> 11) * 0x1.0p-53;
    }
}
